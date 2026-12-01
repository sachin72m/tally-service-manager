package com.tally.backgroundservice.service;

import com.tally.backgroundservice.api.ReadyCompanyClient;
import com.tally.backgroundservice.config.SettingsStore;
import com.tally.backgroundservice.logging.DailyLogger;
import com.tally.backgroundservice.model.AppSettings;

import java.io.File;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The timer. Every X minutes (Settings tab, default 5) it runs one cycle:
 *
 * 1. call the API -> list of ready company codes
 * 2. nothing ready -> log it and wait
 * 3. something ready -> hand the list to BatchRunner (it blocks until all
 * batches finish)
 * 4. schedule the NEXT check X minutes after this cycle ended
 *
 * Because the next check is scheduled only AFTER the cycle ends, cycles can
 * never
 * overlap, even if Tally takes 20 minutes. The interval is read again each
 * time,
 * so a changed interval in Settings is used from the next cycle.
 */
public class ImportScheduler {

    private final SettingsStore settingsStore;
    private final ReadyCompanyClient client;
    private final BatchRunner batchRunner;
    private final ServiceStatus status;
    private final DailyLogger log;

    /** One thread: cycles are strictly one after another. */
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "import-scheduler");
        t.setDaemon(true);
        return t;
    });

    /** true while a cycle is running. */
    private final AtomicBoolean cycleRunning = new AtomicBoolean(false);

    private ScheduledFuture<?> nextRun;
    private volatile boolean stopped;

    public ImportScheduler(SettingsStore settingsStore, ReadyCompanyClient client,
            BatchRunner batchRunner, ServiceStatus status, DailyLogger log) {
        this.settingsStore = settingsStore;
        this.client = client;
        this.batchRunner = batchRunner;
        this.status = status;
        this.log = log;
    }

    // ------------------------------------------------------------------
    // Control (called by the tray menu and the Status tab)
    // ------------------------------------------------------------------

    /** Starts the timer. The first check runs a few seconds after start-up. */
    public void start() {
        log.info("Scheduler started. Check interval: " + settingsStore.get().checkIntervalMinutes + " minute(s).");
        scheduleNext(3);
    }

    /** Stops the timer for good (app exit). */
    public void stop() {
        stopped = true;
        executor.shutdownNow();
    }

    /** Pause or resume checking. A running batch is not interrupted. */
    public void setPaused(boolean paused) {
        status.setPaused(paused);
        if (paused) {
            log.info("Checking PAUSED by user.");
            status.setLastMessage("Paused");
        } else {
            log.info("Checking RESUMED by user.");
            status.setLastMessage("Resumed");
            checkNow();
        }
    }

    /**
     * "Check Now" button: runs a cycle immediately (ignored if one is already
     * running).
     */
    public void checkNow() {
        if (!cycleRunning.get()) {
            scheduleNext(0);
        }
    }

    // ------------------------------------------------------------------
    // The cycle
    // ------------------------------------------------------------------

    private void cycle() {
        if (!cycleRunning.compareAndSet(false, true)) {
            return; // safety: never two cycles at once
        }
        try {
            status.setNextCheck(null);

            // Paused: skip this check, but keep the timer going.
            if (status.isPaused()) {
                status.setLastMessage("Paused - check skipped");
                return;
            }

            AppSettings settings = settingsStore.get();

            // Settings must be complete before we can do anything.
            String problem = checkSetup(settings);
            if (problem != null) {
                log.warn("Setup incomplete: " + problem);
                status.setError("Setup incomplete: " + problem);
                status.setLastMessage("Setup incomplete");
                return;
            }

            // 1. Ask the API.
            status.setLastCheck(LocalDateTime.now());
            List<String> codes;
            ReadyCompanyClient.Result result;
            try {
                result = client.fetchReadyCodes(settings);
                codes = result.codes();
                status.clearError();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.error("API check failed: " + e);
                status.setError("API check failed: " + e.getMessage());
                status.setLastReadyCount(0);
                status.setLastMessage("API check failed");
                return;
            }

            status.setLastReadyCount(codes.size());

            // 2. Nothing ready (rs = 1): print the API's own message.
            if (codes.isEmpty()) {
                log.info("No Company Location found, API Message: " + result.message());
                status.setLastMessage("No Company Location found, API Message: " + result.message());
                return;
            }

            // 3. Process all batches (blocks until done).
            log.info("API returned " + codes.size() + " Location Code(s): " + codes
                    + " | API Message: " + result.message());
            status.setLastMessage("Processing " + codes.size() + " company(ies)...");
            batchRunner.run(codes);
            status.setLastMessage("Last cycle finished at "
                    + LocalDateTime.now().toLocalTime().withNano(0));

        } catch (Throwable t) {
            // Whatever goes wrong, the timer must survive.
            log.error("Unexpected error in cycle: " + t);
            status.setError("Unexpected error: " + t.getMessage());
        } finally {
            cycleRunning.set(false);
            int minutes = Math.max(1, settingsStore.get().checkIntervalMinutes);
            scheduleNext(minutes * 60L); // next check starts AFTER this cycle ended
        }
    }

    /** Replaces the planned next run. */
    private synchronized void scheduleNext(long delaySeconds) {
        if (stopped) {
            return;
        }
        try {
            if (nextRun != null) {
                nextRun.cancel(false);
            }
            nextRun = executor.schedule(this::cycle, delaySeconds, TimeUnit.SECONDS);
            status.setNextCheck(LocalDateTime.now().plusSeconds(delaySeconds));
        } catch (RejectedExecutionException ignored) {
            // executor already shut down (app exiting)
        }
    }

    /**
     * @return null if the settings are good enough to run a cycle, otherwise what
     *         is missing
     */
    private static String checkSetup(AppSettings s) {
        if (s.apiUrl == null || s.apiUrl.isBlank()) {
            return "API URL is empty (Settings tab).";
        }
        if (s.functionName == null || s.functionName.isBlank()) {
            return "TDL function name is empty (Settings tab).";
        }
        if (s.tallyExePath == null || !new File(s.tallyExePath.trim()).isFile()) {
            return "Tally.exe not found at: " + s.tallyExePath;
        }
        if (s.dataPath != null && !s.dataPath.isBlank() && !new File(s.dataPath.trim()).isDirectory()) {
            return "Company data path not found: " + s.dataPath;
        }
        return null;
    }
}
