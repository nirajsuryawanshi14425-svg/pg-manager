package com.pgmangement1.pg_manager.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
public class DashboardData {

    // rooms and beds
    private int totalRooms;
    private long roomsUnderRepair;
    private int currentTenants;
    private int totalBeds;
    private long occupiedBeds;
    private int vacantBeds;
    private int occupancyPercent;

    // money right now
    private BigDecimal collectedThisMonth;
    private BigDecimal totalPending;
    private BigDecimal overdueAmount;
    private int pendingTenants;
    private int overdueTenants;

    // the rent of the month chosen with the selector (by due date)
    private LocalDate selectedMonth;
    private String monthValue;
    private String prevMonthValue;
    private String nextMonthValue;
    private boolean currentMonthSelected;
    private boolean forecast;
    private BigDecimal monthDue;
    private BigDecimal monthCollected;
    private BigDecimal monthRemaining;
    private int monthPercent;

    // lists
    private List<TenantRentView> overdueGroups;
    private int overdueGroupCount;
    private List<DueView> upcomingList;
    private int upcomingCount;
}