package com.bootcamp.transaction_service.service.impl;

import com.bootcamp.transaction_service.dto.response.AccountResponse;

public record TransferAccounts(AccountResponse source, AccountResponse target) {
}
