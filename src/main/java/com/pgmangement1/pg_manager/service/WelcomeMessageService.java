package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.audit.AuditValues;
import com.pgmangement1.pg_manager.config.Fmt;
import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.dto.WelcomeRow;
import com.pgmangement1.pg_manager.entity.ConfirmationStatus;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.entity.WelcomeMessage;
import com.pgmangement1.pg_manager.entity.WelcomeSendStatus;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import com.pgmangement1.pg_manager.repository.WelcomeMessageRepository;
import com.pgmangement1.pg_manager.security.AppUserDetails;
import com.pgmangement1.pg_manager.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Welcome messages for new tenants, sent by the manager through WhatsApp click-to-chat.
 * <p>
 * The app only prepares the text and opens WhatsApp. It cannot see whether the message was sent, delivered or
 * read, or what the tenant answered, so every "sent" and every "answer" here is something the manager typed in.
 */
@Service
public class WelcomeMessageService {

    static final int MAX_LENGTH = 3000;
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);

    private final TenantRepository tenantRepository;
    private final WelcomeMessageRepository messageRepository;
    private final PgService pgService;
    private final AuditLogService audit;
    private final Fmt fmt;

    public WelcomeMessageService(TenantRepository tenantRepository,
                                 WelcomeMessageRepository messageRepository,
                                 PgService pgService,
                                 AuditLogService audit,
                                 Fmt fmt) {
        this.tenantRepository = tenantRepository;
        this.messageRepository = messageRepository;
        this.pgService = pgService;
        this.audit = audit;
        this.fmt = fmt;
    }

    /** A message that is shown for editing and has not been saved yet. */
    public record Draft(Tenant tenant, String recipient, String text, int version, String kind) {
    }

    /** The text is built from what is saved for the tenant now; the next due date comes from DueDateService. */
    public Draft draft(Long tenantId) {
        Tenant tenant = activeTenant(tenantId);
        String recipient = recipientOf(tenant);
        LocalDate nextDue = DueDateService.nextDueDate(tenant.getJoinDate(), LocalDate.now());
        String text = buildText(fmt, tenant.getName(), tenant.getRoom().getPg().getName(),
                tenant.getRoom().getRoomNumber(), tenant.getJoinDate(), tenant.getMonthlyRent(), nextDue);
        long existing = messageRepository.countByTenantId(tenantId);
        return new Draft(tenant, recipient, text, (int) existing + 1,
                existing == 0 ? WelcomeMessage.ORIGINAL : WelcomeMessage.CORRECTED);
    }

    static String buildText(Fmt fmt, String name, String pgName, String roomNumber,
                            LocalDate joinDate, BigDecimal monthlyRent, LocalDate nextDueDate) {
        String first = name.trim().split("\\s+")[0];
        return "Hello " + first + "! \uD83D\uDC4B\n\n"
                + "Welcome to " + pgName + "! \uD83C\uDFE0\n\n"
                + "Your accommodation details:\n\n"
                + "Name: " + name + "\n"
                + "Room Number: " + roomNumber + "\n"
                + "Joining Date: " + joinDate.format(LONG_DATE) + "\n"
                + "Monthly Rent: " + fmt.money(monthlyRent) + "\n"
                + "Next Rent Due Date: " + nextDueDate.format(LONG_DATE) + "\n\n"
                + "Please verify your details:\n\n"
                + "1. YES \u2013 All information is correct.\n\n"
                + "2. INFORMATION WRONG \u2013 My name, joining date or other details are incorrect.\n\n"
                + "3. WRONG PERSON \u2013 I am not the person mentioned in this message.\n\n"
                + "Thank you,\n"
                + pgName;
    }

    /**
     * Saves the message exactly as the manager left it. Earlier messages are never changed: a corrected message
     * is a new entry. Nothing is sent: "open" only records that the manager is about to open WhatsApp.
     */
    @Transactional
    public WelcomeMessage prepare(Long tenantId, String text, boolean openNow) {
        Tenant tenant = activeTenant(tenantId);
        String recipient = recipientOf(tenant);
        String content = text == null ? "" : text.replace("\r\n", "\n").trim();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("The message is empty");
        }
        if (content.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("The message is too long (at most " + MAX_LENGTH + " characters)");
        }

        long existing = messageRepository.countByTenantId(tenantId);
        AppUserDetails actor = CurrentUser.principalOrNull();
        LocalDateTime now = LocalDateTime.now();

        WelcomeMessage message = new WelcomeMessage();
        message.setTenant(tenant);
        message.setRecipientPhone(recipient);
        message.setContent(content);
        message.setCreatedAt(now);
        message.setVersion((int) existing + 1);
        message.setKind(existing == 0 ? WelcomeMessage.ORIGINAL : WelcomeMessage.CORRECTED);
        message.setPreparedById(actor == null ? null : actor.getId());
        message.setPreparedByName(actor == null ? "System" : actor.getFullName());
        message.setSendStatus(openNow ? WelcomeSendStatus.WHATSAPP_OPENED : WelcomeSendStatus.PREPARED);
        message.setOpenedAt(openNow ? now : null);
        message.setTenantResponse(ConfirmationStatus.PENDING);
        WelcomeMessage saved = messageRepository.save(message);

        // a new message is waiting for the tenant's answer
        tenant.setConfirmationStatus(ConfirmationStatus.PENDING);
        tenantRepository.save(tenant);

        audit.record(AuditAction.WELCOME_MESSAGE_PREPARED, tenant.getRoom().getPg(), tenant.getId(),
                "Welcome message " + saved.getVersion() + " (" + saved.getKind().toLowerCase(Locale.ROOT)
                        + ") was prepared for " + tenant.getName(),
                null,
                AuditValues.of("Message", saved.getVersion(), "Number", recipient,
                        "Status", saved.getSendStatus().getLabel()));
        return saved;
    }

    /** The manager is opening WhatsApp for this message. A message already confirmed as sent stays that way. */
    @Transactional
    public WelcomeMessage markOpened(Long tenantId, Long messageId) {
        WelcomeMessage message = messageOf(tenantId, messageId);
        activeTenant(tenantId);
        if (message.getSendStatus() == WelcomeSendStatus.PREPARED
                || message.getSendStatus() == WelcomeSendStatus.NOT_SENT) {
            WelcomeSendStatus before = message.getSendStatus();
            message.setSendStatus(WelcomeSendStatus.WHATSAPP_OPENED);
            audit.record(AuditAction.WELCOME_MESSAGE_UPDATED, message.getTenant().getRoom().getPg(), tenantId,
                    "WhatsApp was opened for welcome message " + message.getVersion(),
                    AuditValues.of("Status", before.getLabel()),
                    AuditValues.of("Status", message.getSendStatus().getLabel()));
        }
        if (message.getOpenedAt() == null) {
            message.setOpenedAt(LocalDateTime.now());
        }
        return messageRepository.save(message);
    }

    /** Only the manager can state that a message was sent (or was not): the app cannot know. */
    @Transactional
    public void setSendStatus(Long tenantId, Long messageId, WelcomeSendStatus status) {
        if (status != WelcomeSendStatus.SENT_CONFIRMED && status != WelcomeSendStatus.NOT_SENT) {
            throw new IllegalArgumentException("You can only record a message as Sent or Not sent");
        }
        WelcomeMessage message = messageOf(tenantId, messageId);
        activeTenant(tenantId);
        WelcomeSendStatus before = message.getSendStatus();
        if (before == status) {
            return;
        }
        message.setSendStatus(status);
        message.setSentConfirmedAt(status == WelcomeSendStatus.SENT_CONFIRMED ? LocalDateTime.now() : null);
        messageRepository.save(message);

        audit.record(AuditAction.WELCOME_MESSAGE_UPDATED, message.getTenant().getRoom().getPg(), tenantId,
                "Welcome message " + message.getVersion() + " was recorded as: " + status.getLabel(),
                AuditValues.of("Status", before.getLabel()), AuditValues.of("Status", status.getLabel()));
    }

    /** The manager types in what the tenant answered on WhatsApp. */
    @Transactional
    public void setConfirmation(Long tenantId, ConfirmationStatus status) {
        Tenant tenant = activeTenant(tenantId);
        WelcomeMessage latest = messageRepository.findFirstByTenantIdOrderByVersionDesc(tenantId)
                .orElseThrow(() -> new IllegalStateException("Prepare a welcome message first"));

        ConfirmationStatus before = tenant.getConfirmationStatus();
        tenant.setConfirmationStatus(status);
        tenantRepository.save(tenant);
        latest.setTenantResponse(status);
        messageRepository.save(latest);

        if (before != status) {
            audit.record(AuditAction.TENANT_CONFIRMATION_CHANGED, tenant.getRoom().getPg(), tenant.getId(),
                    tenant.getName() + ": " + status.getLabel(),
                    AuditValues.of("Confirmation", before == null ? null : before.getLabel()),
                    AuditValues.of("Confirmation", status.getLabel()));
        }
    }

    /** The WhatsApp click-to-chat address that opens a chat with the recipient and the saved text ready to send. */
    public String whatsappUrl(WelcomeMessage message) {
        String digits = message.getRecipientPhone().replaceAll("\\D", "");
        String encoded = URLEncoder.encode(message.getContent(), StandardCharsets.UTF_8).replace("+", "%20");
        return "https://wa.me/" + digits + "?text=" + encoded;
    }

    /** Newest first. Works for moved-out tenants too, so the history is never lost. */
    public List<WelcomeRow> historyRows(Long tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        pgService.check(tenant.getRoom().getPg());

        return messageRepository.findByTenantIdOrderByVersionDesc(tenantId).stream()
                .map(m -> new WelcomeRow(
                        m.getId(),
                        "Message " + m.getVersion() + (WelcomeMessage.CORRECTED.equals(m.getKind())
                                ? " - corrected" : " - original"),
                        m.getCreatedAt().format(STAMP),
                        m.getRecipientPhone(),
                        m.getPreparedByName() == null ? "-" : m.getPreparedByName(),
                        m.getSendStatus().name(),
                        m.getSendStatus().getLabel(),
                        m.getTenantResponse() == null ? "-" : m.getTenantResponse().getLabel(),
                        m.getContent()))
                .toList();
    }

    // ---------- helpers ----------

    private Tenant activeTenant(Long tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        pgService.check(tenant.getRoom().getPg());
        if (tenant.getLeaveDate() != null) {
            throw new IllegalStateException("This tenant has moved out");
        }
        return tenant;
    }

    private WelcomeMessage messageOf(Long tenantId, Long messageId) {
        WelcomeMessage message = messageRepository.findById(messageId)
                .orElseThrow(() -> new IllegalArgumentException("Message not found"));
        if (!message.getTenant().getId().equals(tenantId)) {
            throw new IllegalArgumentException("Message not found");
        }
        pgService.check(message.getTenant().getRoom().getPg());
        return message;
    }

    private String recipientOf(Tenant tenant) {
        String digits = Phones.international(tenant.getPhone());
        if (digits == null) {
            throw new IllegalStateException("This tenant has no valid phone number. Correct it in Edit tenant first.");
        }
        return "+" + digits;
    }
}
