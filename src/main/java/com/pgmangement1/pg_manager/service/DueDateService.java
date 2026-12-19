package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.PgRentRule;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PgRentRuleRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service("dueDates")
public class DueDateService {

    // how the first month is charged (the amount only; it never touches the due date)
    public static final String FULL = "FULL";
    public static final String PRORATED = "PRORATED";

    /** A rent record is created this many days before its due date (or earlier, within the same month). */
    private static final int LOOK_AHEAD_DAYS = 7;

    private final PgRentRuleRepository ruleRepository;

    public DueDateService(PgRentRuleRepository ruleRepository) {
        this.ruleRepository = ruleRepository;
    }

    // ================= the ONE due-date rule =================

    /** The given day inside a month, or the last day of a shorter month (31 becomes 30, or 28/29 in February). */
    public static LocalDate scheduledDate(YearMonth month, int day) {
        return month.atDay(Math.max(1, Math.min(day, month.lengthOfMonth())));
    }

    /**
     * The due date of the rent for one month: the joining day of the NEXT month.
     * The day always comes from the original joining date, so it is never lost in a short month:
     * joined 31 Jan, the January rent is due 28 Feb (29 in a leap year), the February rent 31 Mar.
     */
    public static LocalDate dueDateFor(LocalDate joinDate, YearMonth rentMonth) {
        return scheduledDate(rentMonth.plusMonths(1), joinDate.getDayOfMonth());
    }

    /** When the first payment is due: the same day, one month after joining. */
    public static LocalDate firstDueDate(LocalDate joinDate) {
        return dueDateFor(joinDate, YearMonth.from(joinDate));
    }

    /** The next scheduled due date on or after today. */
    public static LocalDate nextDueDate(LocalDate joinDate, LocalDate today) {
        YearMonth month = YearMonth.from(joinDate);
        YearMonth earliest = YearMonth.from(today).minusMonths(1);
        if (month.isBefore(earliest)) {
            month = earliest;
        }
        for (int i = 0; i < 4; i++) {
            LocalDate due = dueDateFor(joinDate, month);
            if (!due.isBefore(today)) {
                return due;
            }
            month = month.plusMonths(1);
        }
        return dueDateFor(joinDate, month);
    }

    /**
     * A rent record is created only once its due date is within this date: the later of
     * "7 days from today" and "the end of this month". So a tenant who has just joined (first payment
     * a month away) has no rent pending, and rent due later this month is already on the list.
     */
    public static LocalDate creationWindowEnd(LocalDate today) {
        LocalDate lookAhead = today.plusDays(LOOK_AHEAD_DAYS);
        LocalDate monthEnd = YearMonth.from(today).atEndOfMonth();
        return lookAhead.isAfter(monthEnd) ? lookAhead : monthEnd;
    }

    // ================= first-month rent amount (separate from the due date) =================

    /** Rent for the days from the joining date to the end of the joining month. */
    public static BigDecimal proratedRent(BigDecimal rent, LocalDate joinDate) {
        int daysInMonth = joinDate.lengthOfMonth();
        int daysStayed = daysInMonth - joinDate.getDayOfMonth() + 1;
        return rent.multiply(BigDecimal.valueOf(daysStayed))
                .divide(BigDecimal.valueOf(daysInMonth), 2, RoundingMode.HALF_UP);
    }

    /** The PG's current default for first-month rent. */
    public String currentPolicy(Long pgId) {
        return ruleRepository.findFirstByPgIdOrderByIdDesc(pgId)
                .map(PgRentRule::getFirstMonthPolicy)
                .orElse(FULL);
    }

    public PolicyBook policies() {
        return new PolicyBook(ruleRepository.findAll());
    }

    // ================= used by the pages =================

    public String dueDayLabel(Tenant tenant) {
        if (tenant == null || tenant.getJoinDate() == null) {
            return "-";
        }
        return "day " + tenant.getJoinDate().getDayOfMonth() + " of every month";
    }

    public LocalDate nextDueDate(Tenant tenant) {
        if (tenant == null || tenant.getLeaveDate() != null || tenant.getJoinDate() == null) {
            return null;
        }
        return nextDueDate(tenant.getJoinDate(), LocalDate.now());
    }

    // ================= the first-month choice of every PG =================

    public static final class PolicyBook {

        private final Map<Long, PgRentRule> latest = new HashMap<>();

        PolicyBook(List<PgRentRule> all) {
            for (PgRentRule rule : all) {
                PgRentRule current = latest.get(rule.getPg().getId());
                if (current == null || rule.getId() > current.getId()) {
                    latest.put(rule.getPg().getId(), rule);
                }
            }
        }

        /** The tenant's own choice (copied when they were added), or else their PG's current default. */
        public String policyFor(Tenant tenant) {
            String own = tenant.getFirstMonthPolicy();
            if (own != null && !own.isBlank()) {
                return own;
            }
            PgRentRule rule = latest.get(tenant.getRoom().getPg().getId());
            return rule == null ? FULL : rule.getFirstMonthPolicy();
        }

        /** The rent of a month. Only the joining month can differ, and only when it is prorated. */
        public BigDecimal amount(Tenant tenant, YearMonth month) {
            if (month.equals(YearMonth.from(tenant.getJoinDate())) && PRORATED.equals(policyFor(tenant))) {
                return proratedRent(tenant.getMonthlyRent(), tenant.getJoinDate());
            }
            return tenant.getMonthlyRent();
        }
    }
}