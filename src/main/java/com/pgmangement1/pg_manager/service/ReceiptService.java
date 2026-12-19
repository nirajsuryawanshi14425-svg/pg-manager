package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.config.Phones;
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
    private final PgService pgService;

    public ReceiptService(PaymentRepository paymentRepository, PgService pgService) {
        this.paymentRepository = paymentRepository;
        this.pgService = pgService;
    }

    @Transactional(readOnly = true)
    public ReceiptView getReceipt(Long paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("Receipt not found"));
        RentDue due = payment.getRentDue();
        pgService.check(due.getTenant().getRoom().getPg());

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
        String base = Phones.whatsapp(due.getTenant().getPhone());
        if (base == null) {
            return null;
        }

        String month = due.getRentMonth().format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        String date = payment.getPaidDate().format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH));

        String message = "Receipt " + receiptNo + " - " + pgService.current().getName() + "\n"
                + "Received Rs " + plain(payment.getAmount()) + " from " + due.getTenant().getName()
                + " (Room " + due.getTenant().getRoom().getRoomNumber() + ")\n"
                + "For: " + month + " rent, paid on " + date + " by " + payment.getPaymentMode() + "\n"
                + "Balance for this month: Rs " + plain(balance) + "\n"
                + "Thank you.";

        String encoded = URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20");
        return base + "?text=" + encoded;
    }

    private String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}