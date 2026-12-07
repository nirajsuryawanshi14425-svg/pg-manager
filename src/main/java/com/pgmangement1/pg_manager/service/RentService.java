package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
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


    private final RentDueRepository rentDueRepository;
    private final PaymentRepository paymentRepository;
    private final TenantRepository tenantRepository;

    public RentService(RentDueRepository rentDueRepository,
                       PaymentRepository paymentRepository,
                       TenantRepository tenantRepository) {
        this.rentDueRepository = rentDueRepository;
        this.paymentRepository = paymentRepository;
        this.tenantRepository = tenantRepository;
    }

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
                    rentDueRepository.save(due);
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

    @Transactional
    public void addPayment(Long dueId, BigDecimal amount, LocalDate paidDate,
                           String paymentMode, String referenceNo) {
        RentDue due = rentDueRepository.findById(dueId)
                .orElseThrow(() -> new IllegalArgumentException("Rent record not found"));

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Enter an amount greater than 0");
        }

        if (!List.of("CASH", "UPI", "BANK").contains(paymentMode)) {
            throw new IllegalArgumentException("Choose a payment mode");
        }

        BigDecimal pending = due.getAmountDue().subtract(totalPaid(dueId));
        if (amount.compareTo(pending) > 0) {
            throw new IllegalStateException("Amount is more than the pending Rs " + pending);
        }

        Payment payment = new Payment();
        payment.setRentDue(due);
        payment.setAmount(amount);
        payment.setPaidDate(paidDate == null ? LocalDate.now() : paidDate);
        payment.setPaymentMode(paymentMode);
        payment.setReferenceNo(referenceNo == null || referenceNo.isBlank() ? null : referenceNo.trim());
        paymentRepository.save(payment);
    }

    public List<Payment> getRecentPayments() {
        return paymentRepository.findTop10ByOrderByPaidDateDescIdDesc();
    }

    private BigDecimal totalPaid(Long dueId) {
        BigDecimal sum = paymentRepository.sumByRentDueId(dueId);
        return sum == null ? BigDecimal.ZERO : sum;
    }

    private String buildWhatsappLink(RentDue due, BigDecimal pending) {
        String number = cleanPhone(due.getTenant().getPhone());
        if (number == null) {
            return null;
        }

        String month = due.getRentMonth().format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        String dueDate = due.getDueDate().format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH));
        String amount = pending.stripTrailingZeros().toPlainString();

        String message = "Hi " + due.getTenant().getName() + ", your rent of Rs " + amount
                + " for " + month + " is pending (due " + dueDate + "). "
                + "Please pay at the earliest. Thank you.";

        String encoded = URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20");
        return "https://wa.me/" + number + "?text=" + encoded;
    }

    private String cleanPhone(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");

        if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (digits.length() == 10) {
            digits = "91" + digits;
        }
        if (digits.length() < 11 || digits.length() > 15) {
            return null;
        }
        return digits;
    }
}