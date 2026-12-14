package com.bootcamp.transaction_service.dto.request;

import java.math.BigDecimal;

public record BalanceUpdateRequest(BigDecimal amount) {
}
