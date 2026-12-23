package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * E1/E3: the new grouped queries must give exactly what the old one-query-per-row code gave,
 * and must never mix PGs. Runs on the test database (target/test-db) and rolls back every test.
 */
@SpringBootTest
@Transactional
class PendingRentParityTest {

    @Autowired PgRepository pgs;
    @Autowired RoomRepository rooms;
    @Autowired TenantRepository tenants;
    @Autowired RentDueRepository dues;
    @Autowired PaymentRepository payments;
    @Autowired RentService rentService;

    private Pg pg(String label) {
        Pg pg = new Pg();
        pg.setName(label + "-" + UUID.randomUUID());
        return pgs.save(pg);
    }

    private Room room(Pg pg, String number, int capacity, boolean active) {
        Room room = new Room();
        room.setPg(pg);
        room.setRoomNumber(number);
        room.setCapacity(capacity);
        room.setRentPerBed(new BigDecimal("5000"));
        room.setActive(active);
        return rooms.save(room);
    }

    private Tenant tenant(Room room, String name, LocalDate leave) {
        Tenant t = new Tenant();
        t.setName(name);
        t.setPhone("9876543210");
        t.setRoom(room);
        t.setMonthlyRent(new BigDecimal("5000"));
        t.setJoinDate(LocalDate.now().minusMonths(6));
        t.setLeaveDate(leave);
        return tenants.save(t);
    }

    private RentDue due(Tenant t, LocalDate month, LocalDate dueDate, String amount) {
        RentDue d = new RentDue();
        d.setTenant(t);
        d.setRentMonth(month);
        d.setDueDate(dueDate);
        d.setAmountDue(new BigDecimal(amount));
        return dues.save(d);
    }

    private void pay(RentDue d, String amount) {
        Payment p = new Payment();
        p.setRentDue(d);
        p.setAmount(new BigDecimal(amount));
        p.setPaidDate(LocalDate.now());
        p.setPaymentMode("CASH");
        payments.save(p);
    }

    @Test
    void pendingViewsMatchTheOldPerRecordCalculationAndStayInsideOnePg() {
        Pg a = pg("A");
        Pg b = pg("B");
        Room ra = room(a, "101", 3, true);
        Room rb = room(b, "201", 3, true);
        Tenant t1 = tenant(ra, "Tenant One", null);
        Tenant t2 = tenant(ra, "Tenant Two", null);
        Tenant other = tenant(rb, "Other PG Tenant", null);

        LocalDate today = LocalDate.now();
        RentDue paidFull = due(t1, today.minusMonths(3).withDayOfMonth(1), today.minusMonths(2), "5000");
        pay(paidFull, "5000");
        RentDue partial = due(t1, today.minusMonths(1).withDayOfMonth(1), today.plusDays(5), "5000");
        pay(partial, "1500");
        pay(partial, "500.50");
        RentDue overdue = due(t2, today.minusMonths(2).withDayOfMonth(1), today.minusDays(10), "4000");
        RentDue upcoming = due(t2, today.withDayOfMonth(1), today.plusDays(3), "4000");
        RentDue otherDue = due(other, today.minusMonths(1).withDayOfMonth(1), today.minusDays(4), "9000");
        pay(otherDue, "100");

        List<DueView> views = rentService.pendingViews(a.getId());

        // the old way: one SUM per record
        Map<Long, String> expected = new HashMap<>();
        for (RentDue d : dues.findByTenantRoomPgIdOrderByDueDateAscIdAsc(a.getId())) {
            BigDecimal paid = payments.sumByRentDueId(d.getId());
            paid = paid == null ? BigDecimal.ZERO : paid;
            BigDecimal pending = d.getAmountDue().subtract(paid);
            if (pending.signum() <= 0) {
                continue;
            }
            String status = d.getDueDate().isBefore(today) ? "OVERDUE"
                    : paid.signum() > 0 ? "PARTIAL" : "DUE";
            expected.put(d.getId(), status + "|" + paid.toPlainString() + "|" + pending.toPlainString());
        }

        assertEquals(3, expected.size());
        assertEquals(expected.size(), views.size());
        for (DueView v : views) {
            assertEquals(expected.get(v.getDue().getId()),
                    v.getStatus() + "|" + v.getPaid().toPlainString() + "|" + v.getPending().toPlainString());
        }
        List<Long> ids = views.stream().map(v -> v.getDue().getId()).toList();
        assertTrue(ids.contains(partial.getId()));
        assertTrue(ids.contains(overdue.getId()));
        assertTrue(ids.contains(upcoming.getId()));
        assertFalse(ids.contains(paidFull.getId()), "fully paid rent is not pending");
        assertFalse(ids.contains(otherDue.getId()), "another PG's rent must never appear");
        // sorted by due date, as before
        for (int i = 1; i < views.size(); i++) {
            assertFalse(views.get(i).getDue().getDueDate().isBefore(views.get(i - 1).getDue().getDueDate()));
        }
    }

