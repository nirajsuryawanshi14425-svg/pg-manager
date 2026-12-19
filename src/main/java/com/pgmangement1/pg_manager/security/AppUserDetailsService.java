package com.pgmangement1.pg_manager.security;

import com.pgmangement1.pg_manager.entity.AppUser;
import com.pgmangement1.pg_manager.repository.AppUserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class AppUserDetailsService implements UserDetailsService {

    private final AppUserRepository userRepository;
    private final LoginAttempts attempts;

    public AppUserDetailsService(AppUserRepository userRepository, LoginAttempts attempts) {
        this.userRepository = userRepository;
        this.attempts = attempts;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String email = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        AppUser user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("No such user"));

        boolean active = "ACTIVE".equals(user.getStatus()) && user.getPasswordHash() != null;
        return new AppUserDetails(user.getId(), user.getEmail(), user.getFullName(),
                user.getPasswordHash(), active, !attempts.isLocked(email));
    }
}