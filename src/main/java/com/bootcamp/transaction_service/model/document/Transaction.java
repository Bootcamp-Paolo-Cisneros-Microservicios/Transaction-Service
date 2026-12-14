package com.bootcamp.transaction_service.model.document;

import com.bootcamp.transaction_service.model.enums.TransactionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "transactions")
public class Transaction {

    @Id
    private String id;
    private String productId;
    private BigDecimal commission;
    private TransactionType type;
    private BigDecimal amount;
    private String relatedAccountNumber;
    private LocalDateTime localDateTime;
}
