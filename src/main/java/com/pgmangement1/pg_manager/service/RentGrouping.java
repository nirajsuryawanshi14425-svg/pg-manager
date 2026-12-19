package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.dto.TenantRentView;
import com.pgmangement1.pg_manager.entity.Tenant;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RentGrouping {

    private RentGrouping() {
    }

    /**
     * One block per tenant, the tenant with the oldest unpaid rent first. Fully paid months are left out.
     * With overdueOnly, only months whose due date has passed are kept.
     * Different tenants are never combined, whatever room they share.
     */
    public static List<TenantRentView> group(List<DueView> views, boolean overdueOnly) {
        List<DueView> sorted = new ArrayList<>(views);
        sorted.sort((a, b) -> {
            int byDate = a.getDue().getDueDate().compareTo(b.getDue().getDueDate());
            if (byDate != 0) {
                return byDate;
            }
            Long x = a.getDue().getId();
            Long y = b.getDue().getId();
            return x == null || y == null ? 0 : x.compareTo(y);
        });

        Map<Long, List<DueView>> byTenant = new LinkedHashMap<>();
        for (DueView view : sorted) {
            if (view.getPending() == null || view.getPending().signum() <= 0) {
                continue; // fully paid
            }
            if (overdueOnly && !"OVERDUE".equals(view.getStatus())) {
                continue;
            }
            byTenant.computeIfAbsent(view.getDue().getTenant().getId(), k -> new ArrayList<>()).add(view);
        }

        List<TenantRentView> result = new ArrayList<>();
        for (List<DueView> months : byTenant.values()) {
            result.add(build(months));
        }
        return result;
    }

    private static TenantRentView build(List<DueView> months) {
        Tenant tenant = months.get(0).getDue().getTenant();

        BigDecimal rent = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal outstanding = BigDecimal.ZERO;
        int overdue = 0;
        boolean partly = false;

        for (DueView month : months) {
            BigDecimal monthPaid = month.getPaid() == null ? BigDecimal.ZERO : month.getPaid();
            rent = rent.add(month.getDue().getAmountDue());
            paid = paid.add(monthPaid);
            outstanding = outstanding.add(month.getPending());
            if ("OVERDUE".equals(month.getStatus())) {
                overdue++;
            }
            if (monthPaid.signum() > 0) {
                partly = true;
            }
        }

        return new TenantRentView(
                tenant.getId(),
                tenant.getName(),
                tenant.getPhone(),
                tenant.getRoom() == null ? "-" : tenant.getRoom().getRoomNumber(),
                List.copyOf(months),
                rent, paid, outstanding,
                months.size(), overdue, partly,
                overdue > 0 ? "OVERDUE" : "PENDING",
                months.get(0).getDue().getRentMonth(),
                months.get(0).getDue().getDueDate(),
                null);
    }

    /**
     * Spreads a payment over months, the first one in the list first.
     * Returns one share per month (zero for months that get nothing).
     */
    public static List<BigDecimal> allocate(List<BigDecimal> pendings, BigDecimal amount) {
        List<BigDecimal> shares = new ArrayList<>();
        BigDecimal left = amount;
        for (BigDecimal pending : pendings) {
            BigDecimal share = left.signum() <= 0 ? BigDecimal.ZERO : left.min(pending);
            shares.add(share);
            left = left.subtract(share);
        }
        return shares;
    }
}