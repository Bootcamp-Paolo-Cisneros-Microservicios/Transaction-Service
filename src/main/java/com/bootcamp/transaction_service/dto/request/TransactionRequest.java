package com.bootcamp.transaction_service.dto.request;

import com.bootcamp.transaction_service.model.enums.TransactionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record TransactionRequest(
        @NotBlank String productId,
        @NotNull TransactionType transactionType,
        @NotNull @Positive BigDecimal amount
) {
}
