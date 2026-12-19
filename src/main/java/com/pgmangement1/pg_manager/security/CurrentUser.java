package com.pgmangement1.pg_manager.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** The signed-in person. This always comes from the login session, never from a form. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static AppUserDetails principalOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof AppUserDetails details) {
            return details;
        }
        return null;
    }

    public static Long idOrNull() {
        AppUserDetails details = principalOrNull();
        return details == null ? null : details.getId();
    }

    public static Long requireId() {
        Long id = idOrNull();
        if (id == null) {
            throw new IllegalStateException("You are not signed in");
        }
        return id;
    }
}