    @Test
    void paymentTotalsQueryOnlyCoversTheRequestedPg() {
        Pg a = pg("A");
        Pg b = pg("B");
        Tenant ta = tenant(room(a, "1", 2, true), "A Tenant", null);
        Tenant tb = tenant(room(b, "1", 2, true), "B Tenant", null);
        RentDue da = due(ta, LocalDate.now().withDayOfMonth(1), LocalDate.now().plusDays(2), "3000");
        RentDue db = due(tb, LocalDate.now().withDayOfMonth(1), LocalDate.now().plusDays(2), "3000");
        pay(da, "1000");
        pay(db, "2000");

        List<Object[]> rows = payments.totalsPerRentDue(a.getId());
        assertEquals(1, rows.size());
        assertEquals(da.getId(), rows.get(0)[0]);
        assertEquals(0, new BigDecimal("1000").compareTo((BigDecimal) rows.get(0)[1]));
    }

    @Test
    void currentTenantsPerRoomMatchesTheOldPerRoomCount() {
        Pg a = pg("A");
        Pg b = pg("B");
        Room r1 = room(a, "1", 3, true);
        Room r2 = room(a, "2", 3, true);
        Room empty = room(a, "3", 3, true);
        Room otherRoom = room(b, "1", 3, true);
        tenant(r1, "One", null);
        tenant(r1, "Two", null);
        tenant(r1, "Gone", LocalDate.now().minusDays(3));
        tenant(r2, "Three", null);
        tenant(otherRoom, "Elsewhere", null);

        Map<Long, Long> grouped = new HashMap<>();
        for (Object[] row : tenants.countCurrentPerRoom(a.getId())) {
            grouped.put((Long) row[0], (Long) row[1]);
        }
        for (Room room : List.of(r1, r2, empty)) {
            assertEquals(tenants.countByRoomIdAndLeaveDateIsNull(room.getId()),
                    grouped.getOrDefault(room.getId(), 0L), "room " + room.getRoomNumber());
        }
        assertFalse(grouped.containsKey(otherRoom.getId()));
        assertEquals(2L, grouped.get(r1.getId()));
    }

    @Test
    void tenantsWithRentForAMonthMatchTheOldPerTenantExistsCheck() {
        Pg a = pg("A");
        Pg b = pg("B");
        Room ra = room(a, "1", 3, true);
        Tenant with = tenant(ra, "Has Rent", null);
        Tenant without = tenant(ra, "No Rent", null);
        Tenant elsewhere = tenant(room(b, "1", 3, true), "Other PG", null);
        LocalDate month = LocalDate.now().minusMonths(1).withDayOfMonth(1);
        due(with, month, month.plusDays(10), "5000");
        due(elsewhere, month, month.plusDays(10), "5000");

        List<Long> ids = dues.tenantIdsWithRentForMonth(month, a.getId());
        for (Tenant t : List.of(with, without)) {
            assertEquals(dues.existsByTenantIdAndRentMonth(t.getId(), month), ids.contains(t.getId()), t.getName());
        }
        assertFalse(ids.contains(elsewhere.getId()));
    }
}
