package com.library.client.ui;

import com.library.client.net.LibraryClient;
import com.library.common.model.Book;
import com.library.common.model.User;
import com.library.common.net.CommandType;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import java.util.List;

/**
 * Màn hình chính dành cho Sinh viên (900x600).
 * Tab 1 (Task B3): Tra cứu sách (Fuzzy search, lọc thể loại, lọc còn sách), Mượn (1-30 ngày), Đặt trước, Tải E-Book.
 */
public class StudentDashboard extends JFrame {
    private static final String ALL_CATEGORIES = "Tất cả";

    private final LibraryClient client;
    private final User currentUser;
    private final JTabbedPane tabbedPane;

    // Tab 1: Tra cứu & Mượn sách
    private final JTextField searchField;
    private final JComboBox<String> categoryCombo;
    private final JCheckBox onlyAvailableCheck;
    private final JButton searchButton;
    private final DefaultTableModel booksTableModel;
    private final JTable booksTable;
    private final JButton borrowButton;
    private final JButton reserveButton;
    private final JButton downloadEbookButton;

    private final List<Book> currentBooks = new ArrayList<>();
    private final Set<String> knownCategories = new LinkedHashSet<>();
    private boolean updatingCategoryCombo;

    public StudentDashboard(LibraryClient client, User currentUser) {
        super("Thư viện Trường học - Sinh viên: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        this.client = client;
        this.currentUser = currentUser;
        this.tabbedPane = new JTabbedPane();

        this.searchField = new JTextField(20);
        this.categoryCombo = new JComboBox<>(new String[]{ALL_CATEGORIES});
        this.onlyAvailableCheck = new JCheckBox("Chỉ sách còn");
        this.searchButton = new JButton("Tìm");

        this.booksTableModel = new DefaultTableModel(
                new Object[]{"ID", "Tựa", "Tác giả", "Thể loại", "Năm", "Còn/Tổng"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.booksTable = new JTable(booksTableModel);

        this.borrowButton = new JButton("Mượn");
        this.reserveButton = new JButton("Đặt trước");
        this.downloadEbookButton = new JButton("Tải E-Book");

        initFrame();
        loadBooks(false);
    }

    private void initFrame() {
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(900, 600);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        tabbedPane.addTab("Tra cứu & Mượn sách", buildCatalogTab());
        tabbedPane.addTab("Sách đang mượn", new JPanel(new BorderLayout()));
        tabbedPane.addTab("Sách đặt trước", new JPanel(new BorderLayout()));
        tabbedPane.addTab("Gợi ý cho bạn", new JPanel(new BorderLayout()));

        add(tabbedPane, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (StudentDashboard.this.client != null) {
                    StudentDashboard.this.client.close();
                }
            }
        });
    }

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

        booksTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        booksTable.setRowHeight(24);
        booksTable.getTableHeader().setReorderingAllowed(false);
        booksTable.getColumnModel().getColumn(0).setPreferredWidth(50);
        booksTable.getColumnModel().getColumn(1).setPreferredWidth(260);
        booksTable.getColumnModel().getColumn(2).setPreferredWidth(160);
        booksTable.getColumnModel().getColumn(3).setPreferredWidth(140);
        booksTable.getColumnModel().getColumn(4).setPreferredWidth(70);
        booksTable.getColumnModel().getColumn(5).setPreferredWidth(90);

        booksTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateCatalogActionButtons();
            }
        });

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

        searchButton.addActionListener(e -> loadBooks(true));
        searchField.addActionListener(e -> loadBooks(true));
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
        panel.add(actionPanel, BorderLayout.SOUTH);
        return panel;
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
                    if (recordUserSearch && (!keyword.isEmpty() || !ALL_CATEGORIES.equalsIgnoreCase(selectedCategory))) {
                        Map<String, Object> searchRecord = new HashMap<>();
                        searchRecord.put("keyword", keyword);
                        searchRecord.put("category", ALL_CATEGORIES.equalsIgnoreCase(selectedCategory) ? "" : selectedCategory);
                        try {
                            client.send(CommandType.RECORD_SEARCH, searchRecord);
                        } catch (Exception ignored) {
                        }
                    }

                    if (response != null && response.isOk() && response.getData() instanceof List<?> rawList) {
                        return (List<Book>) rawList;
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
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                errorMessage,
                                "Lỗi tải danh mục",
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }
                    refreshCategories(books, selectedCategory);
                    populateBooksTable(books, previousSelectedBookId);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(
                            StudentDashboard.this,
                            "Lỗi cập nhật bảng sách: " + ex.getMessage(),
                            "Lỗi",
                            JOptionPane.ERROR_MESSAGE
                    );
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
        }
        updateCatalogActionButtons();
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

        int choice = JOptionPane.showConfirmDialog(
                this,
                promptPanel,
                "Xác nhận mượn sách",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );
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
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                "Lỗi khi gửi yêu cầu mượn sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối",
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }

                    if (resp.isOk()) {
                        decrementBookAvailabilityInTable(bookId);
                        loadBooks(false);
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Mượn sách thành công",
                                "Mượn sách thành công",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                    } else if (resp.getStatus() == ResponseStatus.OUT_OF_STOCK) {
                        markBookOutOfStockInTable(bookId);
                        reserveButton.setEnabled(true);
                        reserveButton.requestFocusInWindow();
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                (resp.getMessage() != null ? resp.getMessage() : "Sách đã hết bản sao khả dụng.")
                                        + "\nNút \"Đặt trước\" đã được bật để bạn xếp hàng nhận sách.",
                                "Sách đã hết",
                                JOptionPane.WARNING_MESSAGE
                        );
                    } else {
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Không thể mượn sách",
                                "Mượn sách thất bại",
                                JOptionPane.ERROR_MESSAGE
                        );
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(
                            StudentDashboard.this,
                            "Lỗi xử lý kết quả mượn sách: " + ex.getMessage(),
                            "Lỗi",
                            JOptionPane.ERROR_MESSAGE
                    );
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
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                "Lỗi khi gửi yêu cầu đặt trước: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi kết nối",
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }
                    if (resp.isOk()) {
                        loadBooks(false);
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Đặt trước sách thành công",
                                "Đặt trước thành công",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                    } else {
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Không thể đặt trước sách",
                                "Đặt trước thất bại",
                                JOptionPane.ERROR_MESSAGE
                        );
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(
                            StudentDashboard.this,
                            "Lỗi xử lý đặt trước: " + ex.getMessage(),
                            "Lỗi",
                            JOptionPane.ERROR_MESSAGE
                    );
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

        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        final File targetFile = chooser.getSelectedFile();
        final int bookId = selected.getId();
        downloadEbookButton.setEnabled(false);

        new SwingWorker<Response, Void>() {
            private Exception error;

            @Override
            protected Response doInBackground() {
                try {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put("bookId", bookId);
                    Response resp = client.send(CommandType.DOWNLOAD_EBOOK, payload);
                    if (resp != null && resp.isOk() && resp.getData() instanceof byte[] bytes && bytes.length > 0) {
                        Files.write(targetFile.toPath(), bytes);
                    }
                    return resp;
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
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                "Lỗi khi tải E-Book: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi tải E-Book",
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }
                    if (resp.isOk() && resp.getData() instanceof byte[] bytes && bytes.length > 0) {
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                "Đã lưu E-Book (" + bytes.length + " bytes) tại:\n" + targetFile.getAbsolutePath(),
                                "Tải E-Book thành công",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                    } else {
                        JOptionPane.showMessageDialog(
                                StudentDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Không có dữ liệu E-Book",
                                "Tải E-Book thất bại",
                                JOptionPane.ERROR_MESSAGE
                        );
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(
                            StudentDashboard.this,
                            "Lỗi khi lưu E-Book: " + ex.getMessage(),
                            "Lỗi",
                            JOptionPane.ERROR_MESSAGE
                    );
                }
            }
        }.execute();
    }

    public LibraryClient getClient() {
        return client;
    }

    public User getCurrentUser() {
        return currentUser;
    }
}
