package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.config.Fmt;
import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.dto.TenantRentView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Shows the unpaid rent of each tenant as one block, and takes one payment for all of a tenant's months. */
@Service
public class TenantRentService {

    public record GroupPayment(String tenantName, int months, BigDecimal paid, BigDecimal remaining,
                               List<Long> paymentIds) {
    }

    private final RentService rentService;
    private final ReceiptPdfService receiptService;
    private final TransactionTemplate tx;
    private final Fmt fmt;

    public TenantRentService(RentService rentService, ReceiptPdfService receiptService,
                             TransactionTemplate tx, Fmt fmt) {
        this.rentService = rentService;
        this.receiptService = receiptService;
        this.tx = tx;
        this.fmt = fmt;
    }

    /** Every tenant of the PG you are working on who owes rent, with all their unpaid months. */
    public List<TenantRentView> pendingByTenant() {
        return groupAll(rentService.getPendingViews());
    }

    public List<TenantRentView> groupAll(List<DueView> views) {
        return withLinks(RentGrouping.group(views, false));
    }

    /** Only the months whose due date has passed. */
    public List<TenantRentView> groupOverdue(List<DueView> views) {
        return withLinks(RentGrouping.group(views, true));
    }

    /**
     * Records one payment for a tenant and spreads it over their unpaid months, oldest first.
     * Each month gets its own payment (and its own receipt), so the month-wise history is kept.
     * It is all saved together or not at all. A null amount means "everything that is outstanding".
     */
    public GroupPayment payTenant(Long tenantId, BigDecimal amount, LocalDate paidDate,
                                  String paymentMode, String referenceNo) {
        synchronized (rentService) {
            // only this PG's rent is looked at, so another PG's tenant cannot be paid from here
            List<DueView> months = rentService.getPendingViews().stream()
                    .filter(v -> v.getDue().getTenant().getId().equals(tenantId))
                    .toList();
            if (months.isEmpty()) {
                throw new IllegalStateException("No rent is pending for this tenant");
            }

            String name = months.get(0).getDue().getTenant().getName();
            BigDecimal outstanding = months.stream().map(DueView::getPending).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal pay = amount == null ? outstanding : amount.setScale(2, RoundingMode.HALF_UP);

            if (pay.signum() <= 0) {
                throw new IllegalArgumentException("Enter an amount greater than 0");
            }
            if (pay.compareTo(outstanding) > 0) {
                throw new IllegalStateException("Only " + fmt.money(outstanding) + " is pending for " + name
                        + " in total. Enter " + fmt.money(outstanding) + " or less.");
            }

            List<BigDecimal> shares = RentGrouping.allocate(
                    months.stream().map(DueView::getPending).toList(), pay);

            List<Long> paymentIds = new ArrayList<>();
            tx.executeWithoutResult(status -> {
                for (int i = 0; i < months.size(); i++) {
                    BigDecimal share = shares.get(i);
                    if (share.signum() <= 0) {
                        continue;
                    }
                    Long dueId = months.get(i).getDue().getId();
                    // identical amounts in several months are expected here, so the "similar payment" check is off
                    rentService.addPayment(dueId, share, paidDate, paymentMode, referenceNo, true);
                    paymentIds.add(receiptService.latestPaymentId(dueId));
                }
            });
            return new GroupPayment(name, paymentIds.size(), pay, outstanding.subtract(pay), List.copyOf(paymentIds));
        }
    }

    // ---------- WhatsApp reminder for the whole block ----------

    private List<TenantRentView> withLinks(List<TenantRentView> groups) {
        for (TenantRentView group : groups) {
            group.setWhatsappLink(reminderLink(group));
        }
        return groups;
    }

    private String reminderLink(TenantRentView group) {
        String base = Phones.whatsapp(group.getPhone());
        if (base == null) {
            return null;
        }

        int count = group.getMonthCount();
        LocalDate first = group.getMonths().get(0).getDue().getRentMonth();
        LocalDate last = group.getMonths().get(count - 1).getDue().getRentMonth();
        String months = count == 1
                ? fmt.monthLong(first)
                : count + " months (" + fmt.monthLong(first) + " to " + fmt.monthLong(last) + ")";

        String text = "Hi " + group.getTenantName() + ", your pending rent is Rs "
                + group.getTotalOutstanding().stripTrailingZeros().toPlainString() + " for " + months + ". "
                + (group.getOverdueMonths() > 0
                ? "The oldest rent was due on " + fmt.date(group.getOldestDueDate()) + ". " : "")
                + "Please pay at the earliest. Thank you.";

        return base + "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }
}