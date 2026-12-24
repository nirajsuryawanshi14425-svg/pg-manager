package com.pgmangement1.pg_manager.security;

public enum Permission {

    VIEW_ROOMS("View rooms", true),
    MANAGE_ROOMS("Add, edit and delete rooms", true),
    VIEW_TENANTS("View tenants and their profiles", true),
    MANAGE_TENANTS("Add, edit and move out tenants", true),
    VIEW_RENT("View the dashboard, rent, payments and receipts", true),
    RECORD_PAYMENT("Record rent payments", true),
    CORRECT_PAYMENT("Correct or delete payments and rent records", true),
    EXPORT_DATA("Export data to Excel", true),
    MANAGE_RENT_SETTINGS("Change the rent due day settings", true),
    MANAGE_PG("Edit the PG name, address and phone", true),
    VIEW_ACTIVITY("View the activity log", true),

    // these can never be given to anyone except the Main Owner
    MANAGE_USERS("Manage users, roles and permissions", false),
    MANAGE_BACKUP("Backups", false),
    CREATE_PG("Add new PGs", false);

    private final String label;
    private final boolean grantable;

    Permission(String label, boolean grantable) {
        this.label = label;
        this.grantable = grantable;
    }

    public String getLabel() {
        return label;
    }

    public boolean isGrantable() {
        return grantable;
    }

    public String getCode() {
        return name();
    }
}