package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.ReceiptData;
import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.PgMembership;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PgMembershipRepository;
import com.pgmangement1.pg_manager.security.Role;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

/** Collects what a receipt shows. Read-only: it never changes a payment. */
@Service
public class ReceiptPdfService {

    private static final long MAX_LOGO_BYTES = 2L * 1024 * 1024;

    @PersistenceContext
    private EntityManager em;

    private final PgService pgService;
    private final PgMembershipRepository membershipRepository;

    public ReceiptPdfService(PgService pgService, PgMembershipRepository membershipRepository) {
        this.pgService = pgService;
        this.membershipRepository = membershipRepository;
    }

    public static String receiptNo(Long paymentId) {
        return "RCPT-" + String.format("%06d", paymentId);
    }

    @Transactional(readOnly = true)
    public ReceiptData load(Long paymentId) {
        Payment payment = em.find(Payment.class, paymentId);
        if (payment == null) {
            throw new IllegalArgumentException("This receipt was not found");
        }
        RentDue due = payment.getRentDue();
        Tenant tenant = due.getTenant();
        Room room = tenant.getRoom();
        Pg pg = room.getPg();

        // a receipt of another PG can never be opened from this PG
        pgService.check(pg);

        // what was paid for this month before this payment, so each receipt shows its own moment
        BigDecimal earlier = em.createQuery(
                        "select sum(p.amount) from Payment p where p.rentDue.id = :due and p.id < :id", BigDecimal.class)
                .setParameter("due", due.getId())
                .setParameter("id", payment.getId())
                .getSingleResult();
        if (earlier == null) {
            earlier = BigDecimal.ZERO;
        }
        BigDecimal remaining = due.getAmountDue().subtract(earlier).subtract(payment.getAmount()).max(BigDecimal.ZERO);

        // the time comes from the activity log; payments from before the log existed show the date only
        LocalDateTime recordedAt = em.createQuery(
                        "select min(a.createdAt) from ActivityLog a where a.actionType = 'PAYMENT_ADDED' and a.recordId = :id",
                        LocalDateTime.class)
                .setParameter("id", payment.getId())
                .getSingleResult();

        return new ReceiptData(
                payment.getId(), tenant.getId(), receiptNo(payment.getId()),
                pg.getName(), pg.getAddress(), pg.getPhone(), logoOf(pg.getId()),
                tenant.getName(), tenant.getPhone(), room.getRoomNumber(),
                payment.getAmount(), payment.getPaymentMode(), payment.getPaidDate(), recordedAt,
                payment.getReferenceNo(), due.getRentMonth(), due.getAmountDue(), earlier, remaining,
                ownerOf(pg));
    }

    /** The newest payment of a rent month: the one that was just recorded. */
    @Transactional(readOnly = true)
    public Long latestPaymentId(Long dueId) {
        return em.createQuery("select max(p.id) from Payment p where p.rentDue.id = :due", Long.class)
                .setParameter("due", dueId)
                .getSingleResult();
    }

    /** Every payment of a tenant, newest first. */
    @Transactional(readOnly = true)
    public List<Long> paymentIdsOfTenant(Long tenantId) {
        Tenant tenant = em.find(Tenant.class, tenantId);
        if (tenant == null) {
            throw new IllegalArgumentException("Tenant not found");
        }
        pgService.check(tenant.getRoom().getPg());
        return em.createQuery(
                        "select p.id from Payment p where p.rentDue.tenant.id = :t order by p.paidDate desc, p.id desc",
                        Long.class)
                .setParameter("t", tenantId)
                .getResultList();
    }

    private String ownerOf(Pg pg) {
        for (PgMembership membership : membershipRepository.findByPgIdOrderByUserFullNameAsc(pg.getId())) {
            if (membership.getRole() == Role.MAIN_OWNER) {
                return membership.getUser().getFullName();
            }
        }
        return null;
    }

    /** Optional logo: put a file named pg-<PG id>.png (or .jpg) in pg-manager-data/logos in your user folder. */
    private byte[] logoOf(Long pgId) {
        for (String extension : new String[]{"png", "jpg", "jpeg"}) {
            Path file = Path.of(System.getProperty("user.home"), "pg-manager-data", "logos", "pg-" + pgId + "." + extension);
            try {
                if (Files.isRegularFile(file) && Files.size(file) <= MAX_LOGO_BYTES) {
                    return Files.readAllBytes(file);
                }
            } catch (IOException e) {
                // no logo: the receipt simply has none
            }
        }
        return null;
    }
}