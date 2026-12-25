package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.config.Fmt;
import com.pgmangement1.pg_manager.dto.WelcomeRow;
import com.pgmangement1.pg_manager.entity.ConfirmationStatus;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.entity.WelcomeMessage;
import com.pgmangement1.pg_manager.entity.WelcomeSendStatus;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import com.pgmangement1.pg_manager.repository.WelcomeMessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** WhatsApp welcome message rules (mocked repositories with an in-memory message list; no database). */
class WelcomeMessageServiceTest {

    private static final LocalDate JOINED = LocalDate.of(2026, 12, 25);

    private TenantRepository tenants;
    private WelcomeMessageRepository messages;
    private PgService pgService;
    private AuditLogService audit;
    private WelcomeMessageService service;
    private Tenant tenant;
    private final List<WelcomeMessage> store = new ArrayList<>();

    @BeforeEach
    void setUp() {
        tenants = mock(TenantRepository.class);
        messages = mock(WelcomeMessageRepository.class);
        pgService = mock(PgService.class);
        audit = mock(AuditLogService.class);
        service = new WelcomeMessageService(tenants, messages, pgService, audit, new Fmt());

        Pg pg = new Pg();
        pg.setId(1L);
        pg.setName("MAHALAXMI BOYS PG");
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber("102");
        tenant = new Tenant();
        tenant.setId(3L);
        tenant.setName("Rahul Sharma");
        tenant.setPhone("9876543210");
        tenant.setRoom(room);
        tenant.setJoinDate(JOINED);
        tenant.setMonthlyRent(new BigDecimal("2500"));
        tenant.setConfirmationStatus(ConfirmationStatus.PENDING);
        when(tenants.findById(3L)).thenReturn(Optional.of(tenant));

        when(messages.save(any(WelcomeMessage.class))).thenAnswer(i -> {
            WelcomeMessage m = i.getArgument(0);
            if (m.getId() == null) {
                m.setId((long) store.size() + 1);
                store.add(m);
            }
            return m;
        });
        when(messages.countByTenantId(3L)).thenAnswer(i -> (long) store.size());
        when(messages.findById(anyLong())).thenAnswer(i ->
                store.stream().filter(m -> m.getId().equals(i.getArgument(0))).findFirst());
        when(messages.findFirstByTenantIdOrderByVersionDesc(3L)).thenAnswer(i ->
                store.stream().max(Comparator.comparingInt(WelcomeMessage::getVersion)));
        when(messages.findByTenantIdOrderByVersionDesc(3L)).thenAnswer(i ->
                store.stream().sorted(Comparator.comparingInt(WelcomeMessage::getVersion).reversed()).toList());
    }

    // ---------- the text ----------

    @Test
    void textMatchesTheAgreedWording() {
        String text = WelcomeMessageService.buildText(new Fmt(), "Rahul Sharma", "MAHALAXMI BOYS PG", "102",
                JOINED, new BigDecimal("2500"), DueDateService.firstDueDate(JOINED));

        String expected = "Hello Rahul! \uD83D\uDC4B\n\n"
                + "Welcome to MAHALAXMI BOYS PG! \uD83C\uDFE0\n\n"
                + "Your accommodation details:\n\n"
                + "Name: Rahul Sharma\n"
                + "Room Number: 102\n"
                + "Joining Date: 25 December 2026\n"
                + "Monthly Rent: \u20B92,500\n"
                + "Next Rent Due Date: 25 January 2027\n\n"
                + "Please verify your details:\n\n"
                + "1. YES \u2013 All information is correct.\n\n"
                + "2. INFORMATION WRONG \u2013 My name, joining date or other details are incorrect.\n\n"
                + "3. WRONG PERSON \u2013 I am not the person mentioned in this message.\n\n"
                + "Thank you,\nMAHALAXMI BOYS PG";
        assertEquals(expected, text);
    }

