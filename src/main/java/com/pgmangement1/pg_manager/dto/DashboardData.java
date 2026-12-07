package com.pgmangement1.pg_manager.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class DashboardData {


    private int totalRooms;
    private long roomsUnderRepair;
    private int currentTenants;

    private int totalBeds;
    private long occupiedBeds;
    private int vacantBeds;
    private int occupancyPercent;

    private BigDecimal collectedThisMonth;
    private BigDecimal expectedThisMonth;
    private BigDecimal paidForThisMonth;
    private int progressPercent;

    private BigDecimal totalPending;
    private BigDecimal overdueAmount;
    private int pendingTenants;
    private int overdueTenants;

    private int overdueCount;
    private int upcomingCount;
    private List<DueView> overdueList;
    private List<DueView> upcomingList;
}
