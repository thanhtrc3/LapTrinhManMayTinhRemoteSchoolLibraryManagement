package com.library.client.ui;

import com.library.client.config.ClientConfig;
import com.library.client.net.LibraryClient;
import com.library.client.net.UdpDiscoveryClient;
import com.library.common.model.Role;
import com.library.common.model.User;
import com.library.common.net.Response;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;

/**
 * Màn hình Đăng nhập hệ thống Thư viện (Task B2 - Thiết kế gọn 2 khối):
 * - Khối 1: Thông tin đăng nhập (Tài khoản, Mật khẩu, nút Đăng nhập).
 * - Khối 2: Kết nối máy chủ (Host:Port trên cùng 1 hàng, nhãn trạng thái, Kiểm tra kết nối, Tự tìm LAN, Cài đặt).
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
    private final JButton forgotPasswordButton;
    private final JButton pingButton;
    private final JButton discoverButton;
    private final JButton settingsButton;

    public LoginFrame() {
        this(new ClientConfig());
    }

    public LoginFrame(ClientConfig config) {
        super("Hệ thống Quản lý Thư viện Trường học - Đăng nhập");
        this.config = config;
        this.hostField = SettingsDialog.createPlaceholderTextField(ClientConfig.DEFAULT_HOST, 13);
        this.portField = SettingsDialog.createPlaceholderTextField(String.valueOf(ClientConfig.DEFAULT_PORT), 6);
        this.usernameField = new JTextField(20);
        this.passwordField = new JPasswordField(20);
        this.statusLabel = new JLabel("Chưa kiểm tra kết nối");
        this.loginButton = new JButton("Đăng nhập");
        this.forgotPasswordButton = new JButton("Quên mật khẩu?");
        this.pingButton = new JButton("Kiểm tra kết nối");
        this.discoverButton = new JButton("Tự tìm Server trong LAN");
        this.settingsButton = new JButton("Cài đặt");

        initComponents();
        pack();
        setMinimumSize(new Dimension(470, 320));
        setResizable(false);
        setLocationRelativeTo(null);
    }

    private void initComponents() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        hostField.setText(config.getHost());
        portField.setText(String.valueOf(config.getPort()));

        // Tiêu đề hệ thống gọn ở trên cùng
        JPanel headerPanel = new JPanel(new BorderLayout(4, 2));
        headerPanel.setBorder(BorderFactory.createEmptyBorder(0, 4, 4, 4));
        JLabel titleLabel = new JLabel("HỆ THỐNG QUẢN LÝ MƯỢN/TRẢ SÁCH THƯ VIỆN TRƯỜNG HỌC");
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 13f));
        JLabel subLabel = new JLabel("Đăng nhập bằng tài khoản Sinh viên hoặc Thủ thư");
        headerPanel.add(titleLabel, BorderLayout.NORTH);
        headerPanel.add(subLabel, BorderLayout.SOUTH);

        // Khối 1: Tài khoản đăng nhập
        JPanel authPanel = new JPanel(new GridBagLayout());
        authPanel.setBorder(BorderFactory.createTitledBorder("1. Tài khoản đăng nhập"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 6, 5, 6);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        authPanel.add(new JLabel("Tài khoản:"), gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        usernameField.setToolTipText("Nhập tên đăng nhập (mã sinh viên hoặc tài khoản thủ thư)");
        authPanel.add(usernameField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        authPanel.add(new JLabel("Mật khẩu:"), gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        passwordField.setToolTipText("Nhập mật khẩu đăng nhập");
        authPanel.add(passwordField, gbc);

        gbc.gridx = 1;
        gbc.gridy = 2;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.EAST;
        JPanel authActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        forgotPasswordButton.setToolTipText("Gửi yêu cầu cấp lại mật khẩu bằng MSSV/tài khoản và vai trò");
        loginButton.setPreferredSize(new Dimension(120, 28));
        loginButton.setToolTipText("Đăng nhập vào hệ thống thư viện");
        authActions.add(forgotPasswordButton);
        authActions.add(loginButton);
        authPanel.add(authActions, gbc);

        // Khối 2: Kết nối máy chủ (gộp Host + Port trên cùng 1 dòng + thanh công cụ mạng)
        JPanel netPanel = new JPanel(new GridBagLayout());
        netPanel.setBorder(BorderFactory.createTitledBorder("2. Kết nối máy chủ"));
        GridBagConstraints ngbc = new GridBagConstraints();
        ngbc.insets = new Insets(4, 6, 4, 6);
        ngbc.anchor = GridBagConstraints.WEST;

        ngbc.gridx = 0;
        ngbc.gridy = 0;
        ngbc.weightx = 0;
        ngbc.fill = GridBagConstraints.NONE;
        netPanel.add(new JLabel("Máy chủ:"), ngbc);

        ngbc.gridx = 1;
        ngbc.weightx = 1.0;
        ngbc.fill = GridBagConstraints.HORIZONTAL;
        hostField.setToolTipText("Địa chỉ IP hoặc hostname của Server (để trống = 127.0.0.1)");
        netPanel.add(hostField, ngbc);

        ngbc.gridx = 2;
        ngbc.weightx = 0;
        ngbc.fill = GridBagConstraints.NONE;
        netPanel.add(new JLabel("Cổng:"), ngbc);

        ngbc.gridx = 3;
        ngbc.weightx = 0.35;
        ngbc.fill = GridBagConstraints.HORIZONTAL;
        portField.setToolTipText("Cổng TCP của Server (để trống = 8888)");
        netPanel.add(portField, ngbc);

        ngbc.gridx = 0;
        ngbc.gridy = 1;
        ngbc.weightx = 0;
        ngbc.fill = GridBagConstraints.NONE;
        netPanel.add(new JLabel("Trạng thái:"), ngbc);

        ngbc.gridx = 1;
        ngbc.gridwidth = 3;
        ngbc.weightx = 1.0;
        ngbc.fill = GridBagConstraints.HORIZONTAL;
        netPanel.add(statusLabel, ngbc);

        JPanel netActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        pingButton.setToolTipText("Gửi gói PING kiểm tra kết nối tới Server (tối đa 2 giây)");
        discoverButton.setToolTipText("Gửi gói UDP Broadcast tự tìm địa chỉ IP của Server trong mạng LAN");
        settingsButton.setToolTipText("Mở hộp thoại lưu cấu hình Host và Port vào config.properties");
        netActions.add(pingButton);
        netActions.add(discoverButton);
        netActions.add(settingsButton);

        ngbc.gridx = 0;
        ngbc.gridy = 2;
        ngbc.gridwidth = 4;
        ngbc.fill = GridBagConstraints.HORIZONTAL;
        netPanel.add(netActions, ngbc);

        loginButton.addActionListener(e -> onLogin());
        forgotPasswordButton.addActionListener(e -> onForgotPassword());
        pingButton.addActionListener(e -> onPingTest());
        discoverButton.addActionListener(e -> onDiscoverLan());
        settingsButton.addActionListener(e -> onOpenSettings());
        usernameField.addActionListener(e -> onLogin());
        passwordField.addActionListener(e -> onLogin());

        DocumentListener resetStatusOnEdit = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                resetStatusLabel("Chưa kiểm tra kết nối (đã thay đổi địa chỉ)");
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                resetStatusLabel("Chưa kiểm tra kết nối (đã thay đổi địa chỉ)");
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                resetStatusLabel("Chưa kiểm tra kết nối (đã thay đổi địa chỉ)");
            }
        };
        hostField.getDocument().addDocumentListener(resetStatusOnEdit);
        portField.getDocument().addDocumentListener(resetStatusOnEdit);

        JPanel centerStack = new JPanel(new BorderLayout(0, 8));
        centerStack.add(authPanel, BorderLayout.NORTH);
        centerStack.add(netPanel, BorderLayout.CENTER);

        root.add(headerPanel, BorderLayout.NORTH);
        root.add(centerStack, BorderLayout.CENTER);
        setContentPane(root);
        getRootPane().setDefaultButton(loginButton);
    }

    private String resolveCurrentHost() {
        return ClientConfig.resolveHost(hostField.getText());
    }

    private int resolveCurrentPort() {
        return ClientConfig.resolvePort(portField.getText());
    }

    /**
     * Kiểm tra tính hợp lệ của Host và Port trước khi gửi lệnh mạng:
     * - Nếu để trống Host hoặc Port: hợp lệ, tự dùng mặc định 127.0.0.1:8888.
     * - Nếu có nhập Port nhưng không phải số nguyên 1..65535 (VD: "abc", "99999"): báo lỗi đỏ và chặn kết nối.
     * - Nếu Host chứa khoảng trắng ở giữa: báo lỗi đỏ.
     */
    private boolean validateHostAndPortOrNotify() {
        String rawHost = hostField.getText() == null ? "" : hostField.getText().trim();
        if (!rawHost.isEmpty() && rawHost.contains(" ")) {
            statusLabel.setForeground(COLOR_ERROR);
            statusLabel.setText("Host không hợp lệ (không được chứa khoảng trắng)");
            JOptionPane.showMessageDialog(
                    this,
                    "Địa chỉ Host (IP) không hợp lệ: \"" + rawHost + "\"",
                    "Lỗi cấu hình kết nối",
                    JOptionPane.WARNING_MESSAGE
            );
            return false;
        }

        String rawPort = portField.getText() == null ? "" : portField.getText().trim();
        if (!rawPort.isEmpty()) {
            try {
                int p = Integer.parseInt(rawPort);
                if (p < 1 || p > 65535) {
                    statusLabel.setForeground(COLOR_ERROR);
                    statusLabel.setText("Port không hợp lệ (phải từ 1 đến 65535)");
                    JOptionPane.showMessageDialog(
                            this,
                            "Port \"" + rawPort + "\" nằm ngoài dải hợp lệ (1 - 65535).\nHãy nhập số từ 1 đến 65535 hoặc để trống để dùng mặc định 8888.",
                            "Port không hợp lệ",
                            JOptionPane.WARNING_MESSAGE
                    );
                    return false;
                }
            } catch (NumberFormatException ex) {
                statusLabel.setForeground(COLOR_ERROR);
                statusLabel.setText("Port không hợp lệ (phải là số nguyên 1 - 65535)");
                JOptionPane.showMessageDialog(
                        this,
                        "Port \"" + rawPort + "\" không phải là số nguyên hợp lệ.\nHãy nhập số từ 1 đến 65535 hoặc để trống để dùng mặc định 8888.",
                        "Port không hợp lệ",
                        JOptionPane.WARNING_MESSAGE
                );
                return false;
            }
        }
        return true;
    }

    private void setControlsEnabled(boolean enabled) {
        loginButton.setEnabled(enabled);
        forgotPasswordButton.setEnabled(enabled);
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
        if (!validateHostAndPortOrNotify()) {
            return;
        }
        String host = resolveCurrentHost();
        int port = resolveCurrentPort();
        resetStatusLabel("Đang kiểm tra kết nối tới " + host + ":" + port + "...");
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
                    updatePingStatus(ok, host, port);
                } catch (Exception ex) {
                    updatePingStatus(false, host, port);
                }
            }
        }.execute();
    }

    private void updatePingStatus(boolean ok) {
        updatePingStatus(ok, resolveCurrentHost(), resolveCurrentPort());
    }

    private void updatePingStatus(boolean ok, String host, int port) {
        if (ok) {
            statusLabel.setForeground(COLOR_OK);
            statusLabel.setText("Kết nối OK (" + host + ":" + port + ")");
        } else {
            statusLabel.setForeground(COLOR_ERROR);
            statusLabel.setText("Không kết nối được (" + host + ":" + port + ")");
        }
    }

    private void onDiscoverLan() {
        if (!validateHostAndPortOrNotify()) {
            return;
        }
        int fallbackPort = resolveCurrentPort();
        resetStatusLabel("Đang tìm Server trong LAN...");
        setControlsEnabled(false);

        new SwingWorker<String[], Void>() {
            private boolean pingOk;
            private int discoveredPort = fallbackPort;

            @Override
            protected String[] doInBackground() {
                String[] endpoint = UdpDiscoveryClient.discoverServerEndpoint(2000);
                if (endpoint != null && endpoint[0] != null) {
                    if (endpoint[1] != null) {
                        try {
                            discoveredPort = Integer.parseInt(endpoint[1]);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    pingOk = LibraryClient.testConnection(endpoint[0], discoveredPort);
                }
                return endpoint;
            }

            @Override
            protected void done() {
                setControlsEnabled(true);
                try {
                    String[] endpoint = get();
                    if (endpoint != null && endpoint[0] != null) {
                        hostField.setText(endpoint[0]);
                        portField.setText(String.valueOf(discoveredPort));
                        updatePingStatus(pingOk, endpoint[0], discoveredPort);
                    } else {
                        updatePingStatus(false, resolveCurrentHost(), fallbackPort);
                    }
                } catch (Exception ex) {
                    updatePingStatus(false, resolveCurrentHost(), fallbackPort);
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

    private void onForgotPassword() {
        if (!validateHostAndPortOrNotify()) {
            return;
        }
        JTextField userInput = new JTextField(18);
        userInput.setText(usernameField.getText() == null ? "" : usernameField.getText().trim());
        JComboBox<String> roleCombo = new JComboBox<>(new String[]{"Sinh viên", "Thủ thư"});

        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0; gbc.gridy = 0;
        panel.add(new JLabel("MSSV / Tài khoản:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; gbc.weightx = 1.0;
        panel.add(userInput, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.fill = GridBagConstraints.NONE; gbc.weightx = 0;
        panel.add(new JLabel("Vai trò:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; gbc.weightx = 1.0;
        panel.add(roleCombo, gbc);

        int option = JOptionPane.showConfirmDialog(
                this,
                panel,
                "Quên mật khẩu",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );
        if (option != JOptionPane.OK_OPTION) {
            return;
        }

        String targetUsername = userInput.getText() == null ? "" : userInput.getText().trim();
        if (targetUsername.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập MSSV / Tài khoản.", "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Role selectedRole = roleCombo.getSelectedIndex() == 1 ? Role.LIBRARIAN : Role.STUDENT;
        String host = resolveCurrentHost();
        int port = resolveCurrentPort();

        setControlsEnabled(false);
        resetStatusLabel("Đang gửi yêu cầu cấp lại mật khẩu...");

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return LibraryClient.requestPasswordReset(host, port, targetUsername, selectedRole);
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
                        updatePingStatus(false, host, port);
                        JOptionPane.showMessageDialog(
                                LoginFrame.this,
                                "Không kết nối được tới Server (" + host + ":" + port + "): "
                                        + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối",
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }
                    updatePingStatus(true, host, port);
                    if (resp.isOk()) {
                        JOptionPane.showMessageDialog(
                                LoginFrame.this,
                                resp.getMessage(),
                                "Đã gửi yêu cầu",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                    } else {
                        JOptionPane.showMessageDialog(
                                LoginFrame.this,
                                resp.getMessage() != null ? resp.getMessage() : "Không tìm thấy tài khoản",
                                "Không hợp lệ",
                                JOptionPane.WARNING_MESSAGE
                        );
                    }
                } catch (Exception ex) {
                    updatePingStatus(false, host, port);
                    JOptionPane.showMessageDialog(LoginFrame.this, "Lỗi: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void onLogin() {
        if (!validateHostAndPortOrNotify()) {
            return;
        }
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
