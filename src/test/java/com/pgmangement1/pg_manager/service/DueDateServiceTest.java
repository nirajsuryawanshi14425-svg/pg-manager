package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.PgRentRule;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DueDateServiceTest {

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    /** The due date of the rent of (year, month) for someone who joined on the given date. */
    private static LocalDate due(String join, int year, int month) {
        return DueDateService.dueDateFor(d(join), YearMonth.of(year, month));
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    private static Pg pg(long id) {
        Pg pg = new Pg();
        pg.setId(id);
        pg.setName("PG " + id);
        return pg;
    }

    private static PgRentRule rule(Pg pg, long id, String policy) {
        PgRentRule rule = new PgRentRule();
        rule.setId(id);
        rule.setPg(pg);
        rule.setFirstMonthPolicy(policy);
        rule.setEffectiveFrom(LocalDate.of(2000, 1, 1));
        rule.setCreatedAt(LocalDateTime.now());
        return rule;
    }

    private static Tenant tenant(Pg pg, String join, String ownPolicy, String rent) {
        Room room = new Room();
        room.setPg(pg);
        Tenant tenant = new Tenant();
        tenant.setRoom(room);
        tenant.setJoinDate(d(join));
        tenant.setFirstMonthPolicy(ownPolicy);
        tenant.setMonthlyRent(new BigDecimal(rent));
        return tenant;
    }

    // ---------- the examples from the requirement ----------

    @Test
    void firstPaymentIsDueOnTheSameDayOfTheFollowingMonth() {
        assertEquals(d("2027-01-04"), DueDateService.firstDueDate(d("2026-12-04")));
        assertEquals(d("2027-01-10"), DueDateService.firstDueDate(d("2026-12-10")));
        assertEquals(d("2027-01-15"), DueDateService.firstDueDate(d("2026-12-15")));
        assertEquals(d("2027-01-25"), DueDateService.firstDueDate(d("2026-12-25")));
        assertEquals(d("2027-02-28"), DueDateService.firstDueDate(d("2027-01-31")));
    }

    @Test
    void afterTheFirstPaymentRentIsDueOnTheSameDayEveryMonth() {
        assertEquals(d("2027-01-04"), due("2026-12-04", 2026, 12));
        assertEquals(d("2027-02-04"), due("2026-12-04", 2027, 1));
        assertEquals(d("2027-03-04"), due("2026-12-04", 2027, 2));
        assertEquals(d("2027-04-04"), due("2026-12-04", 2027, 3));
    }

    // ---------- joining on the 1st, 4th, 15th, 28th, 29th, 30th and 31st ----------

    @Test
    void joinOnThe1st() {
        assertEquals(d("2027-01-01"), due("2026-12-01", 2026, 12));
        assertEquals(d("2027-02-01"), due("2026-12-01", 2027, 1));
        assertEquals(d("2027-03-01"), due("2026-12-01", 2027, 2));
    }

    @Test
    void joinOnThe4th() {
        assertEquals(d("2027-01-04"), due("2026-12-04", 2026, 12));
        assertEquals(d("2027-03-04"), due("2026-12-04", 2027, 2));
    }

    @Test
    void joinOnThe15th() {
        assertEquals(d("2027-01-15"), due("2026-12-15", 2026, 12));
        assertEquals(d("2027-02-15"), due("2026-12-15", 2027, 1));
    }

    @Test
    void joinOnThe28th() {
        assertEquals(d("2027-02-28"), due("2027-01-28", 2027, 1));
        assertEquals(d("2027-03-28"), due("2027-01-28", 2027, 2));
        assertEquals(d("2028-01-28"), due("2027-01-28", 2027, 12));
    }

    @Test
    void joinOnThe29th() {
        // 2027 is not a leap year, 2028 is
        assertEquals(d("2027-02-28"), due("2027-01-29", 2027, 1));
        assertEquals(d("2027-03-29"), due("2027-01-29", 2027, 2));
        assertEquals(d("2028-02-29"), due("2028-01-29", 2028, 1));
        assertEquals(d("2028-03-29"), due("2028-01-29", 2028, 2));
        assertEquals(d("2027-01-29"), due("2026-12-29", 2026, 12));
    }

    @Test
    void joinOnThe30th() {
        assertEquals(d("2027-02-28"), due("2027-01-30", 2027, 1));
        assertEquals(d("2027-03-30"), due("2027-01-30", 2027, 2));
        assertEquals(d("2027-04-30"), due("2027-01-30", 2027, 3));
        assertEquals(d("2027-05-30"), due("2027-01-30", 2027, 4));
        assertEquals(d("2028-02-29"), due("2028-01-30", 2028, 1));
        assertEquals(d("2028-03-30"), due("2028-01-30", 2028, 2));
    }

    @Test
    void joinOnThe31st() {
        assertEquals(d("2027-02-28"), due("2027-01-31", 2027, 1));
        assertEquals(d("2027-03-31"), due("2027-01-31", 2027, 2));
        assertEquals(d("2027-04-30"), due("2027-01-31", 2027, 3));
        assertEquals(d("2027-05-31"), due("2027-01-31", 2027, 4));
        assertEquals(d("2027-06-30"), due("2027-01-31", 2027, 5));
        assertEquals(d("2028-01-31"), due("2027-01-31", 2027, 12));
        assertEquals(d("2028-02-29"), due("2027-01-31", 2028, 1));
        assertEquals(d("2027-01-31"), due("2026-12-31", 2026, 12));
    }

    // ---------- the joining day is never lost ----------

    @Test
    void theJoiningDayComesBackAfterEveryShortMonth() {
        LocalDate join = d("2027-01-31");
        YearMonth month = YearMonth.from(join);

        for (int i = 0; i < 48; i++) {
            YearMonth dueMonth = month.plusMonths(1);
            int expectedDay = Math.min(31, dueMonth.lengthOfMonth());
            assertEquals(dueMonth.atDay(expectedDay), DueDateService.dueDateFor(join, month),
                    "wrong due date for the rent of " + month);
            month = month.plusMonths(1);
        }
    }

    @Test
    void joiningOnTheLeapDay() {
        // 29 February 2028
        assertEquals(d("2028-03-29"), due("2028-02-29", 2028, 2));
        assertEquals(d("2029-02-28"), due("2028-02-29", 2029, 1));
        assertEquals(d("2032-02-29"), due("2028-02-29", 2032, 1));
    }

    @Test
    void theFirstPaymentIsNeverOnTheJoiningDate() {
        for (int day = 1; day <= 31; day++) {
            LocalDate join = LocalDate.of(2026, 12, day);
            LocalDate first = DueDateService.firstDueDate(join);
            assertTrue(first.isAfter(join), "joined " + join + " but first due " + first);
            assertEquals(1, first.getMonthValue());
            assertEquals(2027, first.getYear());
            assertEquals(day, first.getDayOfMonth());
        }
    }

    // ---------- next due date ----------

    @Test
    void nextDueDateOnOrAfterToday() {
        LocalDate join = d("2026-12-04");
        assertEquals(d("2027-01-04"), DueDateService.nextDueDate(join, d("2026-12-16")));
        assertEquals(d("2027-01-04"), DueDateService.nextDueDate(join, d("2027-01-04")));
        assertEquals(d("2027-02-04"), DueDateService.nextDueDate(join, d("2027-01-05")));
        assertEquals(d("2027-02-28"), DueDateService.nextDueDate(d("2027-01-31"), d("2027-02-01")));
        assertEquals(d("2027-03-31"), DueDateService.nextDueDate(d("2027-01-31"), d("2027-03-01")));
    }

    // ---------- nothing is pending before it is close to its due date ----------

    private static boolean created(LocalDate dueDate, LocalDate today) {
        return !dueDate.isAfter(DueDateService.creationWindowEnd(today));
    }

    @Test
    void aNewlyJoinedTenantHasNoRentPendingOnTheJoiningDate() {
        for (int day = 1; day <= 31; day++) {
            LocalDate join = LocalDate.of(2026, 12, day);
            assertFalse(created(DueDateService.firstDueDate(join), join), "pending on joining day " + join);
        }
    }

    @Test
    void rentIsCreatedWhenItIsAboutToBeDue() {
        // first due 1 Jan: created from 25 Dec (7 days before)
        assertFalse(created(d("2027-01-01"), d("2026-12-24")));
        assertTrue(created(d("2027-01-01"), d("2026-12-25")));
        // due later in the same month: already on the list
        assertTrue(created(d("2026-12-25"), d("2026-12-01")));
        // due next month, far away: not yet
        assertFalse(created(d("2027-01-31"), d("2026-12-31")));
        assertFalse(created(d("2027-02-28"), d("2027-01-31")));
    }

    @Test
    void rentIsOverdueOnlyAfterItsDueDate() {
        LocalDate due = d("2027-01-04");
        assertFalse(due.isBefore(d("2027-01-03")));
        assertFalse(due.isBefore(d("2027-01-04")));
        assertTrue(due.isBefore(d("2027-01-05")));
    }

    // ---------- first-month rent: the amount only ----------

    @Test
    void firstMonthAmountNeverChangesTheDueDate() {
        Pg pg = pg(1);
        var prorated = new DueDateService.PolicyBook(List.of(rule(pg, 1, "PRORATED")));
        var full = new DueDateService.PolicyBook(List.of(rule(pg, 2, "FULL")));
        Tenant tenant = tenant(pg, "2026-12-25", null, "6200");

        assertMoney("1400.00", prorated.amount(tenant, YearMonth.of(2026, 12)));
        assertMoney("6200", full.amount(tenant, YearMonth.of(2026, 12)));
        assertMoney("6200", prorated.amount(tenant, YearMonth.of(2027, 1)));

        // and the due dates are the same either way
        assertEquals(d("2027-01-25"), due("2026-12-25", 2026, 12));
        assertEquals(d("2027-02-25"), due("2026-12-25", 2027, 1));
    }

    @Test
    void policyOfTheTenantOrOfThePg() {
        Pg pgA = pg(1);
        Pg pgB = pg(2);
        var book = new DueDateService.PolicyBook(List.of(
                rule(pgA, 1, "FULL"), rule(pgA, 3, "PRORATED"), rule(pgB, 2, "FULL")));

        assertEquals("PRORATED", book.policyFor(tenant(pgA, "2026-12-10", null, "6200")));
        assertEquals("FULL", book.policyFor(tenant(pgB, "2026-12-10", null, "6200")));
        assertEquals("FULL", book.policyFor(tenant(pgA, "2026-12-10", "FULL", "6200")));
    }

    @Test
    void proratedRentUsesTheRemainingCalendarDays() {
        assertMoney("6200", DueDateService.proratedRent(new BigDecimal("6200"), d("2026-12-01")));
        assertMoney("3000.00", DueDateService.proratedRent(new BigDecimal("6200"), d("2026-12-17")));
        assertMoney("1400.00", DueDateService.proratedRent(new BigDecimal("2800"), d("2026-02-15")));
    }
}