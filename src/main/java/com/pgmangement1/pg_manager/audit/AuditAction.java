package com.pgmangement1.pg_manager.audit;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public enum AuditAction {

    TENANT_ADDED("Tenant added", "TENANTS"),
    TENANT_UPDATED("Tenant updated", "TENANTS"),
    TENANT_MOVED_OUT("Tenant moved out (deactivated)", "TENANTS"),
    TENANT_ASSIGNED("Tenant assigned to a room", "TENANTS"),
    TENANT_TRANSFERRED("Tenant transferred to another room", "TENANTS"),
    TENANT_JOINING_DATE_CORRECTED("Tenant joining date corrected", "TENANTS"),
    WELCOME_MESSAGE_PREPARED("Welcome message prepared", "TENANTS"),
    WELCOME_MESSAGE_UPDATED("Welcome message status changed", "TENANTS"),
    TENANT_CONFIRMATION_CHANGED("Tenant confirmation status changed", "TENANTS"),

    ROOM_ADDED("Room added", "ROOMS"),
    ROOM_UPDATED("Room updated", "ROOMS"),
    ROOM_DEACTIVATED("Room deactivated", "ROOMS"),
    ROOM_ACTIVATED("Room activated", "ROOMS"),
    ROOM_DELETED("Room deleted", "ROOMS"),

    RENT_GENERATED("Rent generated", "RENT"),
    RENT_MODIFIED("Rent modified", "RENT"),

    PAYMENT_ADDED("Payment added", "PAYMENTS"),
    PAYMENT_UPDATED("Payment updated", "PAYMENTS"),
    PAYMENT_DELETED("Payment deleted", "PAYMENTS"),

    EXPENSE_ADDED("Expense added", "EXPENSES"),
    EXPENSE_UPDATED("Expense updated", "EXPENSES"),

    PG_CREATED("PG created", "PG"),
    PG_UPDATED("PG updated", "PG"),
    RENT_SETTINGS_CHANGED("Rent settings changed", "SETTINGS"),

    USER_CREATED("Owner or staff account created", "USERS"),
    MEMBER_ADDED("Person added to a PG", "USERS"),
    USER_ACTIVATED("Invitation accepted", "USERS"),
    MEMBER_ROLE_CHANGED("Role changed", "USERS"),
    MEMBER_REMOVED("Person removed from a PG", "USERS"),
    PASSWORD_LINK_CREATED("Password link created", "USERS"),
    OWNER_PASSWORD_RESET("Main Owner password reset", "USERS"),

    PERMISSIONS_CHANGED("Permissions changed", "PERMISSIONS");

    private final String label;
    private final String module;

    AuditAction(String label, String module) {
        this.label = label;
        this.module = module;
    }

    public String getLabel() {
        return label;
    }

    public String getModule() {
        return module;
    }

    public String getCode() {
        return name();
    }

    public static List<String> modules() {
        Set<String> modules = new LinkedHashSet<>();
        for (AuditAction action : values()) {
            modules.add(action.module);
        }
        return new ArrayList<>(modules);
    }
}