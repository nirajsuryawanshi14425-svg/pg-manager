package com.pgmangement1.pg_manager.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Data
public class Tenant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    private String phone;
    private String guardianName;
    private String guardianPhone;
    private String idProofNumber;

    @ManyToOne
    @JoinColumn(name = "room_id")
    private Room room;

    private BigDecimal monthlyRent;
    private Integer rentDueDay;
    private BigDecimal depositAmount;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate joinDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate leaveDate;

    // deposit refund (filled when the tenant leaves)
    private BigDecimal depositDeduction;
    private String deductionReason;
    private BigDecimal refundAmount;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate refundDate;
}
