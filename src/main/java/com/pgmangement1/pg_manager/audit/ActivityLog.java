package com.pgmangement1.pg_manager.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;

/** One line of the activity log. It is only ever added: it is never changed or deleted. */
@Entity
@Immutable
@Data
@Table(name = "activity_log", indexes = {
        @Index(name = "idx_activity_pg_time", columnList = "pg_id, created_at"),
        @Index(name = "idx_activity_user", columnList = "user_id")})
public class ActivityLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "pg_id")
    private Long pgId;

    @Column(name = "pg_name")
    private String pgName;

    /** Empty for automatic actions (System). */
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "user_name", nullable = false)
    private String userName;

    @Column(name = "action_type", nullable = false)
    private String actionType;

    @Column(name = "module_name", nullable = false)
    private String moduleName;

    @Column(name = "record_id")
    private Long recordId;

    @Column(length = 500)
    private String description;

    @Column(name = "old_values", length = 4000)
    private String oldValues;

    @Column(name = "new_values", length = 4000)
    private String newValues;

    @Column(length = 500)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}