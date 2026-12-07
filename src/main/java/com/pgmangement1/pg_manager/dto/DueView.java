package com.pgmangement1.pg_manager.dto;

import com.pgmangement1.pg_manager.entity.RentDue;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class DueView {
    private RentDue due;
    private BigDecimal paid;
    private BigDecimal pending;
    private String status;
    private String whatsappLink;
}
