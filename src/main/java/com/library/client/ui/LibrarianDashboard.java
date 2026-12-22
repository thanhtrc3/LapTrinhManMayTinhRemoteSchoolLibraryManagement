package com.library.client.ui;

import com.library.client.net.LibraryClient;
import com.library.client.net.RealtimeListener;
import com.library.common.model.*;
import com.library.common.net.CommandType;
import com.library.common.net.EventType;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Response;
import com.library.common.net.ServerStats;
import com.library.common.util.FuzzySearchUtil;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Màn hình chính dành cho Thủ thư (1000x650) - Thiết kế gom nhóm Master-Detail tận dụng mọi khoảng trống:
 * - Thanh Header trên cùng: Tóm tắt chỉ số toàn trường theo thời gian thực (Tổng sách, Đang mượn, Quá hạn, SV bị khóa, Online, Ping, KB).
 * - Tab 1 ("Kho sách, Bản sao & Mã QR"):
 *     + Bên trái: Thanh lọc nhanh + Bảng Danh mục tựa sách + Các nút CRUD sách (Thêm, Sửa, Xóa, Sửa số bản sao, Làm mới).
 *     + Bên phải (JSplitPane dọc): Bảng Bản sao vật lý (trên) + Khung Xem trực tiếp Mã QR 2D & qrData ngay tại chỗ (dưới).
 * - Tab 2 ("Lưu thông: Mượn trả & Đặt trước toàn trường"):
 *     + Nửa trên: Bảng Quản lý phiếu mượn toàn trường (Tìm MSSV, Chỉ quá hạn, Thu hồi/Trả, OVERDUE tô đỏ chữ trắng).
 *     + Nửa dưới: Bảng Hàng đợi Đặt trước toàn trường (GET_ALL_RESERVATIONS - FIFO 48h).
 * - Tab 3 ("Sinh viên, Xử phạt 3-Strike & Nhật ký Audit"):
 *     + Nửa trên: Bảng Tài khoản sinh viên (lọc nhanh, Thêm SV, Đặt lại mật khẩu, Mở khóa vi phạm).
 *     + Nửa dưới: Bảng Nhật ký hệ thống (Audit Log mới nhất trên cùng + bộ lọc theo loại hành động).
 * - Tab 4 ("Đài phát thanh & Giám sát Server"):
 *     + Cột trái: Phát thông báo toàn trường (ANNOUNCE) + nút điền mẫu nhanh + lịch sử phát trong phiên.
 *     + Cột phải: Thống kê Server & Bảng danh sách Client đang kết nối (IP:port) tự động cập nhật mỗi 2 giây.
 */
public class LibrarianDashboard extends JFrame {
    private static final Color COLOR_OVERDUE_BG = new Color(200, 30, 30);
    private static final DateTimeFormatter AUDIT_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter RES_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final LibraryClient client;
    private final User currentUser;
    private final JTabbedPane tabbedPane;
    private final RealtimeListener realtimeListener;

    // Header tổng quan toàn trường
    private final JLabel executiveSummaryLabel;
    private final JButton changePasswordButton;
    private final JButton refreshAllButton;
    private final JButton logoutButton;

    // Tab 1: Quản lý sách, Bản sao & Xem trực tiếp Mã QR
    private final JTextField bookQuickFilterField;
    private final DefaultTableModel booksTableModel;
    private final JTable booksTable;
    private final DefaultTableModel copiesTableModel;
    private final JTable copiesTable;
    private final JButton addBookButton;
    private final JButton editBookButton;
    private final JButton deleteBookButton;
    private final JButton editCopiesCountButton;
    private final JButton addOneCopyButton;
    private final JButton removeOneCopyButton;
    private final JButton viewQrButton;
    private final JButton saveInlineQrButton;
    private final JButton refreshBooksButton;
    private final JPanel inlineQrMatrixHolder;
    private final JTextArea inlineQrTextArea;

    private final List<Book> allLoadedBooks = new ArrayList<>();
    private final List<Book> currentBooks = new ArrayList<>();
    private final List<BookCopy> currentCopies = new ArrayList<>();

    // Tab 2: Quản lý mượn trả & Đặt trước toàn trường
    private final JTextField studentFilterField;
    private final JCheckBox onlyOverdueCheck;
    private final JTextField returnScanField;
    private final JButton returnScanButton;
    private final JButton returnScanImageButton;
    private final JLabel borrowStatsLabel;
    private final DefaultTableModel allBorrowsTableModel;
    private final JTable allBorrowsTable;
    private final JButton refreshAllBorrowsButton;
    private final JButton recallBorrowButton;
    private final DefaultTableModel allReservationsTableModel;
    private final JTable allReservationsTable;

    private final List<BorrowRecord> allLoadedBorrows = new ArrayList<>();
    private final List<BorrowRecord> filteredBorrows = new ArrayList<>();
    private final List<ReservationRecord> allLoadedReservations = new ArrayList<>();

    // Tab 3: Tài khoản, nhật ký & xử phạt
    private final JTextField userQuickFilterField;
    private final JCheckBox onlyBlockedUsersCheck;
    private final DefaultTableModel studentsTableModel;
    private final JTable studentsTable;
    private final JButton addStudentButton;
    private final JButton resetPasswordButton;
    private final JButton unblockUserButton;
    private final JButton refreshUsersAuditButton;
    private final JComboBox<String> auditActionFilterCombo;
    private final DefaultTableModel auditTableModel;
    private final JTable auditTable;
    private final DefaultTableModel resetRequestsTableModel;
    private final JTable resetRequestsTable;
    private final JTextField quickResetPasswordField;
    private final JButton quickResetPasswordButton;
    private final JButton dismissResetRequestButton;

    private final List<User> allLoadedStudents = new ArrayList<>();
    private final List<User> currentStudents = new ArrayList<>();
    private final List<AuditLog> allLoadedAudits = new ArrayList<>();
    private final List<AuditLog> pendingResetRequests = new ArrayList<>();
    private final Set<String> pendingResetUsernames = new HashSet<>();
    private final Set<Long> dismissedResetRequestIds = new HashSet<>();

    // Tab 4: Giám sát & Loa thông báo (Task B9)
    private final JTextField announceTitleField;
    private final JTextArea announceContentArea;
    private final JButton announceButton;
    private final JButton presetClosingButton;
    private final JButton presetOverdueButton;
    private final JButton presetNewBooksButton;
    private final DefaultListModel<String> announceHistoryModel;
    private final JLabel serverStatsLabel;
    private final DefaultTableModel onlineClientsTableModel;
    private final JTable onlineClientsTable;
    private final JButton refreshStatsButton;
    private final javax.swing.Timer statsRefreshTimer;
    private final javax.swing.Timer realtimeDebounceTimer;
    private boolean pendingBooksRefresh;
    private boolean pendingBorrowsRefresh;
    private volatile boolean disconnectedState;
    private final JPanel disconnectBanner;
    private final JLabel disconnectBannerLabel;
    private final JButton reconnectButton;
    private volatile long lastSentAnnouncementAtMs;
    private volatile ServerStats latestStats;

    private int openModalDialogs;
    private boolean pendingRealtimeRefresh;

    public LibrarianDashboard(LibraryClient client, User currentUser) {
        super("Thư viện Trường học - Thủ thư: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        this.client = client;
        this.currentUser = currentUser;
        this.tabbedPane = new JTabbedPane();
        this.realtimeListener = new RealtimeListener() {
            @Override
            public void onEvent(RealtimeEvent event) {
                onRealtimeEvent(event);
            }

            @Override
            public void onDisconnected(java.io.IOException cause) {
                handleServerDisconnected(cause);
            }
        };

        // Header & Disconnect banner
        this.executiveSummaryLabel = new JLabel();
        this.changePasswordButton = new JButton("Đổi mật khẩu");
        this.refreshAllButton = new JButton("Làm mới toàn bộ");
        this.logoutButton = new JButton("Đăng xuất");
        this.disconnectBanner = new JPanel(new BorderLayout(8, 0));
        this.disconnectBannerLabel = new JLabel("MẤT KẾT NỐI MẠNG — Hiện tại đang mất kết nối tới Server, mọi thao tác sẽ không được lưu!");
        this.reconnectButton = new JButton("Kết nối lại");

        // Tab 1
        this.bookQuickFilterField = new JTextField(16);
        this.booksTableModel = createNonEditableModel("ID", "Tựa", "Tác giả", "Thể loại", "Năm", "Tổng", "Còn");
        this.booksTable = new JTable(booksTableModel);

        this.copiesTableModel = createNonEditableModel("Mã bản sao", "Mã vạch", "Trạng thái");
        this.copiesTable = new JTable(copiesTableModel);

        this.addBookButton = new JButton("Thêm");
        this.editBookButton = new JButton("Sửa");
        this.deleteBookButton = new JButton("Xóa");
        this.editCopiesCountButton = new JButton("Sửa số bản sao");
        this.addOneCopyButton = new JButton("+1 Bản sao");
        this.removeOneCopyButton = new JButton("-1 Bản sao");
        this.viewQrButton = new JButton("Xem QR");
        this.saveInlineQrButton = new JButton("Xuất mã QR");
        this.refreshBooksButton = new JButton("Làm mới");
        this.inlineQrMatrixHolder = new JPanel(new BorderLayout());
        this.inlineQrTextArea = new JTextArea(3, 18);

        // Tab 2
        this.studentFilterField = new JTextField(10);
        this.onlyOverdueCheck = new JCheckBox("Chỉ quá hạn");
        this.returnScanField = new JTextField(10);
        this.returnScanButton = new JButton("Quét trả");
        this.returnScanImageButton = new JButton("Ảnh QR trả");
        this.borrowStatsLabel = new JLabel("Đang mượn: 0 · Quá hạn: 0");
        this.allBorrowsTableModel = createNonEditableModel("MSSV", "Tựa", "Mã bản sao", "Mượn", "Hạn", "Trả", "Trạng thái");
        this.allBorrowsTable = new JTable(allBorrowsTableModel);
        this.refreshAllBorrowsButton = new JButton("Làm mới");
        this.recallBorrowButton = new JButton("Thu hồi sách");
        this.allReservationsTableModel = createNonEditableModel("Mã", "MSSV", "Tựa sách", "Ngày đặt", "Hạn nhận", "Bản sao giữ", "Trạng thái");
        this.allReservationsTable = new JTable(allReservationsTableModel);

        // Tab 3
        this.userQuickFilterField = new JTextField(14);
        this.onlyBlockedUsersCheck = new JCheckBox("Chỉ SV bị khóa");
        this.studentsTableModel = createNonEditableModel("MSSV", "Họ tên", "Email", "Vi phạm", "Trạng thái");
        this.studentsTable = new JTable(studentsTableModel);
        this.addStudentButton = new JButton("Thêm sinh viên");
        this.resetPasswordButton = new JButton("Đặt lại mật khẩu");
        this.unblockUserButton = new JButton("Mở khóa vi phạm");
        this.refreshUsersAuditButton = new JButton("Làm mới");
        this.auditActionFilterCombo = new JComboBox<>(new String[]{
                "Tất cả hành động",
                "Mượn sách",
                "Trả sách",
                "Gia hạn",
                "Đặt trước",
                "Vi phạm quá hạn",
                "Mở khóa tài khoản",
                "Tải sách điện tử",
                "Yêu cầu cấp lại mật khẩu"
        });
        this.auditTableModel = createNonEditableModel("Thời gian", "Hành động", "Người dùng", "Chi tiết");
        this.auditTable = new JTable(auditTableModel);
        this.resetRequestsTableModel = createNonEditableModel("Thời gian", "Tài khoản", "Nội dung");
        this.resetRequestsTable = new JTable(resetRequestsTableModel);
        this.quickResetPasswordField = new JTextField(10);
        this.quickResetPasswordButton = new JButton("Đặt lại MK");
        this.dismissResetRequestButton = new JButton("Bỏ qua");

        // Tab 4
        this.announceTitleField = new JTextField(24);
        this.announceContentArea = new JTextArea(4, 28);
        this.announceButton = new JButton("Phát thông báo toàn trường");
        this.presetClosingButton = new JButton("Mẫu: Đóng cửa");
        this.presetOverdueButton = new JButton("Mẫu: Nhắc quá hạn");
        this.presetNewBooksButton = new JButton("Mẫu: Sách mới");
        this.announceHistoryModel = new DefaultListModel<>();
        this.serverStatsLabel = new JLabel("Đang kết nối: 0 · Độ trễ TB: 0 ms · Đã gửi: 0 KB");
        this.onlineClientsTableModel = createNonEditableModel("STT", "Địa chỉ kết nối");
        this.onlineClientsTable = new JTable(onlineClientsTableModel);
        this.refreshStatsButton = new JButton("Làm mới");
        this.statsRefreshTimer = new javax.swing.Timer(2000, e -> {
            if (!isAnyDialogOpen() && isDisplayable() && !disconnectedState) {
                loadServerStats();
            }
        });
        this.realtimeDebounceTimer = new javax.swing.Timer(250, e -> executeDebouncedRealtimeRefresh());
        this.realtimeDebounceTimer.setRepeats(false);

        initFrame();
        updateExecutiveHeader();

        if (this.client != null) {
            this.client.addListener(this.realtimeListener);
        }

        refreshAllTabs();
        this.statsRefreshTimer.start();
    }

    private static DefaultTableModel createNonEditableModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private static <T extends Comparable<? super T>> int compareNullableDesc(T a, T b) {
        if (a == null && b == null) return 0;
        if (a == null) return 1;
        if (b == null) return -1;
        return b.compareTo(a);
    }

    private static void selectModelRow(JTable table, int modelRow) {
        if (modelRow < 0 || modelRow >= table.getModel().getRowCount()) return;
        int viewRow = table.convertRowIndexToView(modelRow);
        if (viewRow >= 0 && viewRow < table.getRowCount()) {
            table.setRowSelectionInterval(viewRow, viewRow);
        }
    }

    private void initFrame() {
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1000, 650);
        setMinimumSize(new Dimension(860, 540));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(0, 4));

