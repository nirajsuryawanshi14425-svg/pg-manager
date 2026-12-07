package com.pgmangement1.pg_manager.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Data
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "rent_due_id")
    private RentDue rentDue;

    @Column(nullable = false)
    private BigDecimal amount;

    private LocalDate paidDate;

    private String paymentMode;

    private String referenceNo;

}
