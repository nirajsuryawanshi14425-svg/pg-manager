package com.pgmangement1.pg_manager.security;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Locks an email for 5 minutes after 5 wrong passwords in a row. */
@Component
public class LoginAttempts {

    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_TIME = Duration.ofMinutes(5);

    private static final class Entry {
        int failures;
        Instant lockedUntil;
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    private String key(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }

    public synchronized boolean isLocked(String id) {
        Entry entry = entries.get(key(id));
        if (entry == null || entry.lockedUntil == null) {
            return false;
        }
        if (Instant.now().isBefore(entry.lockedUntil)) {
            return true;
        }
        entries.remove(key(id));
        return false;
    }

    public synchronized void recordFailure(String id) {
        recordFailure(id, LOCK_TIME);
    }

    /** Same counting, but with a longer lock (used for the setup code). */
    public synchronized void recordFailure(String id, Duration lockTime) {
        Entry entry = entries.computeIfAbsent(key(id), k -> new Entry());
        entry.failures++;
        if (entry.failures >= MAX_FAILURES) {
            entry.lockedUntil = Instant.now().plus(lockTime);
        }
    }

    public synchronized void reset(String id) {
        entries.remove(key(id));
    }
}