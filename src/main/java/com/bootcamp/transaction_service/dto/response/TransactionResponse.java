package com.bootcamp.transaction_service.dto.response;

import com.bootcamp.transaction_service.model.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransactionResponse(
        String id,
        String productId,
        TransactionType transactionType,
        BigDecimal amount,
        LocalDateTime localDateTime
) {
}
