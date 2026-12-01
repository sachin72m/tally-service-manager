package com.tally.backgroundservice.ui;

import com.tally.backgroundservice.config.CompanyStore;
import com.tally.backgroundservice.model.Company;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Companies tab: add, edit, delete companies and Save.
 *
 *  - Double-click a cell to edit it.
 *  - Add / Delete change only the table on screen.
 *  - Nothing is stored until you press Save. Save checks that every row has
 *    Code, Name and Number, and that no code is repeated. If anything is wrong,
 *    a message is shown and NOTHING is saved (the service keeps using the last good list).
 *  - Saved changes are used from the next check; no restart needed.
 */
public class CompaniesPanel extends JPanel {

    private final CompanyStore store;

    private final DefaultTableModel model = new DefaultTableModel(new String[] {"Code", "Name", "Number"}, 0);
    private final JTable table = new JTable(model);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
    private final JTextField searchField = new JTextField(20);
    private final JLabel countLabel = new JLabel();

    public CompaniesPanel(CompanyStore store) {
        this.store = store;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        // ---- top: search ----
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        top.add(new JLabel("Search:"));
        top.add(searchField);
        top.add(countLabel);
        add(top, BorderLayout.NORTH);

        // ---- centre: table ----
        table.setRowSorter(sorter);
        table.setRowHeight(24);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);   // keep a half-typed cell on focus loss
        add(new JScrollPane(table), BorderLayout.CENTER);

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });

        // ---- bottom: buttons ----
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        JButton add = new JButton("Add");
        JButton delete = new JButton("Delete");
        JButton save = new JButton("Save");
        JButton reload = new JButton("Reload from file");
        add.addActionListener(e -> addRow());
        delete.addActionListener(e -> deleteSelected());
        save.addActionListener(e -> save());
        reload.addActionListener(e -> reload());
        buttons.add(add);
        buttons.add(delete);
        buttons.add(save);
        buttons.add(reload);
        buttons.add(new JLabel("   Changes are used from the next check after you press Save."));
        add(buttons, BorderLayout.SOUTH);

        loadTable();
    }

    // ------------------------------------------------------------------

    /** Fills the table from the store. */
    private void loadTable() {
        model.setRowCount(0);
        for (Company c : store.getAll()) {
            model.addRow(new Object[] {c.code(), c.name(), c.number()});
        }
        updateCount();
    }

    private void applyFilter() {
        String text = searchField.getText().trim();
        if (text.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(text)));
        }
        updateCount();
    }

    private void updateCount() {
        countLabel.setText("   Showing " + table.getRowCount() + " of " + model.getRowCount() + " companies");
    }

    /** Adds an empty row at the end and starts editing its Code cell. */
    private void addRow() {
        searchField.setText("");                 // make sure the new row is not filtered out
        model.addRow(new Object[] {"", "", ""});
        int viewRow = table.convertRowIndexToView(model.getRowCount() - 1);
        if (viewRow >= 0) {
            table.setRowSelectionInterval(viewRow, viewRow);
            table.scrollRectToVisible(table.getCellRect(viewRow, 0, true));
            table.editCellAt(viewRow, 0);
            table.requestFocusInWindow();
        }
        updateCount();
    }

    /** Removes the selected rows from the table (not saved until Save). */
    private void deleteSelected() {
        stopEditing();
        int[] viewRows = table.getSelectedRows();
        if (viewRows.length == 0) {
            JOptionPane.showMessageDialog(this, "Select one or more rows first.");
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Remove " + viewRows.length + " selected row(s)?\n(They are deleted from the file only when you press Save.)",
                "Delete", JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        // Convert to model rows and delete from the bottom up so indexes stay correct.
        int[] modelRows = new int[viewRows.length];
        for (int i = 0; i < viewRows.length; i++) {
            modelRows[i] = table.convertRowIndexToModel(viewRows[i]);
        }
        Arrays.sort(modelRows);
        for (int i = modelRows.length - 1; i >= 0; i--) {
            model.removeRow(modelRows[i]);
        }
        updateCount();
    }

    /** Validates and saves everything in the table. */
    private void save() {
        stopEditing();
        List<Company> list = new ArrayList<>();
        for (int r = 0; r < model.getRowCount(); r++) {
            list.add(new Company(cell(r, 0), cell(r, 1), cell(r, 2)));
        }
        try {
            store.save(list);
            loadTable();                         // show the cleaned, sorted list
            JOptionPane.showMessageDialog(this,
                    "Saved " + list.size() + " companies.\nThe new list is used from the next check.");
        } catch (IllegalArgumentException e) {
            // Validation problem: nothing was saved.
            JOptionPane.showMessageDialog(this, e.getMessage() + "\n\nNothing was saved.",
                    "Cannot save", JOptionPane.WARNING_MESSAGE);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not write the file:\n" + e.getMessage()
                    + "\n\nThe service keeps using the last good list.",
                    "Save failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Discards unsaved table changes and reads the file again. */
    private void reload() {
        stopEditing();
        store.reload();
        loadTable();
    }

    private String cell(int row, int col) {
        Object v = model.getValueAt(row, col);
        return v == null ? "" : v.toString();
    }

    private void stopEditing() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
    }
}
