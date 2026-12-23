package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.AppUser;
import com.pgmangement1.pg_manager.repository.AppUserRepository;
import com.pgmangement1.pg_manager.repository.InvitationRepository;
import com.pgmangement1.pg_manager.repository.PgMembershipRepository;
import com.pgmangement1.pg_manager.repository.PgRepository;
import com.pgmangement1.pg_manager.security.LoginAttempts;
import com.pgmangement1.pg_manager.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** B2: setup code strength, lockout, and owner recovery being off by default. Mocks only: no database. */
class UserServiceSetupSecurityTest {

    private static final String CODE = "Correct-Horse-42";

    private AppUserRepository users;
    private PgMembershipRepository memberships;
    private LoginAttempts attempts;

    @BeforeEach
    void setUp() {
        users = mock(AppUserRepository.class);
        memberships = mock(PgMembershipRepository.class);
        attempts = new LoginAttempts();
        when(users.count()).thenReturn(0L);
        when(users.save(any(AppUser.class))).thenAnswer(i -> i.getArgument(0));
    }

    private UserService service(String code, boolean recovery) {
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(any())).thenReturn("hash");
        return new UserService(users, memberships, mock(InvitationRepository.class), mock(PgRepository.class),
                mock(PgService.class), encoder, attempts, mock(AuditLogService.class), code, recovery);
    }

    private void create(UserService s, String code) {
        s.createFirstOwner(code, "Owner Name", "owner@example.com", null, "Passw0rdOK1", "Passw0rdOK1");
    }

    @Test
    void missingSetupCodeBlocksSetup() {
        assertThrows(IllegalStateException.class, () -> create(service("", false), "anything"));
        verify(users, never()).save(any());
    }

    @Test
    void shortSetupCodeIsRefusedEvenWhenTyped() {
        String shortCode = "a".repeat(UserService.MIN_SETUP_CODE_LENGTH - 1);
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> create(service(shortCode, false), shortCode));
        assertTrue(e.getMessage().contains("too short"));
        verify(users, never()).save(any());
    }

    @Test
    void oldPinPropertyIsNotUsedAsSetupCode() throws Exception {
        // the real application.properties must not feed app.pin into the setup code
        String source = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Path.of("src/main/java/com/pgmangement1/pg_manager/service/UserService.java")));
        assertFalse(source.contains("app.pin"));
    }

    @Test
    void correctStrongCodeCreatesTheOwner() {
        create(service(CODE, false), CODE);
        verify(users).save(any(AppUser.class));
    }

    @Test
    void wrongCodeIsRefusedAndFiveFailuresLockEvenTheRightCode() {
        UserService s = service(CODE, false);
        for (int i = 0; i < 5; i++) {
            assertThrows(IllegalArgumentException.class, () -> create(s, "wrong-code-" + System.nanoTime()));
        }
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> create(s, CODE));
        assertTrue(e.getMessage().contains("15 minutes"));
        verify(users, never()).save(any());
        assertTrue(attempts.isLocked("setup"));
    }

    @Test
    void recoveryIsOffWhenNotConfigured() {
        UserService s = service(CODE, false);
        assertFalse(s.recoveryEnabled());
        assertThrows(IllegalStateException.class,
                () -> s.recoverOwnerPassword(CODE, "owner@example.com", "Passw0rdOK1", "Passw0rdOK1"));
        verify(users, never()).findByEmail(any());
        verify(users, never()).save(any());
    }

    @Test
    void recoveryWorksOnlyWhenTurnedOnAndCodeIsRight() {
        AppUser owner = new AppUser();
        owner.setId(7L);
        owner.setEmail("owner@example.com");
        owner.setFullName("Owner Name");
        when(users.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
        when(memberships.existsByUserIdAndRole(7L, Role.MAIN_OWNER)).thenReturn(true);
        UserService s = service(CODE, true);

        assertThrows(IllegalArgumentException.class,
                () -> s.recoverOwnerPassword("wrong", "owner@example.com", "Passw0rdOK1", "Passw0rdOK1"));
        verify(users, never()).save(any());

        s.recoverOwnerPassword(CODE, "owner@example.com", "Passw0rdOK1", "Passw0rdOK1");
        verify(users).save(owner);
    }
}
