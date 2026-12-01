package com.tally.backgroundservice.config;

import com.tally.backgroundservice.model.AppSettings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Loads, validates and saves the application settings (config/settings.json).
 *
 * Same safety rules as CompanyStore:
 *  - file missing -> created with default values
 *  - file broken  -> ".bak" tried, then the last good settings stay in use
 *  - Save validates first; a failed save never changes the running settings
 */
public class SettingsStore {

    private final Path file;

    /** Current good settings, read by the scheduler and the launcher. */
    private volatile AppSettings settings = new AppSettings();

    private volatile Consumer<String> logSink = System.out::println;

    public SettingsStore(Path file) {
        this.file = file;
    }

    /** Lets the app send this class's messages to the day-wise log. */
    public void setLogSink(Consumer<String> logSink) {
        this.logSink = logSink;
    }

    /** Call once at start-up. Creates settings.json with defaults if it is missing. */
    public synchronized void init() {
        try {
            if (!Files.exists(file)) {
                logSink.accept("settings.json not found. Creating it with default values.");
                JsonFiles.writeSafely(file, new AppSettings());
            }
        } catch (IOException e) {
            logSink.accept("Could not create settings.json: " + e.getMessage());
        }
        reload();
    }

    /**
     * Reads the file and replaces the in-memory settings if the file is valid.
     *
     * @return true if valid settings were loaded
     */
    public synchronized boolean reload() {
        Path backup = file.resolveSibling(file.getFileName() + ".bak");
        for (Path candidate : new Path[] {file, backup}) {
            if (!Files.exists(candidate)) {
                continue;
            }
            try {
                AppSettings loaded = JsonFiles.MAPPER.readValue(candidate.toFile(), AppSettings.class);
                String error = validate(loaded);
                if (error != null) {
                    logSink.accept("Ignoring " + candidate.getFileName() + ": " + error);
                    continue;
                }
                settings = loaded;
                logSink.accept("Settings loaded from " + candidate.getFileName());
                return true;
            } catch (IOException e) {
                logSink.accept("Cannot read " + candidate.getFileName() + ": " + e.getMessage());
            }
        }
        logSink.accept("Keeping the last good settings.");
        return false;
    }

    /**
     * Returns the current settings. Treat the returned object as read-only;
     * to change settings, build a new AppSettings and call save().
     */
    public AppSettings get() {
        return settings;
    }

    /**
     * Validates and saves new settings. They are used from the next cycle.
     *
     * @throws IllegalArgumentException if a value is invalid (message can be shown to the user)
     * @throws IOException              if the file could not be written
     */
    public synchronized void save(AppSettings newSettings) throws IOException {
        String error = validate(newSettings);
        if (error != null) {
            throw new IllegalArgumentException(error);   // nothing is saved
        }
        JsonFiles.writeSafely(file, newSettings);        // backup + safe write
        settings = newSettings;
        logSink.accept("Settings saved.");
    }

    /**
     * Checks the values.
     *
     * Note: apiUrl, functionName and tdlPath may be empty while you are still setting up,
     * so they are NOT checked here. The scheduler skips a cycle (and logs a message)
     * when apiUrl or functionName is missing.
     *
     * @return null if valid, otherwise a message describing the problem
     */
    public static String validate(AppSettings s) {
        if (s == null) {
            return "Settings are missing.";
        }
        if (s.checkIntervalMinutes < 1) {
            return "Check interval must be at least 1 minute.";
        }
        if (s.batchSize < 1 || s.batchSize > 10) {
            return "Batch size must be between 1 and 10.";
        }
        if (s.timeoutMinutes < 1) {
            return "Timeout must be at least 1 minute.";
        }
        if (s.logRetentionMonths < 1) {
            return "Log retention must be at least 1 month.";
        }
        if (s.tallyExePath == null || s.tallyExePath.isBlank()) {
            return "Tally.exe path is required.";
        }
        return null;
    }
}
