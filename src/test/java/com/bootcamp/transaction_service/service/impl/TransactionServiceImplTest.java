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
import com.bootcamp.transaction_service.dto.response.TransactionResponse;
import com.bootcamp.transaction_service.exception.custom.BusinessLogicException;
import com.bootcamp.transaction_service.dto.response.ErrorResponse;
import com.bootcamp.transaction_service.exception.custom.TransactionNotFoundException;
import com.bootcamp.transaction_service.mapper.TransactionMapper;
import com.bootcamp.transaction_service.model.enums.AccountType;
import com.bootcamp.transaction_service.model.document.Transaction;
import com.bootcamp.transaction_service.model.enums.TransactionType;
import com.bootcamp.transaction_service.model.enums.TransferType;
import com.bootcamp.transaction_service.repository.TransactionRepository;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.functions.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceImplTest {

    private static final String SOURCE_ID = "acc-source";
    private static final String SOURCE_NUMBER = "191-1234567-0-11";
    private static final String TARGET_ID = "acc-target";
    private static final String TARGET_NUMBER = "191-7654321-0-22";
    private static final String CUSTOMER_ID = "customer-1";
    private static final String OTHER_CUSTOMER_ID = "customer-2";
    private static final String CREDIT_ID = "credit-1";
    private static final BigDecimal AMOUNT = new BigDecimal("100.00");
    private static final BigDecimal FEE = new BigDecimal("1.50");
    private static final int FREE_MOVEMENTS = 2;
    private static final LocalDateTime MOMENT = LocalDateTime.of(2026, 11, 15, 10, 30);

    @Mock
    private ResilientAccountClient resilientAccountClient;

    @Mock
    private ResilientCreditClient resilientCreditClient;

    @Mock
    private TransactionRepository transactionRepository;

    @Spy
    private TransactionMapper transactionMapper = Mappers.getMapper(TransactionMapper.class);

    @InjectMocks
    private TransactionServiceImpl transactionService;

    @Captor
    private ArgumentCaptor<Iterable<Transaction>> movementsCaptor;

    @Test
    void create_depositOnAccountWithoutFeeRules_creditsAmountAndSavesTransactionWithoutCommission() {
        AccountResponse account = checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        givenAccount(account);
        givenMovementsThisMonth(SOURCE_ID, 50L);
        givenBalanceUpdateSucceeds(account);
        givenSaveAssignsId("tx-1");

        transactionService.create(new TransactionRequest(SOURCE_ID, TransactionType.DEPOSIT, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> "tx-1".equals(response.id())
                        && SOURCE_ID.equals(response.productId())
                        && response.transactionType() == TransactionType.DEPOSIT
                        && response.amount().compareTo(AMOUNT) == 0
                        && response.commission().signum() == 0
                        && response.localDateTime() != null);

        verify(resilientAccountClient).updateBalance(balanceChange("100.00"), SOURCE_ID);
    }

    @ParameterizedTest(name = "{0} with {1} movements this month -> commission {2}, balance change {3}")
    @CsvSource({
            "DEPOSIT,    1, 0.00,  100.00",
            "DEPOSIT,    2, 1.50,   98.50",
            "WITHDRAWAL, 1, 0.00, -100.00",
            "WITHDRAWAL, 2, 1.50, -101.50"
    })
    void create_onAccountWithFeeRules_chargesCommissionOnlyAfterFreeMovements(
            TransactionType type, long movementsThisMonth, String expectedCommission, String expectedBalanceChange) {
        AccountResponse account = checkingAccountWithFee(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        givenAccount(account);
        givenMovementsThisMonth(SOURCE_ID, movementsThisMonth);
        givenBalanceUpdateSucceeds(account);
        givenSaveAssignsId("tx-1");

        transactionService.create(new TransactionRequest(SOURCE_ID, type, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> response.transactionType() == type
                        && response.commission().compareTo(new BigDecimal(expectedCommission)) == 0);

        verify(resilientAccountClient).updateBalance(balanceChange(expectedBalanceChange), SOURCE_ID);
    }

    @Test
    void create_onSavingsAccountBelowMonthlyLimit_withdrawsAmount() {
        AccountResponse account = savingsAccount(5);
        givenAccount(account);
        givenMovementsThisMonth(SOURCE_ID, 4L);
        givenBalanceUpdateSucceeds(account);
        givenSaveAssignsId("tx-1");

        transactionService.create(new TransactionRequest(SOURCE_ID, TransactionType.WITHDRAWAL, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> response.transactionType() == TransactionType.WITHDRAWAL);

        verify(resilientAccountClient).updateBalance(balanceChange("-100.00"), SOURCE_ID);
    }

    @Test
    void create_onSavingsAccountAtMonthlyLimit_failsWithBusinessLogicException() {
        givenAccount(savingsAccount(5));
        givenMovementsThisMonth(SOURCE_ID, 5L);

        transactionService.create(new TransactionRequest(SOURCE_ID, TransactionType.WITHDRAWAL, AMOUNT))
                .test()
                .assertError(businessError("Monthly movement limit reached"));

        verify(resilientAccountClient, never()).updateBalance(any(), any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void create_onFixedTermAccountOnItsMovementDayWithoutMovements_depositsAmount() {
        AccountResponse account = fixedTermAccount(SOURCE_ID, SOURCE_NUMBER, today());
        givenAccount(account);
        givenMovementsThisMonth(SOURCE_ID, 0L);
        givenBalanceUpdateSucceeds(account);
        givenSaveAssignsId("tx-1");

        transactionService.create(new TransactionRequest(SOURCE_ID, TransactionType.DEPOSIT, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> response.transactionType() == TransactionType.DEPOSIT);

        verify(resilientAccountClient).updateBalance(balanceChange("100.00"), SOURCE_ID);
    }

    @Test
    void create_onFixedTermAccountOutsideItsMovementDay_failsWithBusinessLogicException() {
        int movementDay = anyDayButToday();
        givenAccount(fixedTermAccount(SOURCE_ID, SOURCE_NUMBER, movementDay));
        givenMovementsThisMonth(SOURCE_ID, 0L);

        transactionService.create(new TransactionRequest(SOURCE_ID, TransactionType.DEPOSIT, AMOUNT))
                .test()
                .assertError(businessError("Fixed term accounts only allow movements on day " + movementDay));

        verify(resilientAccountClient, never()).updateBalance(any(), any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void create_onFixedTermAccountWithAMovementThisMonth_failsWithBusinessLogicException() {
        givenAccount(fixedTermAccount(SOURCE_ID, SOURCE_NUMBER, today()));
        givenMovementsThisMonth(SOURCE_ID, 1L);

        transactionService.create(new TransactionRequest(SOURCE_ID, TransactionType.WITHDRAWAL, AMOUNT))
                .test()
                .assertError(businessError("Fixed term account already has a movement this month"));

        verify(resilientAccountClient, never()).updateBalance(any(), any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void create_creditPayment_paysCreditAndSavesTransactionWithoutCommission() {
        when(resilientCreditClient.pay(new AmountRequest(AMOUNT), CREDIT_ID))
                .thenReturn(Single.just(new CreditResponse(CREDIT_ID, new BigDecimal("400.00"))));
        givenSaveAssignsId("tx-1");

        transactionService.create(new TransactionRequest(CREDIT_ID, TransactionType.CREDIT_PAYMENT, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> CREDIT_ID.equals(response.productId())
                        && response.transactionType() == TransactionType.CREDIT_PAYMENT
                        && response.commission().signum() == 0);

        verifyNoInteractions(resilientAccountClient);
    }

    @Test
    void create_cardCharge_chargesCreditAndSavesTransactionWithoutCommission() {
        when(resilientCreditClient.charge(new AmountRequest(AMOUNT), CREDIT_ID))
                .thenReturn(Single.just(new CreditResponse(CREDIT_ID, new BigDecimal("600.00"))));
        givenSaveAssignsId("tx-1");

        transactionService.create(new TransactionRequest(CREDIT_ID, TransactionType.CARD_CHARGE, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> CREDIT_ID.equals(response.productId())
                        && response.transactionType() == TransactionType.CARD_CHARGE
                        && response.commission().signum() == 0);

        verifyNoInteractions(resilientAccountClient);
    }

    @ParameterizedTest
    @EnumSource(value = TransactionType.class, names = {"TRANSFER_IN", "TRANSFER_OUT", "THIRD_PARTY_CREDIT_PAYMENT"})
    void create_withTypeThatHasItsOwnEndpoint_failsWithBusinessLogicException(TransactionType type) {
        transactionService.create(new TransactionRequest(SOURCE_ID, type, AMOUNT))
                .test()
                .assertError(error -> error instanceof BusinessLogicException
                        && error.getMessage().startsWith("Use POST /transactions/"));

        verifyNoInteractions(resilientAccountClient, resilientCreditClient, transactionRepository);
    }

    @Test
    void create_whenCreditServiceRejectsPayment_failsWithRemoteErrorMessage() {
        when(resilientCreditClient.pay(new AmountRequest(AMOUNT), CREDIT_ID))
                .thenReturn(Single.error(remoteError(400, "Payment exceeds the debt")));

        transactionService.create(new TransactionRequest(CREDIT_ID, TransactionType.CREDIT_PAYMENT, AMOUNT))
                .test()
                .assertError(businessError("Payment exceeds the debt"));

        verifyNoInteractions(transactionRepository);
    }

    @Test
    void create_whenAccountIsNotFoundWithoutErrorBody_failsWithExceptionMessage() {
        WebClientResponseException notFound = remoteError(404, null);
        when(resilientAccountClient.findById(SOURCE_ID)).thenReturn(Single.error(notFound));

        transactionService.create(new TransactionRequest(SOURCE_ID, TransactionType.DEPOSIT, AMOUNT))
                .test()
                .assertError(businessError(notFound.getMessage()));

        verifyNoInteractions(transactionRepository);
    }

    @Test
    void create_whenAccountServiceFailsWithServerError_propagatesOriginalError() {
        WebClientResponseException serverError = remoteError(503, "Service unavailable");
        when(resilientAccountClient.findById(SOURCE_ID)).thenReturn(Single.error(serverError));

        transactionService.create(new TransactionRequest(SOURCE_ID, TransactionType.DEPOSIT, AMOUNT))
                .test()
                .assertError(serverError);

        verifyNoInteractions(transactionRepository);
    }

    @Test
    void findAll_returnsEveryTransactionMapped() {
        when(transactionRepository.findAll())
                .thenReturn(Flowable.just(storedTransaction("tx-1"), storedTransaction("tx-2")));

        transactionService.findAll()
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValues(expectedResponse("tx-1"), expectedResponse("tx-2"));
    }

    @Test
    void findById_whenTransactionExists_returnsIt() {
        when(transactionRepository.findById("tx-1")).thenReturn(Maybe.just(storedTransaction("tx-1")));

        transactionService.findById("tx-1")
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(expectedResponse("tx-1"));
    }

    @Test
    void findById_whenTransactionDoesNotExist_failsWithTransactionNotFoundException() {
        when(transactionRepository.findById("tx-404")).thenReturn(Maybe.empty());

        transactionService.findById("tx-404")
                .test()
                .assertError(error -> error instanceof TransactionNotFoundException
                        && "Transaction not found with id: tx-404".equals(error.getMessage()));
    }

    @Test
    void findByProductId_returnsTransactionsOfTheProduct() {
        when(transactionRepository.findByProductIdOrderByLocalDateTimeDesc(SOURCE_ID))
                .thenReturn(Flowable.just(storedTransaction("tx-2"), storedTransaction("tx-1")));

        transactionService.findByProductId(SOURCE_ID)
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValues(expectedResponse("tx-2"), expectedResponse("tx-1"));
    }

    @Test
    void findByProductIdAndPeriod_searchesFromStartOfFirstDayUntilStartOfDayAfterLastDay() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        when(transactionRepository.findByProductIdAndLocalDateTimeBetweenOrderByLocalDateTimeDesc(
                SOURCE_ID, LocalDateTime.of(2026, 11, 1, 0, 0), LocalDateTime.of(2026, 12, 1, 0, 0)))
                .thenReturn(Flowable.just(storedTransaction("tx-1")));

        transactionService.findByProductIdAndPeriod(SOURCE_ID, from, to)
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValues(expectedResponse("tx-1"));
    }

    @Test
    void findLatestByProductId_returnsLatestTransactions() {
        when(transactionRepository.findTop10ByProductIdOrderByLocalDateTimeDesc(SOURCE_ID))
                .thenReturn(Flowable.just(storedTransaction("tx-1")));

        transactionService.findLatestByProductId(SOURCE_ID)
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValues(expectedResponse("tx-1"));
    }

    @Test
    void transfer_whenSourceAndTargetAreTheSameAccount_failsWithBusinessLogicException() {
        transactionService.transfer(new TransferRequest(SOURCE_NUMBER, SOURCE_NUMBER, AMOUNT))
                .test()
                .assertError(BusinessLogicException.class);

        verifyNoInteractions(resilientAccountClient, transactionRepository);
    }

    @Test
    void transfer_betweenOwnAccounts_debitsSourceCreditsTargetAndSavesBothMovements() {
        AccountResponse source = checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        AccountResponse target = checkingAccount(TARGET_ID, TARGET_NUMBER, CUSTOMER_ID);
        givenAccountByNumber(source);
        givenAccountByNumber(target);
        givenMovementsThisMonth(SOURCE_ID, 0L);
        givenMovementsThisMonth(TARGET_ID, 0L);
        givenBalanceUpdateSucceeds(source);
        givenBalanceUpdateSucceeds(target);
        givenSaveAllSucceeds();

        transactionService.transfer(new TransferRequest(SOURCE_NUMBER, TARGET_NUMBER, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> SOURCE_NUMBER.equals(response.sourceAccountNumber())
                        && TARGET_NUMBER.equals(response.targetAccountNumber())
                        && response.amount().compareTo(AMOUNT) == 0
                        && response.commission().signum() == 0
                        && response.transferType() == TransferType.OWN_ACCOUNTS
                        && response.localDateTime() != null);

        verify(resilientAccountClient).updateBalance(balanceChange("-100.00"), SOURCE_ID);
        verify(resilientAccountClient).updateBalance(balanceChange("100.00"), TARGET_ID);
        verify(resilientAccountClient, never()).updateBalance(balanceChange("100.00"), SOURCE_ID);
        verify(transactionRepository).saveAll(movementsCaptor.capture());
        assertThat(movementsCaptor.getValue()).satisfiesExactly(
                outgoing -> {
                    assertThat(outgoing.getProductId()).isEqualTo(SOURCE_ID);
                    assertThat(outgoing.getType()).isEqualTo(TransactionType.TRANSFER_OUT);
                    assertThat(outgoing.getAmount()).isEqualByComparingTo(AMOUNT);
                    assertThat(outgoing.getCommission()).isEqualByComparingTo(BigDecimal.ZERO);
                    assertThat(outgoing.getRelatedAccountNumber()).isEqualTo(TARGET_NUMBER);
                },
                incoming -> {
                    assertThat(incoming.getProductId()).isEqualTo(TARGET_ID);
                    assertThat(incoming.getType()).isEqualTo(TransactionType.TRANSFER_IN);
                    assertThat(incoming.getAmount()).isEqualByComparingTo(AMOUNT);
                    assertThat(incoming.getCommission()).isEqualByComparingTo(BigDecimal.ZERO);
                    assertThat(incoming.getRelatedAccountNumber()).isEqualTo(SOURCE_NUMBER);
                    assertThat(incoming.getLocalDateTime()).isNotNull();
                });
    }

    @Test
    void transfer_toThirdPartyAfterFreeMovements_chargesCommissionOnlyToSource() {
        AccountResponse source = checkingAccountWithFee(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        AccountResponse target = checkingAccount(TARGET_ID, TARGET_NUMBER, OTHER_CUSTOMER_ID);
        givenAccountByNumber(source);
        givenAccountByNumber(target);
        givenMovementsThisMonth(SOURCE_ID, FREE_MOVEMENTS);
        givenMovementsThisMonth(TARGET_ID, 0L);
        givenBalanceUpdateSucceeds(source);
        givenBalanceUpdateSucceeds(target);
        givenSaveAllSucceeds();

        transactionService.transfer(new TransferRequest(SOURCE_NUMBER, TARGET_NUMBER, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> response.transferType() == TransferType.THIRD_PARTY
                        && response.commission().compareTo(FEE) == 0);

        verify(resilientAccountClient).updateBalance(balanceChange("-101.50"), SOURCE_ID);
        verify(resilientAccountClient).updateBalance(balanceChange("100.00"), TARGET_ID);
        verify(resilientAccountClient, never()).updateBalance(balanceChange("101.50"), SOURCE_ID);
        verify(transactionRepository).saveAll(movementsCaptor.capture());
        assertThat(movementsCaptor.getValue()).satisfiesExactly(
                outgoing -> assertThat(outgoing.getCommission()).isEqualByComparingTo(FEE),
                incoming -> assertThat(incoming.getCommission()).isEqualByComparingTo(BigDecimal.ZERO));
    }

    @Test
    void transfer_whenCreditingTargetFails_refundsSourceWithAmountPlusCommissionAndPropagatesError() {
        AccountResponse source = checkingAccountWithFee(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        AccountResponse target = checkingAccount(TARGET_ID, TARGET_NUMBER, OTHER_CUSTOMER_ID);
        givenAccountByNumber(source);
        givenAccountByNumber(target);
        givenMovementsThisMonth(SOURCE_ID, FREE_MOVEMENTS);
        givenMovementsThisMonth(TARGET_ID, 0L);
        givenBalanceUpdateSucceeds(source);
        RuntimeException targetFailure = new RuntimeException("Account service unavailable");
        when(resilientAccountClient.updateBalance(any(BalanceUpdateRequest.class), eq(TARGET_ID)))
                .thenReturn(Single.error(targetFailure));

        transactionService.transfer(new TransferRequest(SOURCE_NUMBER, TARGET_NUMBER, AMOUNT))
                .test()
                .assertError(targetFailure);

        InOrder inOrder = inOrder(resilientAccountClient);
        inOrder.verify(resilientAccountClient).updateBalance(balanceChange("-101.50"), SOURCE_ID);
        inOrder.verify(resilientAccountClient).updateBalance(balanceChange("100.00"), TARGET_ID);
        inOrder.verify(resilientAccountClient).updateBalance(balanceChange("101.50"), SOURCE_ID);
        verify(transactionRepository, never()).saveAll(anyIterable());
    }

    @Test
    void transfer_whenSourceDebitIsRejected_neitherCreditsTargetNorRefundsSource() {
        givenAccountByNumber(checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID));
        givenAccountByNumber(checkingAccount(TARGET_ID, TARGET_NUMBER, CUSTOMER_ID));
        givenMovementsThisMonth(SOURCE_ID, 0L);
        givenMovementsThisMonth(TARGET_ID, 0L);
        when(resilientAccountClient.updateBalance(any(BalanceUpdateRequest.class), eq(SOURCE_ID)))
                .thenReturn(Single.error(remoteError(400, "Insufficient balance")));

        transactionService.transfer(new TransferRequest(SOURCE_NUMBER, TARGET_NUMBER, AMOUNT))
                .test()
                .assertError(businessError("Insufficient balance"));

        verify(resilientAccountClient, times(1)).updateBalance(any(BalanceUpdateRequest.class), eq(SOURCE_ID));
        verify(resilientAccountClient, never()).updateBalance(any(BalanceUpdateRequest.class), eq(TARGET_ID));
        verify(transactionRepository, never()).saveAll(anyIterable());
    }

    @Test
    void transfer_whenTargetCannotReceiveMovements_failsWithoutMovingMoney() {
        int movementDay = anyDayButToday();
        givenAccountByNumber(checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID));
        givenAccountByNumber(fixedTermAccount(TARGET_ID, TARGET_NUMBER, movementDay));
        givenMovementsThisMonth(TARGET_ID, 0L);
        givenMovementsThisMonth(SOURCE_ID, 0L);

        transactionService.transfer(new TransferRequest(SOURCE_NUMBER, TARGET_NUMBER, AMOUNT))
                .test()
                .assertError(businessError("Fixed term accounts only allow movements on day " + movementDay));

        verify(resilientAccountClient, never()).updateBalance(any(), any());
        verify(transactionRepository, never()).saveAll(anyIterable());
    }

    @Test
    void transfer_whenSourceAccountDoesNotExist_failsWithBusinessLogicException() {
        when(resilientAccountClient.findByAccountNumber(SOURCE_NUMBER))
                .thenReturn(Single.error(remoteError(404, "Account not found")));
        givenAccountByNumber(checkingAccount(TARGET_ID, TARGET_NUMBER, CUSTOMER_ID));

        transactionService.transfer(new TransferRequest(SOURCE_NUMBER, TARGET_NUMBER, AMOUNT))
                .test()
                .assertError(businessError("Account not found"));

        verify(resilientAccountClient, never()).updateBalance(any(), any());
        verifyNoInteractions(transactionRepository);
    }

    @Test
    void payThirdPartyCredit_debitsSourcePaysCreditAndSavesBothMovements() {
        AccountResponse source = checkingAccountWithFee(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        givenAccountByNumber(source);
        givenCredit(new CreditResponse(CREDIT_ID, new BigDecimal("500.00")));
        givenMovementsThisMonth(SOURCE_ID, FREE_MOVEMENTS);
        givenBalanceUpdateSucceeds(source);
        when(resilientCreditClient.pay(new AmountRequest(AMOUNT), CREDIT_ID))
                .thenReturn(Single.just(new CreditResponse(CREDIT_ID, new BigDecimal("400.00"))));
        givenSaveAllSucceeds();

        transactionService.payThirdPartyCredit(new ThirdPartyCreditPaymentRequest(SOURCE_NUMBER, CREDIT_ID, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> SOURCE_NUMBER.equals(response.sourceAccountNumber())
                        && CREDIT_ID.equals(response.creditId())
                        && response.amount().compareTo(AMOUNT) == 0
                        && response.commission().compareTo(FEE) == 0
                        && response.creditOutstandingBalance().compareTo(new BigDecimal("400.00")) == 0
                        && response.localDateTime() != null);

        verify(resilientAccountClient).updateBalance(balanceChange("-101.50"), SOURCE_ID);
        verify(resilientAccountClient, never()).updateBalance(balanceChange("101.50"), SOURCE_ID);
        verify(transactionRepository).saveAll(movementsCaptor.capture());
        assertThat(movementsCaptor.getValue()).satisfiesExactly(
                accountMovement -> {
                    assertThat(accountMovement.getProductId()).isEqualTo(SOURCE_ID);
                    assertThat(accountMovement.getType()).isEqualTo(TransactionType.THIRD_PARTY_CREDIT_PAYMENT);
                    assertThat(accountMovement.getAmount()).isEqualByComparingTo(AMOUNT);
                    assertThat(accountMovement.getCommission()).isEqualByComparingTo(FEE);
                    assertThat(accountMovement.getRelatedAccountNumber()).isEqualTo(CREDIT_ID);
                },
                creditMovement -> {
                    assertThat(creditMovement.getProductId()).isEqualTo(CREDIT_ID);
                    assertThat(creditMovement.getType()).isEqualTo(TransactionType.CREDIT_PAYMENT);
                    assertThat(creditMovement.getAmount()).isEqualByComparingTo(AMOUNT);
                    assertThat(creditMovement.getCommission()).isEqualByComparingTo(BigDecimal.ZERO);
                    assertThat(creditMovement.getRelatedAccountNumber()).isEqualTo(SOURCE_NUMBER);
                });
    }

    @Test
    void payThirdPartyCredit_whenAmountEqualsOutstandingBalance_paysTheWholeDebt() {
        AccountResponse source = checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        givenAccountByNumber(source);
        givenCredit(new CreditResponse(CREDIT_ID, AMOUNT));
        givenMovementsThisMonth(SOURCE_ID, 0L);
        givenBalanceUpdateSucceeds(source);
        when(resilientCreditClient.pay(new AmountRequest(AMOUNT), CREDIT_ID))
                .thenReturn(Single.just(new CreditResponse(CREDIT_ID, BigDecimal.ZERO)));
        givenSaveAllSucceeds();

        transactionService.payThirdPartyCredit(new ThirdPartyCreditPaymentRequest(SOURCE_NUMBER, CREDIT_ID, AMOUNT))
                .test()
                .assertNoErrors()
                .assertComplete()
                .assertValue(response -> response.creditOutstandingBalance().signum() == 0);
    }

    @Test
    void payThirdPartyCredit_whenAmountExceedsOutstandingBalance_failsWithoutDebitingSource() {
        givenAccountByNumber(checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID));
        givenCredit(new CreditResponse(CREDIT_ID, new BigDecimal("99.99")));
        givenMovementsThisMonth(SOURCE_ID, 0L);

        transactionService.payThirdPartyCredit(new ThirdPartyCreditPaymentRequest(SOURCE_NUMBER, CREDIT_ID, AMOUNT))
                .test()
                .assertError(businessError("Payment exceeds the outstanding balance"));

        verify(resilientAccountClient, never()).updateBalance(any(), any());
        verify(resilientCreditClient, never()).pay(any(), any());
        verify(transactionRepository, never()).saveAll(anyIterable());
    }

    @Test
    void payThirdPartyCredit_whenCreditPaymentFails_refundsSourceWithAmountPlusCommissionAndPropagatesError() {
        AccountResponse source = checkingAccountWithFee(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        givenAccountByNumber(source);
        givenCredit(new CreditResponse(CREDIT_ID, new BigDecimal("500.00")));
        givenMovementsThisMonth(SOURCE_ID, FREE_MOVEMENTS);
        givenBalanceUpdateSucceeds(source);
        RuntimeException paymentFailure = new RuntimeException("Credit service unavailable");
        when(resilientCreditClient.pay(new AmountRequest(AMOUNT), CREDIT_ID)).thenReturn(Single.error(paymentFailure));

        transactionService.payThirdPartyCredit(new ThirdPartyCreditPaymentRequest(SOURCE_NUMBER, CREDIT_ID, AMOUNT))
                .test()
                .assertError(paymentFailure);

        InOrder inOrder = inOrder(resilientAccountClient, resilientCreditClient);
        inOrder.verify(resilientAccountClient).updateBalance(balanceChange("-101.50"), SOURCE_ID);
        inOrder.verify(resilientCreditClient).pay(new AmountRequest(AMOUNT), CREDIT_ID);
        inOrder.verify(resilientAccountClient).updateBalance(balanceChange("101.50"), SOURCE_ID);
        verify(transactionRepository, never()).saveAll(anyIterable());
    }

    @Test
    void payThirdPartyCredit_whenCreditServiceRejectsPayment_refundsSourceAndFailsWithBusinessLogicException() {
        AccountResponse source = checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID);
        givenAccountByNumber(source);
        givenCredit(new CreditResponse(CREDIT_ID, new BigDecimal("500.00")));
        givenMovementsThisMonth(SOURCE_ID, 0L);
        givenBalanceUpdateSucceeds(source);
        when(resilientCreditClient.pay(new AmountRequest(AMOUNT), CREDIT_ID))
                .thenReturn(Single.error(remoteError(409, "Credit is already paid off")));

        transactionService.payThirdPartyCredit(new ThirdPartyCreditPaymentRequest(SOURCE_NUMBER, CREDIT_ID, AMOUNT))
                .test()
                .assertError(businessError("Credit is already paid off"));

        verify(resilientAccountClient).updateBalance(balanceChange("-100.00"), SOURCE_ID);
        verify(resilientAccountClient).updateBalance(balanceChange("100.00"), SOURCE_ID);
        verify(transactionRepository, never()).saveAll(anyIterable());
    }

    @Test
    void payThirdPartyCredit_whenSourceDebitIsRejected_neitherPaysCreditNorRefundsSource() {
        givenAccountByNumber(checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID));
        givenCredit(new CreditResponse(CREDIT_ID, new BigDecimal("500.00")));
        givenMovementsThisMonth(SOURCE_ID, 0L);
        when(resilientAccountClient.updateBalance(any(BalanceUpdateRequest.class), eq(SOURCE_ID)))
                .thenReturn(Single.error(remoteError(400, "Insufficient balance")));

        transactionService.payThirdPartyCredit(new ThirdPartyCreditPaymentRequest(SOURCE_NUMBER, CREDIT_ID, AMOUNT))
                .test()
                .assertError(businessError("Insufficient balance"));

        verify(resilientAccountClient, times(1)).updateBalance(any(BalanceUpdateRequest.class), eq(SOURCE_ID));
        verify(resilientCreditClient, never()).pay(any(), any());
        verify(transactionRepository, never()).saveAll(anyIterable());
    }

    @Test
    void payThirdPartyCredit_whenCreditDoesNotExist_failsWithBusinessLogicException() {
        givenAccountByNumber(checkingAccount(SOURCE_ID, SOURCE_NUMBER, CUSTOMER_ID));
        when(resilientCreditClient.findById(CREDIT_ID)).thenReturn(Single.error(remoteError(404, "Credit not found")));

        transactionService.payThirdPartyCredit(new ThirdPartyCreditPaymentRequest(SOURCE_NUMBER, CREDIT_ID, AMOUNT))
                .test()
                .assertError(businessError("Credit not found"));

        verify(resilientAccountClient, never()).updateBalance(any(), any());
        verify(resilientCreditClient, never()).pay(any(), any());
        verifyNoInteractions(transactionRepository);
    }

    private void givenAccount(AccountResponse account) {
        when(resilientAccountClient.findById(account.id())).thenReturn(Single.just(account));
    }

    private void givenAccountByNumber(AccountResponse account) {
        when(resilientAccountClient.findByAccountNumber(account.accountNumber())).thenReturn(Single.just(account));
    }

    private void givenCredit(CreditResponse credit) {
        when(resilientCreditClient.findById(credit.id())).thenReturn(Single.just(credit));
    }

    private void givenMovementsThisMonth(String productId, long movements) {
        when(transactionRepository.countByProductIdAndLocalDateTimeBetween(
                eq(productId), any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(Single.just(movements));
    }

    private void givenBalanceUpdateSucceeds(AccountResponse account) {
        when(resilientAccountClient.updateBalance(any(BalanceUpdateRequest.class), eq(account.id())))
                .thenReturn(Single.just(account));
    }

    private void givenSaveAssignsId(String id) {
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> {
            Transaction transaction = invocation.getArgument(0);
            transaction.setId(id);
            return Single.just(transaction);
        });
    }

    private void givenSaveAllSucceeds() {
        when(transactionRepository.saveAll(anyIterable())).thenAnswer(invocation -> {
            Iterable<Transaction> movements = invocation.getArgument(0);
            return Flowable.fromIterable(movements);
        });
    }

    private static AccountResponse checkingAccount(String id, String accountNumber, String customerId) {
        return new AccountResponse(id, AccountType.CHECKING, new BigDecimal("1000.00"),
                null, null, null, null, accountNumber, customerId);
    }

    private static AccountResponse checkingAccountWithFee(String id, String accountNumber, String customerId) {
        return new AccountResponse(id, AccountType.CHECKING, new BigDecimal("1000.00"),
                null, null, FREE_MOVEMENTS, FEE, accountNumber, customerId);
    }

    private static AccountResponse savingsAccount(int monthlyMovementLimit) {
        return new AccountResponse(SOURCE_ID, AccountType.SAVINGS, new BigDecimal("1000.00"),
                monthlyMovementLimit, null, null, null, SOURCE_NUMBER, CUSTOMER_ID);
    }

    private static AccountResponse fixedTermAccount(String id, String accountNumber, int movementDay) {
        return new AccountResponse(id, AccountType.FIXED_TERM, new BigDecimal("1000.00"),
                null, movementDay, null, null, accountNumber, CUSTOMER_ID);
    }

    private static int today() {
        return LocalDate.now().getDayOfMonth();
    }

    private static int anyDayButToday() {
        return today() % 28 + 1;
    }

    private static BalanceUpdateRequest balanceChange(String amount) {
        return new BalanceUpdateRequest(new BigDecimal(amount));
    }

    private static Transaction storedTransaction(String id) {
        return Transaction.builder()
                .id(id)
                .productId(SOURCE_ID)
                .type(TransactionType.DEPOSIT)
                .amount(AMOUNT)
                .commission(BigDecimal.ZERO)
                .localDateTime(MOMENT)
                .build();
    }

    private static TransactionResponse expectedResponse(String id) {
        return new TransactionResponse(id, SOURCE_ID, TransactionType.DEPOSIT, AMOUNT, BigDecimal.ZERO, null, MOMENT);
    }

    private static Predicate<Throwable> businessError(String message) {
        return error -> error instanceof BusinessLogicException && message.equals(error.getMessage());
    }

    private static WebClientResponseException remoteError(int status, String remoteMessage) {
        WebClientResponseException exception = WebClientResponseException.create(
                HttpStatusCode.valueOf(status), "Remote error", new HttpHeaders(), new byte[0],
                StandardCharsets.UTF_8, null);
        exception.setBodyDecodeFunction(type -> remoteMessage == null
                ? null
                : new ErrorResponse(status, remoteMessage, LocalDateTime.now()));
        return exception;
    }
}
