package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Joining-date correction rules (mocked repositories, no database). */
class TenantJoiningDateTest {

    private TenantRepository tenants;
    private RentDueRepository dues;
    private PaymentRepository payments;
    private PgService pgService;
    private AuditLogService audit;
    private TenantService service;
    private Tenant tenant;
    private LocalDate oldJoin;

    @BeforeEach
    void setUp() {
        tenants = mock(TenantRepository.class);
        dues = mock(RentDueRepository.class);
        payments = mock(PaymentRepository.class);
        pgService = mock(PgService.class);
        audit = mock(AuditLogService.class);
        service = new TenantService(tenants, mock(RoomRepository.class), dues, payments, pgService,
                mock(DueDateService.class), audit, mock(TransactionTemplate.class));

        Pg pg = new Pg();
        pg.setId(1L);
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber("102");
        oldJoin = LocalDate.now().minusMonths(2).withDayOfMonth(25);
        tenant = new Tenant();
        tenant.setId(3L);
        tenant.setName("Rahul Sharma");
        tenant.setRoom(room);
        tenant.setJoinDate(oldJoin);
        tenant.setFirstMonthPolicy(DueDateService.FULL);
        when(tenants.findById(3L)).thenReturn(Optional.of(tenant));
    }

    private RentDue due(YearMonth month, LocalDate dueDate) {
        RentDue d = new RentDue();
        d.setTenant(tenant);
        d.setRentMonth(month.atDay(1));
        d.setDueDate(dueDate);
        d.setAmountDue(new BigDecimal("5000"));
        return d;
    }

    @Test
    void dayCorrectionInTheSameMonthChangesOnlyTheTenantAndWarnsAboutExistingRent() {
        YearMonth m = YearMonth.from(oldJoin);
        when(dues.findByTenantId(3L)).thenReturn(List.of(due(m, DueDateService.dueDateFor(oldJoin, m))));
        LocalDate corrected = oldJoin.withDayOfMonth(26);

        List<String> warnings = service.correctJoiningDate(3L, corrected);

        assertEquals(corrected, tenant.getJoinDate());
        verify(tenants).save(tenant);
        // financial history is never touched
        verify(dues, never()).save(any());
        verify(dues, never()).delete(any());
        verifyNoInteractions(payments);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("NOT changed")), warnings.toString());
        verify(audit).record(eq(AuditAction.TENANT_JOINING_DATE_CORRECTED), any(), eq(3L), anyString(),
                argThat(before -> before.containsKey("Joined")),
                argThat(after -> after.containsKey("Joined")
                        && !after.get("Joined").equals("-")));
    }

    @Test
    void noWarningsWhenThereIsNoRentYet() {
        when(dues.findByTenantId(3L)).thenReturn(List.of());
        assertTrue(service.correctJoiningDate(3L, oldJoin.withDayOfMonth(26)).isEmpty());
    }

    @Test
    void changingTheMonthIsRefusedWhenRentRecordsExist() {
        YearMonth m = YearMonth.from(oldJoin);
        when(dues.findByTenantId(3L)).thenReturn(List.of(due(m, DueDateService.dueDateFor(oldJoin, m))));

        assertThrows(IllegalStateException.class,
                () -> service.correctJoiningDate(3L, oldJoin.minusMonths(1)));

        assertEquals(oldJoin, tenant.getJoinDate());
        verify(tenants, never()).save(any());
    }

    @Test
    void changingTheMonthIsAllowedWhenNoRentExistsYet() {
        when(dues.findByTenantId(3L)).thenReturn(List.of());
        LocalDate other = oldJoin.minusMonths(1);
        service.correctJoiningDate(3L, other);
        assertEquals(other, tenant.getJoinDate());
    }

    @Test
    void movedOutTenantsAndBadDatesAreRefused() {
        tenant.setLeaveDate(LocalDate.now().minusDays(1));
        assertThrows(IllegalStateException.class, () -> service.correctJoiningDate(3L, oldJoin.withDayOfMonth(26)));
        tenant.setLeaveDate(null);

        assertThrows(IllegalArgumentException.class, () -> service.correctJoiningDate(3L, null));
        assertThrows(IllegalArgumentException.class,
                () -> service.correctJoiningDate(3L, LocalDate.now().minusYears(6)));
        assertThrows(IllegalArgumentException.class,
                () -> service.correctJoiningDate(3L, LocalDate.now().plusMonths(2)));
        assertThrows(IllegalArgumentException.class, () -> service.correctJoiningDate(3L, oldJoin));
        verify(tenants, never()).save(any());
    }

    @Test
    void tenantOfAnotherPgCannotBeChanged() {
        doThrow(new IllegalArgumentException("This record belongs to a different PG. Switch to that PG to open it."))
                .when(pgService).check(any());

        assertThrows(IllegalArgumentException.class,
                () -> service.correctJoiningDate(3L, oldJoin.withDayOfMonth(26)));

        assertEquals(oldJoin, tenant.getJoinDate());
        verify(tenants, never()).save(any());
    }
}
