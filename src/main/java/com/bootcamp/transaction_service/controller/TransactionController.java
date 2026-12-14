package com.bootcamp.transaction_service.controller;

import com.bootcamp.transaction_service.dto.request.TransactionRequest;
import com.bootcamp.transaction_service.dto.response.TransactionResponse;
import com.bootcamp.transaction_service.model.Transaction;
import com.bootcamp.transaction_service.service.TransactionService;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.concurrent.Flow;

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
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return transactionService.findByProductIdAndPeriod(productId, from, to);
    }

    @GetMapping("/product/{productId}/latest")
    public Flowable<TransactionResponse> findLatestByProductId(@PathVariable String productId){
        return transactionService.findLatestByProductId(productId);
    }

}
