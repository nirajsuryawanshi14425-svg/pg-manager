package com.pgmangement1.pg_manager.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Everything printed on one receipt. Worked out as it was at the moment of that payment. */
public record ReceiptData(
        Long paymentId,
        Long tenantId,
        String receiptNo,
        String pgName,
        String pgAddress,
        String pgPhone,
        byte[] logo,
        String tenantName,
        String tenantPhone,
        String roomNumber,
        BigDecimal amount,
        String paymentMode,
        LocalDate paidDate,
        LocalDateTime recordedAt,
        String referenceNo,
        LocalDate rentMonth,
        BigDecimal monthlyRent,
        BigDecimal previouslyPaid,
        BigDecimal remaining,
        String ownerName) {

    public boolean fullyPaid() {
        return remaining.signum() <= 0;
    }

    public String statusLabel() {
        return fullyPaid() ? "FULLY PAID" : "PARTIALLY PAID";
    }

    public String modeLabel() {
        if (paymentMode == null) {
            return "Other";
        }
        return switch (paymentMode) {
            case "CASH" -> "Cash";
            case "UPI" -> "UPI";
            case "BANK" -> "Bank transfer";
            default -> "Other";
        };
    }
}