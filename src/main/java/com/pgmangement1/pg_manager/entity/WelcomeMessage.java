package com.pgmangement1.pg_manager.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/** One prepared welcome message. A corrected message is a new row: old messages are never changed or removed. */
@Entity
@Data
@Table(name = "welcome_message")
public class WelcomeMessage {

    public static final String ORIGINAL = "ORIGINAL";
    public static final String CORRECTED = "CORRECTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "tenant_id")
    private Tenant tenant;

    /** The number the message was prepared for, as +<country code><number>. */
    @Column(nullable = false, length = 20)
    private String recipientPhone;

    @Column(nullable = false, length = 3000)
    private String content;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    /** 1 for the first message, then 2, 3 ... */
    @Column(name = "message_version")
    private int version;

    /** ORIGINAL or CORRECTED. */
    @Column(nullable = false, length = 12)
    private String kind;

    private Long preparedById;
    private String preparedByName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WelcomeSendStatus sendStatus;

    private LocalDateTime openedAt;
    private LocalDateTime sentConfirmedAt;

    /** The tenant's answer to this message, entered by the manager. */
    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private ConfirmationStatus tenantResponse;
}
