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
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Màn hình chính dành cho Sinh viên (900x600).
 * - Tab 1 (B3): Tra cứu sách (Fuzzy search, lọc thể loại, lọc còn sách), Mượn (1-30 ngày), Đặt trước, Tải E-Book.
 * - Tab 2 (B4): Sách đang mượn (OVERDUE tô đỏ chữ trắng, Trả sách, Gia hạn +7 ngày).
 * - Tab 3 (B4): Sách đặt trước (còn < 6h tô vàng, Hủy đặt trước).
 * - Tab 4 (B5): Gợi ý cho bạn (GET_RECOMMENDATIONS) + RealtimeListener tự làm mới không cần bấm nút.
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

    // Tab 1: Tra cứu & Mượn sách
    private final JTextField searchField;
    private final JComboBox<String> categoryCombo;
    private final JCheckBox onlyAvailableCheck;
    private final JButton searchButton;
    private final JTextField quickScanField;
    private final JButton quickScanButton;
    private final DefaultTableModel booksTableModel;
    private final JTable booksTable;
    private final JButton borrowButton;
    private final JButton reserveButton;
    private final JButton downloadEbookButton;
    private final JProgressBar ebookProgressBar;

    private final List<Book> currentBooks = new ArrayList<>();
    private final Set<String> knownCategories = new LinkedHashSet<>();
    private boolean updatingCategoryCombo;

    // Tab 2: Sách đang mượn
    private final DefaultTableModel borrowsTableModel;
    private final JTable borrowsTable;
    private final JButton returnBookButton;
    private final JButton renewBookButton;
    private final JButton refreshBorrowsButton;
    private final List<BorrowRecord> currentBorrows = new ArrayList<>();

    // Tab 3: Sách đặt trước
    private final DefaultTableModel reservationsTableModel;
    private final JTable reservationsTable;
    private final JButton cancelReservationButton;
    private final JButton refreshReservationsButton;
    private final List<ReservationRecord> currentReservations = new ArrayList<>();

    // Tab 4: Gợi ý cho bạn
    private final DefaultTableModel recommendationsTableModel;
    private final JTable recommendationsTable;
    private final JButton refreshRecommendationsButton;
    private final List<Book> currentRecommendations = new ArrayList<>();
    private final javax.swing.Timer liveSearchTimer;

    private int openModalDialogs;
    private boolean pendingRealtimeRefresh;

    public StudentDashboard(LibraryClient client, User currentUser) {
        super("Thư viện Trường học - Sinh viên: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        this.client = client;
        this.currentUser = currentUser;
        this.tabbedPane = new JTabbedPane();
        this.realtimeListener = this::onRealtimeEvent;
        this.multicastListener = new MulticastClientListener(this::onMulticastAnnouncement);

        // Khởi tạo thành phần Tab 1
        this.searchField = new JTextField(18);
        this.categoryCombo = new JComboBox<>(new String[]{ALL_CATEGORIES});
        this.onlyAvailableCheck = new JCheckBox("Chỉ sách còn");
        this.searchButton = new JButton("Tìm");
        this.quickScanField = new JTextField(14);
        this.quickScanButton = new JButton("Quét mã");

        this.booksTableModel = createNonEditableModel("ID", "Tựa", "Tác giả", "Thể loại", "Năm", "Còn/Tổng");
        this.booksTable = new JTable(booksTableModel);

        this.borrowButton = new JButton("Mượn");
        this.reserveButton = new JButton("Đặt trước");
        this.downloadEbookButton = new JButton("Tải E-Book");
        this.ebookProgressBar = new JProgressBar(0, 100);

        // Khởi tạo thành phần Tab 2
        this.borrowsTableModel = createNonEditableModel("Tựa", "Mã bản sao", "Ngày mượn", "Hạn trả", "Trạng thái", "Gia hạn");
        this.borrowsTable = new JTable(borrowsTableModel);
        this.returnBookButton = new JButton("Trả sách");
        this.renewBookButton = new JButton("Gia hạn (+7 ngày)");
        this.refreshBorrowsButton = new JButton("Làm mới");

        // Khởi tạo thành phần Tab 3
        this.reservationsTableModel = createNonEditableModel("Tựa", "Ngày đặt", "Hạn nhận", "Trạng thái");
        this.reservationsTable = new JTable(reservationsTableModel);
        this.cancelReservationButton = new JButton("Hủy đặt trước");
        this.refreshReservationsButton = new JButton("Làm mới");

        // Khởi tạo thành phần Tab 4
        this.recommendationsTableModel = createNonEditableModel("ID", "Tựa", "Tác giả", "Thể loại", "Năm", "Còn/Tổng");
        this.recommendationsTable = new JTable(recommendationsTableModel);
        this.refreshRecommendationsButton = new JButton("Làm mới");
        this.liveSearchTimer = new javax.swing.Timer(250, e -> loadBooks(true));
        this.liveSearchTimer.setRepeats(false);

        initFrame();

        if (this.client != null) {
            this.client.addListener(this.realtimeListener);
        }
        this.multicastListener.start();

        loadBooks(false);
        loadMyBorrows();
        loadMyReservations();
        loadRecommendations();
    }

    private static DefaultTableModel createNonEditableModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private void initFrame() {
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(900, 600);
        setMinimumSize(new Dimension(760, 480));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        tabbedPane.addTab("Tra cứu & Mượn sách", buildCatalogTab());
        tabbedPane.addTab("Sách đang mượn", buildBorrowsTab());
        tabbedPane.addTab("Sách đặt trước", buildReservationsTab());
        tabbedPane.addTab("Gợi ý cho bạn", buildRecommendationsTab());

        tabbedPane.addChangeListener(e -> {
            if (!isAnyDialogOpen()) {
                refreshActiveTab();
            }
        });

        add(tabbedPane, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                liveSearchTimer.stop();
                multicastListener.stop();
                if (StudentDashboard.this.client != null) {
                    StudentDashboard.this.client.removeListener(realtimeListener);
                    StudentDashboard.this.client.close();
                }
            }
        });
    }

    // =========================================================================
    // TAB 1: TRA CỨU & MƯỢN SÁCH (Task B3)
    // =========================================================================

    private JPanel buildCatalogTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JPanel filterPanel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0;
        gbc.gridy = 0;
        filterPanel.add(new JLabel("Từ khóa:"), gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        searchField.setToolTipText("Nhập tên sách, tác giả hoặc thể loại (hỗ trợ không dấu, sai chính tả nhẹ)");
        filterPanel.add(searchField, gbc);

        gbc.gridx = 2;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        filterPanel.add(new JLabel("Thể loại:"), gbc);

        gbc.gridx = 3;
        categoryCombo.setToolTipText("Lọc sách theo thể loại");
        filterPanel.add(categoryCombo, gbc);

        gbc.gridx = 4;
        onlyAvailableCheck.setToolTipText("Chỉ hiển thị các đầu sách còn bản sao khả dụng trong kho");
        filterPanel.add(onlyAvailableCheck, gbc);

        gbc.gridx = 5;
        searchButton.setToolTipText("Tìm kiếm sách theo bộ lọc hiện tại");
        filterPanel.add(searchButton, gbc);

        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        filterPanel.add(new JLabel("Quét mã:"), gbc);

        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        quickScanField.setToolTipText("Quét barcode từ máy quét USB hoặc nhập mã bản sao (VD: BK01-C02, BC-BK01-C02) rồi nhấn Enter");
        filterPanel.add(quickScanField, gbc);

        gbc.gridx = 2;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        quickScanButton.setToolTipText("Tra cứu nhanh bản sao theo mã barcode/QR và chọn dòng sách tương ứng");
        filterPanel.add(quickScanButton, gbc);

        configureCatalogTable(booksTable);

        booksTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateCatalogActionButtons();
            }
        });

        JPanel bottomBar = new JPanel(new BorderLayout(12, 4));
        ebookProgressBar.setStringPainted(true);
        ebookProgressBar.setValue(0);
        ebookProgressBar.setString("Sẵn sàng tải E-Book");
        ebookProgressBar.setPreferredSize(new Dimension(280, 24));
        ebookProgressBar.setVisible(false);

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        borrowButton.setToolTipText("Mượn cuốn sách đang chọn (tùy chọn 1-30 ngày)");
        reserveButton.setToolTipText("Đặt trước sách khi đã hết bản sao khả dụng trong kho");
        downloadEbookButton.setToolTipText("Tải file PDF sách điện tử của cuốn sách đang chọn");

        borrowButton.setEnabled(false);
        reserveButton.setEnabled(false);
        downloadEbookButton.setEnabled(false);

        actionPanel.add(borrowButton);
        actionPanel.add(reserveButton);
        actionPanel.add(downloadEbookButton);

        bottomBar.add(ebookProgressBar, BorderLayout.WEST);
        bottomBar.add(actionPanel, BorderLayout.EAST);

        searchButton.addActionListener(e -> {
            liveSearchTimer.stop();
            loadBooks(true);
        });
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
        onlyAvailableCheck.addActionListener(e -> loadBooks(true));
        categoryCombo.addActionListener(e -> {
            if (!updatingCategoryCombo) {
                loadBooks(true);
            }
        });

        borrowButton.addActionListener(e -> onBorrowSelectedBook());
        reserveButton.addActionListener(e -> onReserveSelectedBook());
        downloadEbookButton.addActionListener(e -> onDownloadSelectedEbook());

        panel.add(filterPanel, BorderLayout.NORTH);
        panel.add(new JScrollPane(booksTable), BorderLayout.CENTER);
        panel.add(bottomBar, BorderLayout.SOUTH);
        return panel;
    }

    private static void configureCatalogTable(JTable table) {
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(24);
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(50);
        table.getColumnModel().getColumn(1).setPreferredWidth(260);
        table.getColumnModel().getColumn(2).setPreferredWidth(160);
        table.getColumnModel().getColumn(3).setPreferredWidth(140);
        table.getColumnModel().getColumn(4).setPreferredWidth(70);
        table.getColumnModel().getColumn(5).setPreferredWidth(90);
    }

    public Book getSelectedBook() {
        int viewRow = booksTable.getSelectedRow();
        if (viewRow < 0) {
            return null;
        }
        int modelRow = booksTable.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= currentBooks.size()) {
            return null;
        }
        return currentBooks.get(modelRow);
    }

    private void updateCatalogActionButtons() {
        Book selected = getSelectedBook();
        if (selected == null) {
            borrowButton.setEnabled(false);
            reserveButton.setEnabled(false);
            downloadEbookButton.setEnabled(false);
            return;
        }
        borrowButton.setEnabled(true);
        reserveButton.setEnabled(selected.getAvailableCopies() <= 0);
        downloadEbookButton.setEnabled(selected.isHasEbook());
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

        if (rowToSelect >= 0 && rowToSelect < booksTable.getRowCount()) {
            booksTable.setRowSelectionInterval(rowToSelect, rowToSelect);
            booksTable.scrollRectToVisible(booksTable.getCellRect(rowToSelect, 0, true));
        }
        updateCatalogActionButtons();
    }

    public boolean selectBookById(int bookId) {
        for (int i = 0; i < currentBooks.size(); i++) {
            if (currentBooks.get(i).getId() == bookId) {
                booksTable.setRowSelectionInterval(i, i);
                booksTable.scrollRectToVisible(booksTable.getCellRect(i, 0, true));
                booksTable.requestFocusInWindow();
                updateCatalogActionButtons();
                return true;
            }
        }
        return false;
    }

    private void onQuickScan() {
        if (client == null || !client.isConnected()) return;
        String barcode = quickScanField.getText() == null ? "" : quickScanField.getText().trim();
        if (barcode.isEmpty()) {
            showMessage("Vui lòng quét hoặc nhập mã barcode / copyId (ví dụ: BK01-C02)",
                    "Chưa nhập mã", JOptionPane.WARNING_MESSAGE);
            return;
        }
        quickScanButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    return client.send(CommandType.QUICK_SCAN, Map.of("barcode", barcode));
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
                            // Nếu bộ lọc hiện tại đang ẩn sách này thì xóa bộ lọc và tải lại rồi chọn dòng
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
                    } else {
                        showMessage(resp.getMessage() != null ? resp.getMessage() : ("Không tìm thấy sách với mã: " + barcode),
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

        JSpinner daysSpinner = new JSpinner(new SpinnerNumberModel(14, 1, 30, 1));
        JPanel promptPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        promptPanel.add(new JLabel("Số ngày mượn (1 - 30 ngày) cho \"" + selected.getTitle() + "\":"));
        promptPanel.add(daysSpinner);

        int choice = showConfirmDialog(promptPanel, "Xác nhận mượn sách", JOptionPane.OK_CANCEL_OPTION);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }

        final int bookId = selected.getId();
        final int days = (Integer) daysSpinner.getValue();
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
                        loadBooks(false);
                        loadMyBorrows();
                        loadMyReservations();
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
                        loadBooks(false);
                        loadMyReservations();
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
        ebookProgressBar.setVisible(true);
        ebookProgressBar.setValue(0);
        ebookProgressBar.setString("Chuẩn bị tải E-Book...");

        new SwingWorker<Response, EbookProgressStep>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    // Bước 1/3: Gửi yêu cầu
                    publish(new EbookProgressStep(33, "Bước 1/3: Đang gửi yêu cầu..."));
                    Thread.sleep(100);

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("bookId", bookId);
                    Response resp = client.send(CommandType.DOWNLOAD_EBOOK, payload);

                    if (resp != null && resp.isOk() && resp.getData() instanceof byte[] bytes && bytes.length > 0) {
                        // Bước 2/3: Nhận dữ liệu
                        publish(new EbookProgressStep(66, "Bước 2/3: Đang nhận dữ liệu..."));
                        Thread.sleep(100);

                        // Bước 3/3: Ghi đĩa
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
                        ebookProgressBar.setString("Hoàn tất (" + bytes.length + " bytes)");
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

    // =========================================================================
    // TAB 2: SÁCH ĐANG MƯỢN (Task B4)
    // =========================================================================

    private JPanel buildBorrowsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        borrowsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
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

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        returnBookButton.setToolTipText("Trả cuốn sách đang chọn về thư viện");
        renewBookButton.setToolTipText("Gia hạn thêm 7 ngày cho cuốn sách đang chọn (tối đa 2 lần)");
        refreshBorrowsButton.setToolTipText("Tải lại danh sách sách đang mượn");

        returnBookButton.setEnabled(false);
        renewBookButton.setEnabled(false);

        returnBookButton.addActionListener(e -> onReturnSelectedBorrow());
        renewBookButton.addActionListener(e -> onRenewSelectedBorrow());
        refreshBorrowsButton.addActionListener(e -> loadMyBorrows());

        actionPanel.add(refreshBorrowsButton);
        actionPanel.add(renewBookButton);
        actionPanel.add(returnBookButton);

        panel.add(new JScrollPane(borrowsTable), BorderLayout.CENTER);
        panel.add(actionPanel, BorderLayout.SOUTH);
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
        boolean hasSelection = selected != null;
        returnBookButton.setEnabled(hasSelection);
        renewBookButton.setEnabled(hasSelection);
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
                    populateBorrowsTable(all, prevBorrowId);
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void populateBorrowsTable(List<BorrowRecord> allBorrows, Long selectedBorrowId) {
        currentBorrows.clear();
        borrowsTableModel.setRowCount(0);

        int rowToSelect = -1;
        for (BorrowRecord r : allBorrows) {
            // Chỉ hiển thị các sách đang mượn (BORROWING hoặc OVERDUE); sách đã trả sẽ biến mất khỏi Tab 2
            if (r.getStatus() == BorrowStatus.RETURNED) {
                continue;
            }
            int idx = currentBorrows.size();
            currentBorrows.add(r);
            BorrowStatus effectiveStatus = isBorrowOverdue(r) ? BorrowStatus.OVERDUE : r.getStatus();
            borrowsTableModel.addRow(new Object[]{
                    r.getBookTitle(),
                    r.getCopyId(),
                    r.getBorrowDate(),
                    r.getDueDate(),
                    effectiveStatus,
                    r.getRenewCount() + "/2"
            });
            if (selectedBorrowId != null && r.getId() == selectedBorrowId) {
                rowToSelect = idx;
            }
        }

        if (rowToSelect >= 0 && rowToSelect < borrowsTable.getRowCount()) {
            borrowsTable.setRowSelectionInterval(rowToSelect, rowToSelect);
        }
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
                        loadMyBorrows();
                        loadBooks(false);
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

    // =========================================================================
    // TAB 3: SÁCH ĐẶT TRƯỚC (Task B4)
    // =========================================================================

    private JPanel buildReservationsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        reservationsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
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

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        cancelReservationButton.setToolTipText("Hủy phiếu đặt trước đang chọn");
        refreshReservationsButton.setToolTipText("Tải lại danh sách sách đã đặt trước");

        cancelReservationButton.setEnabled(false);

        cancelReservationButton.addActionListener(e -> onCancelSelectedReservation());
        refreshReservationsButton.addActionListener(e -> loadMyReservations());

        actionPanel.add(refreshReservationsButton);
        actionPanel.add(cancelReservationButton);

        panel.add(new JScrollPane(reservationsTable), BorderLayout.CENTER);
        panel.add(actionPanel, BorderLayout.SOUTH);
        return panel;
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
        cancelReservationButton.setEnabled(selected != null && selected.getStatus() == ReservationStatus.PENDING);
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
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void populateReservationsTable(List<ReservationRecord> reservations, Long selectedReservationId) {
        currentReservations.clear();
        reservationsTableModel.setRowCount(0);

        int rowToSelect = -1;
        for (int i = 0; i < reservations.size(); i++) {
            ReservationRecord r = reservations.get(i);
            currentReservations.add(r);
            String resDateStr = r.getReservationDate() != null ? r.getReservationDate().format(DT_FORMATTER) : "—";
            String expDateStr = r.getExpiryDate() != null ? r.getExpiryDate().format(DT_FORMATTER) : "—";
            String statusStr = r.getStatus() != null ? r.getStatus().name() : "";
            if (r.getStatus() == ReservationStatus.PENDING && r.getAssignedCopyId() != null) {
                statusStr = "PENDING (Giữ: " + r.getAssignedCopyId() + ")";
            }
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

        if (rowToSelect >= 0 && rowToSelect < reservationsTable.getRowCount()) {
            reservationsTable.setRowSelectionInterval(rowToSelect, rowToSelect);
        }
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
                        loadMyReservations();
                        loadBooks(false);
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
    // TAB 4: GỢI Ý CHO BẠN & REALTIME LISTENER (Task B5)
    // =========================================================================

    private JPanel buildRecommendationsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        configureCatalogTable(recommendationsTable);

        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.add(new JLabel("Sách gợi ý dựa trên các thể loại bạn tìm kiếm gần đây:"), BorderLayout.WEST);

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        refreshRecommendationsButton.setToolTipText("Tải lại danh sách sách gợi ý cho bạn");
        refreshRecommendationsButton.addActionListener(e -> loadRecommendations());
        actionPanel.add(refreshRecommendationsButton);

        panel.add(topPanel, BorderLayout.NORTH);
        panel.add(new JScrollPane(recommendationsTable), BorderLayout.CENTER);
        panel.add(actionPanel, BorderLayout.SOUTH);
        return panel;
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
                    for (Book b : recs) {
                        currentRecommendations.add(b);
                        recommendationsTableModel.addRow(new Object[]{
                                b.getId(),
                                b.getTitle(),
                                b.getAuthor(),
                                b.getCategory(),
                                b.getPublishYear(),
                                b.getAvailableCopies() + "/" + b.getTotalCopies()
                        });
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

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
                case BOOKS_CHANGED, BORROW_CHANGED -> {
                    if (!isAnyDialogOpen()) {
                        refreshAllTabs();
                    } else {
                        pendingRealtimeRefresh = true;
                    }
                }
                case RESERVATION_ALERT, HOLD_EXPIRING -> {
                    if (!isAnyDialogOpen()) {
                        refreshAllTabs();
                    } else {
                        pendingRealtimeRefresh = true;
                    }
                    String msg = (event.getMessage() != null && !event.getMessage().isBlank())
                            ? event.getMessage()
                            : "Sách đặt trước của bạn có cập nhật mới!";
                    showMessage(msg, "Thông báo đặt trước sách", JOptionPane.INFORMATION_MESSAGE);
                }
                case VIOLATION_BLOCKED -> {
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

    public void refreshActiveTab() {
        refreshAllTabs();
    }

    public void refreshAllTabs() {
        loadBooks(false);
        loadMyBorrows();
        loadMyReservations();
        loadRecommendations();
    }

    private void flushPendingRealtimeRefresh() {
        if (pendingRealtimeRefresh && !isAnyDialogOpen()) {
            pendingRealtimeRefresh = false;
            refreshAllTabs();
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
