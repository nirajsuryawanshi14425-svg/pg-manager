package com.pgmangement1.pg_manager.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;

import java.math.BigDecimal;

@Entity
@Data
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"pg_id", "room_number"}))
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pg_id")
    private Pg pg;

    @Column(name = "room_number", nullable = false)
    private String roomNumber;

    private int capacity;

    private BigDecimal rentPerBed;

    private boolean active = true;
}