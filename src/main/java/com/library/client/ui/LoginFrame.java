package com.library.client.ui;

import com.library.client.config.ClientConfig;
import com.library.client.net.LibraryClient;
import com.library.client.net.UdpDiscoveryClient;
import com.library.common.model.Role;
import com.library.common.model.User;
import com.library.common.net.Response;

import javax.swing.*;
import java.awt.*;

/**
 * Màn hình Đăng nhập hệ thống Thư viện (Task B2):
 * - Ô Host (placeholder 127.0.0.1), Port (8888), Username, Password.
 * - Nút Đăng nhập, Kiểm tra kết nối, Tự tìm Server trong LAN, Cài đặt.
 * - Mọi thao tác mạng chạy trên SwingWorker để không làm treo giao diện.
 */
public class LoginFrame extends JFrame {
    private static final Color COLOR_OK = new Color(0, 128, 0);
    private static final Color COLOR_ERROR = Color.RED;

    private final ClientConfig config;
    private final JTextField hostField;
    private final JTextField portField;
    private final JTextField usernameField;
    private final JPasswordField passwordField;
    private final JLabel statusLabel;
    private final JButton loginButton;
    private final JButton pingButton;
    private final JButton discoverButton;
    private final JButton settingsButton;

    public LoginFrame() {
        this(new ClientConfig());
    }

    public LoginFrame(ClientConfig config) {
        super("Hệ thống Quản lý Thư viện Trường học - Đăng nhập");
        this.config = config;
        this.hostField = SettingsDialog.createPlaceholderTextField(ClientConfig.DEFAULT_HOST, 18);
        this.portField = SettingsDialog.createPlaceholderTextField(String.valueOf(ClientConfig.DEFAULT_PORT), 18);
        this.usernameField = new JTextField(18);
        this.passwordField = new JPasswordField(18);
        this.statusLabel = new JLabel("Chưa kiểm tra kết nối");
        this.loginButton = new JButton("Đăng nhập");
        this.pingButton = new JButton("Kiểm tra kết nối");
        this.discoverButton = new JButton("Tự tìm Server trong LAN");
        this.settingsButton = new JButton("Cài đặt");

        initComponents();
        pack();
        setMinimumSize(new Dimension(480, 310));
        setLocationRelativeTo(null);
    }

