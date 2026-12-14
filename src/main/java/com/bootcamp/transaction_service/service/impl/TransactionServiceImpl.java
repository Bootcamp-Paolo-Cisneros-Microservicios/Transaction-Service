package com.bootcamp.transaction_service.service.impl;

import com.bootcamp.transaction_service.client.account.ResilientAccountClient;
import com.bootcamp.transaction_service.client.credit.ResilientCreditClient;
import com.bootcamp.transaction_service.dto.request.AmountRequest;
import com.bootcamp.transaction_service.dto.request.BalanceUpdateRequest;
import com.bootcamp.transaction_service.dto.request.ThirdPartyCreditPaymentRequest;
import com.bootcamp.transaction_service.dto.request.TransactionRequest;
import com.bootcamp.transaction_service.dto.request.TransferRequest;
import com.bootcamp.transaction_service.dto.response.AccountResponse;
import com.bootcamp.transaction_service.dto.response.CreditResponse;
import com.bootcamp.transaction_service.dto.response.ErrorResponse;
import com.bootcamp.transaction_service.dto.response.ThirdPartyCreditPaymentResponse;
import com.bootcamp.transaction_service.dto.response.TransactionResponse;
import com.bootcamp.transaction_service.dto.response.TransferResponse;
import com.bootcamp.transaction_service.exception.custom.BusinessLogicException;
import com.bootcamp.transaction_service.exception.custom.TransactionNotFoundException;
import com.bootcamp.transaction_service.mapper.TransactionMapper;
import com.bootcamp.transaction_service.model.document.Transaction;
import com.bootcamp.transaction_service.model.enums.TransactionType;
import com.bootcamp.transaction_service.model.enums.TransferType;
import com.bootcamp.transaction_service.repository.TransactionRepository;
import com.bootcamp.transaction_service.service.interfaces.TransactionService;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@AllArgsConstructor
public class TransactionServiceImpl implements TransactionService {

    private final TransactionMapper transactionMapper;
    private final ResilientAccountClient resilientAccountClient;
    private final ResilientCreditClient resilientCreditClient;
    private final TransactionRepository transactionRepository;

    @Override
    public Single<TransactionResponse> create(TransactionRequest transactionRequest) {
        log.info("Processing {} of {} for product {}", transactionRequest.transactionType(),
                transactionRequest.amount(), transactionRequest.productId());
        return processMovement(transactionRequest)
                .flatMap(commission -> transactionRepository.save(buildTransaction(transactionRequest, commission)))
                .map(transactionMapper::toTransactionResponse);
    }

    @Override
    public Flowable<TransactionResponse> findAll() {
        return transactionRepository.findAll()
                .map(transactionMapper::toTransactionResponse);
    }

    @Override
    public Single<TransactionResponse> findById(String id) {
        log.debug("Finding transaction {}", id);
        return findTransaction(id)
                .map(transactionMapper::toTransactionResponse);
    }

    @Override
    public Flowable<TransactionResponse> findByProductId(String productId) {
        log.debug("Finding transactions of  product {}", productId);
        return transactionRepository.findByProductIdOrderByLocalDateTimeDesc(productId)
                .map(transactionMapper::toTransactionResponse);
    }

    @Override
    public Single<TransferResponse> transfer(TransferRequest transferRequest) {
        log.info("Transferring {} from {} to {}", transferRequest.amount(),
                transferRequest.sourceAccountNumber(), transferRequest.targetAccountNumber());
        if (transferRequest.sourceAccountNumber().equals(transferRequest.targetAccountNumber())) {
            return Single.error(new BusinessLogicException("Source and target accounts must be different"));
        }
        return Single.zip(
                        findAccountByNumber(transferRequest.sourceAccountNumber()),
                        findAccountByNumber(transferRequest.targetAccountNumber()),
                        TransferAccounts::new)
                .flatMap(accounts -> validateTargetCanReceive(accounts.target())
                        .andThen(applyAccountMovement(accounts.source(), transferRequest.amount(),
                                TransactionType.TRANSFER_OUT))
                        .flatMap(commission -> depositToTarget(accounts, transferRequest.amount(), commission)
                                .andThen(Single.defer(() ->
                                        saveTransferMovements(accounts, transferRequest.amount(), commission)))));
    }

    @Override
    public Single<ThirdPartyCreditPaymentResponse> payThirdPartyCredit(ThirdPartyCreditPaymentRequest request) {
        log.info("Paying {} to credit {} from account {}",
                request.amount(), request.creditId(), request.sourceAccountNumber());
        return Single.zip(
                        findAccountByNumber(request.sourceAccountNumber()),
                        findCredit(request.creditId()),
                        CreditPaymentParties::new)
                .flatMap(parties -> validatePaymentAmount(parties.credit(), request.amount())
                        .andThen(applyAccountMovement(parties.source(), request.amount(),
                                TransactionType.THIRD_PARTY_CREDIT_PAYMENT))
                        .flatMap(commission -> payCredit(parties, request.amount(), commission)
                                .flatMap(paidCredit -> saveCreditPaymentMovements(
                                        parties.source(), paidCredit, request.amount(), commission))));
    }

