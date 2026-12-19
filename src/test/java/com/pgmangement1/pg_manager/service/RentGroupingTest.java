package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.dto.TenantRentView;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RentGroupingTest {

    private static long nextId = 1;

    private static Tenant tenant(long id, String name, String room) {
        Room r = new Room();
        r.setRoomNumber(room);
        Tenant t = new Tenant();
        t.setId(id);
        t.setName(name);
        t.setPhone("9764876888");
        t.setRoom(r);
        return t;
    }

    /** One unpaid or partly paid month. The rent month is (year, month); it is due on the 4th of the next month. */
    private static DueView month(Tenant tenant, int year, int month, String rent, String paid, String status) {
        RentDue due = new RentDue();
        due.setId(nextId++);
        due.setTenant(tenant);
        due.setRentMonth(LocalDate.of(year, month, 1));
        due.setDueDate(LocalDate.of(year, month, 4).plusMonths(1));
        due.setAmountDue(new BigDecimal(rent));
        BigDecimal paidAmount = new BigDecimal(paid);
        return new DueView(due, paidAmount, due.getAmountDue().subtract(paidAmount), status, null);
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    // ---------- one unpaid month ----------

    @Test
    void oneUnpaidMonthIsOneBlock() {
        Tenant sham = tenant(1, "Sham", "103");
        List<TenantRentView> groups = RentGrouping.group(
                List.of(month(sham, 2026, 11, "2500", "0", "DUE")), false);

        assertEquals(1, groups.size());
        TenantRentView g = groups.get(0);
        assertEquals("Sham", g.getTenantName());
        assertEquals("103", g.getRoomNumber());
        assertEquals(1, g.getMonthCount());
        assertMoney("2500", g.getTotalOutstanding());
        assertEquals("PENDING", g.getStatus());
    }

    // ---------- several unpaid months: one block ----------

    @Test
    void twelveUnpaidMonthsAreOneBlockWithTheRightTotals() {
        Tenant sham = tenant(1, "Sham", "103");
        List<DueView> views = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            views.add(month(sham, 2026, m, "2500", "0", "OVERDUE"));
        }

        List<TenantRentView> groups = RentGrouping.group(views, false);

        assertEquals(1, groups.size());
        TenantRentView g = groups.get(0);
        assertEquals(12, g.getMonthCount());
        assertMoney("30000", g.getTotalRent());
        assertMoney("0", g.getTotalPaid());
        assertMoney("30000", g.getTotalOutstanding());
        assertEquals("OVERDUE", g.getStatus());
        assertEquals(LocalDate.of(2026, 1, 1), g.getOldestMonth());
        assertEquals(12, g.getMonths().size());
        assertEquals(LocalDate.of(2026, 1, 1), g.getMonths().get(0).getDue().getRentMonth());
        assertEquals(LocalDate.of(2026, 12, 1), g.getMonths().get(11).getDue().getRentMonth());
    }

    // ---------- partly paid ----------

    @Test
    void partlyPaidMonthsCountOnlyWhatIsLeft() {
        Tenant sham = tenant(1, "Sham", "103");
        List<TenantRentView> groups = RentGrouping.group(List.of(
                month(sham, 2026, 1, "2500", "1000", "OVERDUE"),
                month(sham, 2026, 2, "2500", "0", "OVERDUE")), false);

        TenantRentView g = groups.get(0);
        assertMoney("5000", g.getTotalRent());
        assertMoney("1000", g.getTotalPaid());
        assertMoney("4000", g.getTotalOutstanding());
        assertTrue(g.isPartlyPaid());
        assertEquals(2, g.getMonthCount());
    }

    // ---------- a mixture of paid and unpaid months ----------

    @Test
    void fullyPaidMonthsAreLeftOut() {
        Tenant sham = tenant(1, "Sham", "103");
        List<TenantRentView> groups = RentGrouping.group(List.of(
                month(sham, 2026, 1, "2500", "2500", "PAID"),
                month(sham, 2026, 2, "2500", "0", "OVERDUE"),
                month(sham, 2026, 3, "2500", "2500", "PAID"),
                month(sham, 2026, 4, "2500", "0", "OVERDUE")), false);

        assertEquals(1, groups.size());
        TenantRentView g = groups.get(0);
        assertEquals(2, g.getMonthCount());
        assertMoney("5000", g.getTotalOutstanding());
        assertFalse(g.isPartlyPaid());
    }

    @Test
    void aTenantWhoOwesNothingHasNoBlock() {
        Tenant sham = tenant(1, "Sham", "103");
        assertTrue(RentGrouping.group(List.of(month(sham, 2026, 1, "2500", "2500", "PAID")), false).isEmpty());
    }

    // ---------- different tenants ----------

    @Test
    void differentTenantsAreNeverCombinedEvenInTheSameRoom() {
        Tenant sham = tenant(1, "Sham", "103");
        Tenant ravi = tenant(2, "Ravi", "103");

        List<TenantRentView> groups = RentGrouping.group(List.of(
                month(sham, 2026, 1, "2500", "0", "OVERDUE"),
                month(ravi, 2026, 1, "3000", "0", "OVERDUE"),
                month(sham, 2026, 2, "2500", "0", "OVERDUE")), false);

        assertEquals(2, groups.size());
        assertEquals("Sham", groups.get(0).getTenantName());
        assertMoney("5000", groups.get(0).getTotalOutstanding());
        assertEquals("Ravi", groups.get(1).getTenantName());
        assertMoney("3000", groups.get(1).getTotalOutstanding());
    }

    @Test
    void theTenantWithTheOldestUnpaidRentComesFirst() {
        Tenant sham = tenant(1, "Sham", "103");
        Tenant ravi = tenant(2, "Ravi", "104");

        List<TenantRentView> groups = RentGrouping.group(List.of(
                month(ravi, 2026, 3, "3000", "0", "OVERDUE"),
                month(sham, 2026, 1, "2500", "0", "OVERDUE")), false);

        assertEquals("Sham", groups.get(0).getTenantName());
        assertEquals("Ravi", groups.get(1).getTenantName());
    }

    // ---------- status and the overdue-only list ----------

    @Test
    void statusIsPendingWhenNothingIsOverdue() {
        Tenant sham = tenant(1, "Sham", "103");
        TenantRentView g = RentGrouping.group(List.of(
                month(sham, 2027, 1, "2500", "0", "DUE"),
                month(sham, 2027, 2, "2500", "500", "PARTIAL")), false).get(0);

        assertEquals("PENDING", g.getStatus());
        assertEquals(0, g.getOverdueMonths());
    }

    @Test
    void theOverdueListKeepsOnlyOverdueMonths() {
        Tenant sham = tenant(1, "Sham", "103");
        Tenant ravi = tenant(2, "Ravi", "104");

        List<TenantRentView> groups = RentGrouping.group(List.of(
                month(sham, 2026, 1, "2500", "0", "OVERDUE"),
                month(sham, 2026, 2, "2500", "500", "OVERDUE"),
                month(sham, 2027, 1, "2500", "0", "DUE"),
                month(ravi, 2027, 1, "3000", "0", "DUE")), true);

        assertEquals(1, groups.size());
        TenantRentView g = groups.get(0);
        assertEquals("Sham", g.getTenantName());
        assertEquals(2, g.getMonthCount());
        assertMoney("4500", g.getTotalOutstanding());
        assertEquals(LocalDate.of(2026, 1, 1), g.getOldestMonth());
    }

    // ---------- spreading a payment over the months ----------

    private static List<BigDecimal> money(String... values) {
        List<BigDecimal> list = new ArrayList<>();
        for (String v : values) {
            list.add(new BigDecimal(v));
        }
        return list;
    }

    private static void assertShares(List<BigDecimal> expected, List<BigDecimal> actual) {
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(0, expected.get(i).compareTo(actual.get(i)), "month " + (i + 1) + ": " + actual);
        }
    }

    @Test
    void aPartPaymentFillsTheOldestMonthFirst() {
        List<BigDecimal> pendings = money("2500", "2500", "1500");

        assertShares(money("2500", "1500", "0"), RentGrouping.allocate(pendings, new BigDecimal("4000")));
        assertShares(money("100", "0", "0"), RentGrouping.allocate(pendings, new BigDecimal("100")));
        assertShares(money("2500", "2500", "1500"), RentGrouping.allocate(pendings, new BigDecimal("6500")));
        assertShares(money("0", "0", "0"), RentGrouping.allocate(pendings, BigDecimal.ZERO));
    }

    @Test
    void theSharesAddUpToThePayment() {
        List<BigDecimal> pendings = money("2500", "2500", "1500", "2500");
        BigDecimal pay = new BigDecimal("7000");

        BigDecimal total = RentGrouping.allocate(pendings, pay).stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, pay.compareTo(total));
    }
}