package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.config.Phones;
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
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

@Service
public class TenantService {

    // false: only people who live in the PG now are checked for duplicates.
    // true:  past tenants are checked as well.
    private static final boolean CHECK_PAST_TENANTS = false;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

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

    public synchronized void addTenant(Tenant tenant, Long roomId, String rentType) {
        String fullName = cleanName(tenant.getName());
        if (fullName.isEmpty()) {
            throw new IllegalArgumentException("Enter the tenant's full name");
        }
        String mobile = Phones.mobile10(tenant.getPhone());
        if (mobile == null) {
            throw new IllegalArgumentException("Enter a valid 10-digit mobile number");
        }

        // duplicates are checked before anything else is saved
        checkDuplicates(null, fullName, mobile);

        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Room not found"));

        if (!room.isActive()) {
            throw new IllegalStateException("Room " + room.getRoomNumber() + " is not available");
        }
        long occupied = tenantRepository.countByRoomIdAndLeaveDateIsNull(roomId);
        if (occupied >= room.getCapacity()) {
            throw new IllegalStateException("Room " + room.getRoomNumber() + " is full");
        }

        BigDecimal rent;
        if ("SAME".equals(rentType)) {
            rent = room.getRentPerBed();
        } else {
            rent = tenant.getMonthlyRent();
            if (rent == null || rent.signum() <= 0) {
                throw new IllegalArgumentException("Enter the custom rent amount");
            }
        }

        LocalDate today = LocalDate.now();
        LocalDate joinDate = tenant.getJoinDate() == null ? today : tenant.getJoinDate();
        if (joinDate.isBefore(today.minusYears(5)) || joinDate.isAfter(today.plusMonths(1))) {
            throw new IllegalArgumentException(
                    "Join date looks wrong. Check the year (allowed: last 5 years up to 1 month ahead)");
        }

        Integer dueDay = tenant.getRentDueDay();
        if (dueDay == null) {
            dueDay = Math.min(joinDate.getDayOfMonth(), 28);
        } else if (dueDay < 1 || dueDay > 28) {
            throw new IllegalArgumentException("Due day must be between 1 and 28");
        }

        tenant.setName(fullName);
        tenant.setPhone(mobile);
        tenant.setGuardianName(blankToNull(tenant.getGuardianName()));
        tenant.setGuardianPhone(cleanGuardianPhone(tenant.getGuardianPhone()));
        tenant.setIdProofNumber(blankToNull(tenant.getIdProofNumber()));
        tenant.setRoom(room);
        tenant.setMonthlyRent(rent);
        tenant.setJoinDate(joinDate);
        tenant.setRentDueDay(dueDay);
        tenantRepository.save(tenant);
    }

    @Transactional
    public synchronized void updateTenant(Long id, String name, String phone, String guardianName,
                                          String guardianPhone, String idProofNumber, BigDecimal monthlyRent,
                                          Integer rentDueDay, BigDecimal depositAmount, boolean applyToUnpaid) {
        Tenant tenant = getTenant(id);

        if (tenant.getLeaveDate() != null) {
            throw new IllegalStateException("This tenant has moved out and cannot be edited");
        }

        String fullName = cleanName(name);
        if (fullName.isEmpty()) {
            throw new IllegalArgumentException("Enter the tenant's full name");
        }
        String mobile = Phones.mobile10(phone);
        if (mobile == null) {
            throw new IllegalArgumentException("Enter a valid 10-digit mobile number");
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

        checkDuplicates(id, fullName, mobile);

        boolean rentChanged = tenant.getMonthlyRent() == null
                || tenant.getMonthlyRent().compareTo(monthlyRent) != 0;

        tenant.setName(fullName);
        tenant.setPhone(mobile);
        tenant.setGuardianName(blankToNull(guardianName));
        tenant.setGuardianPhone(cleanGuardianPhone(guardianPhone));
        tenant.setIdProofNumber(blankToNull(idProofNumber));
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

    // ---------- duplicate checks ----------

    private void checkDuplicates(Long excludeId, String fullName, String mobile) {
        List<Tenant> others = tenantRepository.findAll().stream()
                .filter(t -> excludeId == null || !excludeId.equals(t.getId()))
                .filter(t -> CHECK_PAST_TENANTS || t.getLeaveDate() == null)
                .toList();

        for (Tenant other : others) {
            String key = phoneKey(other.getPhone());
            if (!key.isEmpty() && key.equals(mobile)) {
                throw new IllegalStateException("Mobile number " + mobile + " is already registered to "
                        + other.getName() + " (" + describe(other) + "). Each tenant needs a different mobile number.");
            }
        }

        String wanted = nameKey(fullName);
        for (Tenant other : others) {
            if (nameKey(other.getName()).equals(wanted)) {
                throw new IllegalStateException("A tenant named " + other.getName() + " is already registered ("
                        + describe(other) + ", mobile " + other.getPhone() + "). If this is a different person, "
                        + "add the surname or a middle name so they can be told apart.");
            }
        }
    }

    /** Mobile compared as 10 digits; if an old record has an odd number, its digits are compared. */
    private String phoneKey(String phone) {
        String mobile = Phones.mobile10(phone);
        if (mobile != null) {
            return mobile;
        }
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }

    /** Name compared without capitals and without extra spaces. */
    private String nameKey(String name) {
        return cleanName(name).toLowerCase(Locale.ROOT);
    }

    private String describe(Tenant other) {
        String room = other.getRoom() == null ? "no room" : "Room " + other.getRoom().getRoomNumber();
        if (other.getLeaveDate() == null) {
            return room + ", current tenant";
        }
        return room + ", moved out on " + other.getLeaveDate().format(DATE);
    }

    private String cleanName(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ");
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String cleanGuardianPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String mobile = Phones.mobile10(phone);
        return mobile != null ? mobile : phone.trim();
    }
}