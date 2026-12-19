package com.pgmangement1.pg_manager.audit;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditValuesTest {

    @Test
    void valuesAreReadable() {
        assertEquals("-", AuditValues.s(null));
        assertEquals("-", AuditValues.s("  "));
        assertEquals("5000", AuditValues.s(new BigDecimal("5000.00")));
        assertEquals("1400.5", AuditValues.s(new BigDecimal("1400.50")));
        assertEquals("0", AuditValues.s(new BigDecimal("0.00")));
    }

    @Test
    void diffKeepsOnlyWhatChanged() {
        Map<String, String> before = AuditValues.of("Name", "Rahul", "Room", "101", "Rent", new BigDecimal("5000.00"));
        Map<String, String> after = AuditValues.of("Name", "Rahul", "Room", "102", "Rent", new BigDecimal("5500"));

        AuditValues.Diff diff = AuditValues.diff(before, after);

        assertEquals(Map.of("Room", "101", "Rent", "5000"), diff.before());
        assertEquals(Map.of("Room", "102", "Rent", "5500"), diff.after());
    }

    @Test
    void noChangeGivesAnEmptyDiff() {
        Map<String, String> same = AuditValues.of("Name", "Rahul");
        assertTrue(AuditValues.diff(same, AuditValues.of("Name", "Rahul")).isEmpty());
    }

    @Test
    void aFieldThatAppearsOrDisappearsIsAChange() {
        AuditValues.Diff diff = AuditValues.diff(AuditValues.of("Left", null), AuditValues.of("Left", "2026-12-20"));
        assertEquals(Map.of("Left", "-"), diff.before());
        assertEquals(Map.of("Left", "2026-12-20"), diff.after());
    }

    @Test
    void textIsOneLinePerField() {
        assertEquals("Name: Rahul\nRoom: 101", AuditValues.text(AuditValues.of("Name", "Rahul", "Room", 101)));
        assertNull(AuditValues.text(Map.of()));
        assertNull(AuditValues.text(null));
    }
}