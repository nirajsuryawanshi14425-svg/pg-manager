package com.pgmangement1.pg_manager.dto;

import com.pgmangement1.pg_manager.entity.Payment;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

/** What the on-screen receipt page (receipt.html) shows. */
@Data
@AllArgsConstructor
public class ReceiptPage {

    private Payment payment;
    private String receiptNo;
    private BigDecimal paidBefore;
    private BigDecimal balance;
    private String whatsappLink;
}