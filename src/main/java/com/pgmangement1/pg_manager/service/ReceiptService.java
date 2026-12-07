package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.ReceiptView;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;


import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
public class ReceiptService {

    private final PaymentRepository paymentRepository;
    private final String pgName;

    public ReceiptService(PaymentRepository paymentRepository,
                          @Value("${app.pg-name:My PG}") String pgName) {
        this.paymentRepository = paymentRepository;
        this.pgName = pgName;
    }

    @Transactional(readOnly = true)
    public ReceiptView getReceipt(Long paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("Receipt not found"));
        RentDue due = payment.getRentDue();

        BigDecimal paidUpTo = paymentRepository.sumUpToPayment(due.getId(), paymentId);
        if (paidUpTo == null) {
            paidUpTo = payment.getAmount();
        }
        BigDecimal paidBefore = paidUpTo.subtract(payment.getAmount());
        BigDecimal balance = due.getAmountDue().subtract(paidUpTo);

        String receiptNo = "R" + String.format("%05d", payment.getId());

        return new ReceiptView(payment, receiptNo, paidBefore, balance,
                buildWhatsappLink(payment, due, receiptNo, balance));
    }

    private String buildWhatsappLink(Payment payment, RentDue due, String receiptNo, BigDecimal balance) {
        String number = cleanPhone(due.getTenant().getPhone());
        if (number == null) {
            return null;
        }

        String month = due.getRentMonth().format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        String date = payment.getPaidDate().format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH));

        String message = "Receipt " + receiptNo + " - " + pgName + "\n"
                + "Received Rs " + plain(payment.getAmount()) + " from " + due.getTenant().getName()
                + " (Room " + due.getTenant().getRoom().getRoomNumber() + ")\n"
                + "For: " + month + " rent, paid on " + date + " by " + payment.getPaymentMode() + "\n"
                + "Balance for this month: Rs " + plain(balance) + "\n"
                + "Thank you.";

        String encoded = URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20");
        return "https://wa.me/" + number + "?text=" + encoded;
    }

    private String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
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

