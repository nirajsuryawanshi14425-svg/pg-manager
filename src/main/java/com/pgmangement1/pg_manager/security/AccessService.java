package com.pgmangement1.pg_manager.security;

import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.PgMembership;
import com.pgmangement1.pg_manager.repository.PgMembershipRepository;
import com.pgmangement1.pg_manager.service.PgService;
import com.pgmangement1.pg_manager.service.RolePermissionService;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/** Answers "may this person do that, in the PG they are working on?" Used by the server and by the pages. */
@Service("access")
public class AccessService {

    private static final String ROLE_KEY = "access.currentRole";

    private final PgService pgService;
    private final PgMembershipRepository membershipRepository;
    private final RolePermissionService permissionService;

    public AccessService(PgService pgService,
                         PgMembershipRepository membershipRepository,
                         RolePermissionService permissionService) {
        this.pgService = pgService;
        this.membershipRepository = membershipRepository;
        this.permissionService = permissionService;
    }

    /** The signed-in person's role in the PG they are working on (null if none). */
    public Role currentRole() {
        Long userId = CurrentUser.idOrNull();
        if (userId == null) {
            return null;
        }
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            Object cached = attributes.getAttribute(ROLE_KEY, RequestAttributes.SCOPE_REQUEST);
            if (cached instanceof Role role) {
                return role;
            }
        }
        Pg pg = pgService.currentOrNull();
        if (pg == null) {
            return null;
        }
        Role role = membershipRepository.findByUserIdAndPgId(userId, pg.getId())
                .map(PgMembership::getRole)
                .orElse(null);
        if (role != null && attributes != null) {
            attributes.setAttribute(ROLE_KEY, role, RequestAttributes.SCOPE_REQUEST);
        }
        return role;
    }

    public boolean can(Permission permission) {
        Role role = currentRole();
        Pg pg = pgService.currentOrNull();
        return role != null && pg != null && allows(pg.getId(), role, permission);
    }

    /** For the pages: ${@access.has('MANAGE_ROOMS')} */
    public boolean has(String permissionName) {
        try {
            return can(Permission.valueOf(permissionName));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Permission in one particular PG (used when an action names a PG other than the current one). */
    public boolean canIn(Long pgId, Permission permission) {
        Long userId = CurrentUser.idOrNull();
        if (userId == null || pgId == null) {
            return false;
        }
        return membershipRepository.findByUserIdAndPgId(userId, pgId)
                .map(m -> allows(pgId, m.getRole(), permission))
                .orElse(false);
    }

    private boolean allows(Long pgId, Role role, Permission permission) {
        if (role == Role.MAIN_OWNER) {
            return true;
        }
        if (!permission.isGrantable()) {
            return false;
        }
        return permissionService.permissionsFor(pgId, role).contains(permission);
    }

    public String userName() {
        AppUserDetails details = CurrentUser.principalOrNull();
        return details == null ? "" : details.getFullName();
    }

    public String roleLabel() {
        Role role = currentRole();
        return role == null ? "" : role.getLabel();
    }

    public String firstAllowedPage() {
        if (can(Permission.VIEW_RENT)) {
            return "/";
        }
        if (can(Permission.VIEW_ROOMS)) {
            return "/rooms";
        }
        if (can(Permission.VIEW_TENANTS)) {
            return "/tenants";
        }
        return "/pgs";
    }

    /** The rules this person is NOT allowed to use, so the pages can hide the matching buttons and links. */
    public String deniedRulesJson() {
        if (currentRole() == null) {
            return "[]";
        }
        StringBuilder json = new StringBuilder("[");
        boolean first = true;
        for (PermissionRules.Rule rule : PermissionRules.all()) {
            if (rule.permission() == null || can(rule.permission())) {
                continue;
            }
            if (!first) {
                json.append(',');
            }
            json.append("{\"m\":\"").append(rule.method()).append("\",\"p\":\"")
                    .append(PermissionRules.toRegex(rule.pattern())).append("\"}");
            first = false;
        }
        return json.append(']').toString();
    }
}