package com.library.client.ui;

import com.library.client.net.LibraryClient;
import com.library.client.net.MulticastClientListener;
import com.library.client.net.RealtimeListener;
import com.library.common.model.*;
import com.library.common.net.CommandType;
import com.library.common.net.EventType;
import com.library.common.net.MulticastMessage;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;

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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Màn hình chính dành cho Sinh viên (900x600) - Thiết kế gom nhóm Master-Detail gọn gàng:
 * - Thanh Header trên cùng: Hiển thị thông tin sinh viên + thống kê nhanh Đang mượn / Quá hạn / Đặt trước theo thời gian thực.
 * - Tab 1 ("Tra cứu, Quét mã & Gợi ý sách"):
 *     + Thanh công cụ hợp nhất: Từ khóa (lọc realtime khi gõ), Thể loại, Chỉ sách còn, Quét mã Barcode/QR + Đọc file QR (.txt).
 *     + Bên trái (JSplitPane dọc): Bảng Danh mục sách (trên) + Bảng Gợi ý thông minh cho bạn (dưới).
 *     + Bên phải (Khung Chi tiết & Thao tác): Thông tin chi tiết sách đang chọn, JSpinner số ngày mượn (1-30),
 *       các nút Mượn / Đặt trước / Tải E-Book và thanh tiến trình JProgressBar 3 bước.
 * - Tab 2 ("Mượn trả & Đặt trước cá nhân"):
 *     + Gộp Bảng Sách đang mượn (nửa trên - OVERDUE tô đỏ chữ trắng, Gia hạn +7 ngày, Trả sách)
 *       và Bảng Sách đặt trước (nửa dưới - còn < 6h tô vàng, Hủy đặt trước) trên cùng một màn hình để tận dụng tối đa không gian.
 */
public class StudentDashboard extends JFrame {
    private static final String ALL_CATEGORIES = "Tất cả";
    private static final Color COLOR_OVERDUE_BG = new Color(200, 30, 30);
    private static final Color COLOR_EXPIRING_BG = new Color(255, 240, 150);
    private static final DateTimeFormatter DT_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final LibraryClient client;
    private final User currentUser;
    private final JTabbedPane tabbedPane;
    private final RealtimeListener realtimeListener;
    private final MulticastClientListener multicastListener;
    private volatile String lastAnnouncementText = "";
    private volatile long lastAnnouncementAtMs;

    // Header tổng quan
    private final JLabel studentSummaryLabel;
    private final JButton changePasswordButton;
    private final JButton refreshAllButton;
    private final JButton logoutButton;

    // Tab 1: Tra cứu, Quét mã, Gợi ý & Khung chi tiết bên phải
    private final JTextField searchField;
    private final JComboBox<String> categoryCombo;
    private final JCheckBox onlyAvailableCheck;
    private final JTextField quickScanField;
    private final JButton quickScanButton;
    private final JButton loadQrFileButton;
    private final DefaultTableModel booksTableModel;
    private final JTable booksTable;
    private final JLabel catalogEmptyStatusLabel;

    // Khung chi tiết sách & thao tác bên phải Tab 1
    private final JLabel detailIdIsbnLabel;
    private final JLabel detailTitleLabel;
    private final JLabel detailAuthorLabel;
    private final JLabel detailCategoryYearLabel;
    private final JLabel detailStockLabel;
    private final JLabel detailEbookLabel;
    private final JSpinner borrowDaysSpinner;
    private final JButton borrowButton;
    private final JButton reserveButton;
    private final JButton downloadEbookButton;
    private final JProgressBar ebookProgressBar;

    // Khung Gợi ý cho bạn (gộp ở nửa dưới bên trái Tab 1)
    private final JLabel recommendationReasonLabel;
    private final DefaultTableModel recommendationsTableModel;
    private final JTable recommendationsTable;

    private final List<Book> currentBooks = new ArrayList<>();
    private final List<Book> currentRecommendations = new ArrayList<>();
    private final Set<String> knownCategories = new LinkedHashSet<>();
    private boolean updatingCategoryCombo;
    private boolean syncingTableSelection;
    private final javax.swing.Timer liveSearchTimer;
    private final javax.swing.Timer realtimeDebounceTimer;
    private boolean pendingBooksRefresh;
    private boolean pendingBorrowsRefresh;
    private volatile boolean disconnectedState;
    private final JPanel disconnectBanner;
    private final JLabel disconnectBannerLabel;
    private final JButton reconnectButton;

    // Tab 2: Sách đang mượn (trên) & Sách đặt trước (dưới)
    private final DefaultTableModel borrowsTableModel;
    private final JTable borrowsTable;
    private final JLabel borrowsEmptyStatusLabel;
    private final JCheckBox showBorrowHistoryCheck;
    private final JButton returnBookButton;
    private final JButton renewBookButton;
    private final List<BorrowRecord> allLoadedMyBorrows = new ArrayList<>();
    private final List<BorrowRecord> currentBorrows = new ArrayList<>();

    private final DefaultTableModel reservationsTableModel;
    private final JTable reservationsTable;
    private final JLabel reservationsEmptyStatusLabel;
    private final JButton cancelReservationButton;
    private final List<ReservationRecord> currentReservations = new ArrayList<>();

    private int openModalDialogs;
    private boolean pendingRealtimeRefresh;

    public StudentDashboard(LibraryClient client, User currentUser) {
        super("Thư viện Trường học - Sinh viên: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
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
        this.multicastListener = new MulticastClientListener(this::onMulticastAnnouncement);

        // Header & Disconnect banner
        this.studentSummaryLabel = new JLabel();
        this.changePasswordButton = new JButton("Đổi mật khẩu");
        this.refreshAllButton = new JButton("Làm mới toàn bộ");
        this.logoutButton = new JButton("Đăng xuất");
        this.disconnectBanner = new JPanel(new BorderLayout(8, 0));
        this.disconnectBannerLabel = new JLabel("MẤT KẾT NỐI MẠNG — Hiện tại đang mất kết nối tới Server, mọi thao tác sẽ không được lưu!");
        this.reconnectButton = new JButton("Kết nối lại");

        // Tab 1: Tìm kiếm & Quét mã
        this.searchField = new JTextField(15);
        this.categoryCombo = new JComboBox<>(new String[]{ALL_CATEGORIES});
        this.onlyAvailableCheck = new JCheckBox("Chỉ sách còn");
        this.quickScanField = new JTextField(11);
        this.quickScanButton = new JButton("Quét mã");
        this.loadQrFileButton = new JButton("Quét ảnh/tệp QR");

        this.booksTableModel = createNonEditableModel("ID", "Tựa sách", "Tác giả", "Thể loại", "Năm", "Còn/Tổng");
        this.booksTable = new JTable(booksTableModel);
        this.catalogEmptyStatusLabel = new JLabel("Đang tải danh mục sách...");

        this.detailIdIsbnLabel = new JLabel("Mã sách: — | ISBN: —");
        this.detailTitleLabel = new JLabel("<html><b>Chưa chọn sách</b></html>");
        this.detailAuthorLabel = new JLabel("Tác giả: —");
        this.detailCategoryYearLabel = new JLabel("Thể loại: — | Năm XB: —");
        this.detailStockLabel = new JLabel("Kho bản sao: —");
        this.detailEbookLabel = new JLabel("E-Book: —");
        this.borrowDaysSpinner = new JSpinner(new SpinnerNumberModel(14, 1, 30, 1));
        this.borrowButton = new JButton("Mượn sách");
        this.reserveButton = new JButton("Đặt trước");
        this.downloadEbookButton = new JButton("Tải sách điện tử");
        this.ebookProgressBar = new JProgressBar(0, 100);

        this.recommendationReasonLabel = new JLabel("Gợi ý các đầu sách phù hợp mà bạn chưa mượn:");
        this.recommendationsTableModel = createNonEditableModel("ID", "Tựa sách", "Tác giả", "Thể loại", "Năm", "Còn/Tổng");
        this.recommendationsTable = new JTable(recommendationsTableModel);

        // Tab 2: Sách đang mượn & Đặt trước
        this.borrowsTableModel = createNonEditableModel("Tựa sách", "Mã bản sao", "Ngày mượn", "Hạn trả", "Trạng thái", "Gia hạn");
        this.borrowsTable = new JTable(borrowsTableModel);
        this.borrowsEmptyStatusLabel = new JLabel("Bạn chưa mượn cuốn sách nào.");
        this.showBorrowHistoryCheck = new JCheckBox("Hiện cả lịch sử sách đã trả");
        this.returnBookButton = new JButton("Trả sách");
        this.renewBookButton = new JButton("Gia hạn thêm 7 ngày");

        this.reservationsTableModel = createNonEditableModel("Tựa sách", "Ngày đặt", "Hạn nhận", "Trạng thái");
        this.reservationsTable = new JTable(reservationsTableModel);
        this.reservationsEmptyStatusLabel = new JLabel("Bạn chưa có yêu cầu đặt trước nào.");
        this.cancelReservationButton = new JButton("Hủy đặt trước");

        this.liveSearchTimer = new javax.swing.Timer(250, e -> loadBooks(true));
        this.liveSearchTimer.setRepeats(false);
        this.realtimeDebounceTimer = new javax.swing.Timer(250, e -> executeDebouncedRealtimeRefresh());
        this.realtimeDebounceTimer.setRepeats(false);

        initFrame();
        updateHeaderSummary();

        if (this.client != null) {
            this.client.addListener(this.realtimeListener);
        }
        this.multicastListener.start();

        refreshAllTabs();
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
            table.scrollRectToVisible(table.getCellRect(viewRow, 0, true));
        }
    }

