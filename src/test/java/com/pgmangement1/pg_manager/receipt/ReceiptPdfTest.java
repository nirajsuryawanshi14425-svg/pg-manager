package com.pgmangement1.pg_manager.receipt;

import com.pgmangement1.pg_manager.dto.ReceiptData;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReceiptPdfTest {

    private static ReceiptData receipt(String name, String paidNow, String earlier, String remaining,
                                       LocalDateTime recordedAt, String reference) {
        return new ReceiptData(7L, 3L, "RCPT-000007", "Mahalaxmi Boys PG", "Shivaji Nagar, Pune", "9876543210",
                null, name, "9764876888", "103", new BigDecimal(paidNow), "UPI", LocalDate.of(2026, 12, 19),
                recordedAt, reference, LocalDate.of(2026, 12, 1), new BigDecimal("2500"),
                new BigDecimal(earlier), new BigDecimal(remaining), "Niraj");
    }

    @Test
    void moneyUsesIndianGrouping() {
        assertEquals("Rs 0", ReceiptPdf.inr(null));
        assertEquals("Rs 999", ReceiptPdf.inr(new BigDecimal("999")));
        assertEquals("Rs 1,000", ReceiptPdf.inr(new BigDecimal("1000.00")));
        assertEquals("Rs 25,000", ReceiptPdf.inr(new BigDecimal("25000")));
        assertEquals("Rs 1,00,000", ReceiptPdf.inr(new BigDecimal("100000")));
        assertEquals("Rs 12,34,567.50", ReceiptPdf.inr(new BigDecimal("1234567.5")));
    }

    @Test
    void statusFollowsTheRemainingBalance() {
        assertTrue(receipt("Sham", "2500", "0", "0", null, null).fullyPaid());
        assertFalse(receipt("Sham", "1000", "0", "1500", null, null).fullyPaid());
        assertEquals("PARTIALLY PAID", receipt("Sham", "1000", "0", "1500", null, null).statusLabel());
        assertEquals("FULLY PAID", receipt("Sham", "1500", "1000", "0", null, null).statusLabel());
    }

    private static void assertIsPdf(byte[] pdf) {
        assertTrue(pdf.length > 1500, "pdf is too small: " + pdf.length);
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.ISO_8859_1));
    }

    @Test
    void aPartialPaymentRendersAPdf() {
        assertIsPdf(ReceiptPdf.render(receipt("Sham Patil", "1000", "0", "1500", LocalDateTime.now(), "UPI12345")));
    }

    @Test
    void aFullPaymentWithNoTimeOrReferenceRendersAPdf() {
        assertIsPdf(ReceiptPdf.render(receipt("Sham Patil", "2500", "0", "0", null, null)));
    }

    @Test
    void marathiNamesAndBrokenLogosDoNotStopTheReceipt() {
        ReceiptData r = new ReceiptData(8L, 3L, "RCPT-000008", "Mahalaxmi Boys PG", null, null,
                new byte[]{1, 2, 3}, "\u0936\u093E\u092E", "9764876888", "103", new BigDecimal("500"), "CASH",
                LocalDate.of(2026, 12, 19), null, null, LocalDate.of(2026, 12, 1), new BigDecimal("2500"),
                new BigDecimal("1000"), new BigDecimal("1000"), null);
        assertIsPdf(ReceiptPdf.render(r));
    }
}