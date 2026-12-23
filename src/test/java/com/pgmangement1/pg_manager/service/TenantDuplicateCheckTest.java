package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** B3: duplicate tenant checks look at the selected PG only and never reveal another PG. */
class TenantDuplicateCheckTest {

    private static final long PG_A = 1L;
    private static final long PG_B = 2L;

    private TenantRepository tenants;
    private PgService pgService;
    private TenantService service;

    @BeforeEach
    void setUp() {
        tenants = mock(TenantRepository.class);
        pgService = mock(PgService.class);
        service = new TenantService(tenants, mock(RoomRepository.class), mock(RentDueRepository.class),
                mock(PaymentRepository.class), pgService, mock(DueDateService.class),
                mock(AuditLogService.class), mock(TransactionTemplate.class));

        Tenant inA = tenant(10L, "Ravi Kumar", "9876543210", PG_A, "Alpha PG", "101");
        Tenant inB = tenant(20L, "Sunil Shah", "9123456780", PG_B, "Secret Beta PG", "202");

        when(tenants.findByRoomPgIdAndLeaveDateIsNull(PG_A)).thenReturn(List.of(inA));
        when(tenants.findByRoomPgIdAndLeaveDateIsNull(PG_B)).thenReturn(List.of(inB));
        when(tenants.findByRoomPgId(anyLong())).thenReturn(List.of());
        // the old code read everything: if it still does, the tests below fail
        when(tenants.findAll()).thenReturn(List.of(inA, inB));
    }

    private Tenant tenant(Long id, String name, String phone, long pgId, String pgName, String roomNo) {
        Pg pg = new Pg();
        pg.setId(pgId);
        pg.setName(pgName);
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber(roomNo);
        Tenant t = new Tenant();
        t.setId(id);
        t.setName(name);
        t.setPhone(phone);
        t.setRoom(room);
        return t;
    }

    @Test
    void samePersonInAnotherPgIsAllowed() {
        when(pgService.currentId()).thenReturn(PG_A);
        assertDoesNotThrow(() -> service.checkDuplicates(null, "Sunil Shah", "9123456780"));
    }

    @Test
    void duplicateMobileInSamePgIsRejected() {
        when(pgService.currentId()).thenReturn(PG_A);
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> service.checkDuplicates(null, "Someone Else", "9876543210"));
        assertTrue(e.getMessage().contains("Ravi Kumar"));
    }

    @Test
    void duplicateNameInSamePgIsRejectedIgnoringCase() {
        when(pgService.currentId()).thenReturn(PG_A);
        assertThrows(IllegalStateException.class,
                () -> service.checkDuplicates(null, "ravi   KUMAR", "9000000000"));
    }

    @Test
    void editingATenantDoesNotClashWithItself() {
        when(pgService.currentId()).thenReturn(PG_A);
        assertDoesNotThrow(() -> service.checkDuplicates(10L, "Ravi Kumar", "9876543210"));
    }

    @Test
    void messagesNeverMentionAnotherPg() {
        // working in PG B, using a name/mobile that exists in PG A
        when(pgService.currentId()).thenReturn(PG_B);
        assertDoesNotThrow(() -> service.checkDuplicates(null, "Ravi Kumar", "9876543210"));

        // working in PG A, clash inside PG A: text names only PG A data
        when(pgService.currentId()).thenReturn(PG_A);
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> service.checkDuplicates(null, "Ravi Kumar", "9000000000"));
        assertFalse(e.getMessage().contains("Secret Beta PG"));
        assertFalse(e.getMessage().contains("Sunil"));
        assertFalse(e.getMessage().contains("9123456780"));
    }

    @Test
    void neverReadsTenantsOfAllPgs() {
        when(pgService.currentId()).thenReturn(PG_A);
        service.checkDuplicates(null, "New Person", "9000000001");
        verify(tenants, never()).findAll();
    }
}
