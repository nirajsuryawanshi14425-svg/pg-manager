package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.DashboardData;
import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.entity.Room;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class DashboardService {

    private final RoomRepository roomRepository;
    private final TenantRepository tenantRepository;
    private final PaymentRepository paymentRepository;
    private final RentDueRepository rentDueRepository;
    private final RentService rentService;

    public DashboardService(RoomRepository roomRepository,
                            TenantRepository tenantRepository,
                            PaymentRepository paymentRepository,
                            RentDueRepository rentDueRepository,
                            RentService rentService) {
        this.roomRepository = roomRepository;
        this.tenantRepository = tenantRepository;
        this.paymentRepository = paymentRepository;
        this.rentDueRepository = rentDueRepository;
        this.rentService = rentService;
    }

    public DashboardData build() {
        rentService.generateDues();

        LocalDate today = LocalDate.now();
        YearMonth thisMonth = YearMonth.from(today);
        LocalDate monthStart = thisMonth.atDay(1);
        LocalDate monthEnd = thisMonth.atEndOfMonth();

        DashboardData d = new DashboardData();

        // rooms and beds (rooms under repair are not counted as beds)
        List<Room> rooms = roomRepository.findAll();
        d.setTotalRooms(rooms.size());
        d.setRoomsUnderRepair(rooms.stream().filter(r -> !r.isActive()).count());

        int totalBeds = 0;
        long occupiedBeds = 0;
        for (Room room : rooms) {
            if (room.isActive()) {
                totalBeds += room.getCapacity();
                occupiedBeds += tenantRepository.countByRoomIdAndLeaveDateIsNull(room.getId());
            }
        }
        d.setTotalBeds(totalBeds);
        d.setOccupiedBeds(occupiedBeds);
        d.setVacantBeds((int) Math.max(totalBeds - occupiedBeds, 0));
        d.setOccupancyPercent(totalBeds == 0 ? 0 : (int) Math.min(100, occupiedBeds * 100 / totalBeds));
        d.setCurrentTenants(tenantRepository.findByLeaveDateIsNull().size());

        // money for this month
        BigDecimal expected = nz(rentDueRepository.sumAmountDueForMonth(monthStart));
        BigDecimal paidForMonth = nz(paymentRepository.sumForRentMonth(monthStart));
        int progress = 0;
        if (expected.signum() > 0) {
            progress = paidForMonth.multiply(BigDecimal.valueOf(100))
                    .divide(expected, 0, RoundingMode.DOWN)
                    .min(BigDecimal.valueOf(100))
                    .intValue();
        }
        d.setCollectedThisMonth(nz(paymentRepository.sumPaidBetween(monthStart, monthEnd)));
        d.setExpectedThisMonth(expected);
        d.setPaidForThisMonth(paidForMonth);
        d.setProgressPercent(progress);

        // pending, overdue and upcoming
        BigDecimal totalPending = BigDecimal.ZERO;
        BigDecimal overdueAmount = BigDecimal.ZERO;
        Set<Long> pendingTenants = new HashSet<>();
        Set<Long> overdueTenants = new HashSet<>();
        List<DueView> overdue = new ArrayList<>();
        List<DueView> upcoming = new ArrayList<>();
        LocalDate limit = today.plusDays(7);

        for (DueView v : rentService.getPendingViews()) {
            Long tenantId = v.getDue().getTenant().getId();
            totalPending = totalPending.add(v.getPending());
            pendingTenants.add(tenantId);

            if ("OVERDUE".equals(v.getStatus())) {
                overdueAmount = overdueAmount.add(v.getPending());
                overdueTenants.add(tenantId);
                overdue.add(v);
            } else if (!v.getDue().getDueDate().isAfter(limit)) {
                upcoming.add(v);
            }
        }

        d.setTotalPending(totalPending);
        d.setOverdueAmount(overdueAmount);
        d.setPendingTenants(pendingTenants.size());
        d.setOverdueTenants(overdueTenants.size());
        d.setOverdueCount(overdue.size());
        d.setUpcomingCount(upcoming.size());
        d.setOverdueList(overdue.stream().limit(5).toList());
        d.setUpcomingList(upcoming.stream().limit(8).toList());
        return d;
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
