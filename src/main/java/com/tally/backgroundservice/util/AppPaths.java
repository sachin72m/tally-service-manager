package com.tally.backgroundservice.util;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Decides where the app keeps its files.
 *
 *   <home>/config/settings.json
 *   <home>/config/companies.json
 *   <home>/logs/current.log
 *   <home>/app.lock
 *
 * <home> is:
 *   1. the folder given with  -Dtally.home=...  (if you pass it), else
 *   2. the folder that contains the JAR file (when started with java -jar), else
 *   3. the current working folder (when started from VS Code).
 *
 * Using the JAR folder means the app finds its files even when it is started from
 * the Windows Startup folder or Task Scheduler, where the "working folder" is unreliable.
 */
public final class AppPaths {

    private static final Path BASE = resolveBase();

    private AppPaths() {
        // Utility class: no objects needed.
    }

    public static Path baseDir()   { return BASE; }
    public static Path configDir() { return BASE.resolve("config"); }
    public static Path logsDir()   { return BASE.resolve("logs"); }
    public static Path lockFile()  { return BASE.resolve("app.lock"); }

    private static Path resolveBase() {
        // 1. Explicit override.
        String override = System.getProperty("tally.home");
        if (override != null && !override.isBlank()) {
            return Paths.get(override).toAbsolutePath();
        }
        // 2. Folder of the running JAR.
        try {
            Path location = Paths.get(AppPaths.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            if (Files.isRegularFile(location)
                    && location.toString().toLowerCase().endsWith(".jar")) {
                return location.toAbsolutePath().getParent();
            }
        } catch (Exception ignored) {
            // fall through to the working folder
        }
        // 3. Working folder (IDE / VS Code run).
        return Paths.get(System.getProperty("user.dir")).toAbsolutePath();
    }
}
