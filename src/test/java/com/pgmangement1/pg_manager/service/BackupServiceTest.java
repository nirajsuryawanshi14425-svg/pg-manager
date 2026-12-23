package com.pgmangement1.pg_manager.service;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Comparator;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * B4. Everything here lives under target/ (a throw-away test database): the real
 * ~/pg-manager-data and ~/pg-manager-backups are never touched.
 */
class BackupServiceTest {

    private Path root;
    private JdbcDataSource source;

    @BeforeEach
    void setUp() throws Exception {
        root = Path.of("target", "backup-test", UUID.randomUUID().toString()).toAbsolutePath();
        Files.createDirectories(root);
        source = new JdbcDataSource();
        source.setURL("jdbc:h2:file:" + root.resolve("source").toString().replace('\\', '/') + "/db");
        source.setUser("sa");
        try (Connection c = source.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE tenant(id INT PRIMARY KEY, name VARCHAR(50))");
            s.execute("INSERT INTO tenant VALUES (1, 'Ravi Kumar')");
        }
    }

    private BackupService service() throws IOException {
        return new BackupService(source, root.resolve("backups").toString());
    }

    @Test
    void backupIsCreatedVerifiedAndRestorableIntoATestDatabase() throws Exception {
        BackupService backups = service();
        String name = backups.backupNow();
        Path zip = backups.resolveForDownload(name);
        assertTrue(zip.startsWith(root), "test backups must stay under target/");
        assertDoesNotThrow(() -> BackupService.verifyBackup(zip));

        // restore into a separate test folder and read the data back
        Path restored = root.resolve("restored");
        Files.createDirectories(restored);
        try (ZipFile z = new ZipFile(zip.toFile())) {
            ZipEntry db = z.stream().filter(e -> e.getName().endsWith(".mv.db")).findFirst().orElseThrow();
            Path out = restored.resolve("db.mv.db");
            Files.copy(z.getInputStream(db), out);
        }
        JdbcDataSource copy = new JdbcDataSource();
        copy.setURL("jdbc:h2:file:" + restored.resolve("db").toString().replace('\\', '/'));
        copy.setUser("sa");
        try (Connection c = copy.getConnection(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT name FROM tenant WHERE id = 1")) {
            assertTrue(rs.next());
            assertEquals("Ravi Kumar", rs.getString(1));
        }
    }

    @Test
    void damagedOrEmptyBackupsAreRejected() throws Exception {
        Path garbage = root.resolve("garbage.zip");
        Files.writeString(garbage, "not a zip");
        assertThrows(IllegalStateException.class, () -> BackupService.verifyBackup(garbage));

        Path noDb = root.resolve("nodb.zip");
        try (OutputStream out = Files.newOutputStream(noDb); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("readme.txt"));
            zip.write("hello".getBytes());
            zip.closeEntry();
        }
        assertThrows(IllegalStateException.class, () -> BackupService.verifyBackup(noDb));
    }

    @Test
    void ownerOnlyPermissionsOnLinuxAndAndroid() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        BackupService backups = service();
        Path zip = backups.resolveForDownload(backups.backupNow());
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(zip));
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE),
                Files.getPosixFilePermissions(backups.getBackupDir()));
    }

    @Test
    void failedBackupLeavesNoPartialFileAndKeepsOldOnes() throws Exception {
        BackupService backups = service();
        String good = backups.backupNow();

        JdbcDataSource broken = new JdbcDataSource();
        broken.setURL("jdbc:h2:file:" + root.resolve("none").toString().replace('\\', '/') + "/x;IFEXISTS=TRUE");
        broken.setUser("sa");
        BackupService failing = new BackupService(broken, root.resolve("backups").toString());
        assertThrows(IllegalStateException.class, failing::backupNow);

        assertEquals(1, backups.listBackups().size());
        assertEquals(good, backups.listBackups().get(0).getName());
        try (var files = Files.list(root.resolve("backups"))) {
            assertEquals(1, files.count());
        }
    }
}
