package com.tally.backgroundservice.logging;

import com.tally.backgroundservice.config.SettingsStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Deletes old log files (default: older than 3 months).
 *
 * Runs once at start-up and then every 24 hours.
 *
 * Safety rules:
 *  - only files named dd-MM-yyyy.log are ever deleted (current.log and anything else stay)
 *  - the age comes from the DATE IN THE FILE NAME, not from the "modified" time,
 *    because copying or restoring files changes the modified time
 *  - every deletion is written to the log
 */
public class LogCleaner {

    private final DailyLogger logger;
    private final SettingsStore settingsStore;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "log-cleaner");
        t.setDaemon(true);
        return t;
    });

    public LogCleaner(DailyLogger logger, SettingsStore settingsStore) {
        this.logger = logger;
        this.settingsStore = settingsStore;
    }

    /** Starts the cleaner: first run now, then every 24 hours. */
    public void start() {
        executor.scheduleAtFixedRate(this::cleanNow, 0, 24, TimeUnit.HOURS);
    }

    public void stop() {
        executor.shutdownNow();
    }

    /**
     * Deletes dated log files older than the retention period.
     *
     * @return how many files were deleted
     */
    public int cleanNow() {
        int deleted = 0;
        try {
            logger.rotateIfNeeded();   // also makes sure midnight rename happened

            int months = Math.max(1, settingsStore.get().logRetentionMonths);
            LocalDate cutoff = LocalDate.now().minusMonths(months);

            Path dir = logger.getDirectory();
            if (!Files.isDirectory(dir)) {
                return 0;
            }
            try (Stream<Path> files = Files.list(dir)) {
                for (Path file : (Iterable<Path>) files::iterator) {
                    String name = file.getFileName().toString();
                    LocalDate date = DailyLogger.parseFileDate(name);
                    if (date != null && date.isBefore(cutoff)) {
                        try {
                            Files.delete(file);
                            deleted++;
                            logger.info("Deleted old log " + name + " (older than " + months + " month(s)).");
                        } catch (IOException e) {
                            logger.warn("Could not delete old log " + name + ": " + e.getMessage());
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Log cleanup failed: " + e);
        }
        return deleted;
    }
}
