package com.bootcamp.transaction_service.dto.response;

import com.bootcamp.transaction_service.model.enums.TransferType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransferResponse(
        String sourceAccountNumber,
        String targetAccountNumber,
        BigDecimal amount,
        BigDecimal commission,
        TransferType transferType,
        LocalDateTime localDateTime
) {
}