    private void initComponents() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(10, 10));

        // Nếu config đã có cấu hình khác mặc định thì điền sẵn; nếu để trống vẫn hiện placeholder 127.0.0.1 / 8888
        hostField.setText(config.getHost());
        portField.setText(String.valueOf(config.getPort()));

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(BorderFactory.createEmptyBorder(16, 20, 8, 20));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.anchor = GridBagConstraints.WEST;

        addRow(formPanel, gbc, 0, "Host (IP):", hostField);
        addRow(formPanel, gbc, 1, "Port:", portField);
        addRow(formPanel, gbc, 2, "Tài khoản:", usernameField);
        addRow(formPanel, gbc, 3, "Mật khẩu:", passwordField);

        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        formPanel.add(new JLabel("Trạng thái:"), gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        formPanel.add(statusLabel, gbc);

        loginButton.setToolTipText("Đăng nhập vào hệ thống thư viện");
        pingButton.setToolTipText("Gửi gói PING kiểm tra kết nối tới Server (tối đa 2 giây)");
        discoverButton.setToolTipText("Gửi gói UDP Broadcast tự tìm địa chỉ IP của Server trong mạng LAN");
        settingsButton.setToolTipText("Mở hộp thoại lưu cấu hình Host và Port vào config.properties");

        loginButton.addActionListener(e -> onLogin());
        pingButton.addActionListener(e -> onPingTest());
        discoverButton.addActionListener(e -> onDiscoverLan());
        settingsButton.addActionListener(e -> onOpenSettings());

        usernameField.addActionListener(e -> onLogin());
        passwordField.addActionListener(e -> onLogin());

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 8));
        actionPanel.add(loginButton);
        actionPanel.add(pingButton);
        actionPanel.add(discoverButton);
        actionPanel.add(settingsButton);

        add(formPanel, BorderLayout.CENTER);
        add(actionPanel, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(loginButton);
    }

    private static void addRow(JPanel panel, GridBagConstraints gbc, int row, String label, JComponent field) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        panel.add(new JLabel(label), gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        panel.add(field, gbc);
    }

    private String resolveCurrentHost() {
        return ClientConfig.resolveHost(hostField.getText());
    }

    private int resolveCurrentPort() {
        return ClientConfig.resolvePort(portField.getText());
    }

    private void setControlsEnabled(boolean enabled) {
        loginButton.setEnabled(enabled);
        pingButton.setEnabled(enabled);
        discoverButton.setEnabled(enabled);
        settingsButton.setEnabled(enabled);
        hostField.setEnabled(enabled);
        portField.setEnabled(enabled);
        usernameField.setEnabled(enabled);
        passwordField.setEnabled(enabled);
    }

    private void resetStatusLabel(String text) {
        Color defaultFg = UIManager.getColor("Label.foreground");
        statusLabel.setForeground(defaultFg != null ? defaultFg : Color.BLACK);
        statusLabel.setText(text);
    }

    private void onPingTest() {
        String host = resolveCurrentHost();
        int port = resolveCurrentPort();
        resetStatusLabel("Đang kiểm tra kết nối...");
        setControlsEnabled(false);

        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return LibraryClient.testConnection(host, port);
            }

            @Override
            protected void done() {
                setControlsEnabled(true);
                try {
                    boolean ok = Boolean.TRUE.equals(get());
                    updatePingStatus(ok);
                } catch (Exception ex) {
                    updatePingStatus(false);
                }
            }
        }.execute();
    }

    private void updatePingStatus(boolean ok) {
        if (ok) {
            statusLabel.setForeground(COLOR_OK);
            statusLabel.setText("Kết nối OK");
        } else {
            statusLabel.setForeground(COLOR_ERROR);
            statusLabel.setText("Không kết nối được");
        }
    }

    private void onDiscoverLan() {
        int port = resolveCurrentPort();
        resetStatusLabel("Đang tìm Server trong LAN...");
        setControlsEnabled(false);

        new SwingWorker<String, Void>() {
            private boolean pingOk;

            @Override
            protected String doInBackground() {
                String foundIp = UdpDiscoveryClient.discoverServerIp(2000);
                if (foundIp != null) {
                    pingOk = LibraryClient.testConnection(foundIp, port);
                }
                return foundIp;
            }

            @Override
            protected void done() {
                setControlsEnabled(true);
                try {
                    String foundIp = get();
                    if (foundIp != null) {
                        hostField.setText(foundIp);
                        updatePingStatus(pingOk);
                    } else {
                        updatePingStatus(false);
                    }
                } catch (Exception ex) {
                    updatePingStatus(false);
                }
            }
        }.execute();
    }

    private void onOpenSettings() {
        config.setHost(resolveCurrentHost());
        config.setPort(resolveCurrentPort());
        SettingsDialog dialog = new SettingsDialog(this, config);
        dialog.setVisible(true);
        if (dialog.isSaved()) {
            hostField.setText(config.getHost());
            portField.setText(String.valueOf(config.getPort()));
        }
    }

    private void onLogin() {
        String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String password = new String(passwordField.getPassword());

        if (username.isEmpty() || password.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Vui lòng nhập đầy đủ tài khoản và mật khẩu",
                    "Thiếu thông tin",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        String host = resolveCurrentHost();
        int port = resolveCurrentPort();
        setControlsEnabled(false);
        resetStatusLabel("Đang đăng nhập...");

        new SwingWorker<LoginAttemptResult, Void>() {
            @Override
            protected LoginAttemptResult doInBackground() {
                LibraryClient client = new LibraryClient();
                try {
                    client.connect(host, port);
                    Response response = client.login(username, password);
                    if (response != null && response.isOk() && response.getData() instanceof User user) {
                        return new LoginAttemptResult(client, response, user, null);
                    }
                    client.close();
                    return new LoginAttemptResult(null, response, null, null);
                } catch (Exception ex) {
                    client.close();
                    return new LoginAttemptResult(null, null, null, ex);
                }
            }

            @Override
            protected void done() {
                setControlsEnabled(true);
                try {
                    LoginAttemptResult res = get();
                    if (res.connectionError != null) {
                        updatePingStatus(false);
                        JOptionPane.showMessageDialog(
                                LoginFrame.this,
                                "Không kết nối được tới Server (" + host + ":" + port + "): " + res.connectionError.getMessage(),
                                "Lỗi kết nối",
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }

                    updatePingStatus(true);
                    if (res.user != null && res.client != null) {
                        try {
                            config.save(host, String.valueOf(port));
                        } catch (Exception ignored) {
                        }
                        openDashboard(res.client, res.user);
                        dispose();
                    } else {
                        String msg = (res.response != null && res.response.getMessage() != null)
                                ? res.response.getMessage()
                                : "Đăng nhập thất bại";
                        JOptionPane.showMessageDialog(
                                LoginFrame.this,
                                msg,
                                "Đăng nhập thất bại",
                                JOptionPane.ERROR_MESSAGE
                        );
                    }
                } catch (Exception ex) {
                    updatePingStatus(false);
                    JOptionPane.showMessageDialog(
                            LoginFrame.this,
                            "Lỗi khi đăng nhập: " + ex.getMessage(),
                            "Lỗi",
                            JOptionPane.ERROR_MESSAGE
                    );
                }
            }
        }.execute();
    }

    private void openDashboard(LibraryClient client, User user) {
        if (user.getRole() == Role.LIBRARIAN) {
            new LibrarianDashboard(client, user).setVisible(true);
        } else {
            new StudentDashboard(client, user).setVisible(true);
        }
    }

    private static class LoginAttemptResult {
        final LibraryClient client;
        final Response response;
        final User user;
        final Exception connectionError;

        LoginAttemptResult(LibraryClient client, Response response, User user, Exception connectionError) {
            this.client = client;
            this.response = response;
            this.user = user;
            this.connectionError = connectionError;
        }
    }
}
