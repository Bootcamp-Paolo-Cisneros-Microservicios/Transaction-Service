package com.bootcamp.transaction_service.controller;

import com.bootcamp.transaction_service.dto.request.ThirdPartyCreditPaymentRequest;
import com.bootcamp.transaction_service.dto.request.TransactionRequest;
import com.bootcamp.transaction_service.dto.request.TransferRequest;
import com.bootcamp.transaction_service.dto.response.ThirdPartyCreditPaymentResponse;
import com.bootcamp.transaction_service.dto.response.TransactionResponse;
import com.bootcamp.transaction_service.dto.response.TransferResponse;
import com.bootcamp.transaction_service.service.interfaces.TransactionService;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/transactions")
@AllArgsConstructor
public class TransactionController {
    private final TransactionService transactionService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Single<TransactionResponse> create(@Valid @RequestBody TransactionRequest transactionRequest) {
        return transactionService.create(transactionRequest);
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public Single<TransferResponse> transfer(@Valid @RequestBody TransferRequest transferRequest) {
        return transactionService.transfer(transferRequest);
    }

    @PostMapping("/credit-payments")
    @ResponseStatus(HttpStatus.CREATED)
    public Single<ThirdPartyCreditPaymentResponse> payThirdPartyCredit(
            @Valid @RequestBody ThirdPartyCreditPaymentRequest request) {
        return transactionService.payThirdPartyCredit(request);
    }

    @GetMapping
    public Flowable<TransactionResponse> findAll() {
        return transactionService.findAll();
    }

    @GetMapping("/{id}")
    public Single<TransactionResponse> findById(@PathVariable String id) {
        return transactionService.findById(id);
    }

    @GetMapping("/product/{productId}")
    public Flowable<TransactionResponse> findTransactionsByProductId(@PathVariable String productId) {
        return transactionService.findByProductId(productId);
    }

    @GetMapping("/product/{productId}/period")
    public Flowable<TransactionResponse> findByProductIdAndPeriod(
            @PathVariable String productId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return transactionService.findByProductIdAndPeriod(productId, from, to);
    }

    @GetMapping("/product/{productId}/latest")
    public Flowable<TransactionResponse> findLatestByProductId(@PathVariable String productId) {
        return transactionService.findLatestByProductId(productId);
    }

}
