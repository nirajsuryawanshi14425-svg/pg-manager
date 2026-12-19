package com.pgmangement1.pg_manager.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A PG's rent setting. Only the first-month rent choice is used now; the newest row of a PG is the one in force. */
@Entity
@Data
@Table(name = "pg_rent_rule")
public class PgRentRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pg_id")
    private Pg pg;

    /** No longer used. The column is required by the existing database, so it always holds 1. */
    @Column(name = "due_day", nullable = false)
    private int dueDay = 1;

    /** FULL or PRORATED */
    @Column(name = "first_month_policy", nullable = false)
    private String firstMonthPolicy;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}