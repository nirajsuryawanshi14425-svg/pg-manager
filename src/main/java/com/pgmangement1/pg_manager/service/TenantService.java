package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.audit.AuditSnapshots;
import com.pgmangement1.pg_manager.audit.AuditValues;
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
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class TenantService {

    // false: only people who live in a PG now are checked for duplicates.
    // true:  past tenants are checked as well.
    private static final boolean CHECK_PAST_TENANTS = false;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final TenantRepository tenantRepository;
    private final RoomRepository roomRepository;
    private final RentDueRepository rentDueRepository;
    private final PaymentRepository paymentRepository;
    private final PgService pgService;
    private final DueDateService dueDateService;
    private final AuditLogService audit;
    private final TransactionTemplate tx;

    public TenantService(TenantRepository tenantRepository,
                         RoomRepository roomRepository,
                         RentDueRepository rentDueRepository,
                         PaymentRepository paymentRepository,
                         PgService pgService,
                         DueDateService dueDateService,
                         AuditLogService audit,
                         TransactionTemplate tx) {
        this.tenantRepository = tenantRepository;
        this.roomRepository = roomRepository;
        this.rentDueRepository = rentDueRepository;
        this.paymentRepository = paymentRepository;
        this.pgService = pgService;
        this.dueDateService = dueDateService;
        this.audit = audit;
        this.tx = tx;
    }

    public List<Tenant> getCurrentTenants() {
        return tenantRepository.findByRoomPgIdAndLeaveDateIsNull(pgService.currentId());
    }

    public List<Tenant> getPastTenants() {
        return tenantRepository.findByRoomPgIdAndLeaveDateIsNotNullOrderByLeaveDateDesc(pgService.currentId());
    }

    public Tenant getTenant(Long id) {
        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        pgService.check(tenant.getRoom().getPg());
        return tenant;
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
        pgService.check(room.getPg());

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

        // the first-month choice is copied now, so a later change of the PG default does not touch this tenant
        String policy = cleanPolicy(tenant.getFirstMonthPolicy());
        if (policy == null) {
            policy = dueDateService.currentPolicy(room.getPg().getId());
        }

        // a form can only supply these basic details: nothing else is trusted from the request
        tenant.setId(null);
        tenant.setLeaveDate(null);
        tenant.setDepositDeduction(null);
        tenant.setDeductionReason(null);
        tenant.setRefundAmount(null);
        tenant.setRefundDate(null);

        tenant.setName(fullName);
        tenant.setPhone(mobile);
        tenant.setGuardianName(blankToNull(tenant.getGuardianName()));
        tenant.setGuardianPhone(cleanGuardianPhone(tenant.getGuardianPhone()));
        tenant.setIdProofNumber(blankToNull(tenant.getIdProofNumber()));
        tenant.setRoom(room);
        tenant.setMonthlyRent(rent);
        tenant.setJoinDate(joinDate);
        tenant.setFirstMonthPolicy(policy);

        // the tenant and the log entries are saved together
        tx.executeWithoutResult(status -> {
            Tenant saved = tenantRepository.save(tenant);
            audit.record(AuditAction.TENANT_ADDED, room.getPg(), saved.getId(),
                    saved.getName() + " was added",
                    null, AuditSnapshots.tenant(saved));
            audit.record(AuditAction.TENANT_ASSIGNED, room.getPg(), saved.getId(),
                    saved.getName() + " was assigned to Room " + room.getRoomNumber(),
                    null, AuditValues.of("Room", room.getRoomNumber()));
        });
    }

    @Transactional
    public synchronized void updateTenant(Long id, String name, String phone, String guardianName,
                                          String guardianPhone, String idProofNumber, BigDecimal monthlyRent,
                                          BigDecimal depositAmount, boolean applyToUnpaid) {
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
        if (depositAmount != null && depositAmount.signum() < 0) {
            throw new IllegalArgumentException("Deposit cannot be negative");
        }

        checkDuplicates(id, fullName, mobile);

        Map<String, String> before = AuditSnapshots.tenant(tenant);
        boolean rentChanged = tenant.getMonthlyRent() == null
                || tenant.getMonthlyRent().compareTo(monthlyRent) != 0;

        tenant.setName(fullName);
        tenant.setPhone(mobile);
        tenant.setGuardianName(blankToNull(guardianName));
        tenant.setGuardianPhone(cleanGuardianPhone(guardianPhone));
        tenant.setIdProofNumber(blankToNull(idProofNumber));
        tenant.setMonthlyRent(monthlyRent);
        tenant.setDepositAmount(depositAmount);
        tenantRepository.save(tenant);

        AuditValues.Diff diff = AuditValues.diff(before, AuditSnapshots.tenant(tenant));
        if (!diff.isEmpty()) {
            audit.record(AuditAction.TENANT_UPDATED, tenant.getRoom().getPg(), tenant.getId(),
                    tenant.getName() + " was updated", diff.before(), diff.after());
        }

        if (rentChanged && applyToUnpaid) {
            for (RentDue due : rentDueRepository.findByTenantId(id)) {
                if (paymentRepository.sumByRentDueId(due.getId()) == null) {
                    Map<String, String> dueBefore = AuditSnapshots.rentDue(due);
                    due.setAmountDue(monthlyRent);
                    rentDueRepository.save(due);

                    AuditValues.Diff dueDiff = AuditValues.diff(dueBefore, AuditSnapshots.rentDue(due));
                    if (!dueDiff.isEmpty()) {
                        audit.record(AuditAction.RENT_MODIFIED, tenant.getRoom().getPg(), due.getId(),
                                "Rent for " + due.getRentMonth().format(MONTH) + " of " + tenant.getName()
                                        + " was changed to the new tenant rent",
                                dueDiff.before(), dueDiff.after());
                    }
                }
            }
        }
    }

    /** Moves a living tenant to another room of the same PG. The tenant keeps their own rent. */
    @Transactional
    public synchronized void transferTenant(Long tenantId, Long newRoomId) {
        Tenant tenant = getTenant(tenantId);
        if (tenant.getLeaveDate() != null) {
            throw new IllegalStateException("This tenant has moved out");
        }

        Room target = roomRepository.findById(newRoomId)
                .orElseThrow(() -> new IllegalArgumentException("Room not found"));
        pgService.check(target.getPg());

        Room old = tenant.getRoom();
        if (old.getId().equals(target.getId())) {
            throw new IllegalArgumentException(tenant.getName() + " is already in Room " + old.getRoomNumber());
        }
        if (!target.isActive()) {
            throw new IllegalStateException("Room " + target.getRoomNumber() + " is not available");
        }
        if (tenantRepository.countByRoomIdAndLeaveDateIsNull(target.getId()) >= target.getCapacity()) {
            throw new IllegalStateException("Room " + target.getRoomNumber() + " is full");
        }

        tenant.setRoom(target);
        tenantRepository.save(tenant);

        audit.record(AuditAction.TENANT_TRANSFERRED, target.getPg(), tenant.getId(),
                tenant.getName() + " was moved from Room " + old.getRoomNumber() + " to Room " + target.getRoomNumber(),
                AuditValues.of("Room", old.getRoomNumber()),
                AuditValues.of("Room", target.getRoomNumber()));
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
        Map<String, String> before = AuditSnapshots.tenant(tenant);

        tenant.setLeaveDate(leaveDate);
        tenant.setDepositDeduction(deduction);
        tenant.setDeductionReason(reason == null || reason.isBlank() ? null : reason.trim());
        tenant.setRefundAmount(refund);
        tenant.setRefundDate(refundDate == null ? today : refundDate);
        tenantRepository.save(tenant);

        AuditValues.Diff diff = AuditValues.diff(before, AuditSnapshots.tenant(tenant));
        audit.record(AuditAction.TENANT_MOVED_OUT, tenant.getRoom().getPg(), tenant.getId(),
                tenant.getName() + " moved out of Room " + tenant.getRoom().getRoomNumber()
                        + " on " + leaveDate.format(DATE) + ". Deposit refunded: Rs " + AuditValues.s(refund),
                diff.before(), diff.after(), tenant.getDeductionReason());

        return refund;
    }

    // ---------- validation helpers ----------

    private String cleanPolicy(String policy) {
        if (policy == null || policy.isBlank()) {
            return null;
        }
        String value = policy.trim().toUpperCase(Locale.ROOT);
        if (!DueDateService.FULL.equals(value) && !DueDateService.PRORATED.equals(value)) {
            throw new IllegalArgumentException("Choose full or prorated rent for the first month");
        }
        return value;
    }

    // ---------- duplicate checks (selected PG only) ----------

    // Only the PG being worked in is compared: the same person may live in two PGs, and nothing
    // about another PG (names, rooms, numbers) may ever appear in a message.
    void checkDuplicates(Long excludeId, String fullName, String mobile) {
        Long pgId = pgService.currentId();
        List<Tenant> inThisPg = CHECK_PAST_TENANTS
                ? tenantRepository.findByRoomPgId(pgId)
                : tenantRepository.findByRoomPgIdAndLeaveDateIsNull(pgId);
        List<Tenant> others = inThisPg.stream()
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

    private String phoneKey(String phone) {
        String mobile = Phones.mobile10(phone);
        if (mobile != null) {
            return mobile;
        }
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }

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
