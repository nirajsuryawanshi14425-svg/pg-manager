package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.audit.AuditValues;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.PgRentRule;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PgRentRuleRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** The one setting each PG has left: the default for how a new tenant's first month is charged. */
@Service
public class RentRuleService {

    private final PgRentRuleRepository ruleRepository;
    private final TenantRepository tenantRepository;
    private final RentDueRepository rentDueRepository;
    private final PgService pgService;
    private final AuditLogService audit;
    private final TransactionTemplate tx;

    public RentRuleService(PgRentRuleRepository ruleRepository,
                           TenantRepository tenantRepository,
                           RentDueRepository rentDueRepository,
                           PgService pgService,
                           AuditLogService audit,
                           TransactionTemplate tx) {
        this.ruleRepository = ruleRepository;
        this.tenantRepository = tenantRepository;
        this.rentDueRepository = rentDueRepository;
        this.pgService = pgService;
        this.audit = audit;
        this.tx = tx;
    }

    /** Every PG starts with full first-month rent. */
    public void ensureBaseRule(Pg pg) {
        if (ruleRepository.findFirstByPgIdOrderByIdDesc(pg.getId()).isEmpty()) {
            PgRentRule rule = new PgRentRule();
            rule.setPg(pg);
            rule.setFirstMonthPolicy(DueDateService.FULL);
            rule.setEffectiveFrom(LocalDate.of(2000, 1, 1));
            rule.setCreatedAt(LocalDateTime.now());
            ruleRepository.save(rule);
        }
    }

    /** The setting of the PG you are working on. */
    public PgRentRule currentRule() {
        Pg pg = pgService.current();
        ensureBaseRule(pg);
        return ruleRepository.findFirstByPgIdOrderByIdDesc(pg.getId()).orElseThrow();
    }

    /** Returns true if something changed. Tenants already added keep the choice they had. */
    public synchronized boolean change(String policy) {
        if (!DueDateService.FULL.equals(policy) && !DueDateService.PRORATED.equals(policy)) {
            throw new IllegalArgumentException("Choose full or prorated rent for the first month");
        }

        PgRentRule rule = currentRule();
        String old = rule.getFirstMonthPolicy();
        if (old.equals(policy)) {
            return false;
        }

        Pg pg = pgService.current();
        tx.executeWithoutResult(status -> {
            // tenants added earlier, whose first rent has not been created yet, keep the OLD choice
            int kept = 0;
            for (Tenant tenant : tenantRepository.findByRoomPgIdAndLeaveDateIsNull(pg.getId())) {
                boolean noOwnChoice = tenant.getFirstMonthPolicy() == null || tenant.getFirstMonthPolicy().isBlank();
                if (noOwnChoice && rentDueRepository.findByTenantId(tenant.getId()).isEmpty()) {
                    tenant.setFirstMonthPolicy(old);
                    tenantRepository.save(tenant);
                    kept++;
                }
            }

            rule.setFirstMonthPolicy(policy);
            ruleRepository.save(rule);

            audit.record(AuditAction.RENT_SETTINGS_CHANGED, pg, rule.getId(),
                    "The default for the first month's rent was changed from " + label(old) + " to " + label(policy)
                            + (kept > 0 ? ". " + kept + " tenant(s) added earlier kept the old choice" : ""),
                    AuditValues.of("First month rent", label(old)),
                    AuditValues.of("First month rent", label(policy)));
        });
        return true;
    }

    private String label(String policy) {
        return DueDateService.PRORATED.equals(policy) ? "prorated" : "full month";
    }
}