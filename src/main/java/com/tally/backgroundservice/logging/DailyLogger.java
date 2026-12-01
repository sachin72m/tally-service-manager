package com.tally.backgroundservice.logging;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Day-wise log writer.
 *
 * How the files look:
 *
 *   logs/current.log        <- today's log (all companies in one file)
 *   logs/29-11-2026.log     <- yesterday's log (renamed at midnight)
 *   logs/28-11-2026.log
 *   ...
 *
 * Line format:
 *   2026-11-30 10:05:12 [INFO ] [C001] Starting Tally ...
 *   2026-11-30 10:05:12 [ERROR] [SYSTEM] API check failed ...
 *
 * [SYSTEM] is used for messages that belong to no company. Company lines use the
 * company code, so the Logs tab can filter one company with a simple text search.
 *
 * Midnight: on every write we compare today's date with the date current.log belongs
 * to. If the day changed, current.log is renamed to dd-MM-yyyy.log and a new
 * current.log starts. If the app was switched off over midnight, init() does the same
 * rename for the leftover file using its last-modified date.
 *
 * Note: a Tally run that crosses midnight has its early lines in the old day's file
 * and its later lines in the new day's file (every line carries its own time stamp).
 */
public class DailyLogger {

    /** File-name date format, example: 28-11-2026 */
    public static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    /** Time stamp written at the start of every line. */
    private static final DateTimeFormatter LINE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** Matches archived file names such as 28-11-2026.log */
    private static final Pattern DATED_NAME = Pattern.compile("^\\d{2}-\\d{2}-\\d{4}\\.log$");

    private final Path dir;
    private final Path current;

    /** The day that current.log belongs to. */
    private LocalDate currentDate = LocalDate.now();

    public DailyLogger(Path logsDir) {
        this.dir = logsDir;
        this.current = logsDir.resolve("current.log");
    }

    /** Call once at start-up: creates the folder and archives a leftover file from an earlier day. */
    public synchronized void init() {
        try {
            Files.createDirectories(dir);
            if (Files.exists(current)) {
                LocalDate fileDay = Instant.ofEpochMilli(Files.getLastModifiedTime(current).toMillis())
                        .atZone(ZoneId.systemDefault()).toLocalDate();
                LocalDate today = LocalDate.now();
                if (fileDay.isBefore(today)) {
                    archive(fileDay);
                    currentDate = today;
                } else {
                    currentDate = fileDay;
                }
            } else {
                currentDate = LocalDate.now();
            }
        } catch (IOException e) {
            System.err.println("Logger init failed: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    public void info(String message)               { write("INFO ", "SYSTEM", message); }
    public void info(String code, String message)  { write("INFO ", code, message); }
    public void warn(String message)               { write("WARN ", "SYSTEM", message); }
    public void warn(String code, String message)  { write("WARN ", code, message); }
    public void error(String message)              { write("ERROR", "SYSTEM", message); }
    public void error(String code, String message) { write("ERROR", code, message); }

    private synchronized void write(String level, String code, String message) {
        try {
            rotateIfNeeded();
            String clean = message == null ? "" : message.replaceAll("\\R", " | ");
            String line = LocalDateTime.now().format(LINE_TIME)
                    + " [" + level + "] [" + code + "] " + clean;
            Files.createDirectories(dir);
            Files.writeString(current, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            System.out.println(line);   // also visible in the console when run from VS Code
        } catch (IOException e) {
            System.err.println("Cannot write log: " + e.getMessage());
        }
    }

    /** Renames current.log to the old date's file when the day has changed. Safe to call any time. */
    public synchronized void rotateIfNeeded() {
        LocalDate today = LocalDate.now();
        if (!today.equals(currentDate)) {
            try {
                archive(currentDate);
            } catch (IOException e) {
                System.err.println("Cannot archive log: " + e.getMessage());
            }
            currentDate = today;
        }
    }

    /**
     * Moves current.log to "dd-MM-yyyy.log" for the given day.
     * If that file already exists (app restarted during the day), the text is appended to it.
     */
    private void archive(LocalDate day) throws IOException {
        if (!Files.exists(current)) {
            return;
        }
        if (Files.size(current) == 0) {
            Files.delete(current);
            return;
        }
        Path target = dir.resolve(day.format(FILE_DATE) + ".log");
        if (Files.exists(target)) {
            Files.write(target, Files.readAllBytes(current), StandardOpenOption.APPEND);
            Files.delete(current);
        } else {
            Files.move(current, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ------------------------------------------------------------------
    // Reading helpers for the Logs tab and the cleaner
    // ------------------------------------------------------------------

    /** The folder that holds the logs. */
    public Path getDirectory() {
        return dir;
    }

    /** Returns the log file for a day: current.log for today, dd-MM-yyyy.log for older days. */
    public Path fileFor(LocalDate date) {
        if (date.equals(LocalDate.now())) {
            return current;
        }
        return dir.resolve(date.format(FILE_DATE) + ".log");
    }

    /** All days that have a log, newest first. Today is always included. */
    public List<LocalDate> getAvailableDates() {
        List<LocalDate> dates = new ArrayList<>();
        dates.add(LocalDate.now());
        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                files.map(p -> p.getFileName().toString())
                        .filter(n -> DATED_NAME.matcher(n).matches())
                        .forEach(n -> {
                            LocalDate d = parseFileDate(n);
                            if (d != null && !dates.contains(d)) {
                                dates.add(d);
                            }
                        });
            } catch (IOException ignored) {
                // show only today if the folder cannot be listed
            }
        }
        dates.sort((a, b) -> b.compareTo(a));
        return dates;
    }

    /**
     * Turns "28-11-2026.log" into a date.
     *
     * @return the date, or null if the name is not a valid dated log name
     */
    public static LocalDate parseFileDate(String fileName) {
        if (fileName == null || !DATED_NAME.matcher(fileName).matches()) {
            return null;
        }
        try {
            return LocalDate.parse(fileName.substring(0, 10), FILE_DATE);
        } catch (Exception e) {
            return null;    // looks like a date but is not (for example 45-13-2026)
        }
    }
}
