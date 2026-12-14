package com.bootcamp.transaction_service.repository;

import com.bootcamp.transaction_service.model.Transaction;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import org.springframework.data.repository.reactive.RxJava3CrudRepository;

import java.time.LocalDateTime;
import java.util.concurrent.Flow;

public interface TransactionRepository  extends RxJava3CrudRepository<Transaction, String> {

    Flowable<Transaction> findByProductIdOrderByLocalDateTimeDesc(String productId);

    Flowable<Transaction> findByProductIdAndLocalDateTimeBetweenOrderByLocalDateTimeDesc(String productId, LocalDateTime start, LocalDateTime end);

    Flowable<Transaction> findTop10ByProductIdOrderByLocalDateTimeDesc(String productId);

    Single<Long> countByProductIdAndLocalDateTimeBetween(String productId, LocalDateTime start, LocalDateTime end);


}
