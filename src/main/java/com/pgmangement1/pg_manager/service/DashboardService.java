package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.DashboardData;
import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.dto.TenantRentView;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class DashboardService {

    private final RoomRepository roomRepository;
    private final TenantRepository tenantRepository;
    private final PaymentRepository paymentRepository;
    private final RentDueRepository rentDueRepository;
    private final RentService rentService;
    private final TenantRentService tenantRentService;
    private final DueDateService dueDateService;
    private final PgService pgService;

    public DashboardService(RoomRepository roomRepository,
                            TenantRepository tenantRepository,
                            PaymentRepository paymentRepository,
                            RentDueRepository rentDueRepository,
                            RentService rentService,
                            TenantRentService tenantRentService,
                            DueDateService dueDateService,
                            PgService pgService) {
        this.roomRepository = roomRepository;
        this.tenantRepository = tenantRepository;
        this.paymentRepository = paymentRepository;
        this.rentDueRepository = rentDueRepository;
        this.rentService = rentService;
        this.tenantRentService = tenantRentService;
        this.dueDateService = dueDateService;
        this.pgService = pgService;
    }

    /** Everything for the dashboard. The selected month only changes the "rent due in ..." figures. */
    public DashboardData build(YearMonth selected) {
        rentService.generateDues();

        Long pgId = pgService.currentId();
        LocalDate today = LocalDate.now();
        YearMonth thisMonth = YearMonth.from(today);

        DashboardData d = new DashboardData();

        // ---------- rooms and beds (rooms under repair are not counted as beds) ----------
        List<Room> rooms = roomRepository.findByPgIdOrderByRoomNumberAsc(pgId);
        d.setTotalRooms(rooms.size());
        d.setRoomsUnderRepair(rooms.stream().filter(r -> !r.isActive()).count());

        // current tenants of every room in one query (was: one count query per room)
        Map<Long, Long> tenantsPerRoom = new HashMap<>();
        for (Object[] row : tenantRepository.countCurrentPerRoom(pgId)) {
            tenantsPerRoom.put((Long) row[0], (Long) row[1]);
        }
        int totalBeds = 0;
        long occupiedBeds = 0;
        for (Room room : rooms) {
            if (room.isActive()) {
                totalBeds += room.getCapacity();
                occupiedBeds += tenantsPerRoom.getOrDefault(room.getId(), 0L);
            }
        }
        d.setTotalBeds(totalBeds);
        d.setOccupiedBeds(occupiedBeds);
        d.setVacantBeds((int) Math.max(totalBeds - occupiedBeds, 0));
        d.setOccupancyPercent(totalBeds == 0 ? 0 : (int) Math.min(100, occupiedBeds * 100 / totalBeds));
        d.setCurrentTenants((int) tenantRepository.countByRoomPgIdAndLeaveDateIsNull(pgId));

        // ---------- money received this calendar month ----------
        d.setCollectedThisMonth(nz(paymentRepository.sumPaidBetween(
                thisMonth.atDay(1), thisMonth.atEndOfMonth(), pgId)));

        // ---------- the month chosen with the selector ----------
        fillSelectedMonth(d, selected, thisMonth, pgId);

        // ---------- pending, overdue and upcoming (grouped by tenant) ----------
        List<DueView> views = rentService.getPendingViews();
        List<TenantRentView> allGroups = tenantRentService.groupAll(views);
        List<TenantRentView> overdueGroups = tenantRentService.groupOverdue(views);

        d.setTotalPending(sum(allGroups));
        d.setPendingTenants(allGroups.size());
        d.setOverdueAmount(sum(overdueGroups));
        d.setOverdueTenants(overdueGroups.size());
        d.setOverdueGroupCount(overdueGroups.size());
        d.setOverdueGroups(overdueGroups.stream().limit(5).toList());

        List<DueView> upcoming = new ArrayList<>();
        LocalDate limit = today.plusDays(7);
        for (DueView v : views) {
            if (!"OVERDUE".equals(v.getStatus()) && !v.getDue().getDueDate().isAfter(limit)) {
                upcoming.add(v);
            }
        }
        d.setUpcomingCount(upcoming.size());
        d.setUpcomingList(upcoming.stream().limit(8).toList());
        return d;
    }

    /**
     * Rent whose DUE DATE falls in the selected month: how much, how much is paid, how much is left.
     * For a month whose rent has not been created yet (a future month), the amount is worked out from the
     * tenants' joining dates, so the figure is a forecast. Nothing is created or changed.
     */
    private void fillSelectedMonth(DashboardData d, YearMonth selected, YearMonth thisMonth, Long pgId) {
        LocalDate start = selected.atDay(1);
        LocalDate end = selected.atEndOfMonth();

        BigDecimal due = nz(rentDueRepository.sumAmountDueDueBetween(start, end, pgId));
        BigDecimal collected = nz(paymentRepository.sumForDueDateBetween(start, end, pgId));
        boolean forecast = false;

        // rent that falls due in this month but has no record yet: the rent of the month before it
        YearMonth rentMonth = selected.minusMonths(1);
        LocalDate rentMonthDay = rentMonth.atDay(1);
        DueDateService.PolicyBook policies = dueDateService.policies();

        // tenants who already have this month's rent, found in one query (was: one query per tenant)
        Set<Long> haveRent = new HashSet<>(rentDueRepository.tenantIdsWithRentForMonth(rentMonthDay, pgId));
        for (Tenant tenant : tenantRepository.findByRoomPgIdAndLeaveDateIsNull(pgId)) {
            if (tenant.getJoinDate() == null || tenant.getMonthlyRent() == null) {
                continue;
            }
            if (YearMonth.from(tenant.getJoinDate()).isAfter(rentMonth)) {
                continue;
            }
            if (haveRent.contains(tenant.getId())) {
                continue;
            }
            due = due.add(policies.amount(tenant, rentMonth));
            forecast = true;
        }

        BigDecimal remaining = due.subtract(collected).max(BigDecimal.ZERO);
        int percent = 0;
        if (due.signum() > 0) {
            percent = collected.multiply(BigDecimal.valueOf(100))
                    .divide(due, 0, RoundingMode.DOWN)
                    .min(BigDecimal.valueOf(100))
                    .intValue();
        }

        d.setSelectedMonth(start);
        d.setMonthValue(selected.toString());
        d.setPrevMonthValue(selected.minusMonths(1).toString());
        d.setNextMonthValue(selected.plusMonths(1).toString());
        d.setCurrentMonthSelected(selected.equals(thisMonth));
        d.setForecast(forecast);
        d.setMonthDue(due);
        d.setMonthCollected(collected);
        d.setMonthRemaining(remaining);
        d.setMonthPercent(percent);
    }

    private BigDecimal sum(List<TenantRentView> groups) {
        return groups.stream().map(TenantRentView::getTotalOutstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}