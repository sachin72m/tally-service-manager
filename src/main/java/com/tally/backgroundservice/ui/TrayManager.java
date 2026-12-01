package com.tally.backgroundservice.ui;

import com.tally.backgroundservice.service.ImportScheduler;
import com.tally.backgroundservice.service.ServiceStatus;

import javax.swing.SwingUtilities;
import java.awt.AWTException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.time.format.DateTimeFormatter;

/**
 * The icon near the Windows clock.
 *
 * Colours:  green  = running, waiting for the next check
 *           yellow = Tally is processing companies
 *           grey   = paused by the user
 *           red    = problem (API error, setup incomplete)
 *
 * Double-click opens the manager window.
 * Right-click menu: Open Manager, Check Now, Pause/Resume, Exit.
 */
public class TrayManager {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final ServiceStatus status;
    private final ImportScheduler scheduler;
    private final ManagerWindow window;
    private final Runnable exitAction;

    private TrayIcon trayIcon;
    private MenuItem pauseItem;

    public TrayManager(ServiceStatus status, ImportScheduler scheduler,
                       ManagerWindow window, Runnable exitAction) {
        this.status = status;
        this.scheduler = scheduler;
        this.window = window;
        this.exitAction = exitAction;
    }

    /** Adds the icon to the system tray. If the tray is not available, the window is shown instead. */
    public void install() {
        if (!SystemTray.isSupported()) {
            window.showWindow();
            return;
        }

        PopupMenu menu = new PopupMenu();

        MenuItem open = new MenuItem("Open Manager");
        open.addActionListener(e -> SwingUtilities.invokeLater(window::showWindow));

        MenuItem checkNow = new MenuItem("Check Now");
        checkNow.addActionListener(e -> scheduler.checkNow());

        pauseItem = new MenuItem("Pause Checking");
        pauseItem.addActionListener(e -> scheduler.setPaused(!status.isPaused()));

        MenuItem exit = new MenuItem("Exit");
        exit.addActionListener(e -> SwingUtilities.invokeLater(exitAction));

        menu.add(open);
        menu.add(checkNow);
        menu.add(pauseItem);
        menu.addSeparator();
        menu.add(exit);

        trayIcon = new TrayIcon(createIcon(Color.GREEN.darker()), "Tally Import Manager", menu);
        trayIcon.setImageAutoSize(true);
        trayIcon.addActionListener(e -> SwingUtilities.invokeLater(window::showWindow));   // double-click

        try {
            SystemTray.getSystemTray().add(trayIcon);
        } catch (AWTException e) {
            window.showWindow();
            return;
        }

        status.addListener(() -> SwingUtilities.invokeLater(this::refresh));
        refresh();
    }

    /** Removes the icon (on exit). */
    public void remove() {
        if (trayIcon != null) {
            SystemTray.getSystemTray().remove(trayIcon);
        }
    }

    /** Updates colour, tooltip and the Pause/Resume text from the current status. */
    private void refresh() {
        if (trayIcon == null) {
            return;
        }
        Color color;
        String text;
        switch (status.getState()) {
            case PROCESSING -> { color = new Color(230, 180, 0); text = "Processing: " + status.getProcessing(); }
            case PAUSED     -> { color = Color.GRAY;             text = "Paused"; }
            case ERROR      -> { color = new Color(200, 30, 30); text = "Problem: " + status.getLastError(); }
            default         -> { color = new Color(30, 150, 60); text = "Running - waiting for next check"; }
        }
        trayIcon.setImage(createIcon(color));

        String lastCheck = status.getLastCheck() == null ? "-" : status.getLastCheck().format(TIME);
        String tip = "Tally Import Manager\n" + text + "\nLast check: " + lastCheck;
        // Windows limits the tooltip length.
        trayIcon.setToolTip(tip.length() > 120 ? tip.substring(0, 117) + "..." : tip);

        pauseItem.setLabel(status.isPaused() ? "Resume Checking" : "Pause Checking");
    }

    /** Draws a coloured round icon. No image files needed. */
    private static BufferedImage createIcon(Color color) {
        int size = 32;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(color);
        g.fillOval(3, 3, size - 6, size - 6);
        g.setColor(color.darker().darker());
        g.drawOval(3, 3, size - 6, size - 6);
        g.dispose();
        return img;
    }
}
