package com.library.client.ui;

import com.library.client.config.ClientConfig;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;

/**
 * Hộp thoại cài đặt địa chỉ kết nối Server (Host & Port), lưu vào config.properties.
 */
public class SettingsDialog extends JDialog {
    private final ClientConfig config;
    private final JTextField hostField;
    private final JTextField portField;
    private boolean saved;

    public SettingsDialog(Frame owner, ClientConfig config) {
        super(owner, "Cài đặt kết nối Server", true);
        this.config = config;
        this.hostField = createPlaceholderTextField(ClientConfig.DEFAULT_HOST, 18);
        this.portField = createPlaceholderTextField(String.valueOf(ClientConfig.DEFAULT_PORT), 18);

        initComponents();
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void initComponents() {
        setLayout(new BorderLayout(10, 10));

        hostField.setText(config.getHost());
        portField.setText(String.valueOf(config.getPort()));

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(BorderFactory.createEmptyBorder(12, 16, 8, 16));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0;
        gbc.gridy = 0;
        formPanel.add(new JLabel("Host (IP):"), gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        formPanel.add(hostField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        formPanel.add(new JLabel("Port:"), gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        formPanel.add(portField, gbc);

        JLabel hintLabel = new JLabel("Để trống sẽ dùng mặc định 127.0.0.1:8888");
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.gridwidth = 2;
        formPanel.add(hintLabel, gbc);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton saveButton = new JButton("Lưu");
        saveButton.setToolTipText("Lưu địa chỉ Host và Port vào config.properties");
        JButton cancelButton = new JButton("Hủy");
        cancelButton.setToolTipText("Đóng hộp thoại không lưu thay đổi");

        saveButton.addActionListener(e -> onSave());
        cancelButton.addActionListener(e -> dispose());

        buttonPanel.add(saveButton);
        buttonPanel.add(cancelButton);

        add(formPanel, BorderLayout.CENTER);
        add(buttonPanel, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(saveButton);
    }

    private void onSave() {
        String rawPort = portField.getText() == null ? "" : portField.getText().trim();
        if (!rawPort.isEmpty()) {
            try {
                int p = Integer.parseInt(rawPort);
                if (p < 1 || p > 65535) {
                    JOptionPane.showMessageDialog(
                            this,
                            "Port không hợp lệ! Vui lòng nhập số nguyên từ 1 đến 65535 (hoặc để trống để dùng mặc định 8888).",
                            "Port không hợp lệ",
                            JOptionPane.WARNING_MESSAGE
                    );
                    return;
                }
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(
                        this,
                        "Port không hợp lệ! Vui lòng chỉ nhập chữ số từ 1 đến 65535 (hoặc để trống để dùng mặc định 8888).",
                        "Port không hợp lệ",
                        JOptionPane.WARNING_MESSAGE
                );
                return;
            }
        }
        try {
            config.save(hostField.getText(), rawPort);
            saved = true;
            dispose();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Không thể lưu file cấu hình: " + ex.getMessage(),
                    "Lỗi lưu cấu hình",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    public boolean isSaved() {
        return saved;
    }

    static JTextField createPlaceholderTextField(String placeholder, int columns) {
        return new JTextField(columns) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getText().isEmpty()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setColor(getDisabledTextColor());
                    Insets insets = getInsets();
                    FontMetrics fm = g2.getFontMetrics();
                    int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                    g2.drawString(placeholder, insets.left + 2, y);
                    g2.dispose();
                }
            }
        };
    }
}
