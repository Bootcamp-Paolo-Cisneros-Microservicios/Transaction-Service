package com.bootcamp.transaction_service.service;

import com.bootcamp.transaction_service.client.ResilientAccountClient;
import com.bootcamp.transaction_service.client.ResilientCreditClient;
import com.bootcamp.transaction_service.dto.request.AmountRequest;
import com.bootcamp.transaction_service.dto.request.BalanceUpdateRequest;
import com.bootcamp.transaction_service.dto.request.TransactionRequest;
import com.bootcamp.transaction_service.dto.request.TransferRequest;
import com.bootcamp.transaction_service.dto.response.AccountResponse;
import com.bootcamp.transaction_service.dto.response.TransactionResponse;
import com.bootcamp.transaction_service.dto.response.TransferResponse;
import com.bootcamp.transaction_service.exception.BusinessLogicException;
import com.bootcamp.transaction_service.exception.ErrorResponse;
import com.bootcamp.transaction_service.exception.TransactionNotFoundException;
import com.bootcamp.transaction_service.mapper.TransactionMapper;
import com.bootcamp.transaction_service.model.Transaction;
import com.bootcamp.transaction_service.model.TransactionType;
import com.bootcamp.transaction_service.model.TransferType;
import com.bootcamp.transaction_service.repository.TransactionRepository;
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
public class TransactionServiceImpl implements TransactionService{

    private final TransactionMapper transactionMapper;
    private final ResilientAccountClient resilientAccountClient;
    private final ResilientCreditClient resilientCreditClient;
    private final TransactionRepository transactionRepository;

    @Override
    public Single<TransactionResponse> create(TransactionRequest transactionRequest) {
        log.info("Processing {} of {} for product {}", transactionRequest.transactionType(),  transactionRequest.amount(), transactionRequest.productId());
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
    public Single<TransferResponse> transfer(TransferRequest transferRequest){
        log.info("Transfering {} from {} to {}", transferRequest.amount(), transferRequest.sourceAccountNumber(), transferRequest.targetAccountNumber());
        if (transferRequest.sourceAccountNumber().equals(transferRequest.targetAccountNumber())) {
            return Single.error(new BusinessLogicException("Source and target accounts must be  different"));
        }
        return Single.zip(
                        findAccountByNumber(transferRequest.sourceAccountNumber()),
                        findAccountByNumber(transferRequest.targetAccountNumber()),
                        TransferAccounts::new)
                .flatMap(accounts -> validateTargetCanReceive(accounts.target())
                        .andThen(applyAccountMovement(accounts.source(), transferRequest.amount(), TransactionType.TRANSFER_OUT))
                        .flatMap(commission -> depositToTarget(accounts, transferRequest.amount(), commission)
                                .andThen(saveTransferMovements(accounts, transferRequest.amount(), commission))));
    }

    @Override
    public Flowable<TransactionResponse> findByProductIdAndPeriod(String productId, LocalDate from, LocalDate to) {
        log.debug("Finding transactions of product {} from {} to {}", productId, from, to);
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        return transactionRepository.findByProductIdAndLocalDateTimeBetweenOrderByLocalDateTimeDesc(productId, start, end)
                .map(transactionMapper::toTransactionResponse);
    }

    @Override
    public Flowable<TransactionResponse> findLatestByProductId(String productId) {
        log.debug("Finding last 10 transactions of product {}", productId);
        return transactionRepository.findTop10ByProductIdOrderByLocalDateTimeDesc(productId)
                .map(transactionMapper::toTransactionResponse);
    }

    private Single<AccountResponse> findAccount(String accountId){
        return resilientAccountClient.findById(accountId)
                .onErrorResumeNext(this::handleRemoteError);
    }

    private Single<AccountResponse> findAccountByNumber(String accountNumber){
        return resilientAccountClient.findByAccountNumber(accountNumber)
                .onErrorResumeNext(this::handleRemoteError);
    }

    private Single<Transaction> findTransaction(String id) {
        return transactionRepository.findById(id)
                .switchIfEmpty(Single.error(new TransactionNotFoundException(id)));
    }

    private Single<BigDecimal> processMovement(TransactionRequest transactionRequest){
        return switch (transactionRequest.transactionType()) {
            case DEPOSIT, WITHDRAWAL ->  findAccount(transactionRequest.productId())
                    .flatMap(account -> applyAccountMovement(account, transactionRequest.amount(),  transactionRequest.transactionType()));
            case CREDIT_PAYMENT -> resilientCreditClient.pay(new AmountRequest(transactionRequest.amount()), transactionRequest.productId())
                    .onErrorResumeNext(this::handleRemoteError)
                    .map(credit -> BigDecimal.ZERO);
            case CARD_CHANGE -> resilientCreditClient.charge(new AmountRequest(transactionRequest.amount()), transactionRequest.productId())
                    .onErrorResumeNext(this::handleRemoteError)
                    .map(credit -> BigDecimal.ZERO);
            case TRANSFER_IN, TRANSFER_OUT -> Single.error(new BusinessLogicException("Use POST /transactions/transfers fro transfers"));
        };
    }

    private Single<BigDecimal> applyAccountMovement(AccountResponse accountResponse, BigDecimal amount, TransactionType transferType) {
        return countMovementThisMonth(accountResponse.id())
                .flatMap(movementsThisMonth -> {
                    BigDecimal commission = calculateCommission(accountResponse, movementsThisMonth);
                    BigDecimal balanceChange = calculateBalanceChange(transferType, amount, commission);
                    return validateAccountRules(accountResponse, movementsThisMonth)
                            .andThen(resilientAccountClient.updateBalance(new BalanceUpdateRequest(balanceChange),  accountResponse.id()))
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
        if (accountResponse.freeTransactionLimit() == null || movementsThisMonth < accountResponse.freeTransactionLimit()) {
            return BigDecimal.ZERO;
        }
        return accountResponse.transactionFee();
    }

    private Completable validateTargetCanReceive(AccountResponse target){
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

    private Single<TransferResponse> saveTransferMovements(TransferAccounts accounts,BigDecimal amount, BigDecimal commission) {
        LocalDateTime now = LocalDateTime.now();
        Transaction outgoing = Transaction.builder()
                .productId(accounts.source().id())
                .type(TransactionType.TRANSFER_OUT)
                .amount(amount)
                .commission(commission)
                .relatedAccountNumber(accounts.source().accountNumber())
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
                        new TransferResponse(accounts.source().accountNumber(), accounts.target().accountNumber(),amount, commission, transferType, now));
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
        if (LocalDate.now().getDayOfMonth() != accountResponse.movementDay()){
            return Completable.error(new BusinessLogicException("Fixed term accounts only allow movements on day " + accountResponse.movementDay()));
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

    private Transaction buildTransaction(TransactionRequest transactionRequest, BigDecimal commission){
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
