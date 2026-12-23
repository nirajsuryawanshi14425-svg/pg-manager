package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** E2: rent generation is accurate, repeatable without duplicates, and untouched for existing records. */
@SpringBootTest
@Transactional
class RentGenerationTest {

    @Autowired PgRepository pgs;
    @Autowired RoomRepository rooms;
    @Autowired TenantRepository tenants;
    @Autowired RentDueRepository dues;
    @Autowired RentService rentService;

    private Pg pg() {
        Pg pg = new Pg();
        pg.setName("Gen-" + UUID.randomUUID());
        return pgs.save(pg);
    }

    private Room room(Pg pg) {
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber("1");
        room.setCapacity(4);
        room.setRentPerBed(new BigDecimal("5000"));
        return rooms.save(room);
    }

    private Tenant tenant(Room room, LocalDate join, LocalDate leave) {
        Tenant t = new Tenant();
        t.setName("T-" + UUID.randomUUID());
        t.setPhone("9876543210");
        t.setRoom(room);
        t.setMonthlyRent(new BigDecimal("6000"));
        t.setJoinDate(join);
        t.setLeaveDate(leave);
        t.setFirstMonthPolicy("FULL");
        return tenants.save(t);
    }

    /** What the rules say should exist today: every month from the join month whose due date is inside the window. */
    private List<LocalDate> expectedMonths(LocalDate join) {
        LocalDate today = LocalDate.now();
        LocalDate windowEnd = DueDateService.creationWindowEnd(today);
        List<LocalDate> months = new ArrayList<>();
        YearMonth m = YearMonth.from(join);
        while (!m.isAfter(YearMonth.from(today))) {
            if (DueDateService.dueDateFor(join, m).isAfter(windowEnd)) {
                break;
            }
            months.add(m.atDay(1));
            m = m.plusMonths(1);
        }
        return months;
    }

    private List<LocalDate> monthsOf(Tenant t) {
        return dues.findByTenantId(t.getId()).stream().map(RentDue::getRentMonth).sorted().toList();
    }

    @Test
    void createsTheRightMonthsAndRunningAgainAddsNothing() {
        Room room = room(pg());
        LocalDate join = LocalDate.now().minusMonths(4).withDayOfMonth(15);
        Tenant t = tenant(room, join, null);

        rentService.generateDues();
        List<LocalDate> first = monthsOf(t);
        assertEquals(expectedMonths(join), first);

        rentService.generateDues();
        rentService.generateAllDue(); // only adds months that are not yet due, never repeats one
        List<LocalDate> third = monthsOf(t);
        assertEquals(third.size(), third.stream().distinct().count(), "no month may exist twice");
        assertTrue(third.containsAll(first));

        for (RentDue d : dues.findByTenantId(t.getId())) {
            assertEquals(DueDateService.dueDateFor(join, YearMonth.from(d.getRentMonth())), d.getDueDate());
        }
    }

    @Test
    void joinOnThe31stClampsToMonthEndWithoutDuplicates() {
        YearMonth m = YearMonth.now().minusMonths(4);
        while (m.lengthOfMonth() < 31) {
            m = m.minusMonths(1);
        }
        LocalDate join = m.atDay(31);
        Tenant t = tenant(room(pg()), join, null);

        rentService.generateDues();
        rentService.generateDues();

        List<LocalDate> months = monthsOf(t);
        assertEquals(expectedMonths(join), months);
        for (RentDue d : dues.findByTenantId(t.getId())) {
            YearMonth rm = YearMonth.from(d.getRentMonth());
            assertTrue(d.getDueDate().getDayOfMonth() <= rm.plusMonths(1).lengthOfMonth());
        }
    }

    @Test
    void movedOutTenantsGetNoNewRent() {
        Tenant gone = tenant(room(pg()), LocalDate.now().minusMonths(4), LocalDate.now().minusDays(20));
        rentService.generateDues();
        rentService.generateAllDue();
        assertTrue(dues.findByTenantId(gone.getId()).isEmpty());
    }

    @Test
    void existingRentRecordsAreNeverChanged() {
        LocalDate join = LocalDate.now().minusMonths(3).withDayOfMonth(10);
        Tenant t = tenant(room(pg()), join, null);
        RentDue manual = new RentDue();
        manual.setTenant(t);
        manual.setRentMonth(YearMonth.from(join).atDay(1));
        manual.setDueDate(join.plusDays(1));      // deliberately different from the rule
        manual.setAmountDue(new BigDecimal("1234.00"));
        final RentDue saved = dues.save(manual);

        rentService.generateDues();
        rentService.generateDues();

        RentDue after = dues.findById(saved.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("1234.00").compareTo(after.getAmountDue()));
        assertEquals(join.plusDays(1), after.getDueDate());
        long sameMonth = dues.findByTenantId(t.getId()).stream()
                .filter(d -> d.getRentMonth().equals(saved.getRentMonth())).count();
        assertEquals(1, sameMonth);
    }

    @Test
    void twoPgsGetTheirOwnRentOnly() {
        Pg a = pg();
        Pg b = pg();
        Tenant ta = tenant(room(a), LocalDate.now().minusMonths(2).withDayOfMonth(5), null);
        Tenant tb = tenant(room(b), LocalDate.now().minusMonths(3).withDayOfMonth(20), null);

        rentService.generateDues();

        assertFalse(dues.findByTenantId(ta.getId()).isEmpty());
        assertFalse(dues.findByTenantId(tb.getId()).isEmpty());
        assertTrue(dues.findByTenantRoomPgIdOrderByDueDateAscIdAsc(a.getId()).stream()
                .allMatch(d -> d.getTenant().getId().equals(ta.getId())));
        assertTrue(dues.findByTenantRoomPgIdOrderByDueDateAscIdAsc(b.getId()).stream()
                .allMatch(d -> d.getTenant().getId().equals(tb.getId())));
    }

    @Test
    void theScheduledJobSurvivesAFailureAndRunsGenerateDues() {
        RentService service = mock(RentService.class);
        doThrow(new IllegalStateException("boom")).doNothing().when(service).generateDues();
        RentGenerationJob job = new RentGenerationJob(service);

        assertDoesNotThrow(job::run);   // the failure is logged, not thrown
        assertDoesNotThrow(job::run);   // and the next run works
        verify(service, times(2)).generateDues();
        assertEquals(15 * 60 * 1000L, RentGenerationJob.INTERVAL_MS);
    }
}
