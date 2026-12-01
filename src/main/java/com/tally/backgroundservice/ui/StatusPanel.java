package com.tally.backgroundservice.ui;

import com.tally.backgroundservice.service.ImportScheduler;
import com.tally.backgroundservice.service.ServiceStatus;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;

/**
 * Status tab: what the service is doing right now.
 * Updates when the status changes and once per second (for the "next check" countdown).
 */
public class StatusPanel extends JPanel {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");

    private final ServiceStatus status;
    // private final ImportScheduler scheduler;

    private final JLabel stateLabel = new JLabel();
    private final JLabel lastCheckLabel = new JLabel();
    private final JLabel nextCheckLabel = new JLabel();
    private final JLabel readyLabel = new JLabel();
    private final JLabel processingLabel = new JLabel();
    private final JLabel batchLabel = new JLabel();
    private final JLabel messageLabel = new JLabel();
    private final JLabel errorLabel = new JLabel();

    private final JButton pauseButton = new JButton("Pause Checking");
    private final JButton checkNowButton = new JButton("Check Now");

    public StatusPanel(ServiceStatus status, ImportScheduler scheduler) {
        this.status = status;
        // this.scheduler = scheduler;

        setLayout(new GridBagLayout());
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

        stateLabel.setFont(stateLabel.getFont().deriveFont(Font.BOLD, 16f));
        errorLabel.setForeground(new Color(190, 30, 30));

        int row = 0;
        addRow(row++, "Service state:", stateLabel);
        addRow(row++, "Last check:", lastCheckLabel);
        addRow(row++, "Next check:", nextCheckLabel);
        addRow(row++, "Companies ready (last check):", readyLabel);
        addRow(row++, "Tally running for:", processingLabel);
        addRow(row++, "Current batch:", batchLabel);
        addRow(row++, "Last message:", messageLabel);
        addRow(row++, "Problem:", errorLabel);

        // Buttons
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        pauseButton.addActionListener(e -> scheduler.setPaused(!status.isPaused()));
        checkNowButton.addActionListener(e -> scheduler.checkNow());
        buttons.add(pauseButton);
        buttons.add(checkNowButton);

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.gridy = row; c.gridwidth = 2;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(20, 0, 0, 0);
        add(buttons, c);

        // Filler so everything stays at the top.
        c = new GridBagConstraints();
        c.gridx = 0; c.gridy = row + 1; c.weighty = 1; c.gridwidth = 2;
        add(new JPanel(), c);

        // Refresh when something changes, and every second for the countdown.
        status.addListener(() -> SwingUtilities.invokeLater(this::refresh));
        new Timer(1000, e -> refresh()).start();
        refresh();
    }

    private void addRow(int row, String title, JLabel value) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.gridy = row;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 0, 4, 20);
        JLabel name = new JLabel(title);
        name.setFont(name.getFont().deriveFont(Font.BOLD));
        add(name, c);

        c = new GridBagConstraints();
        c.gridx = 1; c.gridy = row;
        c.anchor = GridBagConstraints.WEST;
        c.weightx = 1;
        c.insets = new Insets(4, 0, 4, 0);
        add(value, c);
    }

    /** Copies the current status into the labels. */
    private void refresh() {
        switch (status.getState()) {
            case PROCESSING -> { stateLabel.setText("PROCESSING"); stateLabel.setForeground(new Color(190, 140, 0)); }
            case PAUSED     -> { stateLabel.setText("PAUSED");     stateLabel.setForeground(Color.GRAY); }
            case ERROR      -> { stateLabel.setText("PROBLEM");    stateLabel.setForeground(new Color(190, 30, 30)); }
            default         -> { stateLabel.setText("RUNNING");    stateLabel.setForeground(new Color(30, 140, 60)); }
        }

        lastCheckLabel.setText(status.getLastCheck() == null ? "-" : status.getLastCheck().format(TIME));
        nextCheckLabel.setText(nextCheckText());
        readyLabel.setText(String.valueOf(status.getLastReadyCount()));

        Set<String> processing = status.getProcessing();
        processingLabel.setText(processing.isEmpty() ? "-" : String.join(", ", processing));

        batchLabel.setText(status.getCurrentBatch());
        messageLabel.setText(status.getLastMessage());
        errorLabel.setText(status.getLastError() == null ? "-" : status.getLastError());

        pauseButton.setText(status.isPaused() ? "Resume Checking" : "Pause Checking");
    }

    /** "in 3m 20s" countdown, or "-" while a cycle is running. */
    private String nextCheckText() {
        LocalDateTime next = status.getNextCheck();
        if (next == null) {
            return "-";
        }
        Duration d = Duration.between(LocalDateTime.now(), next);
        if (d.isNegative() || d.isZero()) {
            return "now";
        }
        return "in " + d.toMinutes() + "m " + d.minusMinutes(d.toMinutes()).toSeconds() + "s"
                + "   (" + next.format(DateTimeFormatter.ofPattern("HH:mm:ss")) + ")";
    }
}
