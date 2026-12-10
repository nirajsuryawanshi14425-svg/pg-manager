package com.pgmangement1.pg_manager.dto;

import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.Tenant;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@AllArgsConstructor
public class TenantProfile {

    private Tenant tenant;
    private List<MonthRow> months;
    private List<Payment> payments;
    private BigDecimal totalBilled;
    private BigDecimal totalPaid;
    private BigDecimal totalPending;
    private String callLink;
    private String whatsappLink;
    private String guardianCallLink;
    private String guardianWhatsappLink;

}
