package com.library.client.ui;

import com.library.client.net.LibraryClient;
import com.library.client.net.RealtimeListener;
import com.library.common.model.*;
import com.library.common.net.CommandType;
import com.library.common.net.EventType;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Response;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalDate;
import java.util.*;
import java.util.List;

/**
 * Màn hình chính dành cho Thủ thư (1000x650).
 * - Tab 1 (Task B6): Quản lý sách & Bản sao (Thêm, Sửa, Xóa, Sửa số bản sao, Xem QR, bảng phụ bản sao).
 * - Tab 2 (Task B7): Quản lý mượn trả toàn trường (Tìm MSSV client-side, lọc Chỉ quá hạn, đếm Đang mượn/Quá hạn, Thu hồi/Trả).
 */
public class LibrarianDashboard extends JFrame {
    private static final Color COLOR_OVERDUE_BG = new Color(200, 30, 30);

    private final LibraryClient client;
    private final User currentUser;
    private final JTabbedPane tabbedPane;
    private final RealtimeListener realtimeListener;

    // Tab 1: Quản lý sách & Bản sao
    private final DefaultTableModel booksTableModel;
    private final JTable booksTable;
    private final DefaultTableModel copiesTableModel;
    private final JTable copiesTable;
    private final JButton addBookButton;
    private final JButton editBookButton;
    private final JButton deleteBookButton;
    private final JButton editCopiesCountButton;
    private final JButton viewQrButton;
    private final JButton refreshBooksButton;

    private final List<Book> currentBooks = new ArrayList<>();
    private final List<BookCopy> currentCopies = new ArrayList<>();

    // Tab 2: Quản lý mượn trả
    private final JTextField studentFilterField;
    private final JCheckBox onlyOverdueCheck;
    private final JLabel borrowStatsLabel;
    private final DefaultTableModel allBorrowsTableModel;
    private final JTable allBorrowsTable;
    private final JButton refreshAllBorrowsButton;
    private final JButton recallBorrowButton;

    private final List<BorrowRecord> allLoadedBorrows = new ArrayList<>();
    private final List<BorrowRecord> filteredBorrows = new ArrayList<>();
    private int openModalDialogs;

