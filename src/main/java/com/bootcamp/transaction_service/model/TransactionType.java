package com.bootcamp.transaction_service.model;

public enum TransactionType {
    DEPOSIT,
    WITHDRAWAL,
    CREDIT_PAYMENT,
    CARD_CHANGE,
    TRANSFER_OUT,
    TRANSFER_IN;

    public boolean isIncome() {
        return this == DEPOSIT || this == TRANSFER_IN;
    }
}
