package com.pgmangement1.pg_manager.security;

import com.pgmangement1.pg_manager.service.UserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, LoginAttempts attempts, UserService userService)
            throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/setup", "/recover", "/invite/**", "/error",
                                "/webjars/**", "/css/**", "/js/**", "/img/**", "/favicon.ico").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .successHandler(successHandler(attempts, userService))
                        .failureHandler(failureHandler(attempts))
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID"))
                .exceptionHandling(e -> e.accessDeniedPage("/access-denied"));
        return http.build();
    }

    private AuthenticationSuccessHandler successHandler(LoginAttempts attempts, UserService userService) {
        SavedRequestAwareAuthenticationSuccessHandler delegate = new SavedRequestAwareAuthenticationSuccessHandler();
        delegate.setDefaultTargetUrl("/");
        return (request, response, authentication) -> {
            if (authentication.getPrincipal() instanceof AppUserDetails details) {
                attempts.reset(details.getUsername());
                userService.markLogin(details.getId());
            }
            delegate.onAuthenticationSuccess(request, response, authentication);
        };
    }

    private AuthenticationFailureHandler failureHandler(LoginAttempts attempts) {
        return (request, response, exception) -> {
            if (exception instanceof BadCredentialsException) {
                attempts.recordFailure(request.getParameter("email"));
            }
            String code = "bad";
            if (exception instanceof LockedException) {
                code = "locked";
            } else if (exception instanceof DisabledException) {
                code = "invited";
            }
            response.sendRedirect(request.getContextPath() + "/login?error=" + code);
        };
    }
}