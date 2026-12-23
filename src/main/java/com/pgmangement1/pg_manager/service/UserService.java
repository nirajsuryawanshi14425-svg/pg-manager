package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.audit.AuditValues;
import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.dto.MemberRow;
import com.pgmangement1.pg_manager.entity.AppUser;
import com.pgmangement1.pg_manager.entity.Invitation;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.entity.PgMembership;
import com.pgmangement1.pg_manager.repository.AppUserRepository;
import com.pgmangement1.pg_manager.repository.InvitationRepository;
import com.pgmangement1.pg_manager.repository.PgMembershipRepository;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.security.CurrentUser;
import com.pgmangement1.pg_manager.security.LoginAttempts;
import com.pgmangement1.pg_manager.security.Role;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class UserService {

    public record InviteResult(AppUser user, String token, boolean existingAccount, Role role) {
    }

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Duration INVITE_VALID = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();
    static final int MIN_SETUP_CODE_LENGTH = 12;
    private static final Duration SETUP_LOCK = Duration.ofMinutes(15);

    private final AppUserRepository userRepository;
    private final PgMembershipRepository membershipRepository;
    private final InvitationRepository invitationRepository;
    private final PgRepository pgRepository;
    private final PgService pgService;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttempts attempts;
    private final AuditLogService audit;
    private final String setupCode;
    private final boolean recoveryEnabled;

    public UserService(AppUserRepository userRepository,
                       PgMembershipRepository membershipRepository,
                       InvitationRepository invitationRepository,
                       PgRepository pgRepository,
                       PgService pgService,
                       PasswordEncoder passwordEncoder,
                       LoginAttempts attempts,
                       AuditLogService audit,
                       @Value("${app.setup-code:}") String setupCode,
                       @Value("${app.recovery.enabled:false}") boolean recoveryEnabled) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.invitationRepository = invitationRepository;
        this.pgRepository = pgRepository;
        this.pgService = pgService;
        this.passwordEncoder = passwordEncoder;
        this.attempts = attempts;
        this.audit = audit;
        this.setupCode = setupCode;
        this.recoveryEnabled = recoveryEnabled;
    }

    /** Owner password recovery by setup code is off unless app.recovery.enabled=true. */
    public boolean recoveryEnabled() {
        return recoveryEnabled;
    }

    public boolean noUsers() {
        return userRepository.count() == 0;
    }

    // ---------- first account and recovery ----------

    @Transactional
    public synchronized AppUser createFirstOwner(String codeInput, String fullName, String email, String mobile,
                                                 String password, String confirm) {
        if (userRepository.count() > 0) {
            throw new IllegalStateException("Setup is already done. Please log in.");
        }
        checkSetupCode(codeInput);

        String name = cleanName(fullName);
        String cleanEmail = cleanEmail(email);
        validatePassword(password, confirm, cleanEmail);

        AppUser user = new AppUser();
        user.setFullName(name);
        user.setEmail(cleanEmail);
        user.setMobile(cleanMobile(mobile));
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setStatus("ACTIVE");
        user.setCreatedAt(LocalDateTime.now());
        AppUser saved = userRepository.save(user);

        for (Pg pg : pgRepository.findAll()) {
            addMembership(saved, pg, Role.MAIN_OWNER);
            audit.recordAs(saved.getId(), saved.getFullName(), AuditAction.USER_CREATED, pg, saved.getId(),
                    "The Main Owner account of " + saved.getFullName() + " was created",
                    null, userValues(saved, Role.MAIN_OWNER));
        }
        attempts.reset("setup");
        return saved;
    }

    /** Lets a Main Owner who forgot the password set a new one, using the setup code. */
    @Transactional
    public synchronized void recoverOwnerPassword(String codeInput, String email, String password, String confirm) {
        if (!recoveryEnabled) {
            throw new IllegalStateException("Password recovery is turned off. The owner can turn it on in "
                    + "application.properties (app.recovery.enabled=true), restart the app, recover, then turn it off again.");
        }
        checkSetupCode(codeInput);
        String cleanEmail = cleanEmail(email);
        AppUser user = userRepository.findByEmail(cleanEmail).orElse(null);
        if (user == null || !membershipRepository.existsByUserIdAndRole(user.getId(), Role.MAIN_OWNER)) {
            attempts.recordFailure("setup", SETUP_LOCK);
            throw new IllegalArgumentException("No Main Owner account was found for that email");
        }
        validatePassword(password, confirm, cleanEmail);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setStatus("ACTIVE");
        userRepository.save(user);

        for (PgMembership membership : membershipRepository.findByUserIdOrderByPgNameAsc(user.getId())) {
            audit.recordAs(user.getId(), user.getFullName(), AuditAction.OWNER_PASSWORD_RESET, membership.getPg(),
                    user.getId(), "The password of " + user.getFullName() + " was reset with the setup code",
                    null, null);
        }
        attempts.reset("setup");
        attempts.reset(cleanEmail);
    }

    private void checkSetupCode(String codeInput) {
        if (setupCode == null || setupCode.isBlank()) {
            throw new IllegalStateException(
                    "Set the APP_SETUP_CODE environment variable (app.setup-code) and restart the app first");
        }
        if (setupCode.length() < MIN_SETUP_CODE_LENGTH) {
            throw new IllegalStateException("The configured setup code is too short. Use at least "
                    + MIN_SETUP_CODE_LENGTH + " characters and restart the app.");
        }
        if (attempts.isLocked("setup")) {
            throw new IllegalStateException("Too many wrong setup codes. Please wait 15 minutes.");
        }
        boolean ok = codeInput != null && MessageDigest.isEqual(
                setupCode.getBytes(StandardCharsets.UTF_8), codeInput.getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            attempts.recordFailure("setup", SETUP_LOCK);
            throw new IllegalArgumentException("The setup code is not correct");
        }
    }

    // ---------- members of the current PG ----------

    public List<MemberRow> members() {
        Long me = CurrentUser.idOrNull();
        return membershipRepository.findByPgIdOrderByUserFullNameAsc(pgService.currentId()).stream()
                .map(m -> new MemberRow(m.getId(), m.getUser().getId(), m.getUser().getFullName(),
                        m.getUser().getEmail(), m.getUser().getMobile(), m.getUser().getDesignation(),
                        m.getRole(), m.getUser().getStatus(), m.getUser().getLastLoginAt(),
                        m.getUser().getId().equals(me)))
                .toList();
    }

    public List<PgMembership> membershipsOf(Long userId) {
        return membershipRepository.findByUserIdOrderByPgNameAsc(userId);
    }

    @Transactional
    public synchronized InviteResult invite(String fullName, String email, String mobile, String designation,
                                            Role role) {
        if (role == null || !role.isAssignable()) {
            throw new IllegalArgumentException("Choose Admin, Manager, Accountant or Viewer");
        }
        Pg pg = pgService.current();
        String name = cleanName(fullName);
        String cleanEmail = cleanEmail(email);

        AppUser user = userRepository.findByEmail(cleanEmail).orElse(null);
        boolean existing = user != null;
        if (existing && membershipRepository.findByUserIdAndPgId(user.getId(), pg.getId()).isPresent()) {
            throw new IllegalStateException(user.getFullName() + " is already a member of this PG");
        }

        if (!existing) {
            user = new AppUser();
            user.setFullName(name);
            user.setEmail(cleanEmail);
            user.setMobile(cleanMobile(mobile));
            user.setDesignation(blankToNull(designation));
            user.setStatus("INVITED");
            user.setCreatedAt(LocalDateTime.now());
            user = userRepository.save(user);
        }

        addMembership(user, pg, role);

        if (existing) {
            audit.record(AuditAction.MEMBER_ADDED, pg, user.getId(),
                    user.getFullName() + " was added to " + pg.getName() + " as " + role.getLabel(),
                    null, userValues(user, role));
        } else {
            audit.record(AuditAction.USER_CREATED, pg, user.getId(),
                    "An account was created for " + user.getFullName() + " (" + role.getLabel()
                            + "), and an invitation link was issued",
                    null, userValues(user, role));
        }

        String token = null;
        if ("INVITED".equals(user.getStatus())) {
            token = createInvitation(user);
        }
        return new InviteResult(user, token, existing, role);
    }

    /** A fresh link for someone who has not set a password yet, or has forgotten it. */
    @Transactional
    public synchronized InviteResult newInviteLink(Long membershipId) {
        PgMembership membership = getMembership(membershipId);
        AppUser target = membership.getUser();
        if (target.getId().equals(CurrentUser.requireId())) {
            throw new IllegalStateException("You cannot create a password link for your own account");
        }
        // someone who also belongs to a PG you do not own must not be taken over by you
        Long me = CurrentUser.requireId();
        for (PgMembership other : membershipRepository.findByUserIdOrderByPgNameAsc(target.getId())) {
            boolean ownerThere = membershipRepository.findByUserIdAndPgId(me, other.getPg().getId())
                    .map(m -> m.getRole() == Role.MAIN_OWNER)
                    .orElse(false);
            if (!ownerThere) {
                throw new IllegalStateException(target.getFullName()
                        + " also belongs to a PG that you do not own, so only they can change their password");
            }
        }
        String token = createInvitation(target);

        // the link itself is never written to the log
        audit.record(AuditAction.PASSWORD_LINK_CREATED, membership.getPg(), target.getId(),
                "A password link was created for " + target.getFullName(), null, null);
        return new InviteResult(target, token, false, membership.getRole());
    }

    @Transactional
    public void changeRole(Long membershipId, Role role) {
        PgMembership membership = getMembership(membershipId);
        if (role == null || !role.isAssignable()) {
            throw new IllegalArgumentException("Choose Admin, Manager, Accountant or Viewer");
        }
        if (membership.getRole() == Role.MAIN_OWNER) {
            throw new IllegalStateException("The Main Owner's role cannot be changed");
        }
        if (membership.getUser().getId().equals(CurrentUser.requireId())) {
            throw new IllegalStateException("You cannot change your own role");
        }

        Role old = membership.getRole();
        membership.setRole(role);
        membershipRepository.save(membership);

        audit.record(AuditAction.MEMBER_ROLE_CHANGED, membership.getPg(), membership.getUser().getId(),
                "The role of " + membership.getUser().getFullName() + " was changed from " + old.getLabel()
                        + " to " + role.getLabel(),
                AuditValues.of("Role", old.getLabel()), AuditValues.of("Role", role.getLabel()));
    }

    @Transactional
    public void removeMember(Long membershipId) {
        PgMembership membership = getMembership(membershipId);
        AppUser user = membership.getUser();
        if (membership.getRole() == Role.MAIN_OWNER) {
            throw new IllegalStateException("The Main Owner cannot be removed");
        }
        if (user.getId().equals(CurrentUser.requireId())) {
            throw new IllegalStateException("You cannot remove yourself");
        }

        audit.record(AuditAction.MEMBER_REMOVED, membership.getPg(), user.getId(),
                user.getFullName() + " was removed from " + membership.getPg().getName(),
                userValues(user, membership.getRole()), null);
        membershipRepository.delete(membership);

        // an invitation that nobody accepted, for a person who now belongs nowhere, is cleaned up
        if ("INVITED".equals(user.getStatus())
                && membershipRepository.findByUserIdOrderByPgNameAsc(user.getId()).isEmpty()) {
            invitationRepository.deleteAll(invitationRepository.findByUserId(user.getId()));
            userRepository.delete(user);
        }
    }

    // ---------- invitation links ----------

    public Optional<Invitation> findValidInvitation(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return invitationRepository.findByTokenHash(hash(token))
                .filter(i -> i.getUsedAt() == null && i.getExpiresAt().isAfter(LocalDateTime.now()));
    }

    @Transactional
    public synchronized void acceptInvitation(String token, String password, String confirm) {
        Invitation invitation = findValidInvitation(token)
                .orElseThrow(() -> new IllegalStateException(
                        "This link is not valid any more. Ask the owner for a new one."));
        AppUser user = invitation.getUser();
        validatePassword(password, confirm, user.getEmail());

        user.setPasswordHash(passwordEncoder.encode(password));
        user.setStatus("ACTIVE");
        userRepository.save(user);

        invitation.setUsedAt(LocalDateTime.now());
        invitationRepository.save(invitation);
        attempts.reset(user.getEmail());

        for (PgMembership membership : membershipRepository.findByUserIdOrderByPgNameAsc(user.getId())) {
            audit.recordAs(user.getId(), user.getFullName(), AuditAction.USER_ACTIVATED, membership.getPg(),
                    user.getId(), user.getFullName() + " accepted the invitation and set a password", null, null);
        }
    }

    @Transactional
    public void markLogin(Long userId) {
        userRepository.findById(userId).ifPresent(user -> {
            user.setLastLoginAt(LocalDateTime.now());
            userRepository.save(user);
        });
    }

    // ---------- helpers ----------

    private Map<String, String> userValues(AppUser user, Role role) {
        return AuditValues.of(
                "Name", user.getFullName(),
                "Email", user.getEmail(),
                "Mobile", user.getMobile(),
                "Designation", user.getDesignation(),
                "Role", role.getLabel());
    }

    private PgMembership getMembership(Long membershipId) {
        PgMembership membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found"));
        if (!membership.getPg().getId().equals(pgService.currentId())) {
            throw new IllegalArgumentException("Member not found in this PG");
        }
        return membership;
    }

    private void addMembership(AppUser user, Pg pg, Role role) {
        PgMembership membership = new PgMembership();
        membership.setUser(user);
        membership.setPg(pg);
        membership.setRole(role);
        membership.setCreatedAt(LocalDateTime.now());
        membershipRepository.save(membership);
    }

    private String createInvitation(AppUser user) {
        invitationRepository.deleteAll(invitationRepository.findByUserIdAndUsedAtIsNull(user.getId()));

        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Invitation invitation = new Invitation();
        invitation.setUser(user);
        invitation.setTokenHash(hash(token));
        invitation.setCreatedAt(LocalDateTime.now());
        invitation.setExpiresAt(LocalDateTime.now().plus(INVITE_VALID));
        invitationRepository.save(invitation);
        return token;
    }

    private String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void validatePassword(String password, String confirm, String email) {
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("The password must have at least 8 characters");
        }
        if (password.length() > 72) {
            throw new IllegalArgumentException("The password can have at most 72 characters");
        }
        if (password.chars().noneMatch(Character::isLetter) || password.chars().noneMatch(Character::isDigit)) {
            throw new IllegalArgumentException("The password must contain both letters and numbers");
        }
        if (email != null && password.equalsIgnoreCase(email)) {
            throw new IllegalArgumentException("The password cannot be the same as the email");
        }
        if (!password.equals(confirm)) {
            throw new IllegalArgumentException("The two passwords are not the same");
        }
    }

    private String cleanName(String name) {
        String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Enter the full name");
        }
        if (clean.length() > 100) {
            throw new IllegalArgumentException("The name is too long (100 letters at most)");
        }
        return clean;
    }

    private String cleanEmail(String email) {
        String clean = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (!EMAIL.matcher(clean).matches() || clean.length() > 150) {
            throw new IllegalArgumentException("Enter a valid email address");
        }
        return clean;
    }

    private String cleanMobile(String mobile) {
        if (mobile == null || mobile.isBlank()) {
            return null;
        }
        String valid = Phones.mobile10(mobile);
        if (valid == null) {
            throw new IllegalArgumentException("Enter a valid 10-digit mobile number, or leave it empty");
        }
        return valid;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}