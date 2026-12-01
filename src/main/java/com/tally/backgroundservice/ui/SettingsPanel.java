package com.tally.backgroundservice.ui;

import com.tally.backgroundservice.config.SettingsStore;
import com.tally.backgroundservice.model.AppSettings;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;

/**
 * Settings tab: every value from AppSettings.
 * Save checks the values first; if anything is invalid nothing is saved.
 * New settings are used from the next check.
 */
public class SettingsPanel extends JPanel {

    private final SettingsStore store;

    private final JTextField tallyExe = new JTextField(40);
    // private final JTextField tdlPath = new JTextField(40);
    private final JTextField dataPath = new JTextField(40);
    private final JTextField functionName = new JTextField(30);
    private final JTextField apiUrl = new JTextField(40);
    private final JTextField apiKey = new JTextField(30);
    // private final JTextField apiKeyHeader = new JTextField(20);
    private final JSpinner interval = new JSpinner(new SpinnerNumberModel(5, 1, 1440, 1));
    private final JSpinner batchSize = new JSpinner(new SpinnerNumberModel(2, 1, 10, 1));
    private final JSpinner timeout = new JSpinner(new SpinnerNumberModel(30, 1, 1440, 1));
    private final JSpinner retention = new JSpinner(new SpinnerNumberModel(3, 1, 60, 1));

    public SettingsPanel(SettingsStore store) {
        this.store = store;
        setLayout(new GridBagLayout());
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

        int row = 0;
        addField(row++, "Tally.exe path:", tallyExe, browseButton(tallyExe));
        // addField(row++, "TDL file path (optional):", tdlPath, browseButton(tdlPath));
        addField(row++, "Company data path:", dataPath, browseFolderButton(dataPath));
        addField(row++, "TDL function name:", functionName, null);
        addField(row++, "API URL (ready companies):", apiUrl, null);
        addField(row++, "API key:", apiKey, null);
        // addField(row++, "API key header name:", apiKeyHeader, null);
        addField(row++, "Check interval (minutes):", interval, null);
        addField(row++, "Batch size (Tally at one time):", batchSize, null);
        addField(row++, "Timeout per company (minutes):", timeout, null);
        addField(row++, "Keep logs for (months):", retention, null);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        JButton save = new JButton("Save");
        JButton reload = new JButton("Reload from file");
        save.addActionListener(e -> save());
        reload.addActionListener(e -> {
            store.reload();
            load();
        });
        buttons.add(save);
        buttons.add(reload);
        buttons.add(new JLabel("   New settings are used from the next check."));

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row;
        c.gridwidth = 3;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(16, 0, 0, 0);
        add(buttons, c);

        c = new GridBagConstraints(); // filler pushes everything up
        c.gridx = 0;
        c.gridy = row + 1;
        c.weighty = 1;
        add(new JPanel(), c);

        load();
    }

    /** Copies the stored settings into the form. */
    private void load() {
        AppSettings s = store.get();
        tallyExe.setText(s.tallyExePath);
        // tdlPath.setText(s.tdlPath);
        dataPath.setText(s.dataPath);
        functionName.setText(s.functionName);
        apiUrl.setText(s.apiUrl);
        apiKey.setText(s.apiKey);
        // apiKeyHeader.setText(s.apiKeyHeader);
        interval.setValue(s.checkIntervalMinutes);
        batchSize.setValue(s.batchSize);
        timeout.setValue(s.timeoutMinutes);
        retention.setValue(s.logRetentionMonths);
    }

    /** Builds a new AppSettings from the form and saves it. */
    private void save() {
        AppSettings s = new AppSettings();
        s.tallyExePath = tallyExe.getText().trim();
        // s.tdlPath = tdlPath.getText().trim();
        s.dataPath = dataPath.getText().trim();
        s.functionName = functionName.getText().trim();
        s.apiUrl = apiUrl.getText().trim();
        s.apiKey = apiKey.getText().trim();
        // s.apiKeyHeader = apiKeyHeader.getText().trim();
        s.checkIntervalMinutes = (Integer) interval.getValue();
        s.batchSize = (Integer) batchSize.getValue();
        s.timeoutMinutes = (Integer) timeout.getValue();
        s.logRetentionMonths = (Integer) retention.getValue();

        try {
            store.save(s);
            JOptionPane.showMessageDialog(this, "Settings saved.\nThey are used from the next check.");
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this, e.getMessage() + "\n\nNothing was saved.",
                    "Cannot save", JOptionPane.WARNING_MESSAGE);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not write the file:\n" + e.getMessage(),
                    "Save failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ------------------------------------------------------------------

    private void addField(int row, String label, java.awt.Component field, JButton extra) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 0, 4, 12);
        add(new JLabel(label), c);

        c = new GridBagConstraints();
        c.gridx = 1;
        c.gridy = row;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 0, 4, 8);
        add(field, c);

        if (extra != null) {
            c = new GridBagConstraints();
            c.gridx = 2;
            c.gridy = row;
            c.anchor = GridBagConstraints.WEST;
            add(extra, c);
        }
    }

    /** "Browse..." button that fills a text field with the chosen file. */
    private JButton browseButton(JTextField target) {
        JButton b = new JButton("Browse...");
        b.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            File current = new File(target.getText().trim());
            if (current.getParentFile() != null && current.getParentFile().isDirectory()) {
                chooser.setCurrentDirectory(current.getParentFile());
            }
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                target.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        return b;
    }

    /** "Browse..." button that fills a text field with the chosen folder. */
    private JButton browseFolderButton(JTextField target) {
        JButton b = new JButton("Browse...");
        b.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            File current = new File(target.getText().trim());
            if (current.isDirectory()) {
                chooser.setCurrentDirectory(current);
            }
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                target.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        return b;
    }
}
