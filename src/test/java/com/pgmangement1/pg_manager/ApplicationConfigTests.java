package com.pgmangement1.pg_manager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;

/** Plain tests of the production configuration. They start no Spring context. */
class ApplicationConfigTests {

    @Test
    void applicationPropertiesRepeatsNoKey() throws Exception {
        assertTrue(MainProperties.duplicateKeys().isEmpty(),
                "application.properties defines these keys more than once: " + MainProperties.duplicateKeys());
    }

    @Test
    void behindCloudflareTheForwardedProtocolIsTrustedByTomcat() throws Exception {
        var properties = MainProperties.load();
        assertEquals("native", properties.getProperty("server.forward-headers-strategy"));
        assertEquals("true", properties.getProperty("server.servlet.session.cookie.http-only"));
        assertEquals("lax", properties.getProperty("server.servlet.session.cookie.same-site"));
    }

    @Test
    void theApplicationWorksInIndianTime() {
        TimeZone before = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC")); // what an Android JVM may use
            PgManagerApplication.useAppTimeZone();

            assertEquals("Asia/Kolkata", TimeZone.getDefault().getID());
            assertEquals(LocalDate.now(ZoneId.of("Asia/Kolkata")), LocalDate.now());
        } finally {
            TimeZone.setDefault(before);
        }
    }

    @Test
    void ownerRecoveryIsOffByDefaultAndSetupCodeComesFromTheEnvironment() throws Exception {
        var properties = MainProperties.load();
        assertEquals("${APP_RECOVERY_ENABLED:false}", properties.getProperty("app.recovery.enabled"));
        assertEquals("${APP_SETUP_CODE:}", properties.getProperty("app.setup-code"));
    }
}
