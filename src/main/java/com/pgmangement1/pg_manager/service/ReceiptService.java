package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.config.Fmt;
import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.dto.ReceiptPage;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Tenant;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Feeds the on-screen receipt page at /receipts/{id}. Read-only. */
@Service
public class ReceiptService {

    @PersistenceContext
    private EntityManager em;

    private final PgService pgService;
    private final Fmt fmt;

    public ReceiptService(PgService pgService, Fmt fmt) {
        this.pgService = pgService;
        this.fmt = fmt;
    }

    @Transactional(readOnly = true)
    public ReceiptPage getReceipt(Long paymentId) {
        Payment payment = em.find(Payment.class, paymentId);
        if (payment == null) {
            throw new IllegalArgumentException("This receipt was not found");
        }
        RentDue due = payment.getRentDue();
        Tenant tenant = due.getTenant();

        // a receipt of another PG can never be opened from this PG
        pgService.check(tenant.getRoom().getPg());

        BigDecimal paidBefore = em.createQuery(
                        "select sum(p.amount) from Payment p where p.rentDue.id = :due and p.id < :id", BigDecimal.class)
                .setParameter("due", due.getId())
                .setParameter("id", payment.getId())
                .getSingleResult();
        if (paidBefore == null) {
            paidBefore = BigDecimal.ZERO;
        }

        BigDecimal balance = due.getAmountDue().subtract(paidBefore).subtract(payment.getAmount())
                .max(BigDecimal.ZERO);

        return new ReceiptPage(payment, ReceiptPdfService.receiptNo(payment.getId()), paidBefore, balance,
                whatsappLink(tenant, due, payment, balance));
    }

    private String whatsappLink(Tenant tenant, RentDue due, Payment payment, BigDecimal balance) {
        String base = Phones.whatsapp(tenant.getPhone());
        if (base == null) {
            return null;
        }
        String text = "Hi " + tenant.getName() + ", we have received " + fmt.money(payment.getAmount())
                + " for " + fmt.monthLong(due.getRentMonth())
                + " (Receipt No. " + ReceiptPdfService.receiptNo(payment.getId()) + "). "
                + (balance.signum() > 0 ? "Balance pending: " + fmt.money(balance) + ". " : "Your rent for this month is fully paid. ")
                + "Thank you.";
        return base + "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }
}