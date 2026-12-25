package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.ConfirmationStatus;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.entity.WelcomeMessage;
import com.pgmangement1.pg_manager.entity.WelcomeSendStatus;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import com.pgmangement1.pg_manager.repository.WelcomeMessageRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** The new table and column on the test database, and the "Pending Confirmation" start status of a new tenant. */
@SpringBootTest
@Transactional
class WelcomeMessageDatabaseTest {

    @Autowired PgRepository pgs;
    @Autowired RoomRepository rooms;
    @Autowired TenantRepository tenants;
    @Autowired RentDueRepository dues;
    @Autowired PaymentRepository payments;
    @Autowired WelcomeMessageRepository messages;
    @Autowired DueDateService dueDateService;

    private Room room() {
        Pg pg = new Pg();
        pg.setName("Welcome-" + UUID.randomUUID());
        pg = pgs.save(pg);
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber("7");
        room.setCapacity(2);
        room.setRentPerBed(new BigDecimal("5000"));
        return rooms.save(room);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aNewTenantStartsAsPendingConfirmation() {
        Room room = room();
        PgService pgService = mock(PgService.class);
        when(pgService.currentId()).thenReturn(room.getPg().getId());
        TransactionTemplate tx = mock(TransactionTemplate.class);
        doAnswer(i -> {
            ((Consumer<Object>) i.getArgument(0)).accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
        TenantService service = new TenantService(tenants, rooms, dues, payments, pgService, dueDateService,
                mock(AuditLogService.class), tx);

        Tenant form = new Tenant();
        form.setName("New Person");
        form.setPhone("9123456780");
        form.setJoinDate(LocalDate.now());
        service.addTenant(form, room.getId(), "SAME");

        assertNotNull(form.getId(), "the controller needs the new tenant's id to open the welcome page");
        Tenant saved = tenants.findById(form.getId()).orElseThrow();
        assertEquals(ConfirmationStatus.PENDING, saved.getConfirmationStatus());
    }

    @Test
    void messageHistoryIsStoredPerTenantNewestFirstAndSurvivesALaterMessage() {
        Room room = room();
        Tenant t = new Tenant();
        t.setName("Rahul");
        t.setPhone("9876543210");
        t.setRoom(room);
        t.setConfirmationStatus(ConfirmationStatus.PENDING);
        t = tenants.save(t);

        for (int v = 1; v <= 2; v++) {
            WelcomeMessage m = new WelcomeMessage();
            m.setTenant(t);
            m.setRecipientPhone("+919876543210");
            m.setContent("text " + v);
            m.setCreatedAt(LocalDateTime.now());
            m.setVersion(v);
            m.setKind(v == 1 ? WelcomeMessage.ORIGINAL : WelcomeMessage.CORRECTED);
            m.setSendStatus(WelcomeSendStatus.PREPARED);
            m.setTenantResponse(ConfirmationStatus.PENDING);
            messages.saveAndFlush(m);
        }

        List<WelcomeMessage> history = messages.findByTenantIdOrderByVersionDesc(t.getId());
        assertEquals(2, history.size());
        assertEquals("text 2", history.get(0).getContent());
        assertEquals("text 1", history.get(1).getContent());
        assertEquals(2, messages.countByTenantId(t.getId()));
        assertEquals("text 2", messages.findFirstByTenantIdOrderByVersionDesc(t.getId()).orElseThrow().getContent());
        assertEquals(0, messages.countByTenantId(t.getId() + 1000));
    }
}