    public LibrarianDashboard(LibraryClient client, User currentUser) {
        super("Thư viện Trường học - Thủ thư: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        this.client = client;
        this.currentUser = currentUser;
        this.tabbedPane = new JTabbedPane();
        this.realtimeListener = this::onRealtimeEvent;

        // Tab 1
        this.booksTableModel = createNonEditableModel("ID", "Tựa", "Tác giả", "Thể loại", "Năm", "Tổng", "Còn");
        this.booksTable = new JTable(booksTableModel);

        this.copiesTableModel = createNonEditableModel("Mã bản sao (copyId)", "Barcode", "Trạng thái (status)");
        this.copiesTable = new JTable(copiesTableModel);

        this.addBookButton = new JButton("Thêm");
        this.editBookButton = new JButton("Sửa");
        this.deleteBookButton = new JButton("Xóa");
        this.editCopiesCountButton = new JButton("Sửa số bản sao");
        this.viewQrButton = new JButton("Xem QR");
        this.refreshBooksButton = new JButton("Làm mới");

        // Tab 2
        this.studentFilterField = new JTextField(16);
        this.onlyOverdueCheck = new JCheckBox("Chỉ quá hạn");
        this.borrowStatsLabel = new JLabel("Đang mượn: 0 · Quá hạn: 0");
        this.allBorrowsTableModel = createNonEditableModel("MSSV", "Tựa", "Mã bản sao", "Mượn", "Hạn", "Trả", "Trạng thái");
        this.allBorrowsTable = new JTable(allBorrowsTableModel);
        this.refreshAllBorrowsButton = new JButton("Làm mới");
        this.recallBorrowButton = new JButton("Thu hồi (Trả)");

        initFrame();

        if (this.client != null) {
            this.client.addListener(this.realtimeListener);
        }

        loadBooks();
        loadAllBorrows();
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
        setSize(1000, 650);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        tabbedPane.addTab("Quản lý sách & Bản sao", buildBooksManagementTab());
        tabbedPane.addTab("Quản lý mượn trả", buildBorrowsManagementTab());
        tabbedPane.addTab("Tài khoản, nhật ký & xử phạt", new JPanel(new BorderLayout()));
        tabbedPane.addTab("Giám sát & Loa thông báo", new JPanel(new BorderLayout()));

        tabbedPane.addChangeListener(e -> {
            if (!isAnyDialogOpen()) {
                refreshActiveTab();
            }
        });

        add(tabbedPane, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (LibrarianDashboard.this.client != null) {
                    LibrarianDashboard.this.client.removeListener(realtimeListener);
                    LibrarianDashboard.this.client.close();
                }
            }
        });
    }

    private void onRealtimeEvent(RealtimeEvent event) {
        if (event == null || event.getType() == null) return;
        SwingUtilities.invokeLater(() -> {
            if (isAnyDialogOpen()) return;
            EventType type = event.getType();
            if (type == EventType.BOOKS_CHANGED || type == EventType.BORROW_CHANGED) {
                refreshActiveTab();
            }
        });
    }

    public void refreshActiveTab() {
        int idx = tabbedPane.getSelectedIndex();
        if (idx == 0) {
            loadBooks();
        } else if (idx == 1) {
            loadAllBorrows();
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
    // TAB 1: QUẢN LÝ SÁCH & BẢN SAO (Task B6)
    // =========================================================================

    private JPanel buildBooksManagementTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        booksTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        booksTable.setRowHeight(24);
        booksTable.getTableHeader().setReorderingAllowed(false);
        booksTable.getColumnModel().getColumn(0).setPreferredWidth(50);
        booksTable.getColumnModel().getColumn(1).setPreferredWidth(250);
        booksTable.getColumnModel().getColumn(2).setPreferredWidth(150);
        booksTable.getColumnModel().getColumn(3).setPreferredWidth(130);
        booksTable.getColumnModel().getColumn(4).setPreferredWidth(70);
        booksTable.getColumnModel().getColumn(5).setPreferredWidth(70);
        booksTable.getColumnModel().getColumn(6).setPreferredWidth(70);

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

        copiesTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        copiesTable.setRowHeight(22);
        copiesTable.getTableHeader().setReorderingAllowed(false);
        copiesTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateBookActionButtons();
            }
        });

        JPanel booksPanel = new JPanel(new BorderLayout(4, 4));
        booksPanel.add(new JLabel("Danh mục tựa sách:"), BorderLayout.NORTH);
        booksPanel.add(new JScrollPane(booksTable), BorderLayout.CENTER);

        JPanel copiesPanel = new JPanel(new BorderLayout(4, 4));
        copiesPanel.add(new JLabel("Danh sách bản sao vật lý của sách đang chọn (copyId, barcode, status):"), BorderLayout.NORTH);
        copiesPanel.add(new JScrollPane(copiesTable), BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, booksPanel, copiesPanel);
        splitPane.setResizeWeight(0.62);
        splitPane.setDividerLocation(310);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        addBookButton.setToolTipText("Thêm tựa sách mới và tự sinh các bản sao vật lý");
        editBookButton.setToolTipText("Sửa thông tin tựa sách đang chọn");
        deleteBookButton.setToolTipText("Xóa tựa sách đang chọn (chỉ xóa được khi không có bản sao đang mượn/giữ chỗ)");
        editCopiesCountButton.setToolTipText("Thêm hoặc bớt số lượng bản sao của tựa sách đang chọn");
        viewQrButton.setToolTipText("Xem mã QR của bản sao đang chọn và lưu ra tệp .txt");
        refreshBooksButton.setToolTipText("Tải lại danh mục sách từ Server");

        editBookButton.setEnabled(false);
        deleteBookButton.setEnabled(false);
        editCopiesCountButton.setEnabled(false);
        viewQrButton.setEnabled(false);

        addBookButton.addActionListener(e -> onAddBook());
        editBookButton.addActionListener(e -> onEditBook());
        deleteBookButton.addActionListener(e -> onDeleteBook());
        editCopiesCountButton.addActionListener(e -> onEditCopiesCount());
        viewQrButton.addActionListener(e -> onViewQr());
        refreshBooksButton.addActionListener(e -> loadBooks());

        buttonPanel.add(refreshBooksButton);
        buttonPanel.add(addBookButton);
        buttonPanel.add(editBookButton);
        buttonPanel.add(deleteBookButton);
        buttonPanel.add(editCopiesCountButton);
        buttonPanel.add(viewQrButton);

        panel.add(splitPane, BorderLayout.CENTER);
        panel.add(buttonPanel, BorderLayout.SOUTH);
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
        editBookButton.setEnabled(hasBook);
        deleteBookButton.setEnabled(hasBook);
        editCopiesCountButton.setEnabled(hasBook);
        viewQrButton.setEnabled(hasBook && !currentCopies.isEmpty());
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
                                b.getTotalCopies(),
                                b.getAvailableCopies()
                        });
                        if (prevBookId != null && b.getId() == prevBookId) {
                            rowToSelect = i;
                        }
                    }

                    if (rowToSelect >= 0 && rowToSelect < booksTable.getRowCount()) {
                        booksTable.setRowSelectionInterval(rowToSelect, rowToSelect);
                        loadCopiesForBook(currentBooks.get(rowToSelect).getId());
                    } else {
                        clearCopiesTable();
                    }
                    updateBookActionButtons();
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void clearCopiesTable() {
        currentCopies.clear();
        copiesTableModel.setRowCount(0);
        updateBookActionButtons();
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
                        copiesTableModel.addRow(new Object[]{
                                c.getCopyId(),
                                c.getBarcode(),
                                c.getStatus()
                        });
                        if (prevCopyId != null && prevCopyId.equals(c.getCopyId())) {
                            rowToSelect = i;
                        }
                    }
                    if (rowToSelect >= 0 && rowToSelect < copiesTable.getRowCount()) {
                        copiesTable.setRowSelectionInterval(rowToSelect, rowToSelect);
                    } else if (copiesTable.getRowCount() > 0) {
                        copiesTable.setRowSelectionInterval(0, 0);
                    }
                    updateBookActionButtons();
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void onAddBook() {
        openModalDialogs++;
        BookDialog dialog;
        try {
            dialog = new BookDialog(this, null);
            dialog.setVisible(true);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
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
        }
        if (!dialog.isConfirmed()) return;

        final int bookId = selected.getId();
        final String title = dialog.getTitleInput();
        final String author = dialog.getAuthorInput();
        final String category = dialog.getCategoryInput();
        final int year = dialog.getPublishYearInput();
        final int targetCopies = dialog.getCopiesInput();

        new SwingWorker<Response, Void>() {
            private Exception error;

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
                    if (resp != null && resp.isOk()) {
                        adjustCopiesToTarget(bookId, targetCopies);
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
        }
    }

    // =========================================================================
    // TAB 2: QUẢN LÝ MƯỢN TRẢ TOÀN TRƯỜNG (Task B7)
    // =========================================================================

    private JPanel buildBorrowsManagementTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JPanel topPanel = new JPanel(new BorderLayout(8, 4));
        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        studentFilterField.setToolTipText("Nhập MSSV để lọc nhanh danh sách phiếu mượn trên bảng");
        onlyOverdueCheck.setToolTipText("Chỉ hiển thị các phiếu mượn đã quá hạn trả");
        refreshAllBorrowsButton.setToolTipText("Tải lại toàn bộ danh sách mượn trả từ Server");

        filterBar.add(new JLabel("Tìm MSSV:"));
        filterBar.add(studentFilterField);
        filterBar.add(onlyOverdueCheck);
        filterBar.add(refreshAllBorrowsButton);

        topPanel.add(filterBar, BorderLayout.WEST);
        topPanel.add(borrowStatsLabel, BorderLayout.EAST);

        allBorrowsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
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

        JPanel bottomPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        recallBorrowButton.setToolTipText("Thu hồi (đánh dấu đã trả) đối với bản sao của phiếu mượn đang chọn");
        recallBorrowButton.setEnabled(false);
        bottomPanel.add(recallBorrowButton);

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

        panel.add(topPanel, BorderLayout.NORTH);
        panel.add(new JScrollPane(allBorrowsTable), BorderLayout.CENTER);
        panel.add(bottomPanel, BorderLayout.SOUTH);
        return panel;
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
        recallBorrowButton.setEnabled(selected != null && selected.getStatus() != BorrowStatus.RETURNED);
    }

    public void loadAllBorrows() {
        if (client == null || !client.isConnected()) return;

        new SwingWorker<List<BorrowRecord>, Void>() {
            @Override
            @SuppressWarnings("unchecked")
            protected List<BorrowRecord> doInBackground() {
                try {
                    Response resp = client.send(CommandType.GET_ALL_BORROWS);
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
                    List<BorrowRecord> list = get();
                    allLoadedBorrows.clear();
                    allLoadedBorrows.addAll(list);
                    updateBorrowStatsLabel();
                    applyBorrowsFilter();
                } catch (Exception ignored) {
                }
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
                    effectiveStatus
            });
            if (prevBorrowId != null && r.getId() == prevBorrowId) {
                rowToSelect = idx;
            }
        }

        if (rowToSelect >= 0 && rowToSelect < allBorrowsTable.getRowCount()) {
            allBorrowsTable.setRowSelectionInterval(rowToSelect, rowToSelect);
        }
        updateRecallButtonState();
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
                        loadAllBorrows();
                        loadBooks();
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

    private void showMessage(Object message, String title, int messageType) {
        openModalDialogs++;
        try {
            JOptionPane.showMessageDialog(this, message, title, messageType);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
        }
    }

    private int showConfirmDialog(Object message, String title, int optionType) {
        openModalDialogs++;
        try {
            return JOptionPane.showConfirmDialog(this, message, title, optionType, JOptionPane.QUESTION_MESSAGE);
        } finally {
            openModalDialogs = Math.max(0, openModalDialogs - 1);
        }
    }

    public LibraryClient getClient() {
        return client;
    }

    public User getCurrentUser() {
        return currentUser;
    }
}
