package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
public class TenantService {

    private final TenantRepository tenantRepository;
    private final RoomRepository roomRepository;
    private final RentDueRepository rentDueRepository;
    private final PaymentRepository paymentRepository;

    public TenantService(TenantRepository tenantRepository,
                         RoomRepository roomRepository,
                         RentDueRepository rentDueRepository,
                         PaymentRepository paymentRepository) {
        this.tenantRepository = tenantRepository;
        this.roomRepository = roomRepository;
        this.rentDueRepository = rentDueRepository;
        this.paymentRepository = paymentRepository;
    }

    public List<Tenant> getCurrentTenants() {
        return tenantRepository.findByLeaveDateIsNull();
    }

    public List<Tenant> getPastTenants() {
        return tenantRepository.findByLeaveDateIsNotNullOrderByLeaveDateDesc();
    }

    public Tenant getTenant(Long id) {
        return tenantRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
    }

    public void addTenant(Tenant tenant, Long roomId, String rentType) {
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Room not found"));

        if (!room.isActive()) {
            throw new IllegalStateException("Room " + room.getRoomNumber() + " is not available");
        }

        long occupied = tenantRepository.countByRoomIdAndLeaveDateIsNull(roomId);
        if (occupied >= room.getCapacity()) {
            throw new IllegalStateException("Room " + room.getRoomNumber() + " is full");
        }

        tenant.setRoom(room);

        if ("SAME".equals(rentType)) {
            tenant.setMonthlyRent(room.getRentPerBed());
        } else if (tenant.getMonthlyRent() == null) {
            throw new IllegalArgumentException("Enter the custom rent amount");
        }

        if (tenant.getJoinDate() == null) {
            tenant.setJoinDate(LocalDate.now());
        }

        LocalDate today = LocalDate.now();
        if (tenant.getJoinDate().isBefore(today.minusYears(5))
                || tenant.getJoinDate().isAfter(today.plusMonths(1))) {
            throw new IllegalArgumentException(
                    "Join date looks wrong. Check the year (allowed: last 5 years up to 1 month ahead)");
        }

        if (tenant.getRentDueDay() == null) {
            tenant.setRentDueDay(Math.min(tenant.getJoinDate().getDayOfMonth(), 28));
        }

        tenantRepository.save(tenant);
    }

    @Transactional
    public void updateTenant(Long id, String name, String phone, String guardianName, String guardianPhone,
                             String idProofNumber, BigDecimal monthlyRent, Integer rentDueDay,
                             BigDecimal depositAmount, boolean applyToUnpaid) {
        Tenant tenant = getTenant(id);

        if (tenant.getLeaveDate() != null) {
            throw new IllegalStateException("This tenant has moved out and cannot be edited");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Enter the tenant's name");
        }
        if (phone == null || phone.replaceAll("\\D", "").length() < 10) {
            throw new IllegalArgumentException("Enter a valid phone number (at least 10 digits)");
        }
        if (monthlyRent == null || monthlyRent.signum() <= 0) {
            throw new IllegalArgumentException("Enter a rent greater than 0");
        }
        if (rentDueDay == null || rentDueDay < 1 || rentDueDay > 28) {
            throw new IllegalArgumentException("Due day must be between 1 and 28");
        }
        if (depositAmount != null && depositAmount.signum() < 0) {
            throw new IllegalArgumentException("Deposit cannot be negative");
        }

        boolean rentChanged = tenant.getMonthlyRent() == null
                || tenant.getMonthlyRent().compareTo(monthlyRent) != 0;

        tenant.setName(name.trim());
        tenant.setPhone(phone.trim());
        tenant.setGuardianName(guardianName == null || guardianName.isBlank() ? null : guardianName.trim());
        tenant.setGuardianPhone(guardianPhone == null || guardianPhone.isBlank() ? null : guardianPhone.trim());
        tenant.setIdProofNumber(idProofNumber == null || idProofNumber.isBlank() ? null : idProofNumber.trim());
        tenant.setMonthlyRent(monthlyRent);
        tenant.setRentDueDay(rentDueDay);
        tenant.setDepositAmount(depositAmount);
        tenantRepository.save(tenant);

        if (rentChanged && applyToUnpaid) {
            for (RentDue due : rentDueRepository.findByTenantId(id)) {
                if (paymentRepository.sumByRentDueId(due.getId()) == null) {
                    due.setAmountDue(monthlyRent);
                    rentDueRepository.save(due);
                }
            }
        }
    }

    @Transactional
    public BigDecimal moveOut(Long id, LocalDate leaveDate, BigDecimal deduction,
                              String reason, LocalDate refundDate) {
        Tenant tenant = getTenant(id);

        if (tenant.getLeaveDate() != null) {
            throw new IllegalStateException("This tenant has already moved out");
        }

        LocalDate today = LocalDate.now();
        if (leaveDate == null) {
            leaveDate = today;
        }
        if (leaveDate.isAfter(today)) {
            throw new IllegalArgumentException("Leave date cannot be in the future");
        }
        if (tenant.getJoinDate() != null && leaveDate.isBefore(tenant.getJoinDate())) {
            throw new IllegalArgumentException("Leave date cannot be before the join date");
        }

        BigDecimal deposit = tenant.getDepositAmount() == null ? BigDecimal.ZERO : tenant.getDepositAmount();
        if (deduction == null) {
            deduction = BigDecimal.ZERO;
        }
        if (deduction.signum() < 0 || deduction.compareTo(deposit) > 0) {
            throw new IllegalArgumentException("Deduction must be between 0 and the deposit Rs " + deposit);
        }

        BigDecimal refund = deposit.subtract(deduction);

        tenant.setLeaveDate(leaveDate);
        tenant.setDepositDeduction(deduction);
        tenant.setDeductionReason(reason == null || reason.isBlank() ? null : reason.trim());
        tenant.setRefundAmount(refund);
        tenant.setRefundDate(refundDate == null ? today : refundDate);
        tenantRepository.save(tenant);

        return refund;
    }
}