    private void initFrame() {
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(900, 600);
        setMinimumSize(new Dimension(780, 500));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(0, 4));

        // Thanh Header tổng quan trên cùng
        JPanel headerBar = new JPanel(new BorderLayout(10, 4));
        headerBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Color.LIGHT_GRAY),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));
        JLabel userTitle = new JLabel("Sinh viên: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        userTitle.setFont(userTitle.getFont().deriveFont(Font.BOLD, 12.5f));
        refreshAllButton.setToolTipText("Đồng bộ lại toàn bộ danh mục sách, phiếu mượn, đặt trước và gợi ý từ Server");
        refreshAllButton.addActionListener(e -> {
            if (client == null || !client.isConnected()) {
                handleServerDisconnected(null);
                showMessage("Mất kết nối tới Server. Vui lòng bấm \"Kết nối lại\" trên thanh cảnh báo hoặc đăng nhập lại.",
                        "Mất kết nối", JOptionPane.WARNING_MESSAGE);
                return;
            }
            refreshAllTabs();
        });
        changePasswordButton.setToolTipText("Đổi mật khẩu đăng nhập của tài khoản hiện tại");
        changePasswordButton.addActionListener(e -> onOpenChangePassword());
        logoutButton.setToolTipText("Đăng xuất khỏi tài khoản hiện tại và quay về màn hình đăng nhập");
        logoutButton.addActionListener(e -> onLogout());

        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        headerActions.add(changePasswordButton);
        headerActions.add(refreshAllButton);
        headerActions.add(logoutButton);

        headerBar.add(userTitle, BorderLayout.WEST);
        headerBar.add(studentSummaryLabel, BorderLayout.CENTER);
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

        tabbedPane.addTab("1. Tra cứu, Quét mã & Gợi ý sách", buildCatalogAndRecommendationsTab());
        tabbedPane.addTab("2. Hồ sơ Mượn trả & Đặt trước của tôi", buildBorrowsAndReservationsTab());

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
                liveSearchTimer.stop();
                realtimeDebounceTimer.stop();
                multicastListener.stop();
                if (StudentDashboard.this.client != null) {
                    StudentDashboard.this.client.removeListener(realtimeListener);
                    StudentDashboard.this.client.close();
                }
            }
        });
    }

    private void updateHeaderSummary() {
        long activeCount = allLoadedMyBorrows.stream().filter(b -> b.getStatus() != BorrowStatus.RETURNED).count();
        long overdueCount = allLoadedMyBorrows.stream().filter(StudentDashboard::isBorrowOverdue).count();
        long pendingRes = currentReservations.stream().filter(r -> r.getStatus() == ReservationStatus.PENDING).count();
        String statusText = disconnectedState
                ? "MẤT KẾT NỐI SERVER"
                : (currentUser.isBlocked() ? "ĐANG BỊ KHÓA MƯỢN" : "Bình thường");
        studentSummaryLabel.setText(String.format(
                "   |   Đang mượn: %d/%d cuốn   ·   Quá hạn: %d   ·   Đặt trước: %d   ·   Trạng thái: %s",
                activeCount, Math.max(3, currentUser.getMaxBorrowQuota()), overdueCount, pendingRes, statusText
        ));
        if (disconnectedState || overdueCount > 0 || currentUser.isBlocked()) {
            studentSummaryLabel.setForeground(COLOR_OVERDUE_BG);
        } else {
            Color defaultFg = UIManager.getColor("Label.foreground");
            studentSummaryLabel.setForeground(defaultFg != null ? defaultFg : Color.BLACK);
        }
    }

    private void handleServerDisconnected(java.io.IOException cause) {
        SwingUtilities.invokeLater(() -> {
            boolean firstDrop = !disconnectedState;
            disconnectedState = true;
            disconnectBannerLabel.setText("MẤT KẾT NỐI MẠNG — Hiện tại đang mất kết nối tới Server, mọi thao tác sẽ không được lưu!");
            disconnectBanner.setVisible(true);
            reconnectButton.setEnabled(true);
            changePasswordButton.setEnabled(false);
            quickScanButton.setEnabled(false);
            loadQrFileButton.setEnabled(false);
            borrowButton.setEnabled(false);
            reserveButton.setEnabled(false);
            downloadEbookButton.setEnabled(false);
            returnBookButton.setEnabled(false);
            renewBookButton.setEnabled(false);
            cancelReservationButton.setEnabled(false);
            updateHeaderSummary();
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
                        changePasswordButton.setEnabled(true);
                        quickScanButton.setEnabled(true);
                        loadQrFileButton.setEnabled(true);
                        updateHeaderSummary();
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
        liveSearchTimer.stop();
        realtimeDebounceTimer.stop();
        multicastListener.stop();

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

    // =========================================================================
    // TAB 1: TRA CỨU, QUÉT MÃ, GỢI Ý & KHUNG CHI TIẾT THAO TÁC (GỘP B3 + B5 + B10 + B11)
    // =========================================================================

    private JPanel buildCatalogAndRecommendationsTab() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createEmptyBorder(6, 8, 8, 8));

        // 1. Thanh công cụ Tìm kiếm & Quét mã hợp nhất
        JPanel topBar = new JPanel(new GridBagLayout());
        topBar.setBorder(BorderFactory.createTitledBorder("Tìm kiếm & Quét mã sách"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(2, 4, 2, 4);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0; gbc.gridy = 0;
        topBar.add(new JLabel("Từ khóa:"), gbc);

        gbc.gridx = 1; gbc.weightx = 0.55; gbc.fill = GridBagConstraints.HORIZONTAL;
        searchField.setToolTipText("Gõ tên sách, tác giả hoặc thể loại (hỗ trợ không dấu, sai chính tả nhẹ — tự lọc khi gõ)");
        topBar.add(searchField, gbc);

        gbc.gridx = 2; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        topBar.add(new JLabel("Thể loại:"), gbc);

        gbc.gridx = 3;
        categoryCombo.setToolTipText("Lọc danh mục sách theo thể loại");
        topBar.add(categoryCombo, gbc);

        gbc.gridx = 4;
        onlyAvailableCheck.setToolTipText("Chỉ hiển thị các đầu sách còn bản sao khả dụng trong kho");
        topBar.add(onlyAvailableCheck, gbc);

        gbc.gridx = 5;
        topBar.add(new JLabel(" | Mã QR/BC:"), gbc);

        gbc.gridx = 6; gbc.weightx = 0.35; gbc.fill = GridBagConstraints.HORIZONTAL;
        quickScanField.setToolTipText("Quét barcode từ máy quét USB hoặc gõ mã bản sao (VD: BK01-C02, BC-BK01-C02) rồi nhấn Enter");
        topBar.add(quickScanField, gbc);

        gbc.gridx = 7; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        quickScanButton.setToolTipText("Tra cứu nhanh bản sao theo mã barcode/QR và chọn dòng sách tương ứng");
        topBar.add(quickScanButton, gbc);

        gbc.gridx = 8;
        loadQrFileButton.setToolTipText("Chọn ảnh mã QR (.png) hoặc tệp (.txt) từ thư mục qr/ để tự động giải mã và chọn sách");
        topBar.add(loadQrFileButton, gbc);

        // 2. Cột trái: Bảng Danh mục sách (trên) + Bảng Gợi ý cho bạn (dưới)
        configureCatalogTable(booksTable);
        configureCatalogTable(recommendationsTable);

        booksTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !syncingTableSelection) {
                if (booksTable.getSelectedRow() >= 0) {
                    syncingTableSelection = true;
                    try {
                        recommendationsTable.clearSelection();
                    } finally {
                        syncingTableSelection = false;
                    }
                }
                updateCatalogActionButtons();
            }
        });

        recommendationsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !syncingTableSelection) {
                int viewRow = recommendationsTable.getSelectedRow();
                if (viewRow >= 0) {
                    int modelRow = recommendationsTable.convertRowIndexToModel(viewRow);
                    if (modelRow >= 0 && modelRow < currentRecommendations.size()) {
                        Book recBook = currentRecommendations.get(modelRow);
                        syncingTableSelection = true;
                        try {
                            selectBookRowQuietly(recBook.getId());
                        } finally {
                            syncingTableSelection = false;
                        }
                        updateCatalogActionButtons();
                    }
                }
            }
        });

        JPanel catalogTablePanel = new JPanel(new BorderLayout(4, 2));
        catalogTablePanel.setBorder(BorderFactory.createTitledBorder("Danh mục sách thư viện"));
        catalogTablePanel.add(catalogEmptyStatusLabel, BorderLayout.NORTH);
        catalogTablePanel.add(new JScrollPane(booksTable), BorderLayout.CENTER);

        JPanel recPanel = new JPanel(new BorderLayout(4, 2));
        recPanel.setBorder(BorderFactory.createTitledBorder("Sách gợi ý cho bạn"));
        recPanel.add(recommendationReasonLabel, BorderLayout.NORTH);
        recPanel.add(new JScrollPane(recommendationsTable), BorderLayout.CENTER);

        JSplitPane leftSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, catalogTablePanel, recPanel);
        leftSplit.setContinuousLayout(true);
        leftSplit.setResizeWeight(0.70);
        leftSplit.setDividerLocation(305);

        // 3. Cột phải: Khung Chi tiết sách & Thao tác (Mượn / Đặt trước / Tải E-Book)
        JPanel inspectorPanel = buildBookInspectorPanel();

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftSplit, inspectorPanel);
        mainSplit.setContinuousLayout(true);
        mainSplit.setResizeWeight(0.70);
        mainSplit.setDividerLocation(605);

        // Sự kiện tìm kiếm & quét mã
        searchField.addActionListener(e -> {
            liveSearchTimer.stop();
            loadBooks(true);
        });
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                liveSearchTimer.restart();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                liveSearchTimer.restart();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                liveSearchTimer.restart();
            }
        });
        quickScanField.addActionListener(e -> onQuickScan());
        quickScanButton.addActionListener(e -> onQuickScan());
        loadQrFileButton.addActionListener(e -> onLoadQrFromFile());
        onlyAvailableCheck.addActionListener(e -> loadBooks(true));
        categoryCombo.addActionListener(e -> {
            if (!updatingCategoryCombo) {
                loadBooks(true);
            }
        });

        borrowButton.addActionListener(e -> onBorrowSelectedBook());
        reserveButton.addActionListener(e -> onReserveSelectedBook());
        downloadEbookButton.addActionListener(e -> onDownloadSelectedEbook());

        panel.add(topBar, BorderLayout.NORTH);
        panel.add(mainSplit, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildBookInspectorPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Chi tiết & Thao tác sách"));
        panel.setPreferredSize(new Dimension(255, 400));

        JPanel infoBox = new JPanel(new GridBagLayout());
        infoBox.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.insets = new Insets(3, 2, 3, 2);

        detailTitleLabel.setFont(detailTitleLabel.getFont().deriveFont(Font.BOLD, 13f));
        gbc.gridy = 0; infoBox.add(detailTitleLabel, gbc);
        gbc.gridy = 1; infoBox.add(detailIdIsbnLabel, gbc);
        gbc.gridy = 2; infoBox.add(detailAuthorLabel, gbc);
        gbc.gridy = 3; infoBox.add(detailCategoryYearLabel, gbc);
        gbc.gridy = 4; infoBox.add(detailStockLabel, gbc);
        gbc.gridy = 5; infoBox.add(detailEbookLabel, gbc);

        gbc.gridy = 6;
        gbc.insets = new Insets(10, 2, 4, 2);
        infoBox.add(new JSeparator(), gbc);

        // Cụm chọn số ngày mượn ngay trên khung thao tác
        JPanel daysRow = new JPanel(new BorderLayout(6, 2));
        daysRow.add(new JLabel("Số ngày mượn:"), BorderLayout.WEST);
        borrowDaysSpinner.setToolTipText("Chọn số ngày muốn mượn sách (từ 1 đến 30 ngày, mặc định 14 ngày)");
        daysRow.add(borrowDaysSpinner, BorderLayout.EAST);
        gbc.gridy = 7;
        gbc.insets = new Insets(4, 2, 6, 2);
        infoBox.add(daysRow, gbc);

        // Các nút thao tác xếp dọc toàn chiều rộng khung
        borrowButton.setToolTipText("Mượn cuốn sách đang chọn theo số ngày đã thiết lập ở trên");
        reserveButton.setToolTipText("Đặt trước sách (ưu tiên theo thứ tự người đặt sớm) khi sách đã hết bản sao trong kho");
        downloadEbookButton.setToolTipText("Tải file PDF sách điện tử của cuốn sách đang chọn về máy");

        borrowButton.setEnabled(false);
        reserveButton.setEnabled(false);
        downloadEbookButton.setEnabled(false);

        gbc.gridy = 8;
        gbc.insets = new Insets(3, 2, 3, 2);
        infoBox.add(borrowButton, gbc);

        gbc.gridy = 9;
        infoBox.add(reserveButton, gbc);

        gbc.gridy = 10;
        infoBox.add(downloadEbookButton, gbc);

        ebookProgressBar.setStringPainted(true);
        ebookProgressBar.setValue(0);
        ebookProgressBar.setString("Vui lòng chọn sách");
        gbc.gridy = 11;
        gbc.insets = new Insets(6, 2, 2, 2);
        infoBox.add(ebookProgressBar, gbc);

        // Đẩy toàn bộ nội dung lên đỉnh khung
        gbc.gridy = 12;
        gbc.weighty = 1.0;
        infoBox.add(Box.createVerticalGlue(), gbc);

        panel.add(infoBox, BorderLayout.CENTER);
        return panel;
    }

    private static void configureCatalogTable(JTable table) {
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setRowHeight(23);
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(36);
        table.getColumnModel().getColumn(0).setMaxWidth(48);
        table.getColumnModel().getColumn(1).setPreferredWidth(250);
        table.getColumnModel().getColumn(2).setPreferredWidth(155);
        table.getColumnModel().getColumn(3).setPreferredWidth(115);
        table.getColumnModel().getColumn(4).setPreferredWidth(55);
        table.getColumnModel().getColumn(5).setPreferredWidth(70);
    }

    public Book getSelectedBook() {
        int viewRow = booksTable.getSelectedRow();
        if (viewRow >= 0) {
            int modelRow = booksTable.convertRowIndexToModel(viewRow);
            if (modelRow >= 0 && modelRow < currentBooks.size()) {
                return currentBooks.get(modelRow);
            }
        }
        int recViewRow = recommendationsTable.getSelectedRow();
        if (recViewRow >= 0) {
            int recModelRow = recommendationsTable.convertRowIndexToModel(recViewRow);
            if (recModelRow >= 0 && recModelRow < currentRecommendations.size()) {
                return currentRecommendations.get(recModelRow);
            }
        }
        return null;
    }

    private void updateCatalogActionButtons() {
        Book selected = getSelectedBook();
        if (selected == null) {
            detailTitleLabel.setText("<html><b>Chưa chọn sách</b></html>");
            detailIdIsbnLabel.setText("Mã sách: — | ISBN: —");
            detailAuthorLabel.setText("Tác giả: —");
            detailCategoryYearLabel.setText("Thể loại: — | Năm XB: —");
            detailStockLabel.setText("Kho bản sao: —");
            detailEbookLabel.setText("E-Book: —");
            borrowButton.setEnabled(false);
            reserveButton.setEnabled(false);
            downloadEbookButton.setEnabled(false);
            ebookProgressBar.setValue(0);
            ebookProgressBar.setString("Vui lòng chọn sách");
            return;
        }
        detailTitleLabel.setText("<html><b>" + selected.getTitle() + "</b></html>");
        detailIdIsbnLabel.setText("Mã sách: #" + selected.getId() + " | ISBN: "
                + (selected.getIsbn() != null ? selected.getIsbn() : "—"));
        detailAuthorLabel.setText("Tác giả: " + selected.getAuthor());
        detailCategoryYearLabel.setText("Thể loại: " + selected.getCategory() + " | Năm: " + selected.getPublishYear());
        detailStockLabel.setText("Kho bản sao: Còn " + selected.getAvailableCopies() + " / Tổng " + selected.getTotalCopies());
        detailEbookLabel.setText("Sách điện tử: " + (selected.isHasEbook() ? "Có sẵn" : "Không có"));

        borrowButton.setEnabled(!disconnectedState);
        reserveButton.setEnabled(!disconnectedState && selected.getAvailableCopies() <= 0);
        downloadEbookButton.setEnabled(!disconnectedState && selected.isHasEbook());
        ebookProgressBar.setValue(0);
        ebookProgressBar.setString(selected.isHasEbook() ? "Sẵn sàng tải E-Book" : "Sách không có E-Book");
    }

    public void loadBooks(boolean recordUserSearch) {
        if (client == null || !client.isConnected()) {
            return;
        }
        final String keyword = searchField.getText() == null ? "" : searchField.getText().trim();
        final Object selectedCatObj = categoryCombo.getSelectedItem();
        final String selectedCategory = selectedCatObj == null ? ALL_CATEGORIES : selectedCatObj.toString().trim();
        final boolean onlyAvailable = onlyAvailableCheck.isSelected();

        final Integer previousSelectedBookId = getSelectedBook() != null ? getSelectedBook().getId() : null;

        new SwingWorker<List<Book>, Void>() {
            private String errorMessage;

            @Override
            @SuppressWarnings("unchecked")
            protected List<Book> doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("keyword", keyword.isEmpty() ? null : keyword);
                    payload.put("category", (selectedCategory.isEmpty() || ALL_CATEGORIES.equalsIgnoreCase(selectedCategory))
                            ? null : selectedCategory);
                    payload.put("onlyAvailable", onlyAvailable);

                    Response response = client.send(CommandType.GET_BOOKS, payload);
                    List<Book> resultBooks = Collections.emptyList();
                    if (response != null && response.isOk() && response.getData() instanceof List<?> rawList) {
                        resultBooks = (List<Book>) rawList;
                    }
                    if (recordUserSearch && (!keyword.isEmpty() || !ALL_CATEGORIES.equalsIgnoreCase(selectedCategory))) {
                        String effectiveCat = ALL_CATEGORIES.equalsIgnoreCase(selectedCategory) ? "" : selectedCategory;
                        if (effectiveCat.isEmpty() && !resultBooks.isEmpty() && resultBooks.get(0).getCategory() != null) {
                            effectiveCat = resultBooks.get(0).getCategory();
                        }
                        Map<String, Object> searchRecord = new HashMap<>();
                        searchRecord.put("keyword", keyword);
                        searchRecord.put("category", effectiveCat);
                        try {
                            client.send(CommandType.RECORD_SEARCH, searchRecord);
                        } catch (Exception ignored) {
                        }
                    }

                    if (response != null && response.isOk()) {
                        return resultBooks;
                    }
                    errorMessage = (response != null && response.getMessage() != null)
                            ? response.getMessage()
                            : "Không tải được danh sách sách";
                } catch (Exception ex) {
                    errorMessage = "Lỗi kết nối khi tải sách: " + ex.getMessage();
                }
                return Collections.emptyList();
            }

            @Override
            protected void done() {
                try {
                    List<Book> books = get();
                    if (errorMessage != null) {
                        if (recordUserSearch) {
                            showMessage(errorMessage, "Lỗi tải danh mục", JOptionPane.ERROR_MESSAGE);
                        }
                        return;
                    }
                    refreshCategories(books, selectedCategory);
                    populateBooksTable(books, previousSelectedBookId);
                    if (recordUserSearch) {
                        loadRecommendations();
                    }
                } catch (Exception ex) {
                    if (recordUserSearch) {
                        showMessage("Lỗi cập nhật bảng sách: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }
        }.execute();
    }

    private void refreshCategories(List<Book> books, String currentSelection) {
        boolean added = false;
        for (Book b : books) {
            if (b.getCategory() != null && !b.getCategory().isBlank()) {
                if (knownCategories.add(b.getCategory().trim())) {
                    added = true;
                }
            }
        }
        if (!added && categoryCombo.getItemCount() > 1) {
            return;
        }
        updatingCategoryCombo = true;
        try {
            categoryCombo.removeAllItems();
            categoryCombo.addItem(ALL_CATEGORIES);
            for (String cat : knownCategories) {
                categoryCombo.addItem(cat);
            }
            if (currentSelection != null && (ALL_CATEGORIES.equals(currentSelection) || knownCategories.contains(currentSelection))) {
                categoryCombo.setSelectedItem(currentSelection);
            } else {
                categoryCombo.setSelectedIndex(0);
            }
        } finally {
            updatingCategoryCombo = false;
        }
    }

    private void populateBooksTable(List<Book> books, Integer selectedBookId) {
        currentBooks.clear();
        booksTableModel.setRowCount(0);

        int rowToSelect = -1;
        for (int i = 0; i < books.size(); i++) {
            Book b = books.get(i);
            currentBooks.add(b);
            booksTableModel.addRow(new Object[]{
                    b.getId(),
                    b.getTitle(),
                    b.getAuthor(),
                    b.getCategory(),
                    b.getPublishYear(),
                    b.getAvailableCopies() + "/" + b.getTotalCopies()
            });
            if (selectedBookId != null && b.getId() == selectedBookId) {
                rowToSelect = i;
            }
        }

        if (books.isEmpty()) {
            catalogEmptyStatusLabel.setText("Không tìm thấy sách phù hợp.");
            catalogEmptyStatusLabel.setForeground(COLOR_OVERDUE_BG);
        } else {
            catalogEmptyStatusLabel.setText("Đang hiển thị " + books.size() + " đầu sách (bấm chọn 1 dòng để xem chi tiết).");
            Color defaultFg = UIManager.getColor("Label.foreground");
            catalogEmptyStatusLabel.setForeground(defaultFg != null ? defaultFg : Color.BLACK);
        }
        selectModelRow(booksTable, rowToSelect);
        updateCatalogActionButtons();
    }

    private boolean selectBookRowQuietly(int bookId) {
        for (int i = 0; i < currentBooks.size(); i++) {
            if (currentBooks.get(i).getId() == bookId) {
                selectModelRow(booksTable, i);
                return true;
            }
        }
        return false;
    }

    public boolean selectBookById(int bookId) {
        if (selectBookRowQuietly(bookId)) {
            booksTable.requestFocusInWindow();
            updateCatalogActionButtons();
            return true;
        }
        return false;
    }

    private void onLoadQrFromFile() {
        Path qrDir = Path.of("qr");
        QRCodeDialog.ensureSampleQrImages(qrDir);
        JFileChooser chooser = new JFileChooser(qrDir.toFile().exists() ? qrDir.toFile() : new File("."));
        chooser.setDialogTitle("Chọn ảnh Mã QR (.png) hoặc tệp (.txt) để quét");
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
                quickScanField.setText(decoded.trim());
                onQuickScan();
            } else {
                showMessage("Không giải mã được dữ liệu QR từ tệp đã chọn", "Lỗi giải mã QR", JOptionPane.WARNING_MESSAGE);
            }
        } catch (Exception ex) {
            showMessage("Không đọc được tệp QR: " + ex.getMessage(), "Lỗi đọc tệp", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onQuickScan() {
        if (client == null || !client.isConnected()) return;
        String rawInput = quickScanField.getText() == null ? "" : quickScanField.getText().trim();
        if (rawInput.isEmpty()) {
            showMessage("Vui lòng quét hoặc nhập mã barcode / copyId (ví dụ: BK01-C02)",
                    "Chưa nhập mã", JOptionPane.WARNING_MESSAGE);
            return;
        }
        // Hỗ trợ cả chuỗi full qrData "LIB|BK01-C02|BC-BK01-C02"
        String barcode = rawInput;
        if (rawInput.startsWith("LIB|")) {
            String[] parts = rawInput.split("\\|");
            if (parts.length >= 2 && !parts[1].isBlank()) {
                barcode = parts[1].trim();
            }
        }
        final String scanCode = barcode;
        quickScanButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.QUICK_SCAN, Map.of("barcode", scanCode));
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                quickScanButton.setEnabled(true);
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi quét mã: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk() && resp.getData() instanceof BookCopy copy) {
                        quickScanField.setText("");
                        if (!selectBookById(copy.getBookId())) {
                            searchField.setText("");
                            updatingCategoryCombo = true;
                            try {
                                categoryCombo.setSelectedIndex(0);
                            } finally {
                                updatingCategoryCombo = false;
                            }
                            onlyAvailableCheck.setSelected(false);
                            loadBooksAndSelect(copy.getBookId());
                        }
                        detailStockLabel.setText("Đã quét bản sao: " + copy.getCopyId() + " - " + formatCopyStatusVi(copy.getStatus()));
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : ("Không tìm thấy sách với mã: " + scanCode),
                                "Không tìm thấy mã", JOptionPane.WARNING_MESSAGE);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void loadBooksAndSelect(int targetBookId) {
        new SwingWorker<List<Book>, Void>() {
            @Override
            @SuppressWarnings("unchecked")
            protected List<Book> doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("keyword", null);
                    payload.put("category", null);
                    payload.put("onlyAvailable", false);
                    Response response = client.send(CommandType.GET_BOOKS, payload);
                    if (response != null && response.isOk() && response.getData() instanceof List<?> rawList) {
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
                    refreshCategories(books, ALL_CATEGORIES);
                    populateBooksTable(books, targetBookId);
                    selectBookById(targetBookId);
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onBorrowSelectedBook() {
        Book selected = getSelectedBook();
        if (selected == null) {
            return;
        }

        final int bookId = selected.getId();
        final int days = (borrowDaysSpinner.getValue() instanceof Number n)
                ? Math.max(1, Math.min(30, n.intValue()))
                : 14;
        borrowButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("bookId", bookId);
                    payload.put("days", days);
                    return client.send(CommandType.BORROW, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                updateCatalogActionButtons();
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi gửi yêu cầu mượn sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }

                    if (resp.isOk()) {
                        decrementBookAvailabilityInTable(bookId);
                        refreshAllTabs();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Mượn sách thành công",
                                "Mượn sách thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else if (resp.getStatus() == ResponseStatus.OUT_OF_STOCK) {
                        if (onlyAvailableCheck.isSelected()) {
                            onlyAvailableCheck.setSelected(false);
                        }
                        markBookOutOfStockInTable(bookId);
                        selectBookById(bookId);
                        reserveButton.setEnabled(true);
                        reserveButton.requestFocusInWindow();
                        showMessage((resp.getMessage() != null ? resp.getMessage() : "Sách đã hết bản sao khả dụng.")
                                        + "\nNút \"Đặt trước\" đã được bật để bạn xếp hàng nhận sách.",
                                "Sách đã hết", JOptionPane.WARNING_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể mượn sách",
                                "Mượn sách thất bại", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    showMessage("Lỗi xử lý kết quả mượn sách: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void decrementBookAvailabilityInTable(int bookId) {
        for (int i = 0; i < currentBooks.size(); i++) {
            Book b = currentBooks.get(i);
            if (b.getId() == bookId) {
                int updated = Math.max(0, b.getAvailableCopies() - 1);
                b.setAvailableCopies(updated);
                booksTableModel.setValueAt(updated + "/" + b.getTotalCopies(), i, 5);
                updateCatalogActionButtons();
                break;
            }
        }
    }

    private void markBookOutOfStockInTable(int bookId) {
        for (int i = 0; i < currentBooks.size(); i++) {
            Book b = currentBooks.get(i);
            if (b.getId() == bookId) {
                b.setAvailableCopies(0);
                booksTableModel.setValueAt("0/" + b.getTotalCopies(), i, 5);
                break;
            }
        }
    }

    private void onReserveSelectedBook() {
        Book selected = getSelectedBook();
        if (selected == null) {
            return;
        }
        final int bookId = selected.getId();
        reserveButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("bookId", bookId);
                    return client.send(CommandType.RESERVE, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                updateCatalogActionButtons();
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi gửi yêu cầu đặt trước: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        refreshAllTabs();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Đặt trước sách thành công",
                                "Đặt trước thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể đặt trước sách",
                                "Đặt trước thất bại", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    showMessage("Lỗi xử lý đặt trước: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void onDownloadSelectedEbook() {
        Book selected = getSelectedBook();
        if (selected == null || !selected.isHasEbook()) {
            return;
        }

        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Chọn nơi lưu E-Book");
        String defaultName = (selected.getEbookFileName() != null && !selected.getEbookFileName().isBlank())
                ? selected.getEbookFileName()
                : ("book_" + selected.getId() + ".pdf");
        chooser.setSelectedFile(new File(defaultName));

        openModalDialogs++;
        int approve;
        try {
            approve = chooser.showSaveDialog(this);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
            flushPendingRealtimeRefresh();
        }
        if (approve != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File chosenFile = chooser.getSelectedFile();
        if (chosenFile != null && !chosenFile.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            chosenFile = new File(chosenFile.getParentFile(), chosenFile.getName() + ".pdf");
        }
        final File targetFile = chosenFile;
        final int bookId = selected.getId();
        downloadEbookButton.setEnabled(false);
        ebookProgressBar.setValue(0);
        ebookProgressBar.setString("Chuẩn bị tải E-Book...");

        new SwingWorker<Response, EbookProgressStep>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    publish(new EbookProgressStep(33, "Bước 1/3: Đang gửi yêu cầu..."));
                    Thread.sleep(100);

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("bookId", bookId);
                    Response resp = client.send(CommandType.DOWNLOAD_EBOOK, payload);

                    if (resp != null && resp.isOk() && resp.getData() instanceof byte[] bytes && bytes.length > 0) {
                        publish(new EbookProgressStep(66, "Bước 2/3: Đang nhận dữ liệu..."));
                        Thread.sleep(100);

                        publish(new EbookProgressStep(100, "Bước 3/3: Đang ghi đĩa..."));
                        if (targetFile.getParentFile() != null) {
                            Files.createDirectories(targetFile.getParentFile().toPath());
                        }
                        Files.write(targetFile.toPath(), bytes);
                    }
                    return resp;
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void process(List<EbookProgressStep> chunks) {
                if (!chunks.isEmpty()) {
                    EbookProgressStep latest = chunks.get(chunks.size() - 1);
                    ebookProgressBar.setValue(latest.percent);
                    ebookProgressBar.setString(latest.label);
                }
            }

            @Override
            protected void done() {
                updateCatalogActionButtons();
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        ebookProgressBar.setValue(0);
                        ebookProgressBar.setString("Lỗi tải E-Book");
                        showMessage("Lỗi khi tải E-Book: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi tải E-Book", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk() && resp.getData() instanceof byte[] bytes && bytes.length > 0) {
                        ebookProgressBar.setValue(100);
                        ebookProgressBar.setString("Tải thành công (" + bytes.length + " bytes)");
                        showMessage("Đã lưu E-Book (" + bytes.length + " bytes) tại:\n" + targetFile.getAbsolutePath(),
                                "Tải E-Book thành công", JOptionPane.INFORMATION_MESSAGE);
                        openPdfWithSystemViewer(targetFile);
                    } else {
                        ebookProgressBar.setValue(0);
                        ebookProgressBar.setString("Tải thất bại");
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không có dữ liệu E-Book",
                                "Tải E-Book thất bại", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    showMessage("Lỗi khi lưu E-Book: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    public static void openPdfWithSystemViewer(File pdfFile) {
        if (pdfFile == null || !pdfFile.exists() || GraphicsEnvironment.isHeadless()) {
            return;
        }
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop desktop = Desktop.getDesktop();
                if (desktop.isSupported(Desktop.Action.OPEN)) {
                    desktop.open(pdfFile);
                }
            }
        } catch (Exception ex) {
            System.err.println("[StudentDashboard] Không thể mở trình đọc PDF mặc định: " + ex.getMessage());
        }
    }

    private record EbookProgressStep(int percent, String label) {
    }

    public void loadRecommendations() {
        if (client == null || !client.isConnected()) return;

        new SwingWorker<List<Book>, Void>() {
            @Override
            @SuppressWarnings("unchecked")
            protected List<Book> doInBackground() {
                try {
                    Response resp = client.send(CommandType.GET_RECOMMENDATIONS);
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
                    List<Book> recs = get();
                    currentRecommendations.clear();
                    recommendationsTableModel.setRowCount(0);
                    Set<String> recCats = new LinkedHashSet<>();
                    for (Book b : recs) {
                        currentRecommendations.add(b);
                        if (b.getCategory() != null && !b.getCategory().isBlank()) {
                            recCats.add(b.getCategory());
                        }
                        recommendationsTableModel.addRow(new Object[]{
                                b.getId(),
                                b.getTitle(),
                                b.getAuthor(),
                                b.getCategory(),
                                b.getPublishYear(),
                                b.getAvailableCopies() + "/" + b.getTotalCopies()
                        });
                    }
                    if (recs.isEmpty()) {
                        recommendationReasonLabel.setText("Hiện không còn sách gợi ý mới (bạn đã mượn hết các sách thuộc thể loại quan tâm).");
                    } else if (recCats.size() <= 3 && recs.size() < 5) {
                        recommendationReasonLabel.setText("Đề xuất dựa trên thể loại bạn thường quan tâm: " + String.join(", ", recCats));
                    } else {
                        recommendationReasonLabel.setText("Đề xuất các đầu sách nổi bật bạn chưa mượn (" + String.join(", ", recCats) + "):");
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    // =========================================================================
    // TAB 2: HỒ SƠ MƯỢN TRẢ & ĐẶT TRƯỚC CÁ NHÂN (GỘP B4 TRÊN CÙNG 1 MÀN HÌNH)
    // =========================================================================

    private JPanel buildBorrowsAndReservationsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // Nửa trên: Sách đang mượn
        borrowsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        borrowsTable.setAutoCreateRowSorter(true);
        borrowsTable.setRowHeight(24);
        borrowsTable.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer overdueRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                int modelRow = table.convertRowIndexToModel(row);
                boolean overdue = false;
                if (modelRow >= 0 && modelRow < currentBorrows.size()) {
                    BorrowRecord r = currentBorrows.get(modelRow);
                    overdue = isBorrowOverdue(r);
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

        for (int i = 0; i < borrowsTable.getColumnCount(); i++) {
            borrowsTable.getColumnModel().getColumn(i).setCellRenderer(overdueRenderer);
        }

        borrowsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateBorrowActionButtons();
            }
        });

        JPanel borrowBottomBar = new JPanel(new BorderLayout(8, 2));
        showBorrowHistoryCheck.setToolTipText("Tích chọn để xem lại cả các cuốn sách bạn đã trả trước đây");
        showBorrowHistoryCheck.addActionListener(e -> {
            final Long prevId = getSelectedBorrow() != null ? getSelectedBorrow().getId() : null;
            populateBorrowsTable(allLoadedMyBorrows, prevId);
        });

        JPanel borrowLeftStatus = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        borrowLeftStatus.add(borrowsEmptyStatusLabel);
        borrowLeftStatus.add(showBorrowHistoryCheck);

        JPanel borrowActionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        returnBookButton.setToolTipText("Trả cuốn sách đang chọn về thư viện");
        renewBookButton.setToolTipText("Gia hạn thêm 7 ngày cho cuốn sách đang chọn (tối đa 2 lần)");

        returnBookButton.setEnabled(false);
        renewBookButton.setEnabled(false);

        returnBookButton.addActionListener(e -> onReturnSelectedBorrow());
        renewBookButton.addActionListener(e -> onRenewSelectedBorrow());

        borrowActionPanel.add(renewBookButton);
        borrowActionPanel.add(returnBookButton);

        borrowBottomBar.add(borrowLeftStatus, BorderLayout.WEST);
        borrowBottomBar.add(borrowActionPanel, BorderLayout.EAST);

        JPanel upperBorrowsPanel = new JPanel(new BorderLayout(4, 4));
        upperBorrowsPanel.setBorder(BorderFactory.createTitledBorder("Sách đang mượn của tôi"));
        upperBorrowsPanel.add(new JScrollPane(borrowsTable), BorderLayout.CENTER);
        upperBorrowsPanel.add(borrowBottomBar, BorderLayout.SOUTH);

        // Nửa dưới: Sách đặt trước
        reservationsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        reservationsTable.setAutoCreateRowSorter(true);
        reservationsTable.setRowHeight(24);
        reservationsTable.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer expiringRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                int modelRow = table.convertRowIndexToModel(row);
                boolean expiringSoon = false;
                if (modelRow >= 0 && modelRow < currentReservations.size()) {
                    ReservationRecord r = currentReservations.get(modelRow);
                    expiringSoon = isHoldExpiringWithinSixHours(r);
                }
                if (expiringSoon) {
                    c.setBackground(COLOR_EXPIRING_BG);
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

        for (int i = 0; i < reservationsTable.getColumnCount(); i++) {
            reservationsTable.getColumnModel().getColumn(i).setCellRenderer(expiringRenderer);
        }

        reservationsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateReservationActionButtons();
            }
        });

        JPanel resBottomBar = new JPanel(new BorderLayout(8, 2));
        JPanel resLeftStatus = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        resLeftStatus.add(reservationsEmptyStatusLabel);

        JPanel resActionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        cancelReservationButton.setToolTipText("Hủy phiếu đặt trước đang chọn");
        cancelReservationButton.setEnabled(false);
        cancelReservationButton.addActionListener(e -> onCancelSelectedReservation());
        resActionPanel.add(cancelReservationButton);

        resBottomBar.add(resLeftStatus, BorderLayout.WEST);
        resBottomBar.add(resActionPanel, BorderLayout.EAST);

        JPanel lowerReservationsPanel = new JPanel(new BorderLayout(4, 4));
        lowerReservationsPanel.setBorder(BorderFactory.createTitledBorder("Sách đặt trước"));
        lowerReservationsPanel.add(new JScrollPane(reservationsTable), BorderLayout.CENTER);
        lowerReservationsPanel.add(resBottomBar, BorderLayout.SOUTH);

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, upperBorrowsPanel, lowerReservationsPanel);
        splitPane.setContinuousLayout(true);
        splitPane.setResizeWeight(0.54);
        splitPane.setDividerLocation(255);

        panel.add(splitPane, BorderLayout.CENTER);
        return panel;
    }

    private static boolean isBorrowOverdue(BorrowRecord record) {
        if (record == null) return false;
        if (record.getStatus() == BorrowStatus.OVERDUE) return true;
        return record.getStatus() == BorrowStatus.BORROWING
                && record.getDueDate() != null
                && record.getDueDate().isBefore(LocalDate.now());
    }

    public BorrowRecord getSelectedBorrow() {
        int viewRow = borrowsTable.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = borrowsTable.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= currentBorrows.size()) return null;
        return currentBorrows.get(modelRow);
    }

    private void updateBorrowActionButtons() {
        BorrowRecord selected = getSelectedBorrow();
        boolean isActive = !disconnectedState && selected != null && selected.getStatus() != BorrowStatus.RETURNED;
        returnBookButton.setEnabled(isActive);
        renewBookButton.setEnabled(isActive);
    }

    public void loadMyBorrows() {
        if (client == null || !client.isConnected()) return;
        final Long prevBorrowId = getSelectedBorrow() != null ? getSelectedBorrow().getId() : null;

        new SwingWorker<List<BorrowRecord>, Void>() {
            @Override
            @SuppressWarnings("unchecked")
            protected List<BorrowRecord> doInBackground() {
                try {
                    Response resp = client.send(CommandType.GET_MY_BORROWS);
                    if (resp != null && resp.isOk() && resp.getData() instanceof List<?> rawList) {
                        return (List<BorrowRecord>) rawList;
                    }
                } catch (Exception ignored) {
                }
                return Collections.emptyList();
            }

            @Override
            protected void done() {
                try {
                    List<BorrowRecord> all = get();
                    allLoadedMyBorrows.clear();
                    allLoadedMyBorrows.addAll(all);
                    allLoadedMyBorrows.sort((a, b) -> {
                        int cmp = compareNullableDesc(a.getBorrowDate(), b.getBorrowDate());
                        return cmp != 0 ? cmp : Long.compare(b.getId(), a.getId());
                    });
                    populateBorrowsTable(allLoadedMyBorrows, prevBorrowId);
                    updateHeaderSummary();
                } catch (Exception ignored) {
                }
            }
        }.execute();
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

    private void populateBorrowsTable(List<BorrowRecord> allBorrows, Long selectedBorrowId) {
        currentBorrows.clear();
        borrowsTableModel.setRowCount(0);
        boolean includeReturned = showBorrowHistoryCheck != null && showBorrowHistoryCheck.isSelected();

        int rowToSelect = -1;
        for (BorrowRecord r : allBorrows) {
            if (!includeReturned && r.getStatus() == BorrowStatus.RETURNED) {
                continue;
            }
            int idx = currentBorrows.size();
            currentBorrows.add(r);
            BorrowStatus effectiveStatus = isBorrowOverdue(r) ? BorrowStatus.OVERDUE : r.getStatus();
            String statusDisplay = formatBorrowStatusVi(effectiveStatus);
            if (r.getStatus() == BorrowStatus.RETURNED && r.getReturnDate() != null) {
                statusDisplay = "Đã trả (" + r.getReturnDate() + ")";
            }
            borrowsTableModel.addRow(new Object[]{
                    r.getBookTitle(),
                    r.getCopyId(),
                    r.getBorrowDate(),
                    r.getDueDate(),
                    statusDisplay,
                    r.getRenewCount() + "/2"
            });
            if (selectedBorrowId != null && r.getId() == selectedBorrowId) {
                rowToSelect = idx;
            }
        }

        if (currentBorrows.isEmpty()) {
            borrowsEmptyStatusLabel.setText(includeReturned
                    ? "Bạn chưa có lịch sử mượn cuốn sách nào."
                    : "Bạn chưa mượn cuốn sách nào.");
        } else {
            borrowsEmptyStatusLabel.setText("Đang hiển thị " + currentBorrows.size() + " phiếu mượn.");
        }

        selectModelRow(borrowsTable, rowToSelect);
        updateBorrowActionButtons();
    }

    private void onReturnSelectedBorrow() {
        BorrowRecord selected = getSelectedBorrow();
        if (selected == null) return;

        int confirm = showConfirmDialog(
                "Bạn có chắc chắn muốn trả cuốn sách \"" + selected.getBookTitle() + "\" (bản sao: " + selected.getCopyId() + ")?",
                "Xác nhận trả sách",
                JOptionPane.YES_NO_OPTION
        );
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        final String copyId = selected.getCopyId();
        returnBookButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("copyId", copyId);
                    return client.send(CommandType.RETURN, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                updateBorrowActionButtons();
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi trả sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        refreshAllTabs();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Trả sách thành công",
                                "Trả sách thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể trả sách",
                                "Trả sách thất bại", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    showMessage("Lỗi xử lý trả sách: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void onRenewSelectedBorrow() {
        BorrowRecord selected = getSelectedBorrow();
        if (selected == null) return;

        final long borrowRecordId = selected.getId();
        renewBookButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("borrowRecordId", borrowRecordId);
                    return client.send(CommandType.RENEW, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                updateBorrowActionButtons();
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi gia hạn sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        loadMyBorrows();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Gia hạn (+7 ngày) thành công",
                                "Gia hạn thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể gia hạn sách",
                                "Từ chối gia hạn", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    showMessage("Lỗi xử lý gia hạn: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private static boolean isHoldExpiringWithinSixHours(ReservationRecord r) {
        if (r == null || r.getStatus() != ReservationStatus.PENDING || r.getExpiryDate() == null) {
            return false;
        }
        long minutesLeft = Duration.between(LocalDateTime.now(), r.getExpiryDate()).toMinutes();
        return minutesLeft >= 0 && minutesLeft < 360;
    }

    public ReservationRecord getSelectedReservation() {
        int viewRow = reservationsTable.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = reservationsTable.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= currentReservations.size()) return null;
        return currentReservations.get(modelRow);
    }

    private void updateReservationActionButtons() {
        ReservationRecord selected = getSelectedReservation();
        cancelReservationButton.setEnabled(!disconnectedState && selected != null && selected.getStatus() == ReservationStatus.PENDING);
    }

    public void loadMyReservations() {
        if (client == null || !client.isConnected()) return;
        final Long prevResId = getSelectedReservation() != null ? getSelectedReservation().getId() : null;

        new SwingWorker<List<ReservationRecord>, Void>() {
            @Override
            @SuppressWarnings("unchecked")
            protected List<ReservationRecord> doInBackground() {
                try {
                    Response resp = client.send(CommandType.GET_MY_RESERVATIONS);
                    if (resp != null && resp.isOk() && resp.getData() instanceof List<?> rawList) {
                        return (List<ReservationRecord>) rawList;
                    }
                } catch (Exception ignored) {
                }
                return Collections.emptyList();
            }

            @Override
            protected void done() {
                try {
                    List<ReservationRecord> all = get();
                    populateReservationsTable(all, prevResId);
                    updateHeaderSummary();
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private static String formatReservationStatusVi(ReservationRecord r) {
        if (r == null || r.getStatus() == null) return "";
        return switch (r.getStatus()) {
            case PENDING -> (r.getAssignedCopyId() != null && !r.getAssignedCopyId().isBlank())
                    ? ("Đã có sách - Giữ bản sao: " + r.getAssignedCopyId())
                    : "Đang chờ sách";
            case FULFILLED -> "Đã nhận sách";
            case CANCELLED -> "Đã hủy";
            case EXPIRED -> "Hết hạn giữ chỗ";
        };
    }

    private void populateReservationsTable(List<ReservationRecord> reservations, Long selectedReservationId) {
        currentReservations.clear();
        reservationsTableModel.setRowCount(0);

        List<ReservationRecord> sorted = new ArrayList<>(reservations);
        sorted.sort((a, b) -> {
            int cmp = compareNullableDesc(a.getReservationDate(), b.getReservationDate());
            return cmp != 0 ? cmp : Long.compare(b.getId(), a.getId());
        });

        int rowToSelect = -1;
        for (int i = 0; i < sorted.size(); i++) {
            ReservationRecord r = sorted.get(i);
            currentReservations.add(r);
            String resDateStr = r.getReservationDate() != null ? r.getReservationDate().format(DT_FORMATTER) : "—";
            String expDateStr = r.getExpiryDate() != null ? r.getExpiryDate().format(DT_FORMATTER) : "—";
            String statusStr = formatReservationStatusVi(r);
            reservationsTableModel.addRow(new Object[]{
                    r.getBookTitle(),
                    resDateStr,
                    expDateStr,
                    statusStr
            });
            if (selectedReservationId != null && r.getId() == selectedReservationId) {
                rowToSelect = i;
            }
        }

        if (currentReservations.isEmpty()) {
            reservationsEmptyStatusLabel.setText("Bạn chưa có yêu cầu đặt trước nào.");
        } else {
            reservationsEmptyStatusLabel.setText("Đang hiển thị " + currentReservations.size() + " yêu cầu đặt trước.");
        }

        selectModelRow(reservationsTable, rowToSelect);
        updateReservationActionButtons();
    }

    private void onCancelSelectedReservation() {
        ReservationRecord selected = getSelectedReservation();
        if (selected == null || selected.getStatus() != ReservationStatus.PENDING) return;

        final long reservationId = selected.getId();
        cancelReservationButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("reservationId", reservationId);
                    return client.send(CommandType.CANCEL_RESERVATION, payload);
                } catch (Exception ex) {
                    error = ex;
                    return null;
                }
            }

            @Override
            protected void done() {
                updateReservationActionButtons();
                try {
                    Response resp = get();
                    if (error != null || resp == null) {
                        showMessage("Lỗi khi hủy đặt trước: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        refreshAllTabs();
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Đã hủy đặt trước sách",
                                "Hủy đặt trước thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : "Không thể hủy đặt trước",
                                "Hủy đặt trước thất bại", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    showMessage("Lỗi xử lý hủy đặt trước: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    // =========================================================================
    // REALTIME LISTENER & MULTICAST ANNOUNCEMENT
    // =========================================================================

    private void onRealtimeEvent(RealtimeEvent event) {
        if (event == null || event.getType() == null) {
            return;
        }
        String target = event.getTargetUsername();
        if (target != null && !target.isBlank() && !target.equalsIgnoreCase(currentUser.getUsername())) {
            return;
        }

        SwingUtilities.invokeLater(() -> {
            EventType type = event.getType();
            switch (type) {
                case BOOKS_CHANGED -> scheduleRealtimeRefresh(true, false);
                case BORROW_CHANGED -> {
                    if (event.getData() instanceof User u && u.getUsername().equalsIgnoreCase(currentUser.getUsername())) {
                        currentUser.setBlocked(u.isBlocked());
                        currentUser.setViolationCount(u.getViolationCount());
                        updateHeaderSummary();
                    }
                    scheduleRealtimeRefresh(true, true);
                }
                case RESERVATION_ALERT, HOLD_EXPIRING -> {
                    scheduleRealtimeRefresh(true, true);
                    String msg = (event.getMessage() != null && !event.getMessage().isBlank())
                            ? event.getMessage()
                            : "Sách đặt trước của bạn có cập nhật mới!";
                    showMessage(msg, "Thông báo đặt trước sách", JOptionPane.INFORMATION_MESSAGE);
                }
                case VIOLATION_BLOCKED -> {
                    currentUser.setBlocked(true);
                    updateHeaderSummary();
                    String detail = (event.getMessage() != null && !event.getMessage().isBlank())
                            ? ("Tài khoản bị khóa mượn\n" + event.getMessage())
                            : "Tài khoản bị khóa mượn";
                    showMessage(detail, "Tài khoản bị khóa mượn", JOptionPane.WARNING_MESSAGE);
                }
                case ANNOUNCEMENT -> {
                    String raw = (event.getMessage() != null && !event.getMessage().isBlank())
                            ? event.getMessage().trim()
                            : "";
                    showAnnouncementPopup(raw);
                }
                default -> {
                }
            }
        });
    }

    private void onMulticastAnnouncement(MulticastMessage msg) {
        if (msg == null) return;
        String title = msg.getTitle() != null ? msg.getTitle().trim() : "";
        String content = msg.getContent() != null ? msg.getContent().trim() : "";
        String combined = title.isEmpty() ? content : (content.isEmpty() ? title : (title + " — " + content));
        SwingUtilities.invokeLater(() -> showAnnouncementPopup(combined));
    }

    private void showAnnouncementPopup(String body) {
        String normalized = body == null ? "" : body.trim();
        long now = System.currentTimeMillis();
        if (!normalized.isEmpty() && normalized.equals(lastAnnouncementText) && (now - lastAnnouncementAtMs) < 2000) {
            return;
        }
        lastAnnouncementText = normalized;
        lastAnnouncementAtMs = now;
        String display = normalized.isEmpty()
                ? "THÔNG BÁO THƯ VIỆN"
                : ("THÔNG BÁO THƯ VIỆN: " + normalized);
        showMessage(display, "Thông báo toàn trường", JOptionPane.INFORMATION_MESSAGE);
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
            loadBooks(false);
        }
        if (doBorrows) {
            loadMyBorrows();
            loadMyReservations();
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
        loadBooks(false);
        loadMyBorrows();
        loadMyReservations();
        loadRecommendations();
    }

    private void flushPendingRealtimeRefresh() {
        if (pendingRealtimeRefresh && !isAnyDialogOpen()) {
            pendingRealtimeRefresh = false;
            executeDebouncedRealtimeRefresh();
        }
    }

    private boolean isAnyDialogOpen() {
        if (openModalDialogs > 0) {
            return true;
        }
        for (Window w : Window.getWindows()) {
            if (w instanceof Dialog d && d.isShowing()) {
                return true;
            }
        }
        return false;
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
