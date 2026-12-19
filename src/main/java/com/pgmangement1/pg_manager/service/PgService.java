package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.audit.AuditSnapshots;
import com.pgmangement1.pg_manager.audit.AuditValues;
import com.pgmangement1.pg_manager.config.PgContext;
import com.pgmangement1.pg_manager.dto.PgSummary;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.PgMembership;
import com.pgmangement1.pg_manager.repository.AppUserRepository;
import com.pgmangement1.pg_manager.repository.PgMembershipRepository;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.repository.RoomRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import com.pgmangement1.pg_manager.security.CurrentUser;
import com.pgmangement1.pg_manager.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class PgService {

    private static final String PG_KEY = "pgservice.currentPg";
    private static final String ROLE_KEY = "access.currentRole";

    private final PgRepository pgRepository;
    private final PgMembershipRepository membershipRepository;
    private final AppUserRepository userRepository;
    private final RoomRepository roomRepository;
    private final TenantRepository tenantRepository;
    private final PgContext context;
    private final AuditLogService audit;

    public PgService(PgRepository pgRepository,
                     PgMembershipRepository membershipRepository,
                     AppUserRepository userRepository,
                     RoomRepository roomRepository,
                     TenantRepository tenantRepository,
                     PgContext context,
                     AuditLogService audit) {
        this.pgRepository = pgRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.roomRepository = roomRepository;
        this.tenantRepository = tenantRepository;
        this.context = context;
        this.audit = audit;
    }

    /** Only the PGs the signed-in person belongs to. */
    public List<Pg> all() {
        Long userId = CurrentUser.idOrNull();
        if (userId == null) {
            return List.of();
        }
        return membershipRepository.findByUserIdOrderByPgNameAsc(userId).stream()
                .map(PgMembership::getPg)
                .toList();
    }

    public boolean hasAccess() {
        return currentOrNull() != null;
    }

    /** The PG this person is working on: their last choice, or their first PG. Null if they have none. */
    public Pg currentOrNull() {
        Long userId = CurrentUser.idOrNull();
        if (userId == null) {
            return null;
        }
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            Object cached = attributes.getAttribute(PG_KEY, RequestAttributes.SCOPE_REQUEST);
            if (cached instanceof Pg pg) {
                return pg;
            }
        }

        List<PgMembership> memberships = membershipRepository.findByUserIdOrderByPgNameAsc(userId);
        if (memberships.isEmpty()) {
            return null;
        }

        Pg chosen = null;
        Long wanted = context.getPgId();
        for (PgMembership membership : memberships) {
            if (membership.getPg().getId().equals(wanted)) {
                chosen = membership.getPg();
            }
        }
        if (chosen == null) {
            chosen = memberships.get(0).getPg();
            context.setPgId(chosen.getId());
        }

        if (attributes != null) {
            attributes.setAttribute(PG_KEY, chosen, RequestAttributes.SCOPE_REQUEST);
        }
        return chosen;
    }

    public Pg current() {
        Pg pg = currentOrNull();
        if (pg == null) {
            throw new IllegalStateException("You do not have access to any PG yet. Ask the owner to add you.");
        }
        return pg;
    }

    public Long currentId() {
        return current().getId();
    }

    public boolean isMember(Long pgId) {
        Long userId = CurrentUser.idOrNull();
        return userId != null && pgId != null
                && membershipRepository.findByUserIdAndPgId(userId, pgId).isPresent();
    }

    /** A PG the signed-in person belongs to. */
    public Pg get(Long id) {
        if (!isMember(id)) {
            throw new IllegalArgumentException("PG not found");
        }
        return pgRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("PG not found"));
    }

    public void switchTo(Long id) {
        Pg pg = get(id);
        context.setPgId(pg.getId());
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            attributes.removeAttribute(PG_KEY, RequestAttributes.SCOPE_REQUEST);
            attributes.removeAttribute(ROLE_KEY, RequestAttributes.SCOPE_REQUEST);
        }
    }

    /** Every record loaded by its id passes through here, so one PG can never open another PG's data. */
    public void check(Pg pg) {
        if (pg == null || !pg.getId().equals(currentId())) {
            throw new IllegalArgumentException(
                    "This record belongs to a different PG. Switch to that PG to open it.");
        }
    }

    /** Creates a PG; the person who creates it becomes its Main Owner. */
    @Transactional
    public synchronized Pg create(String name, String address, String phone) {
        Long userId = CurrentUser.requireId();
        String cleanName = cleanName(name);
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("Enter the PG name");
        }
        if (cleanName.length() > 100) {
            throw new IllegalArgumentException("The PG name is too long (100 letters at most)");
        }
        if (pgRepository.existsByNameIgnoreCase(cleanName)) {
            throw new IllegalStateException("A PG named " + cleanName + " already exists");
        }

        Pg pg = new Pg();
        pg.setName(cleanName);
        pg.setAddress(blankToNull(address));
        pg.setPhone(blankToNull(phone));
        Pg saved = pgRepository.save(pg);

        PgMembership membership = new PgMembership();
        membership.setUser(userRepository.getReferenceById(userId));
        membership.setPg(saved);
        membership.setRole(Role.MAIN_OWNER);
        membership.setCreatedAt(LocalDateTime.now());
        membershipRepository.save(membership);

        audit.record(AuditAction.PG_CREATED, saved, saved.getId(),
                "PG " + saved.getName() + " was created", null, AuditSnapshots.pg(saved));
        return saved;
    }

    @Transactional
    public void update(Long id, String name, String address, String phone) {
        Pg pg = get(id);
        String cleanName = cleanName(name);
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("Enter the PG name");
        }
        if (cleanName.length() > 100) {
            throw new IllegalArgumentException("The PG name is too long (100 letters at most)");
        }
        if (pgRepository.existsByNameIgnoreCaseAndIdNot(cleanName, id)) {
            throw new IllegalStateException("A PG named " + cleanName + " already exists");
        }

        Map<String, String> before = AuditSnapshots.pg(pg);
        pg.setName(cleanName);
        pg.setAddress(blankToNull(address));
        pg.setPhone(blankToNull(phone));
        pgRepository.save(pg);

        AuditValues.Diff diff = AuditValues.diff(before, AuditSnapshots.pg(pg));
        if (!diff.isEmpty()) {
            audit.record(AuditAction.PG_UPDATED, pg, pg.getId(),
                    "PG details of " + pg.getName() + " were updated", diff.before(), diff.after());
        }
    }

    public List<PgSummary> summaries() {
        return all().stream()
                .map(pg -> new PgSummary(pg,
                        roomRepository.countByPgId(pg.getId()),
                        tenantRepository.countByRoomPgIdAndLeaveDateIsNull(pg.getId())))
                .toList();
    }

    private String cleanName(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ");
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}