package com.tally.backgroundservice.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.tally.backgroundservice.model.Company;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Loads, validates and saves the company list (config/companies.json).
 *
 * Rules:
 *  - First run: the file is created from DefaultCompanies.
 *  - Save works only if every company has code, name and number filled.
 *  - Duplicate codes are rejected.
 *  - If saving fails for any reason, the list in memory and the old file stay unchanged,
 *    so the service keeps running with the last good data.
 *  - If the file is broken at load time, the ".bak" copy is tried, then the last good list.
 *
 * Thread safety: the scheduler thread reads, the UI thread saves. The map is immutable
 * and is replaced as a whole ("volatile"), so readers never see a half-updated list.
 */
public class CompanyStore {

    private final Path file;

    /** Current good list. Key = upper-case code, so lookups ignore case. */
    private volatile Map<String, Company> companies = Map.of();

    /** Where messages go. Default is the console; Main points it to DailyLogger. */
    private volatile Consumer<String> logSink = System.out::println;

    public CompanyStore(Path file) {
        this.file = file;
    }

    /** Lets the app send this class's messages to the day-wise log. */
    public void setLogSink(Consumer<String> logSink) {
        this.logSink = logSink;
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    /**
     * Call once at start-up.
     * Creates companies.json from DefaultCompanies if it does not exist, then loads it.
     */
    public synchronized void init() {
        try {
            if (!Files.exists(file)) {
                logSink.accept("companies.json not found. Creating it from the default list.");
                JsonFiles.writeSafely(file, DefaultCompanies.get());
            }
        } catch (IOException e) {
            logSink.accept("Could not create companies.json: " + e.getMessage());
        }
        reload();
    }

    /**
     * Reads the file and replaces the in-memory list, but only if the file is valid.
     * On failure the previous list stays in use.
     *
     * @return true if a valid list was loaded
     */
    public synchronized boolean reload() {
        // Try the main file first, then the backup.
        Path backup = file.resolveSibling(file.getFileName() + ".bak");
        for (Path candidate : List.of(file, backup)) {
            if (!Files.exists(candidate)) {
                continue;
            }
            try {
                List<Company> list = JsonFiles.MAPPER.readValue(
                        candidate.toFile(), new TypeReference<List<Company>>() {});
                String error = validate(list);
                if (error != null) {
                    logSink.accept("Ignoring " + candidate.getFileName() + ": " + error);
                    continue;
                }
                companies = toMap(list);
                logSink.accept("Companies loaded from " + candidate.getFileName()
                        + ": " + companies.size());
                return true;
            } catch (IOException e) {
                logSink.accept("Cannot read " + candidate.getFileName() + ": " + e.getMessage());
            }
        }

        // Both files failed. If we already have a list in memory we simply keep it.
        if (companies.isEmpty()) {
            companies = toMap(DefaultCompanies.get());
            logSink.accept("No valid company file. Using the built-in default list.");
        } else {
            logSink.accept("Keeping the last good company list (" + companies.size() + ").");
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Reading (used by BatchRunner and the Companies tab)
    // ------------------------------------------------------------------

    /**
     * Finds a company by the code received from the API (case-insensitive).
     *
     * @return the company, or null if the code is unknown
     */
    public Company findByCode(String code) {
        if (code == null) {
            return null;
        }
        return companies.get(code.trim().toUpperCase());
    }

    /** Returns a copy of all companies sorted by code, for showing in the table. */
    public List<Company> getAll() {
        List<Company> list = new ArrayList<>(companies.values());
        list.sort(Comparator.comparing(Company::code, String.CASE_INSENSITIVE_ORDER));
        return Collections.unmodifiableList(list);
    }

    // ------------------------------------------------------------------
    // Saving (used by the Companies tab "Save" button)
    // ------------------------------------------------------------------

    /**
     * Validates and saves the complete company list.
     * The memory list is replaced only after the file was written successfully.
     *
     * @param newList the full list as shown in the table
     * @throws IllegalArgumentException if a field is empty or a code is duplicated
     *                                  (message is meant to be shown to the user)
     * @throws IOException              if the file could not be written
     */
    public synchronized void save(List<Company> newList) throws IOException {
        // Clean up spaces first, so " C001 " and "C001" are treated the same.
        List<Company> cleaned = new ArrayList<>();
        for (Company c : newList) {
            cleaned.add(new Company(trim(c.code()), trim(c.name()), trim(c.number())));
        }

        String error = validate(cleaned);
        if (error != null) {
            throw new IllegalArgumentException(error);   // nothing is saved
        }

        JsonFiles.writeSafely(file, cleaned);            // backup + safe write
        companies = toMap(cleaned);                      // used from the next cycle
        logSink.accept("Companies saved: " + cleaned.size());
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /**
     * Checks the whole list.
     *
     * @return null if the list is valid, otherwise a message explaining the first problem
     */
    public static String validate(List<Company> list) {
        if (list == null || list.isEmpty()) {
            return "The company list is empty.";
        }
        Map<String, Integer> seen = new LinkedHashMap<>();
        int row = 0;
        for (Company c : list) {
            row++;
            if (c == null || isBlank(c.code()) || isBlank(c.name()) || isBlank(c.number())) {
                return "Row " + row + ": Code, Name and Number are all required.";
            }
            String key = c.code().trim().toUpperCase();
            if (seen.containsKey(key)) {
                return "Row " + row + ": code '" + c.code() + "' is already used in row "
                        + seen.get(key) + ".";
            }
            seen.put(key, row);
        }
        return null;
    }

    /** Builds the lookup map (key = upper-case code), keeping the original order. */
    private static Map<String, Company> toMap(List<Company> list) {
        Map<String, Company> map = new LinkedHashMap<>();
        for (Company c : list) {
            map.put(c.code().trim().toUpperCase(), c);
        }
        return Collections.unmodifiableMap(map);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }
}
