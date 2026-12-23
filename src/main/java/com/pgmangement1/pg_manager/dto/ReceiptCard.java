package com.pgmangement1.pg_manager.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/** One receipt as the page shows it. All text is prepared in Java. */
@Data
@AllArgsConstructor
public class ReceiptCard {

    private Long id;
    private String receiptNo;
    private String tenantName;
    private String month;
    private String amount;
    private String mode;
    private String date;
    private String remaining;
    private boolean fullyPaid;
    private String status;
    private String pdfUrl;
    private String downloadUrl;
    private String fileName;
    private String waLink;
    private String waText;
}