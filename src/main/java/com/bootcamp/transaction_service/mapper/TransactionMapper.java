package com.bootcamp.transaction_service.mapper;

import com.bootcamp.transaction_service.dto.request.TransactionRequest;
import com.bootcamp.transaction_service.dto.response.TransactionResponse;
import com.bootcamp.transaction_service.model.document.Transaction;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface TransactionMapper {

    @Mapping(target = "type", source = "transactionType")
    Transaction toTransaction(TransactionRequest transactionRequest);

    @Mapping(target = "transactionType", source = "type")
    TransactionResponse toTransactionResponse(Transaction transaction);
}