    @Override
    public Flowable<TransactionResponse> findByProductIdAndPeriod(String productId, LocalDate from, LocalDate to) {
        log.debug("Finding transactions of product {} from {} to {}", productId, from, to);
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        return transactionRepository
                .findByProductIdAndLocalDateTimeBetweenOrderByLocalDateTimeDesc(productId, start, end)
                .map(transactionMapper::toTransactionResponse);
    }

    @Override
    public Flowable<TransactionResponse> findLatestByProductId(String productId) {
        log.debug("Finding last 10 transactions of product {}", productId);
        return transactionRepository.findTop10ByProductIdOrderByLocalDateTimeDesc(productId)
                .map(transactionMapper::toTransactionResponse);
    }

    private Single<AccountResponse> findAccount(String accountId) {
        return resilientAccountClient.findById(accountId)
                .onErrorResumeNext(this::handleRemoteError);
    }

    private Single<AccountResponse> findAccountByNumber(String accountNumber) {
        return resilientAccountClient.findByAccountNumber(accountNumber)
                .onErrorResumeNext(this::handleRemoteError);
    }

    private Single<CreditResponse> findCredit(String creditId) {
        return resilientCreditClient.findById(creditId)
                .onErrorResumeNext(this::handleRemoteError);
    }

    private Single<Transaction> findTransaction(String id) {
        return transactionRepository.findById(id)
                .switchIfEmpty(Single.error(new TransactionNotFoundException(id)));
    }

    private Single<BigDecimal> processMovement(TransactionRequest transactionRequest) {
        return switch (transactionRequest.transactionType()) {
            case DEPOSIT, WITHDRAWAL ->  findAccount(transactionRequest.productId())
                    .flatMap(account -> applyAccountMovement(account, transactionRequest.amount(),
                            transactionRequest.transactionType()));
            case CREDIT_PAYMENT -> resilientCreditClient
                    .pay(new AmountRequest(transactionRequest.amount()), transactionRequest.productId())
                    .onErrorResumeNext(this::handleRemoteError)
                    .map(credit -> BigDecimal.ZERO);
            case CARD_CHARGE -> resilientCreditClient
                    .charge(new AmountRequest(transactionRequest.amount()), transactionRequest.productId())
                    .onErrorResumeNext(this::handleRemoteError)
                    .map(credit -> BigDecimal.ZERO);
            case TRANSFER_IN, TRANSFER_OUT -> Single.error(new BusinessLogicException(
                    "Use POST /transactions/transfers for transfers"));
            case THIRD_PARTY_CREDIT_PAYMENT -> Single.error(new BusinessLogicException(
                    "Use POST /transactions/credit-payments for third-party credit payments"));
        };
    }

    private Single<BigDecimal> applyAccountMovement(AccountResponse accountResponse, BigDecimal amount,
            TransactionType transferType) {
        return countMovementThisMonth(accountResponse.id())
                .flatMap(movementsThisMonth -> {
                    BigDecimal commission = calculateCommission(accountResponse, movementsThisMonth);
                    BigDecimal balanceChange = calculateBalanceChange(transferType, amount, commission);
                    return validateAccountRules(accountResponse, movementsThisMonth)
                            .andThen(Single.defer(() -> resilientAccountClient.updateBalance(
                                    new BalanceUpdateRequest(balanceChange), accountResponse.id())))
                            .onErrorResumeNext(this::handleRemoteError)
                            .map(updateAccount -> commission);
                });
    }


    private Completable validateAccountRules(AccountResponse accountResponse, Long movementsThisMonth) {
        return switch (accountResponse.accountType()) {
            case CHECKING -> Completable.complete();
            case SAVINGS -> movementsThisMonth >= accountResponse.monthlyMovementLimit()
                    ? Completable.error(new BusinessLogicException("Monthly movement limit reached"))
                    : Completable.complete();
            case FIXED_TERM -> validateFixedTerm(accountResponse, movementsThisMonth);
        };
    }

    private BigDecimal calculateCommission(AccountResponse accountResponse, Long movementsThisMonth) {
        if (accountResponse.freeTransactionLimit() == null
                || movementsThisMonth < accountResponse.freeTransactionLimit()) {
            return BigDecimal.ZERO;
        }
        return accountResponse.transactionFee();
    }

    private Completable validateTargetCanReceive(AccountResponse target) {
        return countMovementThisMonth(target.id())
                .flatMapCompletable(movementThisMonth -> validateAccountRules(target, movementThisMonth));
    }

    private Completable depositToTarget(TransferAccounts accounts, BigDecimal amount, BigDecimal commission) {
        return resilientAccountClient.updateBalance(new BalanceUpdateRequest(amount), accounts.target().id())
                .onErrorResumeNext(this::handleRemoteError)
                .ignoreElement()
                .onErrorResumeNext(error -> refundSource(accounts.source(), amount.add(commission))
                .andThen(Completable.error(error)));
    }

