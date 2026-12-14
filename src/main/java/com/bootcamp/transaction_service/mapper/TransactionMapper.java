package com.bootcamp.transaction_service.mapper;

import com.bootcamp.transaction_service.dto.request.TransactionRequest;
import com.bootcamp.transaction_service.dto.response.TransactionResponse;
import com.bootcamp.transaction_service.model.Transaction;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TransactionMapper {

    Transaction toTransaction(TransactionRequest transactionRequest);

    TransactionResponse toTransactionResponse(Transaction transaction);
}


