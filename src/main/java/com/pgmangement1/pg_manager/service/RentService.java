package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.audit.AuditSnapshots;
import com.pgmangement1.pg_manager.audit.AuditValues;
import com.pgmangement1.pg_manager.config.Fmt;
import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class RentService {

    private static final Logger log = LoggerFactory.getLogger(RentService.class);
    private static final List<String> MODES = List.of("CASH", "UPI", "BANK");

    private final RentDueRepository rentDueRepository;
    private final PaymentRepository paymentRepository;
    private final TenantRepository tenantRepository;
    private final PgService pgService;
    private final DueDateService dueDateService;
    private final AuditLogService audit;
    private final TransactionTemplate tx;
    private final Fmt fmt;

    public RentService(RentDueRepository rentDueRepository,
                       PaymentRepository paymentRepository,
                       TenantRepository tenantRepository,
                       PgService pgService,
                       DueDateService dueDateService,
                       AuditLogService audit,
                       TransactionTemplate tx,
                       Fmt fmt) {
        this.rentDueRepository = rentDueRepository;
        this.paymentRepository = paymentRepository;
        this.tenantRepository = tenantRepository;
        this.pgService = pgService;
        this.dueDateService = dueDateService;
        this.audit = audit;
        this.tx = tx;
        this.fmt = fmt;
    }

    // ---------- monthly rent records (one per tenant per month, for every PG) ----------

    /** Creates the rent records that are close to their due date. Records are only ever created, never changed. */
    public synchronized void generateDues() {
        generate(false);
    }

    /** Creates the rent of every month up to this month, even if it is not due yet (used when a tenant moves out). */
    public synchronized void generateAllDue() {
        generate(true);
    }

    private void generate(boolean includeNotYetDue) {
        LocalDate today = LocalDate.now();
        YearMonth current = YearMonth.from(today);
        LocalDate windowEnd = DueDateService.creationWindowEnd(today);
        DueDateService.PolicyBook policies = dueDateService.policies();
        int created = 0;

        for (Tenant tenant : tenantRepository.findByLeaveDateIsNull()) {
            if (tenant.getJoinDate() == null || tenant.getMonthlyRent() == null) {
                continue;
            }

            // the months this tenant already has, read once (was: one exists query per month)
            Set<LocalDate> existing = new HashSet<>(rentDueRepository.rentMonthsOfTenant(tenant.getId()));

            YearMonth month = YearMonth.from(tenant.getJoinDate());
            while (!month.isAfter(current)) {
                LocalDate dueDate = DueDateService.dueDateFor(tenant.getJoinDate(), month);

                // rent that is still far from its due date is not created yet, so nothing is pending early
                if (!includeNotYetDue && dueDate.isAfter(windowEnd)) {
                    break;
                }

                LocalDate firstDay = month.atDay(1);
                if (!existing.contains(firstDay)) {
                    RentDue due = new RentDue();
                    due.setTenant(tenant);
                    due.setRentMonth(firstDay);
                    due.setDueDate(dueDate);
                    due.setAmountDue(policies.amount(tenant, month));
                    String monthText = fmt.monthLong(firstDay);

                    try {
                        // the record and its log entry are saved together
                        tx.executeWithoutResult(status -> {
                            RentDue saved = rentDueRepository.save(due);
                            audit.recordSystem(AuditAction.RENT_GENERATED, tenant.getRoom().getPg(), saved.getId(),
                                    "Rent for " + monthText + " was created for " + tenant.getName()
                                            + ", due " + fmt.date(dueDate),
                                    null, AuditSnapshots.rentDue(saved));
                        });
                        created++;
                    } catch (DataIntegrityViolationException e) {
                        // the database already has this tenant's rent for this month: nothing to do
                    }
                    existing.add(firstDay);
                }

                month = month.plusMonths(1);
            }
        }
        if (created > 0) {
            log.info("Rent generation created {} rent record(s)", created);
        }
    }

    /** Unpaid rent of the PG you are working on. */
    public List<DueView> getPendingViews() {
        return pendingViews(pgService.currentId());
    }

    List<DueView> pendingViews(Long pgId) {
        LocalDate today = LocalDate.now();
        List<DueView> result = new ArrayList<>();

        // all payment totals of the PG in one query (was: one SUM query for every rent record)
        Map<Long, BigDecimal> paidByDue = new HashMap<>();
        for (Object[] row : paymentRepository.totalsPerRentDue(pgId)) {
            paidByDue.put((Long) row[0], (BigDecimal) row[1]);
        }

        for (RentDue due : rentDueRepository.findByTenantRoomPgIdOrderByDueDateAscIdAsc(pgId)) {
            BigDecimal paid = paidByDue.getOrDefault(due.getId(), BigDecimal.ZERO);
            BigDecimal pending = due.getAmountDue().subtract(paid);

            if (pending.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            String status;
            if (due.getDueDate().isBefore(today)) {
                status = "OVERDUE";
            } else if (paid.compareTo(BigDecimal.ZERO) > 0) {
                status = "PARTIAL";
            } else {
                status = "DUE";
            }

            result.add(new DueView(due, paid, pending, status, buildWhatsappLink(due, pending)));
        }
        return result;
    }

    /** Corrects one month's rent in place (amount and/or due date). No new record is created. */
    public synchronized void updateDue(Long dueId, BigDecimal amount, LocalDate dueDate) {
        RentDue due = rentDueRepository.findById(dueId)
                .orElseThrow(() -> new IllegalArgumentException("This rent record was not found. Please refresh the page."));
        checkPg(due);
        String month = fmt.monthLong(due.getRentMonth());

        BigDecimal newAmount = checkAmount(amount);
        BigDecimal paid = totalPaid(dueId);
        if (newAmount.compareTo(paid) < 0) {
            throw new IllegalStateException(fmt.money(paid) + " is already paid for " + month
                    + ", so the rent cannot be set lower than that.");
        }

        LocalDate newDueDate = dueDate == null ? due.getDueDate() : dueDate;
        Map<String, String> before = AuditSnapshots.rentDue(due);

        tx.executeWithoutResult(status -> {
            due.setAmountDue(newAmount);
            due.setDueDate(newDueDate);
            rentDueRepository.save(due);

            AuditValues.Diff diff = AuditValues.diff(before, AuditSnapshots.rentDue(due));
            if (!diff.isEmpty()) {
                audit.record(AuditAction.RENT_MODIFIED, due.getTenant().getRoom().getPg(), due.getId(),
                        "Rent for " + month + " of " + due.getTenant().getName() + " was corrected",
                        diff.before(), diff.after());
            }
        });
    }

    // ---------- payments ----------

    public synchronized void addPayment(Long dueId, BigDecimal amount, LocalDate paidDate,
                                        String paymentMode, String referenceNo, boolean allowSimilar) {
        RentDue due = rentDueRepository.findById(dueId)
                .orElseThrow(() -> new IllegalArgumentException("This rent record was not found. Please refresh the page."));
        Tenant tenant = due.getTenant();
        if (tenant == null) {
            throw new IllegalArgumentException("The tenant for this rent record was not found");
        }
        checkPg(due);
        String month = fmt.monthLong(due.getRentMonth());

        BigDecimal newAmount = checkAmount(amount);
        checkMode(paymentMode);
        LocalDate date = paidDate == null ? LocalDate.now() : paidDate;
        checkNotFuture(date);

        BigDecimal pending = due.getAmountDue().subtract(totalPaid(dueId));

        if (pending.signum() <= 0) {
            throw new IllegalStateException("Rent for " + month + " is already fully paid for " + tenant.getName()
                    + ". Nothing is pending. To fix a wrong entry, open the tenant's profile and edit the payment.");
        }
        if (newAmount.compareTo(pending) > 0) {
            throw new IllegalStateException("Only " + fmt.money(pending) + " is pending for " + tenant.getName()
                    + " (" + month + "). Enter " + fmt.money(pending) + " or less.");
        }
        if (!allowSimilar && paymentRepository.existsByRentDueIdAndAmountAndPaymentModeAndPaidDate(
                dueId, newAmount, paymentMode, date)) {
            throw new IllegalStateException("A payment of " + fmt.money(newAmount) + " by " + paymentMode + " on "
                    + fmt.date(date) + " is already recorded for " + tenant.getName() + " (" + month + "). "
                    + "If this is a genuine second payment, tick \"This is a separate payment\" and save again.");
        }

        Payment payment = new Payment();
        payment.setRentDue(due);
        payment.setAmount(newAmount);
        payment.setPaidDate(date);
        payment.setPaymentMode(paymentMode);
        payment.setReferenceNo(clean(referenceNo));

        tx.executeWithoutResult(status -> {
            Payment saved = paymentRepository.save(payment);
            audit.record(AuditAction.PAYMENT_ADDED, tenant.getRoom().getPg(), saved.getId(),
                    fmt.money(newAmount) + " received from " + tenant.getName() + " for " + month
                            + " by " + paymentMode,
                    null, AuditSnapshots.payment(saved));
        });
    }

    /** Corrects an existing payment in place. */
    public synchronized void updatePayment(Long paymentId, BigDecimal amount, LocalDate paidDate,
                                           String paymentMode, String referenceNo) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("This payment was not found. Please refresh the page."));
        RentDue due = payment.getRentDue();
        checkPg(due);

        BigDecimal newAmount = checkAmount(amount);
        checkMode(paymentMode);
        LocalDate date = paidDate == null ? payment.getPaidDate() : paidDate;
        checkNotFuture(date);

        BigDecimal paidByOthers = totalPaid(due.getId()).subtract(payment.getAmount());
        BigDecimal mostAllowed = due.getAmountDue().subtract(paidByOthers);
        if (newAmount.compareTo(mostAllowed) > 0) {
            throw new IllegalStateException("The total paid for " + fmt.monthLong(due.getRentMonth())
                    + " would be more than the rent of " + fmt.money(due.getAmountDue())
                    + ". The most you can enter for this payment is " + fmt.money(mostAllowed) + ".");
        }

        Map<String, String> before = AuditSnapshots.payment(payment);

        tx.executeWithoutResult(status -> {
            payment.setAmount(newAmount);
            payment.setPaidDate(date);
            payment.setPaymentMode(paymentMode);
            payment.setReferenceNo(clean(referenceNo));
            paymentRepository.save(payment);

            AuditValues.Diff diff = AuditValues.diff(before, AuditSnapshots.payment(payment));
            if (!diff.isEmpty()) {
                audit.record(AuditAction.PAYMENT_UPDATED, due.getTenant().getRoom().getPg(), payment.getId(),
                        "A payment of " + due.getTenant().getName() + " for "
                                + fmt.monthLong(due.getRentMonth()) + " was corrected",
                        diff.before(), diff.after());
            }
        });
    }

    public synchronized void deletePayment(Long paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("This payment was not found. Please refresh the page."));
        RentDue due = payment.getRentDue();
        checkPg(due);

        Map<String, String> before = AuditSnapshots.payment(payment);
        String description = "A payment of " + fmt.money(payment.getAmount()) + " by " + due.getTenant().getName()
                + " for " + fmt.monthLong(due.getRentMonth()) + " was deleted";

        tx.executeWithoutResult(status -> {
            audit.record(AuditAction.PAYMENT_DELETED, due.getTenant().getRoom().getPg(), payment.getId(),
                    description, before, null);
            paymentRepository.delete(payment);
        });
    }

    public List<Payment> getRecentPayments() {
        return paymentRepository.findTop10ByRentDueTenantRoomPgIdOrderByPaidDateDescIdDesc(pgService.currentId());
    }

    // ---------- helpers ----------

    private void checkPg(RentDue due) {
        pgService.check(due.getTenant().getRoom().getPg());
    }

    private BigDecimal totalPaid(Long dueId) {
        BigDecimal sum = paymentRepository.sumByRentDueId(dueId);
        return sum == null ? BigDecimal.ZERO : sum;
    }

    private BigDecimal checkAmount(BigDecimal amount) {
        BigDecimal rounded = amount == null ? null : amount.setScale(2, RoundingMode.HALF_UP);
        if (rounded == null || rounded.signum() <= 0) {
            throw new IllegalArgumentException("Enter an amount greater than 0");
        }
        return rounded;
    }

    private void checkMode(String paymentMode) {
        if (paymentMode == null || !MODES.contains(paymentMode)) {
            throw new IllegalArgumentException("Choose a payment mode");
        }
    }

    private void checkNotFuture(LocalDate date) {
        if (date.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("Payment date cannot be in the future");
        }
    }

    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String buildWhatsappLink(RentDue due, BigDecimal pending) {
        String base = Phones.whatsapp(due.getTenant().getPhone());
        if (base == null) {
            return null;
        }

        String month = due.getRentMonth().format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        String dueDate = due.getDueDate().format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH));
        String amount = pending.stripTrailingZeros().toPlainString();

        String message = "Hi " + due.getTenant().getName() + ", your rent of Rs " + amount
                + " for " + month + " is pending (due " + dueDate + "). "
                + "Please pay at the earliest. Thank you.";

        String encoded = URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20");
        return base + "?text=" + encoded;
    }
}