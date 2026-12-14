package com.bootcamp.transaction_service.dto.response;

import com.bootcamp.transaction_service.model.enums.AccountType;

import java.math.BigDecimal;

public record AccountResponse(
        String id,
        AccountType accountType,
        BigDecimal balance,
        Integer monthlyMovementLimit,
        Integer movementDay,
        Integer freeTransactionLimit,
        BigDecimal transactionFee,
        String accountNumber,
        String customerId
) {
}
