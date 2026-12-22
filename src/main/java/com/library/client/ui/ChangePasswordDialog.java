package com.library.client.ui;

import com.library.client.net.LibraryClient;
import com.library.common.net.Response;

import javax.swing.*;
import java.awt.*;

/**
 * Hộp thoại Đổi mật khẩu dùng chung cho cả Sinh viên và Thủ thư sau khi đã đăng nhập.
 */
public class ChangePasswordDialog extends JDialog {
    private final LibraryClient client;
    private final JPasswordField currentPasswordField = new JPasswordField(20);
    private final JPasswordField newPasswordField = new JPasswordField(20);
    private final JPasswordField confirmPasswordField = new JPasswordField(20);
    private final JButton saveButton = new JButton("Đổi mật khẩu");
    private final JButton cancelButton = new JButton("Hủy");

    public ChangePasswordDialog(Frame owner, LibraryClient client, String username) {
        super(owner, "Đổi mật khẩu tài khoản: " + username, true);
        this.client = client;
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

        addRow(formPanel, gbc, 0, "Mật khẩu hiện tại:", currentPasswordField);
        addRow(formPanel, gbc, 1, "Mật khẩu mới:", newPasswordField);
        addRow(formPanel, gbc, 2, "Xác nhận mật khẩu mới:", confirmPasswordField);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        saveButton.addActionListener(e -> onSubmit());
        cancelButton.addActionListener(e -> dispose());
        confirmPasswordField.addActionListener(e -> onSubmit());

        buttonPanel.add(saveButton);
        buttonPanel.add(cancelButton);

        add(formPanel, BorderLayout.CENTER);
        add(buttonPanel, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(saveButton);
    }

    private static void addRow(JPanel panel, GridBagConstraints gbc, int row, String label, JComponent field) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        panel.add(new JLabel(label), gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        panel.add(field, gbc);
    }

    private void onSubmit() {
        if (client == null || !client.isConnected()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Hiện tại đang mất kết nối tới Server. Không thể lưu mật khẩu mới.",
                    "Mất kết nối",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        String oldPass = new String(currentPasswordField.getPassword());
        String newPass = new String(newPasswordField.getPassword());
        String confirmPass = new String(confirmPasswordField.getPassword());

        if (oldPass.isBlank() || newPass.isBlank() || confirmPass.isBlank()) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập đầy đủ các trường mật khẩu.", "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (newPass.length() < 3) {
            JOptionPane.showMessageDialog(this, "Mật khẩu mới phải có ít nhất 3 ký tự.", "Mật khẩu quá ngắn", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!newPass.equals(confirmPass)) {
            JOptionPane.showMessageDialog(this, "Xác nhận mật khẩu mới không khớp.", "Không khớp", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (newPass.equals(oldPass)) {
            JOptionPane.showMessageDialog(this, "Mật khẩu mới phải khác mật khẩu hiện tại.", "Mật khẩu trùng", JOptionPane.WARNING_MESSAGE);
            return;
        }

        setControlsEnabled(false);
        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.changePassword(oldPass, newPass);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                setControlsEnabled(true);
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        JOptionPane.showMessageDialog(
                                ChangePasswordDialog.this,
                                "Lỗi kết nối khi đổi mật khẩu: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối",
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }
                    if (resp.isOk()) {
                        JOptionPane.showMessageDialog(
                                ChangePasswordDialog.this,
                                "Đổi mật khẩu thành công!",
                                "Thành công",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                        dispose();
                    } else {
                        JOptionPane.showMessageDialog(
                                ChangePasswordDialog.this,
                                resp.getMessage() != null ? resp.getMessage() : "Không thể đổi mật khẩu",
                                "Đổi mật khẩu thất bại",
                                JOptionPane.ERROR_MESSAGE
                        );
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(ChangePasswordDialog.this, "Lỗi: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void setControlsEnabled(boolean enabled) {
        currentPasswordField.setEnabled(enabled);
        newPasswordField.setEnabled(enabled);
        confirmPasswordField.setEnabled(enabled);
        saveButton.setEnabled(enabled);
        cancelButton.setEnabled(enabled);
    }
}
