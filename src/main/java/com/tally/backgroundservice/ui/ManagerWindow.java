package com.tally.backgroundservice.ui;

import com.tally.backgroundservice.config.CompanyStore;
import com.tally.backgroundservice.config.SettingsStore;
import com.tally.backgroundservice.logging.DailyLogger;
import com.tally.backgroundservice.service.ImportScheduler;
import com.tally.backgroundservice.service.ServiceStatus;

import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JTabbedPane;
import javax.swing.WindowConstants;
import java.awt.Dimension;

/**
 * The main window with four tabs: Status, Companies, Logs, Settings.
 *
 * Closing the window with the X only HIDES it (the service keeps running in the
 * tray).
 * To really stop the app use File > Exit or the tray menu > Exit.
 */
public class ManagerWindow extends JFrame {

    private final JTabbedPane tabs = new JTabbedPane();

    public ManagerWindow(ServiceStatus status, ImportScheduler scheduler, CompanyStore companyStore,
            SettingsStore settingsStore, DailyLogger logger, Runnable exitAction) {
        super("Tally Service Manager");
        try {
            setIconImage(javax.imageio.ImageIO.read(getClass().getResource("/icons/app.png")));
        } catch (Exception ignored) {
            // if the image is missing, Java's default icon is used
        }
        setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE); // X = hide to tray
        setMinimumSize(new Dimension(820, 560));
        setSize(980, 640);
        setLocationRelativeTo(null);

        tabs.addTab("Status", new StatusPanel(status, scheduler));
        tabs.addTab("Companies", new CompaniesPanel(companyStore));
        tabs.addTab("Logs", new LogsPanel(logger));
        tabs.addTab("Settings", new SettingsPanel(settingsStore));
        add(tabs);

        // File menu
        JMenuBar bar = new JMenuBar();
        JMenu file = new JMenu("File");
        JMenuItem hide = new JMenuItem("Hide to tray");
        hide.addActionListener(e -> setVisible(false));
        JMenuItem exit = new JMenuItem("Exit");
        exit.addActionListener(e -> exitAction.run());
        file.add(hide);
        file.addSeparator();
        file.add(exit);
        bar.add(file);
        setJMenuBar(bar);
    }

    /** Shows the window and brings it to the front. */
    public void showWindow() {
        setVisible(true);
        setExtendedState(JFrame.NORMAL);
        toFront();
        requestFocus();
    }

    /** Opens the window directly on the Settings tab (used on first run). */
    public void showSettingsTab() {
        tabs.setSelectedIndex(3);
        showWindow();
    }
}
