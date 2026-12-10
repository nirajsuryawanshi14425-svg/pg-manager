package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.config.Fmt;
import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class RentService {

    private static final List<String> MODES = List.of("CASH", "UPI", "BANK");

    private final RentDueRepository rentDueRepository;
    private final PaymentRepository paymentRepository;
    private final TenantRepository tenantRepository;
    private final Fmt fmt;

    public RentService(RentDueRepository rentDueRepository,
                       PaymentRepository paymentRepository,
                       TenantRepository tenantRepository,
                       Fmt fmt) {
        this.rentDueRepository = rentDueRepository;
        this.paymentRepository = paymentRepository;
        this.tenantRepository = tenantRepository;
        this.fmt = fmt;
    }

    // ---------- monthly rent records (one per tenant per month) ----------

    public synchronized void generateDues() {
        YearMonth current = YearMonth.now();

        for (Tenant tenant : tenantRepository.findByLeaveDateIsNull()) {
            if (tenant.getJoinDate() == null || tenant.getMonthlyRent() == null) {
                continue;
            }

            YearMonth month = YearMonth.from(tenant.getJoinDate());
            while (!month.isAfter(current)) {
                LocalDate firstDay = month.atDay(1);

                if (!rentDueRepository.existsByTenantIdAndRentMonth(tenant.getId(), firstDay)) {
                    int day = tenant.getRentDueDay() == null ? 1 : tenant.getRentDueDay();
                    LocalDate dueDate = month.atDay(Math.min(day, month.lengthOfMonth()));
                    if (dueDate.isBefore(tenant.getJoinDate())) {
                        dueDate = tenant.getJoinDate();
                    }

                    RentDue due = new RentDue();
                    due.setTenant(tenant);
                    due.setRentMonth(firstDay);
                    due.setDueDate(dueDate);
                    due.setAmountDue(tenant.getMonthlyRent());
                    try {
                        rentDueRepository.save(due);
                    } catch (DataIntegrityViolationException e) {
                        // the database already has this tenant's rent for this month: nothing to do
                    }
                }

                month = month.plusMonths(1);
            }
        }
    }

    public List<DueView> getPendingViews() {
        LocalDate today = LocalDate.now();
        List<DueView> result = new ArrayList<>();

        for (RentDue due : rentDueRepository.findAllByOrderByDueDateAscIdAsc()) {
            BigDecimal paid = totalPaid(due.getId());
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
        String month = fmt.monthLong(due.getRentMonth());

        BigDecimal newAmount = checkAmount(amount);
        BigDecimal paid = totalPaid(dueId);
        if (newAmount.compareTo(paid) < 0) {
            throw new IllegalStateException(fmt.money(paid) + " is already paid for " + month
                    + ", so the rent cannot be set lower than that.");
        }

        LocalDate newDueDate = dueDate == null ? due.getDueDate() : dueDate;
        if (!YearMonth.from(newDueDate).equals(YearMonth.from(due.getRentMonth()))) {
            throw new IllegalArgumentException("The due date must be inside " + month);
        }

        due.setAmountDue(newAmount);
        due.setDueDate(newDueDate);
        rentDueRepository.save(due);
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
        paymentRepository.save(payment);
    }

    /** Corrects an existing payment in place. */
    public synchronized void updatePayment(Long paymentId, BigDecimal amount, LocalDate paidDate,
                                           String paymentMode, String referenceNo) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("This payment was not found. Please refresh the page."));
        RentDue due = payment.getRentDue();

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

        payment.setAmount(newAmount);
        payment.setPaidDate(date);
        payment.setPaymentMode(paymentMode);
        payment.setReferenceNo(clean(referenceNo));
        paymentRepository.save(payment);
    }

    public synchronized void deletePayment(Long paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("This payment was not found. Please refresh the page."));
        paymentRepository.delete(payment);
    }

    public List<Payment> getRecentPayments() {
        return paymentRepository.findTop10ByOrderByPaidDateDescIdDesc();
    }

    // ---------- helpers ----------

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