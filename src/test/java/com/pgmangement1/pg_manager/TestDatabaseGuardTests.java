package com.pgmangement1.pg_manager;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/** Fails loudly if tests are ever pointed at the real database or the real backup folder. */
@SpringBootTest
class TestDatabaseGuardTests {

    @Autowired
    private DataSource dataSource;

    @Value("${app.backup-dir}")
    private String backupDir;

    @Test
    void testsUseTheThrowAwayDatabase() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL().replace('\\', '/');
            assertTrue(url.contains("/target/test-db/"), "Tests must use target/test-db, but use: " + url);
            assertFalse(url.contains("pg-manager-data"), "Tests must never open the real database: " + url);
        }
    }

    @Test
    void testsUseTheThrowAwayBackupFolder() {
        String path = backupDir.replace('\\', '/');
        assertTrue(path.contains("target/test-backups"), "Tests must back up into target/: " + path);
        assertFalse(path.contains("pg-manager-backups"), "Tests must never touch the real backups: " + path);
    }
}
