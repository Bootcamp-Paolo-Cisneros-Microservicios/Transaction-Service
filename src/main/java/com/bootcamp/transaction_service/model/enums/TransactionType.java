package com.bootcamp.transaction_service.model.enums;

public enum TransactionType {
    DEPOSIT,
    WITHDRAWAL,
    CREDIT_PAYMENT,
    CARD_CHARGE,
    TRANSFER_OUT,
    TRANSFER_IN,
    THIRD_PARTY_CREDIT_PAYMENT;

    public boolean isIncome() {
        return this == DEPOSIT || this == TRANSFER_IN;
    }
}
