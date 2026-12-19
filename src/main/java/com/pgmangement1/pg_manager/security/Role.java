package com.pgmangement1.pg_manager.security;

import java.util.EnumSet;
import java.util.Set;

public enum Role {

    MAIN_OWNER("Main Owner"),
    ADMIN("Admin"),
    MANAGER("Manager"),
    ACCOUNTANT("Accountant"),
    VIEWER("Viewer");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public String getCode() {
        return name();
    }

    /** The Main Owner role is never handed out through the invite screen. */
    public boolean isAssignable() {
        return this != MAIN_OWNER;
    }

    /** What a role may do until the Main Owner changes it on the Permissions page. */
    public Set<Permission> defaults() {
        return switch (this) {
            case MAIN_OWNER -> EnumSet.allOf(Permission.class);
            case ADMIN -> EnumSet.of(Permission.VIEW_ROOMS, Permission.MANAGE_ROOMS, Permission.VIEW_TENANTS,
                    Permission.MANAGE_TENANTS, Permission.VIEW_RENT, Permission.RECORD_PAYMENT,
                    Permission.CORRECT_PAYMENT, Permission.EXPORT_DATA, Permission.MANAGE_RENT_SETTINGS,
                    Permission.MANAGE_PG, Permission.VIEW_ACTIVITY);
            case MANAGER -> EnumSet.of(Permission.VIEW_ROOMS, Permission.MANAGE_ROOMS, Permission.VIEW_TENANTS,
                    Permission.MANAGE_TENANTS, Permission.VIEW_RENT, Permission.RECORD_PAYMENT);
            case ACCOUNTANT -> EnumSet.of(Permission.VIEW_ROOMS, Permission.VIEW_TENANTS, Permission.VIEW_RENT,
                    Permission.RECORD_PAYMENT, Permission.CORRECT_PAYMENT, Permission.EXPORT_DATA);
            case VIEWER -> EnumSet.of(Permission.VIEW_ROOMS, Permission.VIEW_TENANTS, Permission.VIEW_RENT);
        };
    }
}