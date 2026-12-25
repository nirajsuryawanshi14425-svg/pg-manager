package com.pgmangement1.pg_manager.security;

import java.util.List;

public final class PermissionRules {

    /** permission == null means: every signed-in member may use it. */
    public record Rule(String method, String pattern, Permission permission) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("GET", "/", Permission.VIEW_RENT),

            new Rule("GET", "/rooms", Permission.VIEW_ROOMS),
            new Rule("POST", "/rooms", Permission.MANAGE_ROOMS),
            new Rule("GET", "/rooms/{id}/edit", Permission.MANAGE_ROOMS),
            new Rule("POST", "/rooms/{id}/edit", Permission.MANAGE_ROOMS),
            new Rule("POST", "/rooms/{id}/delete", Permission.MANAGE_ROOMS),

            new Rule("GET", "/tenants", Permission.VIEW_TENANTS),
            new Rule("POST", "/tenants", Permission.MANAGE_TENANTS),
            new Rule("GET", "/tenants/{id}", Permission.VIEW_TENANTS),
            new Rule("GET", "/tenants/{id}/edit", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/edit", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/transfer", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/joining-date", Permission.MANAGE_TENANTS),
            new Rule("GET", "/tenants/{id}/welcome", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/welcome/save", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/welcome/open", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/welcome/{messageId}/open", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/welcome/{messageId}/status", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/confirmation", Permission.MANAGE_TENANTS),
            new Rule("GET", "/tenants/{id}/moveout", Permission.MANAGE_TENANTS),
            new Rule("POST", "/tenants/{id}/moveout", Permission.MANAGE_TENANTS),

            new Rule("GET", "/rent", Permission.VIEW_RENT),
            new Rule("POST", "/rent/pay", Permission.RECORD_PAYMENT),
            new Rule("POST", "/rent/pay-tenant", Permission.RECORD_PAYMENT),
            new Rule("POST", "/dues/update", Permission.CORRECT_PAYMENT),
            new Rule("POST", "/payments/update", Permission.CORRECT_PAYMENT),
            new Rule("POST", "/payments/delete", Permission.CORRECT_PAYMENT),
            new Rule("GET", "/receipts/{id}", Permission.VIEW_RENT),
            new Rule("GET", "/receipts/{id}/pdf", Permission.VIEW_RENT),
            new Rule("GET", "/receipts/share", Permission.VIEW_RENT),
            new Rule("GET", "/receipts/tenant/{id}", Permission.VIEW_RENT),

            new Rule("GET", "/export/tenants", Permission.EXPORT_DATA),
            new Rule("GET", "/export/all", Permission.EXPORT_DATA),
            new Rule("GET", "/export/rent", Permission.EXPORT_DATA),
            new Rule("GET", "/export/tenant/{id}", Permission.EXPORT_DATA),

            new Rule("GET", "/settings/rent", Permission.MANAGE_RENT_SETTINGS),
            new Rule("POST", "/settings/rent", Permission.MANAGE_RENT_SETTINGS),

            new Rule("GET", "/activity", Permission.VIEW_ACTIVITY),

            new Rule("GET", "/pgs", null),
            new Rule("POST", "/pgs", Permission.CREATE_PG),
            new Rule("POST", "/pgs/update", Permission.MANAGE_PG),
            new Rule("POST", "/pgs/switch", null),

            new Rule("GET", "/backup", Permission.MANAGE_BACKUP),
            new Rule("POST", "/backup/now", Permission.MANAGE_BACKUP),
            new Rule("GET", "/backup/download", Permission.MANAGE_BACKUP),

            new Rule("GET", "/users", Permission.MANAGE_USERS),
            new Rule("POST", "/users/invite", Permission.MANAGE_USERS),
            new Rule("POST", "/users/{id}/role", Permission.MANAGE_USERS),
            new Rule("POST", "/users/{id}/remove", Permission.MANAGE_USERS),
            new Rule("POST", "/users/{id}/invite-link", Permission.MANAGE_USERS),
            new Rule("GET", "/users/permissions", Permission.MANAGE_USERS),
            new Rule("POST", "/users/permissions", Permission.MANAGE_USERS),

            new Rule("GET", "/access-denied", null),
            new Rule("POST", "/access-denied", null),
            new Rule("GET", "/no-access", null)
    );

    private PermissionRules() {
    }

    public static List<Rule> all() {
        return RULES;
    }

    public static Rule find(String method, String pattern) {
        for (Rule rule : RULES) {
            if (rule.method().equals(method) && rule.pattern().equals(pattern)) {
                return rule;
            }
        }
        return null;
    }

    /** Turns a mapping such as /tenants/{id}/edit into a regular expression for the page scripts. */
    public static String toRegex(String pattern) {
        return "^" + pattern.replaceAll("\\{[^/}]+\\}", "[^/]+") + "$";
    }
}