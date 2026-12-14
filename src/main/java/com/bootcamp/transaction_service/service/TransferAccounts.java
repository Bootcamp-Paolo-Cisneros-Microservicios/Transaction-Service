package com.bootcamp.transaction_service.service;

import com.bootcamp.transaction_service.dto.response.AccountResponse;

public record TransferAccounts(AccountResponse source, AccountResponse target) {
}
