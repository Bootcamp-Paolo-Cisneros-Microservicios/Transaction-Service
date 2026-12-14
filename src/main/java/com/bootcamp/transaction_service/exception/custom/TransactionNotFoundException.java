package com.bootcamp.transaction_service.exception.custom;

public class TransactionNotFoundException extends RuntimeException {
    public TransactionNotFoundException(String id) {
        super("Transaction not found with id: " + id);
    }
}