        // Thanh Header tổng quan trên cùng
        JPanel headerBar = new JPanel(new BorderLayout(10, 4));
        headerBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Color.LIGHT_GRAY),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));
        JLabel adminTitle = new JLabel("Thủ thư: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        adminTitle.setFont(adminTitle.getFont().deriveFont(Font.BOLD, 12.5f));
        refreshAllButton.setToolTipText("Đồng bộ lại toàn bộ dữ liệu kho sách, mượn trả, tài khoản, nhật ký và thống kê Server");
        refreshAllButton.addActionListener(e -> {
            if (client == null || !client.isConnected()) {
                handleServerDisconnected(null);
                showMessage("Mất kết nối tới Server. Vui lòng bấm \"Kết nối lại\" trên thanh cảnh báo hoặc đăng nhập lại.",
                        "Mất kết nối", JOptionPane.WARNING_MESSAGE);
                return;
            }
            refreshAllTabs();
        });
        changePasswordButton.setToolTipText("Đổi mật khẩu đăng nhập của tài khoản Thủ thư hiện tại");
        changePasswordButton.addActionListener(e -> onOpenChangePassword());
        logoutButton.setToolTipText("Đăng xuất khỏi tài khoản Thủ thư và quay về màn hình đăng nhập");
        logoutButton.addActionListener(e -> onLogout());

        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        headerActions.add(changePasswordButton);
        headerActions.add(refreshAllButton);
        headerActions.add(logoutButton);

        headerBar.add(adminTitle, BorderLayout.WEST);
        headerBar.add(executiveSummaryLabel, BorderLayout.CENTER);
        headerBar.add(headerActions, BorderLayout.EAST);

        disconnectBanner.setBackground(new Color(255, 235, 238));
        disconnectBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, COLOR_OVERDUE_BG),
                BorderFactory.createEmptyBorder(5, 10, 5, 10)
        ));
        disconnectBannerLabel.setForeground(COLOR_OVERDUE_BG);
        disconnectBannerLabel.setFont(disconnectBannerLabel.getFont().deriveFont(Font.BOLD, 12f));
        reconnectButton.setToolTipText("Thử kết nối lại tới Server và tự động đăng nhập lại phiên hiện tại");
        reconnectButton.addActionListener(e -> onReconnectClicked());
        disconnectBanner.add(disconnectBannerLabel, BorderLayout.CENTER);
        disconnectBanner.add(reconnectButton, BorderLayout.EAST);
        disconnectBanner.setVisible(false);

        JPanel topNorth = new JPanel(new BorderLayout());
        topNorth.add(headerBar, BorderLayout.NORTH);
        topNorth.add(disconnectBanner, BorderLayout.SOUTH);

        tabbedPane.addTab("1. Kho sách, Bản sao & Mã QR", buildBooksManagementTab());
        tabbedPane.addTab("2. Lưu thông: Mượn trả & Đặt trước", buildBorrowsManagementTab());
        tabbedPane.addTab("3. Sinh viên, Xử phạt & Nhật ký", buildAccountsAndAuditTab());
        tabbedPane.addTab("4. Đài phát thanh & Giám sát Server", buildMonitorAndAnnounceTab());

        tabbedPane.addChangeListener(e -> {
            if (!isAnyDialogOpen() && !disconnectedState) {
                refreshActiveTab();
            }
        });

        add(topNorth, BorderLayout.NORTH);
        add(tabbedPane, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                statsRefreshTimer.stop();
                realtimeDebounceTimer.stop();
                if (LibrarianDashboard.this.client != null) {
                    LibrarianDashboard.this.client.removeListener(realtimeListener);
                    LibrarianDashboard.this.client.close();
                }
            }
        });
    }

    private void updateExecutiveHeader() {
        if (disconnectedState) {
            executiveSummaryLabel.setText("   |   MẤT KẾT NỐI SERVER — bấm \"Kết nối lại\" để tiếp tục đồng bộ");
            executiveSummaryLabel.setForeground(COLOR_OVERDUE_BG);
            return;
        }
        Color defaultFg = UIManager.getColor("Label.foreground");
        executiveSummaryLabel.setForeground(defaultFg != null ? defaultFg : Color.BLACK);

        int totalBooks = allLoadedBooks.size();
        int activeBorrows = 0;
        int overdueBorrows = 0;
        for (BorrowRecord r : allLoadedBorrows) {
            if (r.getStatus() != BorrowStatus.RETURNED) {
                activeBorrows++;
                if (isBorrowOverdue(r)) {
                    overdueBorrows++;
                }
            }
        }
        long blockedUsers = allLoadedStudents.stream().filter(User::isBlocked).count();
        long resetRequests = pendingResetRequests.size();
        int online = latestStats != null ? latestStats.getOnlineClients() : 0;
        long ping = latestStats != null ? latestStats.getAvgPingMs() : 0;
        long sentBytes = latestStats != null ? Math.max(0L, latestStats.getTotalBytesSent()) : 0;
        long sentKb = sentBytes == 0 ? 0 : Math.max(1L, sentBytes / 1024L);

        executiveSummaryLabel.setText(String.format(
                "   |   Đầu sách: %d   ·   Đang mượn: %d   ·   Quá hạn: %d   ·   SV bị khóa: %d   ·   YC đổi MK: %d   ·   Đang kết nối: %d   ·   Độ trễ: %d ms",
                totalBooks, activeBorrows, overdueBorrows, blockedUsers, resetRequests, online, ping
        ));
        if (tabbedPane.getTabCount() > 2) {
            tabbedPane.setTitleAt(2, resetRequests > 0
                    ? ("3. Sinh viên, Xử phạt & Nhật ký [" + resetRequests + "]")
                    : "3. Sinh viên, Xử phạt & Nhật ký");
        }
    }

    private void handleServerDisconnected(java.io.IOException cause) {
        SwingUtilities.invokeLater(() -> {
            boolean firstDrop = !disconnectedState;
            disconnectedState = true;
            statsRefreshTimer.stop();
            disconnectBannerLabel.setText("MẤT KẾT NỐI MẠNG — Hiện tại đang mất kết nối tới Server, mọi thao tác sẽ không được lưu!");
            disconnectBanner.setVisible(true);
            reconnectButton.setEnabled(true);
            setOnlineActionsEnabled(false);
            updateExecutiveHeader();
            revalidate();
            repaint();
            if (firstDrop && isDisplayable() && !GraphicsEnvironment.isHeadless()) {
                showMessage(
                        "Hiện tại ứng dụng đang bị mất kết nối tới Server.\n"
                                + "Các thao tác bạn thực hiện trong lúc mất mạng sẽ KHÔNG được lưu.\n"
                                + "Vui lòng kiểm tra lại kết nối mạng và bấm \"Kết nối lại\" trên thanh cảnh báo phía trên.",
                        "Mất kết nối mạng",
                        JOptionPane.WARNING_MESSAGE
                );
            }
        });
    }

    private void setOnlineActionsEnabled(boolean enabled) {
        changePasswordButton.setEnabled(enabled);
        addBookButton.setEnabled(enabled);
        editBookButton.setEnabled(enabled && getSelectedBook() != null);
        deleteBookButton.setEnabled(enabled && getSelectedBook() != null);
        editCopiesCountButton.setEnabled(enabled && getSelectedBook() != null);
        addOneCopyButton.setEnabled(enabled && getSelectedBook() != null);
        removeOneCopyButton.setEnabled(enabled && getSelectedCopy() != null && getSelectedCopy().getStatus() == CopyStatus.AVAILABLE);
        returnScanButton.setEnabled(enabled);
        returnScanImageButton.setEnabled(enabled);
        recallBorrowButton.setEnabled(enabled && getSelectedBorrowInAll() != null && getSelectedBorrowInAll().getStatus() != BorrowStatus.RETURNED);
        addStudentButton.setEnabled(enabled);
        resetPasswordButton.setEnabled(enabled && getSelectedStudent() != null);
        unblockUserButton.setEnabled(enabled && getSelectedStudent() != null
                && (getSelectedStudent().isBlocked() || getSelectedStudent().getViolationCount() > 0));
        quickResetPasswordField.setEnabled(enabled && getSelectedResetRequest() != null);
        quickResetPasswordButton.setEnabled(enabled && getSelectedResetRequest() != null);
        announceButton.setEnabled(enabled);
    }

    private void onOpenChangePassword() {
        if (disconnectedState || client == null || !client.isConnected()) {
            handleServerDisconnected(null);
            return;
        }
        openModalDialogs++;
        try {
            new ChangePasswordDialog(this, client, currentUser.getUsername()).setVisible(true);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
            flushPendingRealtimeRefresh();
        }
    }

    private void onReconnectClicked() {
        if (client == null) return;
        reconnectButton.setEnabled(false);
        disconnectBannerLabel.setText("Đang thử kết nối lại tới Server...");

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.reconnectAndLogin();
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Response resp = get();
                    if (error == null && resp != null && resp.isOk()) {
                        disconnectedState = false;
                        disconnectBannerLabel.setText("MẤT KẾT NỐI MẠNG — Hiện tại đang mất kết nối tới Server, mọi thao tác sẽ không được lưu!");
                        disconnectBanner.setVisible(false);
                        setOnlineActionsEnabled(true);
                        statsRefreshTimer.start();
                        updateExecutiveHeader();
                        refreshAllTabs();
                        revalidate();
                        repaint();
                        return;
                    }
                    String msg = error != null ? error.getMessage()
                            : (resp != null && resp.getMessage() != null ? resp.getMessage() : "Không thể kết nối lại tới Server");
                    disconnectBannerLabel.setText("Mất kết nối tới Server — " + msg);
                    reconnectButton.setEnabled(true);
                } catch (Exception ex) {
                    disconnectBannerLabel.setText("Mất kết nối tới Server — " + ex.getMessage());
                    reconnectButton.setEnabled(true);
                }
            }
        }.execute();
    }

    private void onLogout() {
        logoutButton.setEnabled(false);
        statsRefreshTimer.stop();
        realtimeDebounceTimer.stop();

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                if (client != null) {
                    try {
                        client.removeListener(realtimeListener);
                        if (client.isConnected()) {
                            client.send(CommandType.LOGOUT);
                        }
                    } catch (Exception ignored) {
                    } finally {
                        client.close();
                    }
                }
                return null;
            }

            @Override
            protected void done() {
                dispose();
                new LoginFrame().setVisible(true);
            }
        }.execute();
    }

    private void onRealtimeEvent(RealtimeEvent event) {
        if (event == null || event.getType() == null) return;
        SwingUtilities.invokeLater(() -> {
            EventType type = event.getType();
            if (type == EventType.ANNOUNCEMENT) {
                if (System.currentTimeMillis() - lastSentAnnouncementAtMs > 2000) {
                    String msg = (event.getMessage() != null && !event.getMessage().isBlank())
                            ? ("THÔNG BÁO THƯ VIỆN: " + event.getMessage())
                            : "THÔNG BÁO THƯ VIỆN";
                    showMessage(msg, "Thông báo toàn trường", JOptionPane.INFORMATION_MESSAGE);
                }
                if (!isAnyDialogOpen()) {
                    loadUsersAndAudits();
                    loadServerStats();
                } else {
                    pendingRealtimeRefresh = true;
                }
                return;
            }
            if (type == EventType.BOOKS_CHANGED) {
                scheduleRealtimeRefresh(true, false);
            } else {
                scheduleRealtimeRefresh(true, true);
            }
        });
    }

    private void scheduleRealtimeRefresh(boolean books, boolean borrows) {
        if (books) pendingBooksRefresh = true;
        if (borrows) pendingBorrowsRefresh = true;
        if (isAnyDialogOpen()) {
            pendingRealtimeRefresh = true;
            return;
        }
        realtimeDebounceTimer.restart();
    }

    private void executeDebouncedRealtimeRefresh() {
        if (isAnyDialogOpen()) {
            pendingRealtimeRefresh = true;
            return;
        }
        boolean doBooks = pendingBooksRefresh;
        boolean doBorrows = pendingBorrowsRefresh;
        pendingBooksRefresh = false;
        pendingBorrowsRefresh = false;
        if (client == null || !client.isConnected()) {
            return;
        }
        if (doBooks) {
            loadBooks();
        }
        if (doBorrows) {
            loadAllBorrows();
            loadUsersAndAudits();
        }
    }

    public void refreshActiveTab() {
        refreshAllTabs();
    }

    public void refreshAllTabs() {
        if (client == null || !client.isConnected()) {
            if (client != null) {
                handleServerDisconnected(null);
            }
            return;
        }
        loadBooks();
        loadAllBorrows();
        loadUsersAndAudits();
        loadServerStats();
    }

    private void flushPendingRealtimeRefresh() {
        if (pendingRealtimeRefresh && !isAnyDialogOpen()) {
            pendingRealtimeRefresh = false;
            executeDebouncedRealtimeRefresh();
        }
    }

    private boolean isAnyDialogOpen() {
        if (openModalDialogs > 0) return true;
        for (Window w : Window.getWindows()) {
            if (w instanceof Dialog d && d.isShowing()) {
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // TAB 1: KHO SÁCH, BẢN SAO & XEM TRỰC TIẾP MÃ QR (Task B6 - Master-Detail)
    // =========================================================================

    private JPanel buildBooksManagementTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // Cột trái: Danh mục tựa sách + thanh tìm nhanh + các nút CRUD sách
        booksTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        booksTable.setAutoCreateRowSorter(true);
        booksTable.setRowHeight(24);
        booksTable.getTableHeader().setReorderingAllowed(false);
        booksTable.getColumnModel().getColumn(0).setPreferredWidth(42);
        booksTable.getColumnModel().getColumn(1).setPreferredWidth(220);
        booksTable.getColumnModel().getColumn(2).setPreferredWidth(135);
        booksTable.getColumnModel().getColumn(3).setPreferredWidth(115);
        booksTable.getColumnModel().getColumn(4).setPreferredWidth(58);
        booksTable.getColumnModel().getColumn(5).setPreferredWidth(55);
        booksTable.getColumnModel().getColumn(6).setPreferredWidth(55);

        booksTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateBookActionButtons();
                Book selected = getSelectedBook();
                if (selected != null) {
                    loadCopiesForBook(selected.getId());
                } else {
                    clearCopiesTable();
                }
            }
        });

        JPanel bookFilterBar = new JPanel(new BorderLayout(6, 2));
        JPanel leftFilter = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        bookQuickFilterField.setToolTipText("Gõ tên sách, tác giả hoặc thể loại để lọc nhanh danh mục trong kho");
        leftFilter.add(new JLabel("Lọc nhanh kho sách:"));
        leftFilter.add(bookQuickFilterField);
        refreshBooksButton.setToolTipText("Tải lại danh mục sách từ Server");
        leftFilter.add(refreshBooksButton);
        bookFilterBar.add(leftFilter, BorderLayout.WEST);

        bookQuickFilterField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyBooksQuickFilter(getSelectedBook() != null ? getSelectedBook().getId() : null);
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyBooksQuickFilter(getSelectedBook() != null ? getSelectedBook().getId() : null);
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyBooksQuickFilter(getSelectedBook() != null ? getSelectedBook().getId() : null);
            }
        });

        JPanel bookCrudBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        addBookButton.setToolTipText("Thêm tựa sách mới và tự sinh các bản sao vật lý");
        editBookButton.setToolTipText("Sửa thông tin tựa sách đang chọn");
        deleteBookButton.setToolTipText("Xóa tựa sách đang chọn (chỉ xóa được khi không có bản sao đang mượn/giữ chỗ)");
        editCopiesCountButton.setToolTipText("Đặt lại tổng số lượng bản sao của tựa sách đang chọn");

        bookCrudBar.add(addBookButton);
        bookCrudBar.add(editBookButton);
        bookCrudBar.add(deleteBookButton);
        bookCrudBar.add(editCopiesCountButton);

        JPanel leftBooksPanel = new JPanel(new BorderLayout(4, 6));
        leftBooksPanel.setBorder(BorderFactory.createTitledBorder("Danh mục tựa sách trong kho"));
        leftBooksPanel.add(bookFilterBar, BorderLayout.NORTH);
        leftBooksPanel.add(new JScrollPane(booksTable), BorderLayout.CENTER);
        leftBooksPanel.add(bookCrudBar, BorderLayout.SOUTH);

        // Cột phải: Bảng Bản sao vật lý (trên) + Khung Xem trực tiếp Mã QR 2D (dưới)
        copiesTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        copiesTable.setAutoCreateRowSorter(true);
        copiesTable.setRowHeight(22);
        copiesTable.getTableHeader().setReorderingAllowed(false);
        copiesTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateBookActionButtons();
                updateInlineQrPreview();
            }
        });

        JPanel copyBtnBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        addOneCopyButton.setToolTipText("Thêm nhanh 1 bản sao vật lý mới cho tựa sách đang chọn");
        removeOneCopyButton.setToolTipText("Xóa bản sao đang chọn (chỉ xóa được khi bản sao đang AVAILABLE)");
        viewQrButton.setToolTipText("Mở hộp thoại phóng to mã QR của bản sao đang chọn");

        copyBtnBar.add(addOneCopyButton);
        copyBtnBar.add(removeOneCopyButton);
        copyBtnBar.add(viewQrButton);

        JPanel copiesUpperPanel = new JPanel(new BorderLayout(4, 4));
        copiesUpperPanel.setBorder(BorderFactory.createTitledBorder("Các bản sao vật lý của sách đang chọn"));
        copiesUpperPanel.add(new JScrollPane(copiesTable), BorderLayout.CENTER);
        copiesUpperPanel.add(copyBtnBar, BorderLayout.SOUTH);

        // Khung xem trực tiếp Mã QR 2D ở góc dưới bên phải (không để trống diện tích)
        JPanel inlineQrPanel = new JPanel(new BorderLayout(8, 4));
        inlineQrPanel.setBorder(BorderFactory.createTitledBorder("Xem nhanh Mã QR & Định danh bản sao đang chọn"));
        inlineQrMatrixHolder.setPreferredSize(new Dimension(120, 120));
        inlineQrMatrixHolder.add(new QRCodeDialog.QrMatrixPanel("LIB|NONE|BC-NONE"), BorderLayout.CENTER);

        inlineQrTextArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        inlineQrTextArea.setEditable(false);
        inlineQrTextArea.setLineWrap(true);
        inlineQrTextArea.setWrapStyleWord(true);
        inlineQrTextArea.setText("Chọn một bản sao ở bảng trên để xem mã QR...");

        JPanel qrRightBox = new JPanel(new BorderLayout(4, 4));
        qrRightBox.add(new JScrollPane(inlineQrTextArea), BorderLayout.CENTER);
        JPanel qrSaveBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        saveInlineQrButton.setToolTipText("Xuất ngay ảnh Mã QR 2D (qr/<copyId>.png) và tệp định danh (.txt) của bản sao đang chọn");
        qrSaveBar.add(saveInlineQrButton);
        qrRightBox.add(qrSaveBar, BorderLayout.SOUTH);

        inlineQrPanel.add(inlineQrMatrixHolder, BorderLayout.WEST);
        inlineQrPanel.add(qrRightBox, BorderLayout.CENTER);

        JSplitPane rightSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, copiesUpperPanel, inlineQrPanel);
        rightSplit.setContinuousLayout(true);
        rightSplit.setResizeWeight(0.60);
        rightSplit.setDividerLocation(290);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftBooksPanel, rightSplit);
        mainSplit.setContinuousLayout(true);
        mainSplit.setResizeWeight(0.60);
        mainSplit.setDividerLocation(575);

        editBookButton.setEnabled(false);
        deleteBookButton.setEnabled(false);
        editCopiesCountButton.setEnabled(false);
        addOneCopyButton.setEnabled(false);
        removeOneCopyButton.setEnabled(false);
        viewQrButton.setEnabled(false);
        saveInlineQrButton.setEnabled(false);

        addBookButton.addActionListener(e -> onAddBook());
        editBookButton.addActionListener(e -> onEditBook());
        deleteBookButton.addActionListener(e -> onDeleteBook());
        editCopiesCountButton.addActionListener(e -> onEditCopiesCount());
        addOneCopyButton.addActionListener(e -> onAddSingleCopy());
        removeOneCopyButton.addActionListener(e -> onRemoveSelectedCopy());
        viewQrButton.addActionListener(e -> onViewQr());
        saveInlineQrButton.addActionListener(e -> onSaveInlineQrTxt());
        refreshBooksButton.addActionListener(e -> loadBooks());

        panel.add(mainSplit, BorderLayout.CENTER);
        return panel;
    }

    public Book getSelectedBook() {
        int viewRow = booksTable.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = booksTable.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= currentBooks.size()) return null;
        return currentBooks.get(modelRow);
    }

    public BookCopy getSelectedCopy() {
        int viewRow = copiesTable.getSelectedRow();
        if (viewRow >= 0) {
            int modelRow = copiesTable.convertRowIndexToModel(viewRow);
            if (modelRow >= 0 && modelRow < currentCopies.size()) {
                return currentCopies.get(modelRow);
            }
        }
        if (!currentCopies.isEmpty()) {
            return currentCopies.get(0);
        }
        return null;
    }

    private void updateBookActionButtons() {
        boolean hasBook = getSelectedBook() != null;
        boolean online = !disconnectedState;
        BookCopy selectedCopy = getSelectedCopy();
        editBookButton.setEnabled(online && hasBook);
        deleteBookButton.setEnabled(online && hasBook);
        editCopiesCountButton.setEnabled(online && hasBook);
        addOneCopyButton.setEnabled(online && hasBook);
        removeOneCopyButton.setEnabled(online && selectedCopy != null && selectedCopy.getStatus() == CopyStatus.AVAILABLE);
        viewQrButton.setEnabled(hasBook && selectedCopy != null);
        saveInlineQrButton.setEnabled(hasBook && selectedCopy != null);
    }

    private void updateInlineQrPreview() {
        BookCopy copy = getSelectedCopy();
        inlineQrMatrixHolder.removeAll();
        if (copy == null) {
            inlineQrMatrixHolder.add(new QRCodeDialog.QrMatrixPanel("LIB|NONE|BC-NONE"), BorderLayout.CENTER);
            inlineQrTextArea.setText("Chọn một bản sao để xem mã QR...");
        } else {
            String qrData = copy.getQrData() != null
                    ? copy.getQrData()
                    : ("LIB|" + copy.getCopyId() + "|BC-" + copy.getCopyId());
            inlineQrMatrixHolder.add(new QRCodeDialog.QrMatrixPanel(qrData), BorderLayout.CENTER);
            inlineQrTextArea.setText(" Bản sao: " + copy.getCopyId()
                    + "\n Mã vạch: " + copy.getBarcode()
                    + "\n Trạng thái: " + formatCopyStatusVi(copy.getStatus())
                    + "\n Chuỗi QR: " + qrData);
        }
        inlineQrMatrixHolder.revalidate();
        inlineQrMatrixHolder.repaint();
    }

    public void loadBooks() {
        if (client == null || !client.isConnected()) return;
        final Integer prevBookId = getSelectedBook() != null ? getSelectedBook().getId() : null;

        new SwingWorker<List<Book>, Void>() {
            @Override
            @SuppressWarnings("unchecked")
            protected List<Book> doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("keyword", null);
                    payload.put("category", null);
                    payload.put("onlyAvailable", false);
                    Response resp = client.send(CommandType.GET_BOOKS, payload);
                    if (resp != null && resp.isOk() && resp.getData() instanceof List<?> rawList) {
                        return (List<Book>) rawList;
                    }
                } catch (Exception ignored) {
                }
                return Collections.emptyList();
            }

            @Override
            protected void done() {
                try {
                    List<Book> books = get();
                    allLoadedBooks.clear();
                    allLoadedBooks.addAll(books);
                    applyBooksQuickFilter(prevBookId);
                    updateExecutiveHeader();
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void applyBooksQuickFilter(Integer prevBookId) {
        String kw = bookQuickFilterField.getText() == null ? "" : bookQuickFilterField.getText().trim();
        currentBooks.clear();
        booksTableModel.setRowCount(0);

        List<Book> matched = new ArrayList<>();
        for (Book b : allLoadedBooks) {
            if (!kw.isEmpty() && !FuzzySearchUtil.matches(kw, b.getTitle(), b.getAuthor(), b.getCategory(), b.getIsbn())) {
                continue;
            }
            matched.add(b);
        }
        if (!kw.isEmpty()) {
            matched.sort((a, b) -> {
                int sa = FuzzySearchUtil.score(kw, a.getTitle(), a.getAuthor(), a.getCategory(), a.getIsbn());
                int sb = FuzzySearchUtil.score(kw, b.getTitle(), b.getAuthor(), b.getCategory(), b.getIsbn());
                int cmp = Integer.compare(sa, sb);
                return cmp != 0 ? cmp : Integer.compare(a.getId(), b.getId());
            });
        }

        int rowToSelect = -1;
        for (Book b : matched) {
            int idx = currentBooks.size();
            currentBooks.add(b);
            booksTableModel.addRow(new Object[]{
                    b.getId(), b.getTitle(), b.getAuthor(), b.getCategory(),
                    b.getPublishYear(), b.getTotalCopies(), b.getAvailableCopies()
            });
            if (prevBookId != null && b.getId() == prevBookId) {
                rowToSelect = idx;
            }
        }

        if (rowToSelect >= 0 && rowToSelect < booksTable.getRowCount()) {
            selectModelRow(booksTable, rowToSelect);
            loadCopiesForBook(currentBooks.get(rowToSelect).getId());
        } else if (booksTable.getRowCount() > 0 && prevBookId == null) {
            booksTable.setRowSelectionInterval(0, 0);
            int firstModel = booksTable.convertRowIndexToModel(0);
            loadCopiesForBook(currentBooks.get(firstModel).getId());
        } else {
            clearCopiesTable();
        }
        updateBookActionButtons();
    }

    private void clearCopiesTable() {
        currentCopies.clear();
        copiesTableModel.setRowCount(0);
        updateBookActionButtons();
        updateInlineQrPreview();
    }

    public void loadCopiesForBook(int bookId) {
        if (client == null || !client.isConnected()) return;
        final String prevCopyId = getSelectedCopy() != null ? getSelectedCopy().getCopyId() : null;

        new SwingWorker<List<BookCopy>, Void>() {
            @Override
            @SuppressWarnings("unchecked")
            protected List<BookCopy> doInBackground() {
                try {
                    Response resp = client.send(CommandType.GET_COPIES, Map.of("bookId", bookId));
                    if (resp != null && resp.isOk() && resp.getData() instanceof List<?> rawList) {
                        return (List<BookCopy>) rawList;
                    }
                } catch (Exception ignored) {
                }
                return Collections.emptyList();
            }

            @Override
            protected void done() {
                try {
                    List<BookCopy> copies = get();
                    currentCopies.clear();
                    copiesTableModel.setRowCount(0);

                    int rowToSelect = -1;
                    for (int i = 0; i < copies.size(); i++) {
                        BookCopy c = copies.get(i);
                        currentCopies.add(c);
                        copiesTableModel.addRow(new Object[]{c.getCopyId(), c.getBarcode(), formatCopyStatusVi(c.getStatus())});
                        if (prevCopyId != null && prevCopyId.equals(c.getCopyId())) {
                            rowToSelect = i;
                        }
                    }
                    if (rowToSelect >= 0 && rowToSelect < copiesTable.getRowCount()) {
                        selectModelRow(copiesTable, rowToSelect);
                    } else if (copiesTable.getRowCount() > 0) {
                        copiesTable.setRowSelectionInterval(0, 0);
                    }
                    updateBookActionButtons();
                    updateInlineQrPreview();
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onAddSingleCopy() {
        Book selected = getSelectedBook();
        if (selected == null) return;
        final int bookId = selected.getId();
        new SwingWorker<Response, Void>() {
            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.ADD_COPY, Map.of("bookId", bookId));
                } catch (Exception ex) {
                    return null;
                }
            }

            @Override
            protected void done() {
                loadBooks();
            }
        }.execute();
    }

    private void onRemoveSelectedCopy() {
        BookCopy copy = getSelectedCopy();
        if (copy == null) return;
        if (copy.getStatus() != CopyStatus.AVAILABLE) {
            showMessage("Chỉ có thể xóa bản sao đang ở trạng thái AVAILABLE", "Không thể xóa", JOptionPane.WARNING_MESSAGE);
            return;
        }
        final String copyId = copy.getCopyId();
        new SwingWorker<Response, Void>() {
            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.REMOVE_COPY, Map.of("copyId", copyId));
                } catch (Exception ex) {
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Response resp = get();
                    loadBooks();
                    if (resp != null && !resp.isOk()) {
                        showMessage(resp.getMessage(), "Lỗi xóa bản sao", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onSaveInlineQrTxt() {
        BookCopy copy = getSelectedCopy();
        if (copy == null) return;
        try {
            String qrData = copy.getQrData() != null
                    ? copy.getQrData()
                    : ("LIB|" + copy.getCopyId() + "|BC-" + copy.getCopyId());
            Path savedPng = QRCodeDialog.saveQrToPng(Path.of("qr"), copy.getCopyId(), qrData);
            Path savedTxt = QRCodeDialog.saveQrToFile(Path.of("qr"), copy.getCopyId(), qrData);
            showMessage("Đã xuất thẻ ảnh Mã QR (.png) và tệp định danh (.txt) tại:\n- "
                            + savedPng.toAbsolutePath() + "\n- " + savedTxt.toAbsolutePath(),
                    "Xuất Mã QR thành công", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            showMessage("Không thể lưu tệp QR: " + ex.getMessage(), "Lỗi ghi tệp", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onAddBook() {
        openModalDialogs++;
        BookDialog dialog;
        try {
            dialog = new BookDialog(this, null);
            dialog.setVisible(true);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
            flushPendingRealtimeRefresh();
        }
        if (!dialog.isConfirmed()) return;

        final String title = dialog.getTitleInput();
        final String author = dialog.getAuthorInput();
        final String category = dialog.getCategoryInput();
        final int year = dialog.getPublishYearInput();
        final int copies = dialog.getCopiesInput();

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("title", title);
                    payload.put("author", author);
                    payload.put("category", category);
                    payload.put("publishYear", year);
                    payload.put("copies", copies);
                    return client.send(CommandType.ADD_BOOK, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi thêm sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        loadBooks();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Thêm sách thành công",
                                "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể thêm sách",
                                "Lỗi thêm sách", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onEditBook() {
        Book selected = getSelectedBook();
        if (selected == null) return;

        openModalDialogs++;
        BookDialog dialog;
        try {
            dialog = new BookDialog(this, selected);
            dialog.setVisible(true);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
            flushPendingRealtimeRefresh();
        }
        if (!dialog.isConfirmed()) return;

        final int bookId = selected.getId();
        final String title = dialog.getTitleInput();
        final String author = dialog.getAuthorInput();
        final String category = dialog.getCategoryInput();
        final int year = dialog.getPublishYearInput();
        final int targetCopies = dialog.getCopiesInput();
        final int originalTotalCopies = selected.getTotalCopies();

        new SwingWorker<Response, Void>() {
            private Exception error;
            private String copyAdjustError;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("bookId", bookId);
                    payload.put("title", title);
                    payload.put("author", author);
                    payload.put("category", category);
                    payload.put("publishYear", year);
                    Response resp = client.send(CommandType.UPDATE_BOOK, payload);
                    if (resp != null && resp.isOk() && targetCopies != originalTotalCopies) {
                        copyAdjustError = adjustCopiesToTarget(bookId, targetCopies);
                    }
                    return resp;
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi cập nhật sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    loadBooks();
                    if (!resp.isOk()) {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể sửa sách",
                                "Lỗi sửa sách", JOptionPane.ERROR_MESSAGE);
                    } else if (copyAdjustError != null) {
                        showMessage("Đã cập nhật thông tin sách, nhưng chưa thể điều chỉnh số bản sao:\n" + copyAdjustError,
                                "Thông báo điều chỉnh bản sao", JOptionPane.WARNING_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onDeleteBook() {
        Book selected = getSelectedBook();
        if (selected == null) return;

        int confirm = showConfirmDialog(
                "Bạn có chắc chắn muốn xóa sách \"" + selected.getTitle() + "\" (ID: " + selected.getId() + ")?",
                "Xác nhận xóa sách",
                JOptionPane.YES_NO_OPTION
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        final int bookId = selected.getId();
        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.DELETE_BOOK, Map.of("bookId", bookId));
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi xóa sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        loadBooks();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Đã xóa sách",
                                "Xóa thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể xóa sách",
                                "Không thể xóa sách", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onEditCopiesCount() {
        Book selected = getSelectedBook();
        if (selected == null) return;

        JSpinner spinner = new JSpinner(new SpinnerNumberModel(Math.max(1, selected.getTotalCopies()), 1, 500, 1));
        JPanel prompt = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        prompt.add(new JLabel("Tổng số bản sao mong muốn cho \"" + selected.getTitle() + "\":"));
        prompt.add(spinner);

        int choice = showConfirmDialog(prompt, "Sửa số bản sao", JOptionPane.OK_CANCEL_OPTION);
        if (choice != JOptionPane.OK_OPTION) return;

        final int bookId = selected.getId();
        final int targetCount = (Integer) spinner.getValue();

        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return adjustCopiesToTarget(bookId, targetCount);
            }

            @Override
            protected void done() {
                try {
                    String err = get();
                    loadBooks();
                    if (err != null) {
                        showMessage(err, "Thông báo điều chỉnh bản sao", JOptionPane.WARNING_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    @SuppressWarnings("unchecked")
    private String adjustCopiesToTarget(int bookId, int targetCount) {
        try {
            Response copiesResp = client.send(CommandType.GET_COPIES, Map.of("bookId", bookId));
            if (copiesResp == null || !copiesResp.isOk() || !(copiesResp.getData() instanceof List<?> raw)) {
                return copiesResp != null ? copiesResp.getMessage() : "Không lấy được danh sách bản sao";
            }
            List<BookCopy> copies = new ArrayList<>((List<BookCopy>) raw);
            int currentCount = copies.size();

            if (targetCount > currentCount) {
                int toAdd = targetCount - currentCount;
                for (int i = 0; i < toAdd; i++) {
                    Response r = client.send(CommandType.ADD_COPY, Map.of("bookId", bookId));
                    if (r != null && !r.isOk()) {
                        return r.getMessage();
                    }
                }
            } else if (targetCount < currentCount) {
                int toRemove = currentCount - targetCount;
                List<BookCopy> available = new ArrayList<>();
                for (int i = copies.size() - 1; i >= 0; i--) {
                    if (copies.get(i).getStatus() == CopyStatus.AVAILABLE) {
                        available.add(copies.get(i));
                    }
                }
                if (available.size() < toRemove) {
                    return "Chỉ có thể giảm tối đa " + available.size() + " bản sao đang khả dụng (các bản khác đang được mượn hoặc giữ chỗ)";
                }
                for (int i = 0; i < toRemove; i++) {
                    Response r = client.send(CommandType.REMOVE_COPY, Map.of("copyId", available.get(i).getCopyId()));
                    if (r != null && !r.isOk()) {
                        return r.getMessage();
                    }
                }
            }
            return null;
        } catch (Exception ex) {
            return "Lỗi khi cập nhật số bản sao: " + ex.getMessage();
        }
    }

    private void onViewQr() {
        BookCopy copy = getSelectedCopy();
        if (copy == null) {
            showMessage("Vui lòng chọn một bản sao để xem mã QR", "Chưa chọn bản sao", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        openModalDialogs++;
        try {
            new QRCodeDialog(this, copy).setVisible(true);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
            flushPendingRealtimeRefresh();
        }
    }

    // =========================================================================
    // TAB 2: LƯU THÔNG — MƯỢN TRẢ & HÀNG ĐỢI ĐẶT TRƯỚC TOÀN TRƯỜNG (Task B7)
    // =========================================================================

    private JPanel buildBorrowsManagementTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // Nửa trên: Quản lý phiếu mượn toàn trường
        JPanel topPanel = new JPanel(new BorderLayout(8, 4));
        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        studentFilterField.setToolTipText("Nhập MSSV để lọc nhanh danh sách phiếu mượn và đặt trước trên bảng");
        onlyOverdueCheck.setToolTipText("Chỉ hiển thị các phiếu mượn đã quá hạn trả");
        refreshAllBorrowsButton.setToolTipText("Tải lại toàn bộ danh sách mượn trả và đặt trước từ Server");
        returnScanField.setToolTipText("Quét hoặc nhập mã bản sao (VD: BK01-C01) rồi nhấn Enter để thu hồi/trả sách ngay");
        returnScanButton.setToolTipText("Thu hồi (nhận trả) ngay bản sao theo mã Barcode/QR vừa nhập");
        returnScanImageButton.setToolTipText("Chọn tệp ảnh QR (.png) hoặc (.txt) của bản sao sách để thu hồi/nhận trả tự động");

        filterBar.add(new JLabel("Tìm MSSV:"));
        filterBar.add(studentFilterField);
        filterBar.add(onlyOverdueCheck);
        filterBar.add(refreshAllBorrowsButton);
        filterBar.add(new JLabel(" | Quét trả:"));
        filterBar.add(returnScanField);
        filterBar.add(returnScanButton);
        filterBar.add(returnScanImageButton);

        JPanel rightTopBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 2));
        recallBorrowButton.setToolTipText("Thu hồi (đánh dấu đã trả) đối với bản sao của phiếu mượn đang chọn");
        recallBorrowButton.setEnabled(false);
        rightTopBar.add(borrowStatsLabel);
        rightTopBar.add(recallBorrowButton);

        topPanel.add(filterBar, BorderLayout.WEST);
        topPanel.add(rightTopBar, BorderLayout.EAST);

        allBorrowsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        allBorrowsTable.setAutoCreateRowSorter(true);
        allBorrowsTable.setRowHeight(24);
        allBorrowsTable.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer overdueRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                int modelRow = table.convertRowIndexToModel(row);
                boolean overdue = false;
                if (modelRow >= 0 && modelRow < filteredBorrows.size()) {
                    overdue = isBorrowOverdue(filteredBorrows.get(modelRow));
                }
                if (overdue) {
                    c.setBackground(COLOR_OVERDUE_BG);
                    c.setForeground(Color.WHITE);
                } else if (isSelected) {
                    c.setBackground(table.getSelectionBackground());
                    c.setForeground(table.getSelectionForeground());
                } else {
                    c.setBackground(table.getBackground());
                    c.setForeground(table.getForeground());
                }
                return c;
            }
        };

        for (int i = 0; i < allBorrowsTable.getColumnCount(); i++) {
            allBorrowsTable.getColumnModel().getColumn(i).setCellRenderer(overdueRenderer);
        }

        allBorrowsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateRecallButtonState();
            }
        });

        JPanel borrowsBox = new JPanel(new BorderLayout(4, 4));
        borrowsBox.setBorder(BorderFactory.createTitledBorder("Danh sách phiếu mượn sách toàn trường (Phiếu quá hạn OVERDUE tô nền đỏ chữ trắng)"));
        borrowsBox.add(topPanel, BorderLayout.NORTH);
        borrowsBox.add(new JScrollPane(allBorrowsTable), BorderLayout.CENTER);

        // Nửa dưới: Hàng đợi đặt trước toàn trường (FIFO 48h)
        allReservationsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        allReservationsTable.setAutoCreateRowSorter(true);
        allReservationsTable.setRowHeight(23);
        allReservationsTable.getTableHeader().setReorderingAllowed(false);

        JPanel reservationsBox = new JPanel(new BorderLayout(4, 4));
        reservationsBox.setBorder(BorderFactory.createTitledBorder("Hàng đợi đặt trước & Giữ chỗ toàn trường"));
        reservationsBox.add(new JScrollPane(allReservationsTable), BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, borrowsBox, reservationsBox);
        splitPane.setContinuousLayout(true);
        splitPane.setResizeWeight(0.64);
        splitPane.setDividerLocation(315);

        studentFilterField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyBorrowsFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyBorrowsFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyBorrowsFilter();
            }
        });
        studentFilterField.addActionListener(e -> applyBorrowsFilter());
        onlyOverdueCheck.addActionListener(e -> applyBorrowsFilter());
        refreshAllBorrowsButton.addActionListener(e -> loadAllBorrows());
        recallBorrowButton.addActionListener(e -> onRecallSelectedBorrow());
        returnScanField.addActionListener(e -> onQuickScanReturn());
        returnScanButton.addActionListener(e -> onQuickScanReturn());
        returnScanImageButton.addActionListener(e -> onQuickScanReturnFromImage());

        panel.add(splitPane, BorderLayout.CENTER);
        return panel;
    }

    private void onQuickScanReturnFromImage() {
        Path qrDir = Path.of("qr");
        QRCodeDialog.ensureSampleQrImages(qrDir);
        JFileChooser chooser = new JFileChooser(qrDir.toFile().exists() ? qrDir.toFile() : new File("."));
        chooser.setDialogTitle("Chọn ảnh Mã QR (.png) hoặc tệp (.txt) của bản sao cần thu hồi/trả");
        chooser.setFileFilter(new FileNameExtensionFilter("Ảnh Mã QR & Tệp định danh (*.png, *.txt)", "png", "txt"));
        openModalDialogs++;
        int res;
        try {
            res = chooser.showOpenDialog(this);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
            flushPendingRealtimeRefresh();
        }
        if (res != JFileChooser.APPROVE_OPTION || chooser.getSelectedFile() == null) {
            return;
        }
        try {
            String decoded = QRCodeDialog.decodeQrFile(chooser.getSelectedFile().toPath());
            if (decoded != null && !decoded.isBlank()) {
                returnScanField.setText(decoded.trim());
                onQuickScanReturn();
            }
        } catch (Exception ex) {
            showMessage("Không đọc được tệp QR: " + ex.getMessage(), "Lỗi đọc tệp", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onQuickScanReturn() {
        if (client == null || !client.isConnected()) return;
        String raw = returnScanField.getText() == null ? "" : returnScanField.getText().trim();
        if (raw.isEmpty()) {
            showMessage("Vui lòng nhập hoặc quét mã bản sao cần trả (ví dụ: BK01-C01)",
                    "Chưa nhập mã", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String copyId = raw;
        if (raw.startsWith("LIB|")) {
            String[] parts = raw.split("\\|");
            if (parts.length >= 2 && !parts[1].isBlank()) {
                copyId = parts[1].trim();
            }
        } else if (raw.toUpperCase(Locale.ROOT).startsWith("BC-")) {
            copyId = raw.substring(3).trim();
        }
        final String targetCopyId = copyId;
        returnScanButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.RETURN, Map.of("copyId", targetCopyId));
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                returnScanButton.setEnabled(true);
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi quét trả sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        returnScanField.setText("");
                        refreshAllTabs();
                        showMessage("Đã thu hồi / nhận trả bản sao " + targetCopyId + " thành công!",
                                "Quét trả thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : ("Không tìm thấy phiếu đang mượn cho bản sao: " + targetCopyId),
                                "Không thể thu hồi", JOptionPane.WARNING_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private static boolean isBorrowOverdue(BorrowRecord r) {
        if (r == null) return false;
        if (r.getStatus() == BorrowStatus.OVERDUE) return true;
        return r.getStatus() == BorrowStatus.BORROWING
                && r.getDueDate() != null
                && r.getDueDate().isBefore(LocalDate.now());
    }

    public BorrowRecord getSelectedBorrowInAll() {
        int viewRow = allBorrowsTable.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = allBorrowsTable.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= filteredBorrows.size()) return null;
        return filteredBorrows.get(modelRow);
    }

    private void updateRecallButtonState() {
        BorrowRecord selected = getSelectedBorrowInAll();
        recallBorrowButton.setEnabled(!disconnectedState && selected != null && selected.getStatus() != BorrowStatus.RETURNED);
    }

    public void loadAllBorrows() {
        if (client == null || !client.isConnected()) return;

        new SwingWorker<Void, Void>() {
            private List<BorrowRecord> borrows = Collections.emptyList();
            private List<ReservationRecord> reservations = Collections.emptyList();

            @Override
            @SuppressWarnings("unchecked")
            protected Void doInBackground() {
                try {
                    Response resp = client.send(CommandType.GET_ALL_BORROWS);
                    if (resp != null && resp.isOk() && resp.getData() instanceof List<?> rawList) {
                        borrows = (List<BorrowRecord>) rawList;
                    }
                    Response resResp = client.send(CommandType.GET_ALL_RESERVATIONS);
                    if (resResp != null && resResp.isOk() && resResp.getData() instanceof List<?> rawRes) {
                        reservations = (List<ReservationRecord>) rawRes;
                    }
                } catch (Exception ignored) {
                }
                return null;
            }

            @Override
            protected void done() {
                allLoadedBorrows.clear();
                allLoadedBorrows.addAll(borrows);
                allLoadedBorrows.sort((a, b) -> {
                    int cmp = compareNullableDesc(a.getBorrowDate(), b.getBorrowDate());
                    return cmp != 0 ? cmp : Long.compare(b.getId(), a.getId());
                });
                allLoadedReservations.clear();
                allLoadedReservations.addAll(reservations);
                allLoadedReservations.sort((a, b) -> {
                    int cmp = compareNullableDesc(a.getReservationDate(), b.getReservationDate());
                    return cmp != 0 ? cmp : Long.compare(b.getId(), a.getId());
                });
                updateBorrowStatsLabel();
                applyBorrowsFilter();
                updateExecutiveHeader();
            }
        }.execute();
    }

    private void updateBorrowStatsLabel() {
        int activeCount = 0;
        int overdueCount = 0;
        for (BorrowRecord r : allLoadedBorrows) {
            if (r.getStatus() != BorrowStatus.RETURNED) {
                activeCount++;
                if (isBorrowOverdue(r)) {
                    overdueCount++;
                }
            }
        }
        borrowStatsLabel.setText("Đang mượn: " + activeCount + " · Quá hạn: " + overdueCount);
    }

    private void applyBorrowsFilter() {
        final Long prevBorrowId = getSelectedBorrowInAll() != null ? getSelectedBorrowInAll().getId() : null;
        String mssvKeyword = studentFilterField.getText() == null ? "" : studentFilterField.getText().trim().toLowerCase(Locale.ROOT);
        boolean onlyOverdue = onlyOverdueCheck.isSelected();

        filteredBorrows.clear();
        allBorrowsTableModel.setRowCount(0);

        int rowToSelect = -1;
        for (BorrowRecord r : allLoadedBorrows) {
            if (!mssvKeyword.isEmpty()) {
                String sid = r.getStudentId() == null ? "" : r.getStudentId().toLowerCase(Locale.ROOT);
                if (!sid.contains(mssvKeyword)) {
                    continue;
                }
            }
            boolean overdue = isBorrowOverdue(r);
            if (onlyOverdue && !overdue) {
                continue;
            }

            int idx = filteredBorrows.size();
            filteredBorrows.add(r);
            BorrowStatus effectiveStatus = overdue ? BorrowStatus.OVERDUE : r.getStatus();
            allBorrowsTableModel.addRow(new Object[]{
                    r.getStudentId(),
                    r.getBookTitle(),
                    r.getCopyId(),
                    r.getBorrowDate(),
                    r.getDueDate(),
                    r.getReturnDate() != null ? r.getReturnDate() : "—",
                    formatBorrowStatusVi(effectiveStatus)
            });
            if (prevBorrowId != null && r.getId() == prevBorrowId) {
                rowToSelect = idx;
            }
        }

        selectModelRow(allBorrowsTable, rowToSelect);
        updateRecallButtonState();

        // Đồng bộ lọc MSSV cho bảng Hàng đợi đặt trước bên dưới
        allReservationsTableModel.setRowCount(0);
        for (ReservationRecord res : allLoadedReservations) {
            if (!mssvKeyword.isEmpty()) {
                String sid = res.getStudentId() == null ? "" : res.getStudentId().toLowerCase(Locale.ROOT);
                if (!sid.contains(mssvKeyword)) {
                    continue;
                }
            }
            allReservationsTableModel.addRow(new Object[]{
                    res.getId(),
                    res.getStudentId(),
                    res.getBookTitle(),
                    res.getReservationDate() != null ? res.getReservationDate().format(RES_TIME_FMT) : "—",
                    res.getExpiryDate() != null ? res.getExpiryDate().format(RES_TIME_FMT) : "—",
                    res.getAssignedCopyId() != null ? res.getAssignedCopyId() : "Đang chờ",
                    formatReservationStatusVi(res.getStatus())
            });
        }
    }

    private void onRecallSelectedBorrow() {
        BorrowRecord selected = getSelectedBorrowInAll();
        if (selected == null || selected.getStatus() == BorrowStatus.RETURNED) return;

        int confirm = showConfirmDialog(
                "Thu hồi (xác nhận trả) sách \"" + selected.getBookTitle() + "\" (" + selected.getCopyId()
                        + ") của sinh viên " + selected.getStudentId() + "?",
                "Xác nhận thu hồi sách",
                JOptionPane.YES_NO_OPTION
        );
        if (confirm != JOptionPane.YES_OPTION) return;

        final String copyId = selected.getCopyId();
        recallBorrowButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.RETURN, Map.of("copyId", copyId));
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                updateRecallButtonState();
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi thu hồi sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        refreshAllTabs();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Thu hồi sách thành công",
                                "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể thu hồi sách",
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    // =========================================================================
    // TAB 3: TÀI KHOẢN SINH VIÊN, XỬ PHẠT 3-STRIKE & NHẬT KÝ AUDIT (Task B8)
    // =========================================================================

    private JPanel buildAccountsAndAuditTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // Nửa trên: Bảng sinh viên + thanh lọc + các nút thao tác
        studentsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        studentsTable.setAutoCreateRowSorter(true);
        studentsTable.setRowHeight(24);
        studentsTable.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer blockedRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                int modelRow = table.convertRowIndexToModel(row);
                boolean blocked = false;
                boolean forgotPass = false;
                if (modelRow >= 0 && modelRow < currentStudents.size()) {
                    User u = currentStudents.get(modelRow);
                    blocked = u.isBlocked();
                    forgotPass = u.getUsername() != null
                            && pendingResetUsernames.contains(u.getUsername().trim().toLowerCase(Locale.ROOT));
                }
                if (blocked) {
                    c.setBackground(COLOR_OVERDUE_BG);
                    c.setForeground(Color.WHITE);
                } else if (forgotPass && !isSelected) {
                    c.setBackground(new Color(255, 243, 196));
                    c.setForeground(Color.BLACK);
                } else if (isSelected) {
                    c.setBackground(table.getSelectionBackground());
                    c.setForeground(table.getSelectionForeground());
                } else {
                    c.setBackground(table.getBackground());
                    c.setForeground(table.getForeground());
                }
                return c;
            }
        };

        for (int i = 0; i < studentsTable.getColumnCount(); i++) {
            studentsTable.getColumnModel().getColumn(i).setCellRenderer(blockedRenderer);
        }

        studentsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateStudentActionButtons();
            }
        });

        JPanel studentToolbar = new JPanel(new BorderLayout(8, 2));
        JPanel studentFilterBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        userQuickFilterField.setToolTipText("Gõ MSSV hoặc họ tên để lọc nhanh tài khoản sinh viên");
        onlyBlockedUsersCheck.setToolTipText("Chỉ hiển thị các sinh viên đang bị khóa quyền mượn (>= 3 lần vi phạm)");
        studentFilterBox.add(new JLabel("Tìm SV:"));
        studentFilterBox.add(userQuickFilterField);
        studentFilterBox.add(onlyBlockedUsersCheck);

        JPanel studentBtnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        addStudentButton.setToolTipText("Mở hộp thoại thêm tài khoản sinh viên mới");
        resetPasswordButton.setToolTipText("Đặt lại mật khẩu mới cho sinh viên đang chọn");
        unblockUserButton.setToolTipText("Mở khóa vi phạm (đặt lại số vi phạm về 0) cho sinh viên đang chọn");
        refreshUsersAuditButton.setToolTipText("Tải lại danh sách tài khoản sinh viên và nhật ký hệ thống");

        resetPasswordButton.setEnabled(false);
        unblockUserButton.setEnabled(false);

        addStudentButton.addActionListener(e -> onAddStudent());
        resetPasswordButton.addActionListener(e -> onResetStudentPassword());
        unblockUserButton.addActionListener(e -> onUnblockSelectedStudent());
        refreshUsersAuditButton.addActionListener(e -> loadUsersAndAudits());

        userQuickFilterField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyUsersAndAuditsFilter(getSelectedStudent() != null ? getSelectedStudent().getUsername() : null);
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyUsersAndAuditsFilter(getSelectedStudent() != null ? getSelectedStudent().getUsername() : null);
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyUsersAndAuditsFilter(getSelectedStudent() != null ? getSelectedStudent().getUsername() : null);
            }
        });
        onlyBlockedUsersCheck.addActionListener(e ->
                applyUsersAndAuditsFilter(getSelectedStudent() != null ? getSelectedStudent().getUsername() : null));

        studentBtnPanel.add(refreshUsersAuditButton);
        studentBtnPanel.add(addStudentButton);
        studentBtnPanel.add(resetPasswordButton);
        studentBtnPanel.add(unblockUserButton);

        studentToolbar.add(studentFilterBox, BorderLayout.WEST);
        studentToolbar.add(studentBtnPanel, BorderLayout.EAST);

        JPanel upperLeftPanel = new JPanel(new BorderLayout(4, 4));
        upperLeftPanel.setBorder(BorderFactory.createTitledBorder("Quản lý tài khoản sinh viên"));
        upperLeftPanel.add(studentToolbar, BorderLayout.NORTH);
        upperLeftPanel.add(new JScrollPane(studentsTable), BorderLayout.CENTER);

        // Panel bên phải nửa trên: Xử lý nhanh Yêu cầu cấp lại mật khẩu
        resetRequestsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        resetRequestsTable.setAutoCreateRowSorter(true);
        resetRequestsTable.setRowHeight(22);
        resetRequestsTable.getTableHeader().setReorderingAllowed(false);
        resetRequestsTable.getColumnModel().getColumn(0).setPreferredWidth(118);
        resetRequestsTable.getColumnModel().getColumn(1).setPreferredWidth(72);
        resetRequestsTable.getColumnModel().getColumn(2).setPreferredWidth(190);
        resetRequestsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateQuickResetButtons();
            }
        });

        quickResetPasswordField.setToolTipText("Mặc định tự điền theo tài khoản đang chọn, có thể sửa nếu muốn");
        quickResetPasswordButton.setToolTipText("Đặt lại mật khẩu mới cho tài khoản đang chọn");
        dismissResetRequestButton.setToolTipText("Ẩn yêu cầu đang chọn khỏi danh sách chờ");
        quickResetPasswordField.setEnabled(false);
        quickResetPasswordButton.setEnabled(false);
        dismissResetRequestButton.setEnabled(false);

        quickResetPasswordField.addActionListener(e -> onQuickResetSelectedRequest());
        quickResetPasswordButton.addActionListener(e -> onQuickResetSelectedRequest());
        dismissResetRequestButton.addActionListener(e -> onDismissSelectedResetRequest());

        JPanel quickResetBar = new JPanel(new BorderLayout(4, 4));
        JPanel quickInputBox = new JPanel(new BorderLayout(4, 0));
        quickInputBox.add(new JLabel("MK mới:"), BorderLayout.WEST);
        quickInputBox.add(quickResetPasswordField, BorderLayout.CENTER);
        JPanel quickBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        quickBtns.add(quickResetPasswordButton);
        quickBtns.add(dismissResetRequestButton);
        quickResetBar.add(quickInputBox, BorderLayout.CENTER);
        quickResetBar.add(quickBtns, BorderLayout.EAST);

        JPanel resetRequestsPanel = new JPanel(new BorderLayout(4, 4));
        resetRequestsPanel.setBorder(BorderFactory.createTitledBorder("Yêu cầu cấp lại mật khẩu"));
        resetRequestsPanel.add(new JScrollPane(resetRequestsTable), BorderLayout.CENTER);
        resetRequestsPanel.add(quickResetBar, BorderLayout.SOUTH);

        JSplitPane upperPanel = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, upperLeftPanel, resetRequestsPanel);
        upperPanel.setContinuousLayout(true);
        upperPanel.setResizeWeight(0.64);
        upperPanel.setDividerLocation(610);

        // Nửa dưới: Bảng nhật ký hệ thống (AuditLog mới nhất trên cùng) + Bộ lọc hành động
        auditTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        auditTable.setAutoCreateRowSorter(true);
        auditTable.setRowHeight(22);
        auditTable.getTableHeader().setReorderingAllowed(false);
        auditTable.getColumnModel().getColumn(0).setPreferredWidth(145);
        auditTable.getColumnModel().getColumn(1).setPreferredWidth(125);
        auditTable.getColumnModel().getColumn(2).setPreferredWidth(105);
        auditTable.getColumnModel().getColumn(3).setPreferredWidth(460);

        JPanel auditHeaderBar = new JPanel(new BorderLayout(8, 2));
        auditHeaderBar.add(new JLabel("Sắp xếp thời gian mới nhất ở trên cùng:"), BorderLayout.WEST);
        JPanel auditFilterRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        auditActionFilterCombo.setToolTipText("Lọc nhật ký hệ thống theo loại hành động");
        auditActionFilterCombo.addActionListener(e -> populateFilteredAuditTable());
        auditFilterRight.add(new JLabel("Lọc hành động:"));
        auditFilterRight.add(auditActionFilterCombo);
        auditHeaderBar.add(auditFilterRight, BorderLayout.EAST);

        JPanel lowerPanel = new JPanel(new BorderLayout(4, 4));
        lowerPanel.setBorder(BorderFactory.createTitledBorder("Nhật ký hoạt động hệ thống"));
        lowerPanel.add(auditHeaderBar, BorderLayout.NORTH);
        lowerPanel.add(new JScrollPane(auditTable), BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, upperPanel, lowerPanel);
        splitPane.setContinuousLayout(true);
        splitPane.setResizeWeight(0.50);
        splitPane.setDividerLocation(255);

        panel.add(splitPane, BorderLayout.CENTER);
        return panel;
    }

    public User getSelectedStudent() {
        int viewRow = studentsTable.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = studentsTable.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= currentStudents.size()) return null;
        return currentStudents.get(modelRow);
    }

    private void updateStudentActionButtons() {
        User selected = getSelectedStudent();
        boolean online = !disconnectedState;
        resetPasswordButton.setEnabled(online && selected != null);
        unblockUserButton.setEnabled(online && selected != null && (selected.isBlocked() || selected.getViolationCount() > 0));
    }

    private void updateQuickResetButtons() {
        AuditLog selectedReq = getSelectedResetRequest();
        boolean hasReq = selectedReq != null;
        quickResetPasswordField.setEnabled(!disconnectedState && hasReq);
        quickResetPasswordButton.setEnabled(!disconnectedState && hasReq);
        dismissResetRequestButton.setEnabled(hasReq);
        if (hasReq && selectedReq.getActorUsername() != null) {
            quickResetPasswordField.setText(selectedReq.getActorUsername().trim());
        } else {
            quickResetPasswordField.setText("");
        }
    }

    private AuditLog getSelectedResetRequest() {
        int viewRow = resetRequestsTable.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = resetRequestsTable.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= pendingResetRequests.size()) return null;
        return pendingResetRequests.get(modelRow);
    }

    public void loadUsersAndAudits() {
        if (client == null || !client.isConnected()) return;
        final String prevUsername = getSelectedStudent() != null ? getSelectedStudent().getUsername() : null;

        new SwingWorker<Void, Void>() {
            private List<User> users = Collections.emptyList();
            private List<AuditLog> audits = Collections.emptyList();

            @Override
            @SuppressWarnings("unchecked")
            protected Void doInBackground() {
                try {
                    Response uResp = client.send(CommandType.GET_USERS);
                    if (uResp != null && uResp.isOk() && uResp.getData() instanceof List<?> rawUsers) {
                        users = (List<User>) rawUsers;
                    }
                    Response aResp = client.send(CommandType.GET_AUDIT_LOGS);
                    if (aResp != null && aResp.isOk() && aResp.getData() instanceof List<?> rawAudits) {
                        audits = new ArrayList<>((List<AuditLog>) rawAudits);
                    }
                } catch (Exception ignored) {
                }
                return null;
            }

            @Override
            protected void done() {
                allLoadedStudents.clear();
                for (User u : users) {
                    if (u.getRole() == Role.STUDENT) {
                        allLoadedStudents.add(u);
                    }
                }

                allLoadedAudits.clear();
                allLoadedAudits.addAll(audits);
                allLoadedAudits.sort((a, b) -> {
                    if (a.getTimestamp() != null && b.getTimestamp() != null) {
                        int cmp = b.getTimestamp().compareTo(a.getTimestamp());
                        if (cmp != 0) return cmp;
                    }
                    return Long.compare(b.getId(), a.getId());
                });

                populatePendingResetRequests();
                applyUsersAndAuditsFilter(prevUsername);
                populateFilteredAuditTable();
                updateExecutiveHeader();
            }
        }.execute();
    }

    private void applyUsersAndAuditsFilter(String prevUsername) {
        String kw = userQuickFilterField.getText() == null ? "" : userQuickFilterField.getText().trim().toLowerCase(Locale.ROOT);
        boolean onlyBlocked = onlyBlockedUsersCheck.isSelected();

        currentStudents.clear();
        studentsTableModel.setRowCount(0);

        int rowToSelect = -1;
        for (User u : allLoadedStudents) {
            if (onlyBlocked && !u.isBlocked()) {
                continue;
            }
            if (!kw.isEmpty()) {
                String text = ((u.getUsername() != null ? u.getUsername() : "") + " "
                        + (u.getFullName() != null ? u.getFullName() : "") + " "
                        + (u.getEmail() != null ? u.getEmail() : "")).toLowerCase(Locale.ROOT);
                if (!text.contains(kw)) {
                    continue;
                }
            }
            int idx = currentStudents.size();
            currentStudents.add(u);
            boolean forgotPass = u.getUsername() != null
                    && pendingResetUsernames.contains(u.getUsername().trim().toLowerCase(Locale.ROOT));
            String statusText;
            if (u.isBlocked() && forgotPass) {
                statusText = "Bị khóa · Quên MK";
            } else if (u.isBlocked()) {
                statusText = "Bị khóa";
            } else if (forgotPass) {
                statusText = "Quên mật khẩu";
            } else {
                statusText = "Bình thường";
            }
            studentsTableModel.addRow(new Object[]{
                    u.getUsername(),
                    u.getFullName(),
                    u.getEmail() != null && !u.getEmail().isBlank() ? u.getEmail() : "—",
                    u.getViolationCount(),
                    statusText
            });
            if (prevUsername != null && prevUsername.equalsIgnoreCase(u.getUsername())) {
                rowToSelect = idx;
            }
        }
        selectModelRow(studentsTable, rowToSelect);
        updateStudentActionButtons();
    }

    private void populateFilteredAuditTable() {
        Object sel = auditActionFilterCombo.getSelectedItem();
        String actionFilter = sel == null ? "Tất cả hành động" : sel.toString();

        auditTableModel.setRowCount(0);
        for (AuditLog log : allLoadedAudits) {
            String actionLabel = formatAuditActionVi(log.getAction());
            if (!"Tất cả hành động".equals(actionFilter)) {
                if (!actionFilter.equalsIgnoreCase(actionLabel)) {
                    continue;
                }
            }
            auditTableModel.addRow(new Object[]{
                    log.getTimestamp() != null ? log.getTimestamp().format(AUDIT_TIME_FMT) : "—",
                    actionLabel,
                    log.getActorUsername(),
                    log.getDetails()
            });
        }
    }

    private static String formatCopyStatusVi(CopyStatus status) {
        if (status == null) return "";
        return switch (status) {
            case AVAILABLE -> "Có sẵn";
            case BORROWED -> "Đang mượn";
            case RESERVED -> "Đang giữ chỗ";
            case MAINTENANCE -> "Đang bảo trì";
        };
    }

    private static String formatBorrowStatusVi(BorrowStatus status) {
        if (status == null) return "";
        return switch (status) {
            case BORROWING -> "Đang mượn";
            case OVERDUE -> "Quá hạn";
            case RETURNED -> "Đã trả";
        };
    }

    private static String formatReservationStatusVi(ReservationStatus status) {
        if (status == null) return "";
        return switch (status) {
            case PENDING -> "Đang chờ";
            case FULFILLED -> "Đã nhận sách";
            case CANCELLED -> "Đã hủy";
            case EXPIRED -> "Hết hạn";
        };
    }

    private static String formatAuditActionVi(AuditAction action) {
        if (action == null) return "";
        return switch (action) {
            case BORROW -> "Mượn sách";
            case RETURN -> "Trả sách";
            case RENEW -> "Gia hạn";
            case RESERVE -> "Đặt trước";
            case OVERDUE_STRIKE -> "Vi phạm quá hạn";
            case UNBLOCK -> "Mở khóa tài khoản";
            case EBOOK_DOWNLOAD -> "Tải sách điện tử";
            case PASSWORD_RESET_REQUEST -> "Yêu cầu cấp lại mật khẩu";
        };
    }

    private void populatePendingResetRequests() {
        Long prevId = getSelectedResetRequest() != null ? getSelectedResetRequest().getId() : null;
        pendingResetRequests.clear();
        pendingResetUsernames.clear();
        resetRequestsTableModel.setRowCount(0);

        // allLoadedAudits đã sắp xếp mới nhất ở trên cùng:
        // nếu gặp "[DA XU LY]" trước yêu cầu của cùng 1 username => yêu cầu cũ đã được xử lý xong
        Set<String> resolvedOrSeenUsers = new HashSet<>();
        for (AuditLog log : allLoadedAudits) {
            if (log.getAction() != AuditAction.PASSWORD_RESET_REQUEST || log.getActorUsername() == null) {
                continue;
            }
            String userKey = log.getActorUsername().trim().toLowerCase(Locale.ROOT);
            String details = log.getDetails() == null ? "" : log.getDetails();
            if (details.startsWith("[DA XU LY]")) {
                resolvedOrSeenUsers.add(userKey);
                continue;
            }
            if (dismissedResetRequestIds.contains(log.getId()) || !resolvedOrSeenUsers.add(userKey)) {
                continue;
            }
            pendingResetRequests.add(log);
            pendingResetUsernames.add(userKey);
        }

        int rowToSelect = -1;
        for (int i = 0; i < pendingResetRequests.size(); i++) {
            AuditLog req = pendingResetRequests.get(i);
            String timeStr = req.getTimestamp() != null ? req.getTimestamp().format(RES_TIME_FMT) : "";
            resetRequestsTableModel.addRow(new Object[]{
                    timeStr,
                    req.getActorUsername(),
                    req.getDetails()
            });
            if (prevId != null && req.getId() == prevId) {
                rowToSelect = i;
            }
        }
        if (rowToSelect >= 0 && rowToSelect < resetRequestsTable.getRowCount()) {
            selectModelRow(resetRequestsTable, rowToSelect);
        } else if (resetRequestsTable.getRowCount() > 0) {
            resetRequestsTable.setRowSelectionInterval(0, 0);
        }
        updateQuickResetButtons();
    }

    private void onQuickResetSelectedRequest() {
        AuditLog selected = getSelectedResetRequest();
        if (selected == null || selected.getActorUsername() == null || selected.getActorUsername().isBlank()) return;

        final String targetUsername = selected.getActorUsername().trim();
        final String newPass = quickResetPasswordField.getText() == null ? "" : quickResetPasswordField.getText().trim();
        if (newPass.isEmpty()) {
            showMessage("Vui lòng nhập mật khẩu mới.", "Thiếu mật khẩu mới", JOptionPane.WARNING_MESSAGE);
            quickResetPasswordField.requestFocusInWindow();
            return;
        }
        if (newPass.length() < 3) {
            showMessage("Mật khẩu mới phải có ít nhất 3 ký tự.", "Mật khẩu quá ngắn", JOptionPane.WARNING_MESSAGE);
            return;
        }
        quickResetPasswordButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.RESET_PASSWORD, Map.of(
                            "username", targetUsername,
                            "password", newPass
                    ));
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        updateQuickResetButtons();
                        showMessage("Lỗi kết nối khi đổi mật khẩu.", "Lỗi", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        quickResetPasswordField.setText("");
                        loadUsersAndAudits();
                        showMessage("Đổi mật khẩu thành công!", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        updateQuickResetButtons();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể đổi mật khẩu.",
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                    updateQuickResetButtons();
                }
            }
        }.execute();
    }

    private void onDismissSelectedResetRequest() {
        AuditLog selected = getSelectedResetRequest();
        if (selected == null) return;
        dismissedResetRequestIds.add(selected.getId());
        populatePendingResetRequests();
        applyUsersAndAuditsFilter(getSelectedStudent() != null ? getSelectedStudent().getUsername() : null);
        updateExecutiveHeader();
    }

    private void onAddStudent() {
        JTextField usernameField = new JTextField(18);
        JPasswordField passwordField = new JPasswordField(18);
        JTextField fullNameField = new JTextField(18);
        JTextField emailField = new JTextField(18);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0; gbc.gridy = 0; form.add(new JLabel("Mã sinh viên:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; form.add(usernameField, gbc);
        gbc.gridx = 0; gbc.gridy = 1; gbc.fill = GridBagConstraints.NONE; form.add(new JLabel("Mật khẩu:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; form.add(passwordField, gbc);
        gbc.gridx = 0; gbc.gridy = 2; gbc.fill = GridBagConstraints.NONE; form.add(new JLabel("Họ và tên:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; form.add(fullNameField, gbc);
        gbc.gridx = 0; gbc.gridy = 3; gbc.fill = GridBagConstraints.NONE; form.add(new JLabel("Email:"), gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; form.add(emailField, gbc);

        int choice = showConfirmDialog(form, "Thêm sinh viên mới", JOptionPane.OK_CANCEL_OPTION);
        if (choice != JOptionPane.OK_OPTION) return;

        final String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        final String password = new String(passwordField.getPassword()).trim();
        final String fullName = fullNameField.getText() == null ? "" : fullNameField.getText().trim();
        final String email = emailField.getText() == null ? "" : emailField.getText().trim();

        if (username.isEmpty() || password.isEmpty() || fullName.isEmpty()) {
            showMessage("Vui lòng nhập đầy đủ Mã sinh viên, Mật khẩu và Họ tên",
                    "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("username", username);
                    payload.put("password", password);
                    payload.put("fullName", fullName);
                    payload.put("email", email);
                    return client.send(CommandType.ADD_USER, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi thêm sinh viên: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        loadUsersAndAudits();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Đã thêm sinh viên " + username,
                                "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể thêm sinh viên",
                                "Lỗi thêm sinh viên", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onResetStudentPassword() {
        User selected = getSelectedStudent();
        if (selected == null) return;

        JPasswordField newPassField = new JPasswordField(18);
        JPanel prompt = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        prompt.add(new JLabel("Nhập mật khẩu mới cho " + selected.getUsername() + ":"));
        prompt.add(newPassField);

        int choice = showConfirmDialog(prompt, "Đặt lại mật khẩu", JOptionPane.OK_CANCEL_OPTION);
        if (choice != JOptionPane.OK_OPTION) return;

        final String newPassword = new String(newPassField.getPassword()).trim();
        if (newPassword.isEmpty()) {
            showMessage("Mật khẩu mới không được để trống", "Cảnh báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        final String targetUsername = selected.getUsername();

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("username", targetUsername);
                    payload.put("password", newPassword);
                    return client.send(CommandType.RESET_PASSWORD, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi đặt lại mật khẩu: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        showMessage("Đã đặt lại mật khẩu cho sinh viên " + targetUsername,
                                "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể đặt lại mật khẩu",
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onUnblockSelectedStudent() {
        User selected = getSelectedStudent();
        if (selected == null) return;

        final String targetUsername = selected.getUsername();
        unblockUserButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.UNBLOCK_USER, Map.of("username", targetUsername));
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                updateStudentActionButtons();
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi mở khóa tài khoản: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        loadUsersAndAudits();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Đã mở khóa vi phạm cho " + targetUsername,
                                "Mở khóa thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể mở khóa tài khoản",
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    // =========================================================================
    // TAB 4: ĐÀI PHÁT THANH & GIÁM SÁT SERVER (Task B9 - Bố cục 2 cột Trái-Phải)
    // =========================================================================

    private JPanel buildMonitorAndAnnounceTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // Cột trái: Đài phát thanh thông báo toàn trường + Nút mẫu điền nhanh + Lịch sử phát
        JPanel announcePanel = new JPanel(new BorderLayout(6, 6));
        announcePanel.setBorder(BorderFactory.createTitledBorder("Đài phát thanh thông báo toàn trường (UDP Multicast 224.0.0.100:9999)"));

        JPanel formPanel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 6, 4, 6);
        gbc.anchor = GridBagConstraints.NORTHWEST;

        announceTitleField.setToolTipText("Nhập tiêu đề thông báo phát đến toàn bộ máy trạm đang mở");
        announceContentArea.setLineWrap(true);
        announceContentArea.setWrapStyleWord(true);
        announceContentArea.setToolTipText("Nhập nội dung chi tiết của thông báo toàn trường");

        JPanel presetBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        presetClosingButton.setToolTipText("Điền nhanh mẫu thông báo thư viện sắp đóng cửa");
        presetOverdueButton.setToolTipText("Điền nhanh mẫu thông báo nhắc sinh viên trả sách quá hạn");
        presetNewBooksButton.setToolTipText("Điền nhanh mẫu thông báo thư viện vừa cập nhật đầu sách mới");

        presetClosingButton.addActionListener(e -> {
            announceTitleField.setText("Thông báo giờ đóng cửa");
            announceContentArea.setText("Thư viện sẽ đóng cửa sau 15 phút nữa. Xin mời các bạn sinh viên hoàn tất thủ tục mượn/trả tại quầy.");
        });
        presetOverdueButton.addActionListener(e -> {
            announceTitleField.setText("Nhắc nhở hoàn trả sách quá hạn");
            announceContentArea.setText("Đề nghị các bạn sinh viên có sách mượn quá hạn khẩn trương mang trả để tránh bị khóa tài khoản (quy tắc 3-Strike).");
        });
        presetNewBooksButton.addActionListener(e -> {
            announceTitleField.setText("Thông báo bổ sung sách mới");
            announceContentArea.setText("Thư viện vừa nhập thêm nhiều đầu sách và E-Book mới. Mời các bạn tra cứu trên Tab 1.");
        });

        presetBar.add(presetClosingButton);
        presetBar.add(presetOverdueButton);
        presetBar.add(presetNewBooksButton);

        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(presetBar, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.gridwidth = 1; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        formPanel.add(new JLabel("Tiêu đề:"), gbc);

        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(announceTitleField, gbc);

        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        formPanel.add(new JLabel("Nội dung:"), gbc);

        gbc.gridx = 1; gbc.weightx = 1.0; gbc.weighty = 0.55; gbc.fill = GridBagConstraints.BOTH;
        formPanel.add(new JScrollPane(announceContentArea), gbc);

        JPanel announceBtnBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        announceButton.setToolTipText("Gửi lệnh ANNOUNCE lên Server để phát thông báo tới toàn bộ Client");
        announceButton.addActionListener(e -> onSendAnnouncement());
        announceBtnBar.add(announceButton);

        gbc.gridx = 0; gbc.gridy = 3; gbc.gridwidth = 2; gbc.weighty = 0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(announceBtnBar, gbc);

        JPanel historyBox = new JPanel(new BorderLayout(4, 4));
        historyBox.setBorder(BorderFactory.createTitledBorder("Các thông báo đã phát trong phiên làm việc"));
        JList<String> historyList = new JList<>(announceHistoryModel);
        historyBox.add(new JScrollPane(historyList), BorderLayout.CENTER);

        gbc.gridx = 0; gbc.gridy = 4; gbc.gridwidth = 2; gbc.weighty = 0.45; gbc.fill = GridBagConstraints.BOTH;
        formPanel.add(historyBox, gbc);

        announcePanel.add(formPanel, BorderLayout.CENTER);

        // Cột phải: Giám sát kết nối Socket & Thống kê băng thông Server
        JPanel statsPanel = new JPanel(new BorderLayout(6, 6));
        statsPanel.setBorder(BorderFactory.createTitledBorder("Giám sát kết nối Socket & Băng thông Server (Tự động làm mới mỗi 2 giây)"));

        JPanel statsHeader = new JPanel(new BorderLayout(8, 4));
        serverStatsLabel.setFont(serverStatsLabel.getFont().deriveFont(Font.BOLD, 12.5f));
        statsHeader.add(serverStatsLabel, BorderLayout.WEST);

        refreshStatsButton.setToolTipText("Gửi lệnh GET_SERVER_STATS để cập nhật ngay danh sách Client online và băng thông");
        refreshStatsButton.addActionListener(e -> loadServerStats());
        JPanel refreshBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        refreshBar.add(refreshStatsButton);
        statsHeader.add(refreshBar, BorderLayout.EAST);

        onlineClientsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        onlineClientsTable.setAutoCreateRowSorter(true);
        onlineClientsTable.setRowHeight(24);
        onlineClientsTable.getTableHeader().setReorderingAllowed(false);
        onlineClientsTable.getColumnModel().getColumn(0).setPreferredWidth(65);
        onlineClientsTable.getColumnModel().getColumn(0).setMaxWidth(90);

        statsPanel.add(statsHeader, BorderLayout.NORTH);
        statsPanel.add(new JScrollPane(onlineClientsTable), BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, announcePanel, statsPanel);
        splitPane.setContinuousLayout(true);
        splitPane.setResizeWeight(0.48);
        splitPane.setDividerLocation(465);

        panel.add(splitPane, BorderLayout.CENTER);
        return panel;
    }

    private void onSendAnnouncement() {
        String title = announceTitleField.getText() == null ? "" : announceTitleField.getText().trim();
        String content = announceContentArea.getText() == null ? "" : announceContentArea.getText().trim();

        if (title.isEmpty() || content.isEmpty()) {
            showMessage("Vui lòng nhập đầy đủ Tiêu đề và Nội dung thông báo",
                    "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }

        announceButton.setEnabled(false);
        lastSentAnnouncementAtMs = System.currentTimeMillis();

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("title", title);
                    payload.put("content", content);
                    return client.send(CommandType.ANNOUNCE, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                announceButton.setEnabled(true);
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi phát thông báo: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        String timeStr = LocalDateTime.now().format(AUDIT_TIME_FMT);
                        announceHistoryModel.add(0, "[" + timeStr + "] " + title + " — " + content);
                        announceTitleField.setText("");
                        announceContentArea.setText("");
                        loadUsersAndAudits();
                        loadServerStats();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Đã phát thông báo toàn trường thành công",
                                "Phát thông báo thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể phát thông báo",
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    public void loadServerStats() {
        if (client == null || !client.isConnected()) return;

        new SwingWorker<ServerStats, Void>() {
            @Override
            protected ServerStats doInBackground() {
                try {
                    Response resp = client.send(CommandType.GET_SERVER_STATS);
                    if (resp != null && resp.isOk() && resp.getData() instanceof ServerStats stats) {
                        return stats;
                    }
                } catch (Exception ignored) {
                }
                return null;
            }

            @Override
            protected void done() {
                try {
                    ServerStats stats = get();
                    if (stats == null) return;
                    latestStats = stats;

                    long sentBytes = Math.max(0L, stats.getTotalBytesSent());
                    long sentKb = sentBytes == 0 ? 0 : Math.max(1L, sentBytes / 1024L);
                    serverStatsLabel.setText("Đang kết nối: " + stats.getOnlineClients()
                            + " · Độ trễ TB: " + stats.getAvgPingMs() + " ms"
                            + " · Đã gửi: " + sentKb + " KB");

                    onlineClientsTableModel.setRowCount(0);
                    List<String> addrs = stats.getClientAddresses();
                    if (addrs != null) {
                        for (int i = 0; i < addrs.size(); i++) {
                            onlineClientsTableModel.addRow(new Object[]{i + 1, addrs.get(i)});
                        }
                    }
                    updateExecutiveHeader();
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void showMessage(Object message, String title, int messageType) {
        openModalDialogs++;
        try {
            JOptionPane.showMessageDialog(this, message, title, messageType);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
            flushPendingRealtimeRefresh();
        }
    }

    private int showConfirmDialog(Object message, String title, int optionType) {
        openModalDialogs++;
        try {
            return JOptionPane.showConfirmDialog(this, message, title, optionType, JOptionPane.QUESTION_MESSAGE);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
            flushPendingRealtimeRefresh();
        }
    }

    public LibraryClient getClient() {
        return client;
    }

    public User getCurrentUser() {
        return currentUser;
    }
}
