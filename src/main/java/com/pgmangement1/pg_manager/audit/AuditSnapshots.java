package com.pgmangement1.pg_manager.audit;

import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.entity.Tenant;

import java.util.Map;

/** The fields of each record that are worth keeping in the log. Take one before and one after a change. */
public final class AuditSnapshots {

    private AuditSnapshots() {
    }

    public static Map<String, String> tenant(Tenant t) {
        return AuditValues.of(
                "Name", t.getName(),
                "Mobile", t.getPhone(),
                "Room", t.getRoom() == null ? null : t.getRoom().getRoomNumber(),
                "Monthly rent", t.getMonthlyRent(),
                "Deposit", t.getDepositAmount(),
                "Joined", t.getJoinDate(),
                "Left", t.getLeaveDate(),
                "First month rent", t.getFirstMonthPolicy(),
                "Guardian", t.getGuardianName(),
                "Guardian mobile", t.getGuardianPhone(),
                "ID proof", t.getIdProofNumber(),
                "Deposit kept", t.getDepositDeduction(),
                "Deduction reason", t.getDeductionReason(),
                "Deposit refunded", t.getRefundAmount());
    }

    public static Map<String, String> room(Room r) {
        return AuditValues.of(
                "Room number", r.getRoomNumber(),
                "Beds", r.getCapacity(),
                "Rent per bed", r.getRentPerBed(),
                "Available", r.isActive() ? "yes" : "no (under repair)");
    }

    public static Map<String, String> rentDue(RentDue d) {
        return AuditValues.of(
                "Tenant", d.getTenant().getName(),
                "Rent month", d.getRentMonth().toString().substring(0, 7),
                "Due date", d.getDueDate(),
                "Amount", d.getAmountDue());
    }

    public static Map<String, String> payment(Payment p) {
        return AuditValues.of(
                "Tenant", p.getRentDue().getTenant().getName(),
                "Rent month", p.getRentDue().getRentMonth().toString().substring(0, 7),
                "Amount", p.getAmount(),
                "Date", p.getPaidDate(),
                "Mode", p.getPaymentMode(),
                "Reference", p.getReferenceNo());
    }

    public static Map<String, String> pg(Pg p) {
        return AuditValues.of(
                "Name", p.getName(),
                "Address", p.getAddress(),
                "Phone", p.getPhone());
    }
}