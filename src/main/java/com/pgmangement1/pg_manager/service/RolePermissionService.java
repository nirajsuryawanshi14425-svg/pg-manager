package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.RolePermission;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.repository.RolePermissionRepository;
import com.pgmangement1.pg_manager.security.Permission;
import com.pgmangement1.pg_manager.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RolePermissionService {

    private final RolePermissionRepository repository;
    private final PgRepository pgRepository;
    private final AuditLogService audit;
    private final TransactionTemplate tx;
    private final Map<Long, Map<Role, Set<Permission>>> cache = new ConcurrentHashMap<>();

    public RolePermissionService(RolePermissionRepository repository,
                                 PgRepository pgRepository,
                                 AuditLogService audit,
                                 TransactionTemplate tx) {
        this.repository = repository;
        this.pgRepository = pgRepository;
        this.audit = audit;
        this.tx = tx;
    }

    public Set<Permission> permissionsFor(Long pgId, Role role) {
        if (role == Role.MAIN_OWNER) {
            return EnumSet.allOf(Permission.class);
        }
        return matrix(pgId).getOrDefault(role, Set.of());
    }

    /** For every role except the Main Owner: what it may do in this PG. */
    public Map<Role, Set<Permission>> matrix(Long pgId) {
        return cache.computeIfAbsent(pgId, this::load);
    }

    private Map<Role, Set<Permission>> load(Long pgId) {
        Map<String, Boolean> stored = new HashMap<>();
        for (RolePermission row : repository.findByPgId(pgId)) {
            stored.put(row.getRole().name() + ":" + row.getPermission().name(), row.isGranted());
        }

        Map<Role, Set<Permission>> result = new EnumMap<>(Role.class);
        for (Role role : Role.values()) {
            if (role == Role.MAIN_OWNER) {
                continue;
            }
            Set<Permission> granted = EnumSet.noneOf(Permission.class);
            for (Permission permission : Permission.values()) {
                if (!permission.isGrantable()) {
                    continue;
                }
                Boolean value = stored.get(role.name() + ":" + permission.name());
                boolean allowed = value != null ? value : role.defaults().contains(permission);
                if (allowed) {
                    granted.add(permission);
                }
            }
            result.put(role, granted);
        }
        return result;
    }

    /** grants holds entries such as "MANAGER:RECORD_PAYMENT". Everything not listed is switched off. */
    public synchronized void update(Long pgId, Collection<String> grants) {
        Pg pg = pgRepository.findById(pgId).orElseThrow(() -> new IllegalArgumentException("PG not found"));
        Set<String> wanted = grants == null ? Set.of() : Set.copyOf(grants);
        Map<Role, Set<Permission>> current = matrix(pgId);

        Map<String, RolePermission> existing = new HashMap<>();
        for (RolePermission row : repository.findByPgId(pgId)) {
            existing.put(row.getRole().name() + ":" + row.getPermission().name(), row);
        }

        Map<String, String> before = new LinkedHashMap<>();
        Map<String, String> after = new LinkedHashMap<>();

        tx.executeWithoutResult(status -> {
            for (Role role : Role.values()) {
                if (role == Role.MAIN_OWNER) {
                    continue;
                }
                for (Permission permission : Permission.values()) {
                    if (!permission.isGrantable()) {
                        continue;
                    }
                    String key = role.name() + ":" + permission.name();
                    boolean was = current.getOrDefault(role, Set.of()).contains(permission);
                    boolean now = wanted.contains(key);

                    RolePermission row = existing.get(key);
                    if (row == null) {
                        row = new RolePermission();
                        row.setPg(pg);
                        row.setRole(role);
                        row.setPermission(permission);
                    }
                    row.setGranted(now);
                    repository.save(row);

                    if (was != now) {
                        String label = role.getLabel() + ": " + permission.getLabel();
                        before.put(label, was ? "allowed" : "not allowed");
                        after.put(label, now ? "allowed" : "not allowed");
                    }
                }
            }
            if (!before.isEmpty()) {
                audit.record(AuditAction.PERMISSIONS_CHANGED, pg, pgId,
                        "Permissions were changed (" + before.size() + " change(s))", before, after);
            }
        });
        cache.remove(pgId);
    }
}