package com.pgmangement1.pg_manager.audit;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Helpers that turn "before" and "after" values into readable text and keep only what changed. */
public final class AuditValues {

    private AuditValues() {
    }

    public record Diff(Map<String, String> before, Map<String, String> after) {
        public boolean isEmpty() {
            return before.isEmpty() && after.isEmpty();
        }
    }

    /** A readable value: empty becomes "-", and amounts have no useless zeros. */
    public static String s(Object value) {
        if (value == null) {
            return "-";
        }
        if (value instanceof BigDecimal number) {
            return number.stripTrailingZeros().toPlainString();
        }
        String text = value.toString();
        return text.isBlank() ? "-" : text;
    }

    /** of("Name", "Rahul", "Rent", 5000) */
    public static Map<String, String> of(Object... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), s(pairs[i + 1]));
        }
        return map;
    }

    /** Only the fields whose value is different, so a log entry shows exactly what changed. */
    public static Diff diff(Map<String, String> before, Map<String, String> after) {
        Map<String, String> changedBefore = new LinkedHashMap<>();
        Map<String, String> changedAfter = new LinkedHashMap<>();

        Set<String> keys = new LinkedHashSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (String key : keys) {
            String was = before.getOrDefault(key, "-");
            String now = after.getOrDefault(key, "-");
            if (!was.equals(now)) {
                changedBefore.put(key, was);
                changedAfter.put(key, now);
            }
        }
        return new Diff(changedBefore, changedAfter);
    }

    /** "Name: Rahul" on one line per field, or null when there is nothing to show. */
    public static String text(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        values.forEach((key, value) -> {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(key).append(": ").append(value);
        });
        return text.toString();
    }
}