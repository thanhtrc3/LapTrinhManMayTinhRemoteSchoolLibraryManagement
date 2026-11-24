package com.library.client.ui;

import com.library.common.model.Book;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;

/**
 * Hộp thoại Thêm / Sửa sách (Task B6 - GridBagLayout).
 */
public class BookDialog extends JDialog {
    private final JTextField titleField;
    private final JTextField authorField;
    private final JTextField categoryField;
    private final JSpinner yearSpinner;
    private final JSpinner copiesSpinner;
    private boolean confirmed;

    public BookDialog(Frame owner, Book existingBook) {
        super(owner, existingBook == null ? "Thêm sách mới" : "Sửa thông tin sách", true);
        int currentYear = LocalDate.now().getYear();
        this.titleField = new JTextField(22);
        this.authorField = new JTextField(22);
        this.categoryField = new JTextField(22);
        this.yearSpinner = new JSpinner(new SpinnerNumberModel(currentYear, 1900, 2100, 1));
        this.copiesSpinner = new JSpinner(new SpinnerNumberModel(1, 1, 500, 1));

        // Bỏ dấu phẩy ngăn cách hàng nghìn trong JSpinner năm xuất bản
        JSpinner.NumberEditor yearEditor = new JSpinner.NumberEditor(yearSpinner, "#");
        yearSpinner.setEditor(yearEditor);

        if (existingBook != null) {
            titleField.setText(existingBook.getTitle());
            authorField.setText(existingBook.getAuthor());
            categoryField.setText(existingBook.getCategory());
            if (existingBook.getPublishYear() >= 1900 && existingBook.getPublishYear() <= 2100) {
                yearSpinner.setValue(existingBook.getPublishYear());
            }
            copiesSpinner.setValue(Math.max(1, existingBook.getTotalCopies()));
        }

        initComponents();
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void initComponents() {
        setLayout(new BorderLayout(10, 10));

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(BorderFactory.createEmptyBorder(12, 16, 8, 16));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.anchor = GridBagConstraints.WEST;

        addRow(formPanel, gbc, 0, "Tựa sách:", titleField);
        addRow(formPanel, gbc, 1, "Tác giả:", authorField);
        addRow(formPanel, gbc, 2, "Thể loại:", categoryField);
        addRow(formPanel, gbc, 3, "Năm xuất bản:", yearSpinner);
        addRow(formPanel, gbc, 4, "Số bản sao:", copiesSpinner);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton saveButton = new JButton("Lưu");
        saveButton.setToolTipText("Lưu thông tin tựa sách và số bản sao");
        JButton cancelButton = new JButton("Hủy");
        cancelButton.setToolTipText("Đóng hộp thoại không lưu");

        saveButton.addActionListener(e -> onSave());
        cancelButton.addActionListener(e -> dispose());

        buttonPanel.add(saveButton);
        buttonPanel.add(cancelButton);

        add(formPanel, BorderLayout.CENTER);
        add(buttonPanel, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(saveButton);
    }

    private static void addRow(JPanel panel, GridBagConstraints gbc, int row, String label, JComponent comp) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        panel.add(new JLabel(label), gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        panel.add(comp, gbc);
    }

    private void onSave() {
        if (getTitleInput().isEmpty() || getAuthorInput().isEmpty() || getCategoryInput().isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Vui lòng nhập đầy đủ Tựa sách, Tác giả và Thể loại",
                    "Thiếu thông tin",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }
        confirmed = true;
        dispose();
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public String getTitleInput() {
        return titleField.getText() == null ? "" : titleField.getText().trim();
    }

    public String getAuthorInput() {
        return authorField.getText() == null ? "" : authorField.getText().trim();
    }

    public String getCategoryInput() {
        return categoryField.getText() == null ? "" : categoryField.getText().trim();
    }

    public int getPublishYearInput() {
        return (Integer) yearSpinner.getValue();
    }

    public int getCopiesInput() {
        return (Integer) copiesSpinner.getValue();
    }
}
