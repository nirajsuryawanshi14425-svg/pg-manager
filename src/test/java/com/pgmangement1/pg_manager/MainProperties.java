package com.pgmangement1.pg_manager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Reads the real src/main/resources/application.properties straight from disk. Tests run with their own
 * src/test/resources/application.properties, so the production file is otherwise never looked at.
 */
final class MainProperties {

    static final Path FILE = Path.of("src/main/resources/application.properties");

    private MainProperties() {
    }

    static Properties load() throws IOException {
        Properties properties = new Properties();
        try (var in = Files.newInputStream(FILE)) {
            properties.load(in);
        }
        return properties;
    }

    /** One value of the production file, for places (such as suppliers) that cannot throw IOException. */
    static String get(String key) {
        try {
            return load().getProperty(key);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Keys that appear on more than one line (Properties.load would silently keep only the last one). */
    static List<String> duplicateKeys() throws IOException {
        List<String> seen = new ArrayList<>();
        List<String> duplicates = new ArrayList<>();
        for (String line : Files.readAllLines(FILE)) {
            String text = line.trim();
            if (text.isEmpty() || text.startsWith("#") || text.startsWith("!") || !text.contains("=")) {
                continue;
            }
            String key = text.substring(0, text.indexOf('=')).trim();
            if (seen.contains(key) && !duplicates.contains(key)) {
                duplicates.add(key);
            }
            seen.add(key);
        }
        return duplicates;
    }
}
