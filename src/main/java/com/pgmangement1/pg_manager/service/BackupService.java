package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.dto.BackupFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;


@Service
public class BackupService {
    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Pattern NAME = Pattern.compile("pgbackup-\\d{8}-\\d{6}\\.zip");
    private static final int KEEP = 14;

    private final DataSource dataSource;
    private final Path backupDir;

    public BackupService(DataSource dataSource, @Value("${app.backup-dir}") String dir) throws IOException {
        this.dataSource = dataSource;
        this.backupDir = Path.of(dir).toAbsolutePath().normalize();
        Files.createDirectories(backupDir);
    }

    public Path getBackupDir() {
        return backupDir;
    }

    public synchronized String backupNow() {
        String name = "pgbackup-" + LocalDateTime.now().format(FORMAT) + ".zip";
        String sqlPath = backupDir.resolve(name).toString().replace('\\', '/').replace("'", "''");

        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("BACKUP TO '" + sqlPath + "'");
        } catch (SQLException e) {
            throw new IllegalStateException("Backup failed: " + e.getMessage(), e);
        }

        deleteOldBackups();
        return name;
    }

    public List<BackupFile> listBackups() {
        try (Stream<Path> files = Files.list(backupDir)) {
            return files
                    .filter(p -> NAME.matcher(p.getFileName().toString()).matches())
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .map(this::toBackupFile)
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public Path resolveForDownload(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid backup name");
        }
        Path file = backupDir.resolve(name).normalize();
        if (!file.startsWith(backupDir) || !Files.isRegularFile(file)) {
            throw new IllegalArgumentException("Backup not found");
        }
        return file;
    }

    @Scheduled(cron = "0 0 2 * * *")
    public void dailyBackup() {
        try {
            backupNow();
        } catch (Exception e) {
            log.error("Daily backup failed", e);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void backupOnStartupIfNeeded() {
        List<BackupFile> existing = listBackups();
        boolean recent = !existing.isEmpty()
                && existing.get(0).getModified().isAfter(LocalDateTime.now().minusHours(20));
        if (!recent) {
            try {
                backupNow();
            } catch (Exception e) {
                log.error("Startup backup failed", e);
            }
        }
    }

    private void deleteOldBackups() {
        List<BackupFile> all = listBackups();
        for (int i = KEEP; i < all.size(); i++) {
            try {
                Files.deleteIfExists(backupDir.resolve(all.get(i).getName()));
            } catch (IOException e) {
                log.warn("Could not delete old backup {}", all.get(i).getName());
            }
        }
    }

    private BackupFile toBackupFile(Path path) {
        try {
            long sizeKb = Math.max(1, Files.size(path) / 1024);
            LocalDateTime modified = LocalDateTime.ofInstant(
                    Files.getLastModifiedTime(path).toInstant(), ZoneId.systemDefault());
            return new BackupFile(path.getFileName().toString(), sizeKb, modified);
        } catch (IOException e) {
            return new BackupFile(path.getFileName().toString(), 0, LocalDateTime.now());
        }
    }
}
