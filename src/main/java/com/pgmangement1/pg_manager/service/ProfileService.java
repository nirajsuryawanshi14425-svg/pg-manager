package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.dto.MonthRow;
import com.pgmangement1.pg_manager.dto.TenantProfile;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
public class ProfileService {

    private final TenantRepository tenantRepository;
    private final RentDueRepository rentDueRepository;
    private final PaymentRepository paymentRepository;
    private final RentService rentService;
    private final PgService pgService;

    public ProfileService(TenantRepository tenantRepository,
                          RentDueRepository rentDueRepository,
                          PaymentRepository paymentRepository,
                          RentService rentService,
                          PgService pgService) {
        this.tenantRepository = tenantRepository;
        this.rentDueRepository = rentDueRepository;
        this.paymentRepository = paymentRepository;
        this.rentService = rentService;
        this.pgService = pgService;
    }

    public TenantProfile build(Long id) {
        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        pgService.check(tenant.getRoom().getPg());

        if (tenant.getLeaveDate() == null) {
            rentService.generateDues();
        }

        LocalDate today = LocalDate.now();
        BigDecimal totalBilled = BigDecimal.ZERO;
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalPending = BigDecimal.ZERO;
        List<MonthRow> months = new ArrayList<>();

        for (RentDue due : rentDueRepository.findByTenantIdOrderByRentMonthDesc(id)) {
            BigDecimal paid = paymentRepository.sumByRentDueId(due.getId());
            if (paid == null) {
                paid = BigDecimal.ZERO;
            }
            BigDecimal pending = due.getAmountDue().subtract(paid).max(BigDecimal.ZERO);

            String status;
            if (pending.signum() == 0) {
                status = "PAID";
            } else if (due.getDueDate().isBefore(today)) {
                status = "OVERDUE";
            } else if (paid.signum() > 0) {
                status = "PARTIAL";
            } else {
                status = "DUE";
            }

            months.add(new MonthRow(due, paid, pending, status));
            totalBilled = totalBilled.add(due.getAmountDue());
            totalPaid = totalPaid.add(paid);
            totalPending = totalPending.add(pending);
        }

        return new TenantProfile(
                tenant,
                months,
                paymentRepository.findByRentDueTenantIdOrderByPaidDateDescIdDesc(id),
                totalBilled,
                totalPaid,
                totalPending,
                Phones.tel(tenant.getPhone()),
                Phones.whatsapp(tenant.getPhone()),
                Phones.tel(tenant.getGuardianPhone()),
                Phones.whatsapp(tenant.getGuardianPhone()));
    }
}