package com.tally.backgroundservice.ui;

import com.tally.backgroundservice.logging.DailyLogger;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Logs tab: read the day-wise logs.
 *
 * - Date list: Today (current.log) and every older day (dd-MM-yyyy.log).
 * - Filter: type a company code (C001) or any text (error, timed out) to show
 * only matching lines.
 * - Refresh button, optional auto-refresh every 5 seconds, and Open Log Folder.
 *
 * The file is read in the background (SwingWorker) so a big log never freezes
 * the window.
 * At most the last 5000 matching lines are shown.
 */
public class LogsPanel extends JPanel {

    private static final int MAX_LINES = 5000;

    private final DailyLogger logger;

    private final JComboBox<LocalDate> dateBox = new JComboBox<>();
    private final JTextField filterField = new JTextField(14);
    private final JCheckBox autoRefresh = new JCheckBox("Auto-refresh (5 s)");
    private final JTextArea textArea = new JTextArea();
    private final JLabel infoLabel = new JLabel(" ");
    private final Timer autoTimer;

    /**
     * true while we fill the date list, so the combo box does not trigger loads.
     */
    private boolean updatingDates;

    public LogsPanel(DailyLogger logger) {
        this.logger = logger;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        // ---- top bar ----
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        top.add(new JLabel("Date:"));
        top.add(dateBox);
        top.add(new JLabel("Filter:"));
        top.add(filterField);
        JButton refresh = new JButton("Refresh");
        JButton openFolder = new JButton("Open Log Folder");
        top.add(refresh);
        top.add(autoRefresh);
        top.add(openFolder);
        add(top, BorderLayout.NORTH);

        // Show "Today (30-11-2026)" for today, plain date for older days.
        dateBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (value instanceof LocalDate d) {
                    String text = d.format(DailyLogger.FILE_DATE);
                    setText(d.equals(LocalDate.now()) ? "Today (" + text + ")" : text);
                }
                return this;
            }
        });

        // ---- log text ----
        textArea.setEditable(false);
        textArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        add(new JScrollPane(textArea), BorderLayout.CENTER);
        add(infoLabel, BorderLayout.SOUTH);

        // ---- actions ----
        refresh.addActionListener(e -> {
            reloadDates();
            loadLog();
        });
        dateBox.addActionListener(e -> {
            if (!updatingDates)
                loadLog();
        });
        // filterField.addActionListener(e -> loadLog()); // Enter key applies the
        // filter

        // Filter while typing. Waits 300 ms after the last key, so it does not reload
        // on every letter.
        Timer filterTimer = new Timer(300, e -> loadLog());
        filterTimer.setRepeats(false);
        filterField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                filterTimer.restart();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                filterTimer.restart();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                filterTimer.restart();
            }
        });
        openFolder.addActionListener(e -> openLogFolder());

        autoTimer = new Timer(5000, e -> {
            if (isShowing())
                loadLog();
        });
        autoRefresh.addActionListener(e -> {
            if (autoRefresh.isSelected())
                autoTimer.start();
            else
                autoTimer.stop();
        });

        reloadDates();
        loadLog();
    }

    /** Refills the date list and keeps the current selection if possible. */
    private void reloadDates() {
        LocalDate selected = (LocalDate) dateBox.getSelectedItem();
        updatingDates = true;
        try {
            dateBox.removeAllItems();
            for (LocalDate d : logger.getAvailableDates()) {
                dateBox.addItem(d);
            }
            if (selected != null) {
                dateBox.setSelectedItem(selected);
            }
            if (dateBox.getSelectedItem() == null && dateBox.getItemCount() > 0) {
                dateBox.setSelectedIndex(0);
            }
        } finally {
            updatingDates = false;
        }
    }

    /**
     * Reads the selected day's file in the background and shows the (filtered)
     * lines.
     */
    private void loadLog() {
        LocalDate date = (LocalDate) dateBox.getSelectedItem();
        if (date == null) {
            return;
        }
        Path file = logger.fileFor(date);
        String filter = filterField.getText().trim().toLowerCase();

        new SwingWorker<List<String>, Void>() {
            @Override
            protected List<String> doInBackground() throws Exception {
                if (!Files.exists(file)) {
                    return null;
                }
                String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                List<String> result = new ArrayList<>();
                for (String line : content.split("\\R")) {
                    if (filter.isEmpty() || line.toLowerCase().contains(filter)) {
                        result.add(line);
                    }
                }
                return result;
            }

            @Override
            protected void done() {
                try {
                    List<String> lines = get();
                    if (lines == null) {
                        textArea.setText("(no log file for this date)");
                        infoLabel.setText(" ");
                        return;
                    }
                    int total = lines.size();
                    if (total > MAX_LINES) {
                        lines = lines.subList(total - MAX_LINES, total);
                    }
                    textArea.setText(String.join("\n", lines));
                    textArea.setCaretPosition(textArea.getDocument().getLength()); // scroll to newest
                    infoLabel.setText(file.getFileName() + "  -  " + total + " line(s)"
                            + (total > MAX_LINES ? " (showing last " + MAX_LINES + ")" : ""));
                } catch (Exception e) {
                    textArea.setText("Could not read the log: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void openLogFolder() {
        try {
            Files.createDirectories(logger.getDirectory());
            Desktop.getDesktop().open(logger.getDirectory().toFile());
        } catch (IOException | UnsupportedOperationException e) {
            JOptionPane.showMessageDialog(this, "Log folder:\n" + logger.getDirectory());
        }
    }
}
