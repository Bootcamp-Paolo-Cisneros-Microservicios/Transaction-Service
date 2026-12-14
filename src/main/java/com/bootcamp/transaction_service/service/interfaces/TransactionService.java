package com.bootcamp.transaction_service.service.interfaces;

import com.bootcamp.transaction_service.dto.request.ThirdPartyCreditPaymentRequest;
import com.bootcamp.transaction_service.dto.request.TransactionRequest;
import com.bootcamp.transaction_service.dto.request.TransferRequest;
import com.bootcamp.transaction_service.dto.response.ThirdPartyCreditPaymentResponse;
import com.bootcamp.transaction_service.dto.response.TransactionResponse;
import com.bootcamp.transaction_service.dto.response.TransferResponse;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;

import java.time.LocalDate;

public interface TransactionService {

    Single<TransactionResponse> create(TransactionRequest transactionRequest);

    Flowable<TransactionResponse> findAll();

    Single <TransactionResponse> findById(String id);

    Flowable <TransactionResponse> findByProductId(String productId);

    Flowable<TransactionResponse> findByProductIdAndPeriod(String productId, LocalDate from, LocalDate to);

    Flowable<TransactionResponse> findLatestByProductId(String productId);

    Single <TransferResponse> transfer(TransferRequest transferRequest);

    Single<ThirdPartyCreditPaymentResponse> payThirdPartyCredit(ThirdPartyCreditPaymentRequest request);
}