    private Single<TransferResponse> saveTransferMovements(TransferAccounts accounts, BigDecimal amount,
            BigDecimal commission) {
        LocalDateTime now = LocalDateTime.now();
        Transaction outgoing = Transaction.builder()
                .productId(accounts.source().id())
                .type(TransactionType.TRANSFER_OUT)
                .amount(amount)
                .commission(commission)
                .relatedAccountNumber(accounts.target().accountNumber())
                .localDateTime(now)
                .build();
        Transaction incoming = Transaction.builder()
                .productId(accounts.target().id())
                .type(TransactionType.TRANSFER_IN)
                .amount(amount)
                .commission(BigDecimal.ZERO)
                .relatedAccountNumber(accounts.source().accountNumber())
                .localDateTime(now)
                .build();

        TransferType transferType = accounts.source().customerId().equals(accounts.target().customerId())
                ? TransferType.OWN_ACCOUNTS
                : TransferType.THIRD_PARTY;

        return transactionRepository.saveAll(List.of(outgoing, incoming))
                .toList()
                .map(saved ->
                        new TransferResponse(accounts.source().accountNumber(), accounts.target().accountNumber(),
                                amount, commission, transferType, now));
    }

    private Completable validatePaymentAmount(CreditResponse credit, BigDecimal amount) {
        return amount.compareTo(credit.outStandingBalance()) > 0
                ? Completable.error(new BusinessLogicException("Payment exceeds the outstanding balance"))
                : Completable.complete();
    }

    private Single<CreditResponse> payCredit(CreditPaymentParties parties, BigDecimal amount, BigDecimal commission) {
        return resilientCreditClient.pay(new AmountRequest(amount), parties.credit().id())
                .onErrorResumeNext(this::handleRemoteError)
                .onErrorResumeNext(error -> {
                    log.warn("Credit payment to {} failed, refunding the source account", parties.credit().id());
                    return refundSource(parties.source(), amount.add(commission))
                            .andThen(Single.error(error));
                });
    }

    private Single<ThirdPartyCreditPaymentResponse> saveCreditPaymentMovements(
            AccountResponse source, CreditResponse paidCredit, BigDecimal amount, BigDecimal commission) {
        LocalDateTime now = LocalDateTime.now();
        Transaction accountMovement = Transaction.builder()
                .productId(source.id())
                .type(TransactionType.THIRD_PARTY_CREDIT_PAYMENT)
                .amount(amount)
                .commission(commission)
                .relatedAccountNumber(paidCredit.id())
                .localDateTime(now)
                .build();
        Transaction creditMovement = Transaction.builder()
                .productId(paidCredit.id())
                .type(TransactionType.CREDIT_PAYMENT)
                .amount(amount)
                .commission(BigDecimal.ZERO)
                .relatedAccountNumber(source.accountNumber())
                .localDateTime(now)
                .build();

        return transactionRepository.saveAll(List.of(accountMovement, creditMovement))
                .toList()
                .map(saved -> new ThirdPartyCreditPaymentResponse(source.accountNumber(), paidCredit.id(),
                        amount, commission, paidCredit.outStandingBalance(), now));
    }

    private Completable refundSource(AccountResponse source, BigDecimal total) {
        log.warn("Refuding {} to account {} after a failed transfer", total, source.accountNumber());
        return resilientAccountClient.updateBalance(new BalanceUpdateRequest(total), source.id()).ignoreElement();
    }

    private BigDecimal calculateBalanceChange(TransactionType transferType, BigDecimal amount, BigDecimal commission) {
        return transferType.isIncome()
                ? amount.subtract(commission)
                : amount.add(commission).negate();
    }

    private Completable validateFixedTerm(AccountResponse accountResponse, Long movementsThisMonth) {
        if (LocalDate.now().getDayOfMonth() != accountResponse.movementDay()) {
            return Completable.error(new BusinessLogicException(
                    "Fixed term accounts only allow movements on day " + accountResponse.movementDay()));
        }
        return movementsThisMonth > 0
                ? Completable.error(new BusinessLogicException("Fixed term account already has a movement this month"))
                : Completable.complete();
    }

    private Single<Long> countMovementThisMonth(String productId) {
        LocalDateTime startOfMonth = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime startOfNextMonth = startOfMonth.plusMonths(1);
        return transactionRepository.countByProductIdAndLocalDateTimeBetween(productId, startOfMonth, startOfNextMonth);
    }

    private Transaction buildTransaction(TransactionRequest transactionRequest, BigDecimal commission) {
        Transaction transaction = transactionMapper.toTransaction(transactionRequest);
        transaction.setLocalDateTime(LocalDateTime.now());
        transaction.setCommission(commission);
        return transaction;
    }

    private <T> Single<T> handleRemoteError(Throwable error) {
        if  (error instanceof WebClientResponseException ex  && ex.getStatusCode().is4xxClientError()) {
            ErrorResponse remoteError = ex.getResponseBodyAs(ErrorResponse.class);
            String message = remoteError !=  null ? remoteError.message() : ex.getMessage();
            return Single.error(new BusinessLogicException(message));
        }
        return Single.error(error);
    }

}
