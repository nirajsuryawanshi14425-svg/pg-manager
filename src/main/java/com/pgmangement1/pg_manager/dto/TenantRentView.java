package com.pgmangement1.pg_manager.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** All the unpaid months of ONE tenant, shown as one block. */
@Data
@AllArgsConstructor
public class TenantRentView {

    private Long tenantId;
    private String tenantName;
    private String phone;
    private String roomNumber;

    /** The unpaid months, oldest first. */
    private List<DueView> months;

    /** The rent of the listed months. */
    private BigDecimal totalRent;
    private BigDecimal totalPaid;
    private BigDecimal totalOutstanding;

    private int monthCount;
    private int overdueMonths;
    private boolean partlyPaid;

    /** OVERDUE if any listed month is past its due date, otherwise PENDING. */
    private String status;

    private LocalDate oldestMonth;
    private LocalDate oldestDueDate;

    private String whatsappLink;
}