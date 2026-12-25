package com.pgmangement1.pg_manager.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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

    /** FULL or PRORATED: how this tenant's first month is charged. Copied from the PG default when added. */
    @Column(name = "first_month_policy")
    private String firstMonthPolicy;

    private BigDecimal depositAmount;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate joinDate;

    /** The tenant's answer to the welcome message. Empty for tenants who were added before this existed. */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "confirmation_status", length = 24)
    private ConfirmationStatus confirmationStatus;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate leaveDate;

    private BigDecimal depositDeduction;
    private String deductionReason;
    private BigDecimal refundAmount;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate refundDate;

    /**
     * The day of the month the rent is due: always the day of the joining date.
     * It is not stored, it is calculated, so it can never get out of step with the joining date.
     */
    public Integer getRentDueDay() {
        return joinDate == null ? null : joinDate.getDayOfMonth();
    }
}