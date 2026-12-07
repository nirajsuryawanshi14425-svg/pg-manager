package com.pgmangement1.pg_manager.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthService {

    private static final int MAX_ATTEMPTS = 5;
    private static final Duration LOCK_TIME = Duration.ofMinutes(5);

    private final String pin;
    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    public AuthService(@Value("${app.pin}") String pin) {
        this.pin = pin;
    }

    public record LoginResult(boolean success, long lockedSeconds) {
    }

    private static class Attempt {
        int failures;
        Instant lockedUntil;
    }

    public synchronized LoginResult login(String client, String enteredPin) {
        Attempt attempt = attempts.computeIfAbsent(client, k -> new Attempt());
        Instant now = Instant.now();

        if (attempt.lockedUntil != null && now.isBefore(attempt.lockedUntil)) {
            return new LoginResult(false, Duration.between(now, attempt.lockedUntil).toSeconds() + 1);
        }
        if (attempt.lockedUntil != null) {
            attempt.lockedUntil = null;
            attempt.failures = 0;
        }

        boolean correct = enteredPin != null && MessageDigest.isEqual(
                pin.getBytes(StandardCharsets.UTF_8),
                enteredPin.getBytes(StandardCharsets.UTF_8));

        if (correct) {
            attempts.remove(client);
            return new LoginResult(true, 0);
        }

        attempt.failures++;
        if (attempt.failures >= MAX_ATTEMPTS) {
            attempt.lockedUntil = now.plus(LOCK_TIME);
            return new LoginResult(false, LOCK_TIME.toSeconds());
        }
        return new LoginResult(false, 0);
    }
}