    @Test
    void draftUsesSavedDetailsAndTheExistingDueDateLogic() {
        WelcomeMessageService.Draft draft = service.draft(3L);

        LocalDate nextDue = DueDateService.nextDueDate(JOINED, LocalDate.now());
        assertTrue(draft.text().contains("Name: Rahul Sharma"));
        assertTrue(draft.text().contains("Room Number: 102"));
        assertTrue(draft.text().contains("Joining Date: 25 December 2026"));
        assertTrue(draft.text().contains("Monthly Rent: \u20B92,500"));
        assertTrue(draft.text().contains("Next Rent Due Date: "
                + nextDue.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH))));
        assertEquals("+919876543210", draft.recipient());
        assertEquals(1, draft.version());
        assertEquals(WelcomeMessage.ORIGINAL, draft.kind());
    }

    @Test
    void phoneWithCountryCodeOrSpacesIsFormattedCorrectly() {
        tenant.setPhone("+91 98765-43210");
        assertEquals("+919876543210", service.draft(3L).recipient());
    }

    @Test
    void tenantWithoutAValidPhoneGetsNoMessage() {
        tenant.setPhone("12345");
        assertThrows(IllegalStateException.class, () -> service.draft(3L));
        assertThrows(IllegalStateException.class, () -> service.prepare(3L, "Hello", true));
        assertTrue(store.isEmpty());
    }

    // ---------- saving and history ----------

    @Test
    void firstMessageIsOriginalAndOnlyPreparedUntilTheManagerSaysOtherwise() {
        WelcomeMessage m = service.prepare(3L, "Hello Rahul", false);

        assertEquals(1, m.getVersion());
        assertEquals(WelcomeMessage.ORIGINAL, m.getKind());
        assertEquals(WelcomeSendStatus.PREPARED, m.getSendStatus());
        assertEquals("+919876543210", m.getRecipientPhone());
        assertEquals("Hello Rahul", m.getContent());
        assertNotNull(m.getCreatedAt());
        assertEquals(ConfirmationStatus.PENDING, tenant.getConfirmationStatus());
        assertNull(m.getSentConfirmedAt());
        verify(audit).record(eq(AuditAction.WELCOME_MESSAGE_PREPARED), any(), eq(3L), anyString(), isNull(), any());
    }

    @Test
    void openingWhatsAppIsNeverRecordedAsSent() {
        WelcomeMessage m = service.prepare(3L, "Hello", true);

        assertEquals(WelcomeSendStatus.WHATSAPP_OPENED, m.getSendStatus());
        assertNotNull(m.getOpenedAt());
        assertNull(m.getSentConfirmedAt());
        assertFalse(m.getSendStatus().getLabel().toLowerCase().contains("delivered"));
        assertFalse(m.getSendStatus().getLabel().toLowerCase().contains("read"));
        assertTrue(WelcomeSendStatus.SENT_CONFIRMED.getLabel().contains("confirmed by manager"));
    }

    @Test
    void theManagerCanEditTheTextAndItIsSavedExactlyAsEdited() {
        WelcomeMessage m = service.prepare(3L, "  Edited text\r\nsecond line  ", false);
        assertEquals("Edited text\nsecond line", m.getContent());
    }

    @Test
    void emptyOrOverlongMessagesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> service.prepare(3L, "   ", false));
        assertThrows(IllegalArgumentException.class,
                () -> service.prepare(3L, "x".repeat(WelcomeMessageService.MAX_LENGTH + 1), false));
        assertTrue(store.isEmpty());
    }

    @Test
    void correctedMessageIsANewEntryAndTheOldOneIsNeverOverwritten() {
        WelcomeMessage first = service.prepare(3L, "Original text", true);
        service.setConfirmation(3L, ConfirmationStatus.CORRECTION_REQUIRED);

        tenant.setJoinDate(LocalDate.of(2026, 12, 26));   // the manager corrected the details
        WelcomeMessage second = service.prepare(3L, "Corrected text", false);

        assertEquals(2, store.size());
        assertNotSame(first, second);
        assertEquals(2, second.getVersion());
        assertEquals(WelcomeMessage.CORRECTED, second.getKind());
        // the first message is exactly as it was, including what the tenant answered to it
        assertEquals("Original text", first.getContent());
        assertEquals(WelcomeSendStatus.WHATSAPP_OPENED, first.getSendStatus());
        assertEquals(ConfirmationStatus.CORRECTION_REQUIRED, first.getTenantResponse());
        // the new message is waiting for an answer again
        assertEquals(ConfirmationStatus.PENDING, tenant.getConfirmationStatus());
        assertEquals(ConfirmationStatus.PENDING, second.getTenantResponse());

        List<WelcomeRow> rows = service.historyRows(3L);
        assertEquals(2, rows.size());
        assertTrue(rows.get(0).versionLabel().contains("corrected"));
        assertTrue(rows.get(1).versionLabel().contains("original"));
        assertEquals("Original text", rows.get(1).text());
    }

    // ---------- statuses entered by the manager ----------

    @Test
    void managerCanRecordSentAndNotSentButNothingElse() {
        WelcomeMessage m = service.prepare(3L, "Hello", true);

        service.setSendStatus(3L, m.getId(), WelcomeSendStatus.SENT_CONFIRMED);
        assertEquals(WelcomeSendStatus.SENT_CONFIRMED, m.getSendStatus());
        assertNotNull(m.getSentConfirmedAt());

        service.setSendStatus(3L, m.getId(), WelcomeSendStatus.NOT_SENT);
        assertEquals(WelcomeSendStatus.NOT_SENT, m.getSendStatus());
        assertNull(m.getSentConfirmedAt());

        assertThrows(IllegalArgumentException.class,
                () -> service.setSendStatus(3L, m.getId(), WelcomeSendStatus.WHATSAPP_OPENED));
        assertThrows(IllegalArgumentException.class,
                () -> service.setSendStatus(3L, m.getId(), WelcomeSendStatus.PREPARED));
    }

    @Test
    void openingAgainNeverDowngradesAMessageConfirmedAsSent() {
        WelcomeMessage m = service.prepare(3L, "Hello", true);
        service.setSendStatus(3L, m.getId(), WelcomeSendStatus.SENT_CONFIRMED);

        service.markOpened(3L, m.getId());

        assertEquals(WelcomeSendStatus.SENT_CONFIRMED, m.getSendStatus());
    }

    @Test
    void openingAPreparedMessageRecordsOnlyThatWhatsAppWasOpened() {
        WelcomeMessage m = service.prepare(3L, "Hello", false);
        service.markOpened(3L, m.getId());
        assertEquals(WelcomeSendStatus.WHATSAPP_OPENED, m.getSendStatus());
        assertNull(m.getSentConfirmedAt());
    }

    @Test
    void confirmationUpdatesTheTenantAndTheLatestMessageOnly() {
        service.prepare(3L, "one", true);
        WelcomeMessage second = service.prepare(3L, "two", true);

        service.setConfirmation(3L, ConfirmationStatus.INFORMATION_CORRECT);

        assertEquals(ConfirmationStatus.INFORMATION_CORRECT, tenant.getConfirmationStatus());
        assertEquals(ConfirmationStatus.INFORMATION_CORRECT, second.getTenantResponse());
        assertEquals(ConfirmationStatus.PENDING, store.get(0).getTenantResponse());
        verify(audit).record(eq(AuditAction.TENANT_CONFIRMATION_CHANGED), any(), eq(3L), anyString(), any(), any());
    }

    @Test
    void confirmationCannotBeSetBeforeAnyMessageExists() {
        assertThrows(IllegalStateException.class,
                () -> service.setConfirmation(3L, ConfirmationStatus.INFORMATION_CORRECT));
        assertEquals(ConfirmationStatus.PENDING, tenant.getConfirmationStatus());
    }

    @Test
    void wrongPersonCanBeFixedByCorrectingTheNumberThenPreparingANewMessage() {
        WelcomeMessage first = service.prepare(3L, "Hello", true);
        service.setConfirmation(3L, ConfirmationStatus.WRONG_PERSON);
        assertEquals(ConfirmationStatus.WRONG_PERSON, tenant.getConfirmationStatus());
        assertEquals("+919876543210", service.historyRows(3L).get(0).recipient());

        tenant.setPhone("9123456780");                       // the manager corrected the number
        int before = store.size();
        assertEquals("+919123456780", service.draft(3L).recipient());
        assertEquals(before, store.size(), "preparing a draft never creates or sends anything");

        WelcomeMessage second = service.prepare(3L, "Hello again", false);
        assertEquals("+919123456780", second.getRecipientPhone());
        assertEquals("+919876543210", first.getRecipientPhone());
        assertEquals(ConfirmationStatus.WRONG_PERSON, first.getTenantResponse());
        assertEquals(WelcomeSendStatus.PREPARED, second.getSendStatus());
    }

    // ---------- the WhatsApp address ----------

    @Test
    void whatsappAddressUsesTheRecipientDigitsAndTheEncodedText() {
        WelcomeMessage m = service.prepare(3L, "Hello Rahul & welcome", true);
        String url = service.whatsappUrl(m);
        assertTrue(url.startsWith("https://wa.me/919876543210?text="));
        assertTrue(url.contains("Hello%20Rahul%20%26%20welcome"));
        assertFalse(url.contains(" "));
    }

    // ---------- isolation ----------

    @Test
    void otherPgsTenantsAndMessagesAreUntouchable() {
        WelcomeMessage m = service.prepare(3L, "Hello", true);
        doThrow(new IllegalArgumentException("This record belongs to a different PG. Switch to that PG to open it."))
                .when(pgService).check(any());
        int before = store.size();

        assertThrows(IllegalArgumentException.class, () -> service.draft(3L));
        assertThrows(IllegalArgumentException.class, () -> service.prepare(3L, "x", false));
        assertThrows(IllegalArgumentException.class, () -> service.markOpened(3L, m.getId()));
        assertThrows(IllegalArgumentException.class,
                () -> service.setSendStatus(3L, m.getId(), WelcomeSendStatus.SENT_CONFIRMED));
        assertThrows(IllegalArgumentException.class,
                () -> service.setConfirmation(3L, ConfirmationStatus.INFORMATION_CORRECT));
        assertThrows(IllegalArgumentException.class, () -> service.historyRows(3L));

        assertEquals(before, store.size());
        assertEquals(WelcomeSendStatus.WHATSAPP_OPENED, m.getSendStatus());
    }

    @Test
    void aMessageOfAnotherTenantCannotBeUsedThroughThisTenantsAddress() {
        WelcomeMessage m = service.prepare(3L, "Hello", true);
        Tenant other = new Tenant();
        other.setId(4L);
        other.setRoom(tenant.getRoom());
        m.setTenant(other);                                  // as if it belonged to tenant 4

        assertThrows(IllegalArgumentException.class, () -> service.markOpened(3L, m.getId()));
        assertThrows(IllegalArgumentException.class,
                () -> service.setSendStatus(3L, m.getId(), WelcomeSendStatus.SENT_CONFIRMED));
    }

    @Test
    void movedOutTenantsGetNoNewMessagesButKeepTheirHistory() {
        service.prepare(3L, "Hello", false);
        tenant.setLeaveDate(LocalDate.now().minusDays(1));

        assertThrows(IllegalStateException.class, () -> service.prepare(3L, "again", false));
        assertThrows(IllegalStateException.class, () -> service.draft(3L));
        assertEquals(1, service.historyRows(3L).size());
    }
}
