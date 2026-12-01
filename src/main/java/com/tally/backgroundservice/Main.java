package com.tally.backgroundservice;

import com.tally.backgroundservice.api.ReadyCompanyClient;
import com.tally.backgroundservice.config.CompanyStore;
import com.tally.backgroundservice.config.SettingsStore;
import com.tally.backgroundservice.logging.DailyLogger;
import com.tally.backgroundservice.logging.LogCleaner;
import com.tally.backgroundservice.model.AppSettings;
import com.tally.backgroundservice.service.BatchRunner;
import com.tally.backgroundservice.service.ImportScheduler;
import com.tally.backgroundservice.service.ServiceStatus;
import com.tally.backgroundservice.tally.TallyLauncher;
import com.tally.backgroundservice.ui.ManagerWindow;
import com.tally.backgroundservice.ui.TrayManager;
import com.tally.backgroundservice.util.AppPaths;
import com.tally.backgroundservice.util.SingleInstanceLock;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Start of the program. It only creates the parts and connects them:
 *
 *   DailyLogger        writes logs/current.log (+ day-wise files)
 *   SettingsStore      config/settings.json
 *   CompanyStore       config/companies.json
 *   TallyLauncher      starts one Tally instance
 *   BatchRunner        runs companies in batches of 2
 *   ImportScheduler    the 5-minute timer
 *   LogCleaner         deletes logs older than 3 months
 *   TrayManager + ManagerWindow   the screens
 */
public class Main {

    // Kept in static fields so the exit routine can reach them.
    private static ImportScheduler scheduler;
    private static BatchRunner batchRunner;
    private static TallyLauncher launcher;
    private static LogCleaner cleaner;
    private static TrayManager tray;
    private static ServiceStatus status;
    private static DailyLogger logger;

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());   // normal Windows look
        } catch (Exception ignored) {
            // default look is fine
        }

        // ---- 1. Only one copy may run ----
        if (!SingleInstanceLock.acquire(AppPaths.lockFile())) {
            JOptionPane.showMessageDialog(null,
                    "Tally Import Manager is already running.\nLook for its icon near the clock.",
                    "Already running", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        // ---- 2. Logging first, so everything else can write to it ----
        logger = new DailyLogger(AppPaths.logsDir());
        logger.init();
        logger.info("==== Tally Import Manager starting. Home folder: " + AppPaths.baseDir() + " ====");

        // ---- 3. Settings and companies ----
        SettingsStore settingsStore = new SettingsStore(AppPaths.configDir().resolve("settings.json"));
        settingsStore.setLogSink(logger::info);
        settingsStore.init();

        CompanyStore companyStore = new CompanyStore(AppPaths.configDir().resolve("companies.json"));
        companyStore.setLogSink(logger::info);
        companyStore.init();

        // ---- 4. The working parts ----
        status = new ServiceStatus();
        launcher = new TallyLauncher(logger);
        batchRunner = new BatchRunner(companyStore, settingsStore, launcher, status, logger);
        scheduler = new ImportScheduler(settingsStore, new ReadyCompanyClient(), batchRunner, status, logger);
        cleaner = new LogCleaner(logger, settingsStore);

        // If Windows shuts down / logs off, do not leave Tally processes behind.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> launcher.killAll()));

        // ---- 5. Screens (must be created on the Swing thread) ----
        SwingUtilities.invokeLater(() -> {
            ManagerWindow window = new ManagerWindow(status, scheduler, companyStore,
                    settingsStore, logger, Main::exitApp);
            tray = new TrayManager(status, scheduler, window, Main::exitApp);
            tray.install();

            // First run: settings are still empty, so open the window on the Settings tab.
            AppSettings s = settingsStore.get();
            boolean firstRun = s.apiUrl.isBlank() || s.functionName.isBlank();
            if (firstRun) {
                window.showSettingsTab();
            }

            // ---- 6. Go ----
            cleaner.start();
            scheduler.start();
        });
    }

    /** Stops everything and exits. Asks first if Tally is running. */
    private static void exitApp() {
        if (!status.getProcessing().isEmpty()) {
            int answer = JOptionPane.showConfirmDialog(null,
                    "Tally is running for: " + status.getProcessing()
                            + "\nExiting will stop these Tally instances (the companies stay on the API list"
                            + " and will be retried later).\n\nExit anyway?",
                    "Exit", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.YES_OPTION) {
                return;
            }
        }
        logger.info("==== Tally Import Manager exiting ====");
        scheduler.stop();
        batchRunner.stop();
        launcher.killAll();
        cleaner.stop();
        if (tray != null) {
            tray.remove();
        }
        System.exit(0);
    }
}
