package com.tally.backgroundservice.service;

import com.tally.backgroundservice.config.CompanyStore;
import com.tally.backgroundservice.config.SettingsStore;
import com.tally.backgroundservice.logging.DailyLogger;
import com.tally.backgroundservice.model.AppSettings;
import com.tally.backgroundservice.model.Company;
import com.tally.backgroundservice.tally.TallyLauncher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Takes the list of company codes from the API and processes them in strict batches.
 *
 * Example with 5 ready companies and batch size 2:
 *
 *   Batch 1:  A + B   (2 Tally instances at the same time) -> wait until BOTH finish
 *   Batch 2:  C + D   (same)                               -> wait until BOTH finish
 *   Batch 3:  E       (one instance)                       -> wait until it finishes
 *
 * Rules:
 *  - duplicate codes in the API list are processed once
 *  - codes that are not in our company list are logged and skipped
 *  - a company that is already running is never started a second time
 *  - if the user pauses the service, the remaining batches are not started
 *    (those companies stay on the API list and are picked up after Resume)
 *  - one failing company never stops the others
 */
public class BatchRunner {

    private final CompanyStore companyStore;
    private final SettingsStore settingsStore;
    private final TallyLauncher launcher;
    private final ServiceStatus status;
    private final DailyLogger log;

    /** Worker threads that wait for Tally processes (daemon threads: they never block app exit). */
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tally-worker");
        t.setDaemon(true);
        return t;
    });

    /** Company codes running right now (safety net against double start). */
    private final Set<String> inProgress = ConcurrentHashMap.newKeySet();

    private volatile boolean stopRequested;

    public BatchRunner(CompanyStore companyStore, SettingsStore settingsStore,
                       TallyLauncher launcher, ServiceStatus status, DailyLogger log) {
        this.companyStore = companyStore;
        this.settingsStore = settingsStore;
        this.launcher = launcher;
        this.status = status;
        this.log = log;
    }

    /** Stops starting new batches and releases the worker threads. Called on exit. */
    public void stop() {
        stopRequested = true;
        pool.shutdownNow();
    }

    /**
     * Processes one full cycle. Blocks until every batch has finished.
     *
     * @param apiCodes company codes exactly as received from the API
     */
    public void run(List<String> apiCodes) {
        AppSettings settings = settingsStore.get();
        int batchSize = Math.max(1, settings.batchSize);

        // 1. Remove duplicates, match with our company list, skip unknown codes.
        Map<String, Company> todo = new LinkedHashMap<>();
        for (String raw : apiCodes) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String key = raw.trim().toUpperCase();
            if (todo.containsKey(key)) {
                log.warn(raw, "Duplicate code in the API list. Processed only once.");
                continue;
            }
            Company company = companyStore.findByCode(raw);
            if (company == null) {
                log.warn(raw, "Unknown company code (not in the company list). Skipped.");
                continue;
            }
            if (inProgress.contains(company.code())) {
                log.warn(company.code(), "Already running. Skipped.");
                continue;
            }
            todo.put(key, company);
        }

        List<Company> companies = new ArrayList<>(todo.values());
        log.info("Ready from API: " + apiCodes.size() + ", to process: " + companies.size()
                + ", batch size: " + batchSize);
        if (companies.isEmpty()) {
            return;
        }

        // 2. Process in batches.
        int totalBatches = (companies.size() + batchSize - 1) / batchSize;
        for (int i = 0, batchNo = 1; i < companies.size(); i += batchSize, batchNo++) {

            if (stopRequested) {
                return;
            }
            if (status.isPaused()) {
                int left = companies.size() - i;
                log.warn("Paused. " + left + " company(ies) not started; they stay on the API list.");
                break;
            }

            List<Company> batch = companies.subList(i, Math.min(i + batchSize, companies.size()));
            boolean ok = runOneBatch(batch, settings, batchNo, totalBatches);
            if (!ok) {
                return;   // interrupted (app is exiting)
            }
        }
        status.setCurrentBatch("-");
    }

    /**
     * Runs one batch: one thread per company, then waits for all of them.
     *
     * @return false if the wait was interrupted (app exiting)
     */
    private boolean runOneBatch(List<Company> batch, AppSettings settings, int batchNo, int totalBatches) {
        List<String> codes = new ArrayList<>();
        for (Company c : batch) {
            codes.add(c.code());
        }
        String label = "Batch " + batchNo + "/" + totalBatches + ": " + String.join(", ", codes);
        status.setCurrentBatch(label);
        log.info("Starting " + label);

        List<Callable<TallyLauncher.Outcome>> tasks = new ArrayList<>();
        for (Company company : batch) {
            tasks.add(() -> {
                inProgress.add(company.code());
                status.markProcessingStart(company.code());
                try {
                    return launcher.run(company, settings);
                } finally {
                    inProgress.remove(company.code());
                    status.markProcessingDone(company.code());
                }
            });
        }

        try {
            pool.invokeAll(tasks);          // blocks until every company in the batch is done
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        log.info("Finished " + label);
        return true;
    }
}
