package com.library.client.ui;

import com.library.client.net.LibraryClient;
import com.library.common.model.Book;
import com.library.common.model.BookCopy;
import com.library.common.model.CopyStatus;
import com.library.common.model.User;
import com.library.common.net.CommandType;
import com.library.common.net.Response;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.*;
import java.util.List;

/**
 * Màn hình chính dành cho Thủ thư (1000x650).
 * Tab 1 (Task B6): Quản lý sách & Bản sao (Thêm, Sửa, Xóa, Sửa số bản sao, Xem QR, bảng phụ bản sao).
 */
public class LibrarianDashboard extends JFrame {
    private final LibraryClient client;
    private final User currentUser;
    private final JTabbedPane tabbedPane;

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

    public LibrarianDashboard(LibraryClient client, User currentUser) {
        super("Thư viện Trường học - Thủ thư: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        this.client = client;
        this.currentUser = currentUser;
        this.tabbedPane = new JTabbedPane();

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

        initFrame();
        loadBooks();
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
        tabbedPane.addTab("Quản lý mượn trả", new JPanel(new BorderLayout()));
        tabbedPane.addTab("Tài khoản, nhật ký & xử phạt", new JPanel(new BorderLayout()));
        tabbedPane.addTab("Giám sát & Loa thông báo", new JPanel(new BorderLayout()));

        add(tabbedPane, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (LibrarianDashboard.this.client != null) {
                    LibrarianDashboard.this.client.close();
                }
            }
        });
    }

    // =========================================================================
    // TAB 1: QUẢN LÝ SÁCH & BẢN SAO (Task B6)
    // =========================================================================

    private JPanel buildBooksManagementTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        // Bảng sách chính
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

        // Bảng phụ hiển thị các bản sao vật lý (copyId, barcode, status)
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
        BookDialog dialog = new BookDialog(this, null);
        dialog.setVisible(true);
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
                        JOptionPane.showMessageDialog(LibrarianDashboard.this,
                                "Lỗi khi thêm sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        loadBooks();
                        JOptionPane.showMessageDialog(LibrarianDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Thêm sách thành công",
                                "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        JOptionPane.showMessageDialog(LibrarianDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Không thể thêm sách",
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

        BookDialog dialog = new BookDialog(this, selected);
        dialog.setVisible(true);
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
                        JOptionPane.showMessageDialog(LibrarianDashboard.this,
                                "Lỗi khi cập nhật sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    loadBooks();
                    if (!resp.isOk()) {
                        JOptionPane.showMessageDialog(LibrarianDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Không thể sửa sách",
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

        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Bạn có chắc chắn muốn xóa sách \"" + selected.getTitle() + "\" (ID: " + selected.getId() + ")?",
                "Xác nhận xóa sách",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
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
                        JOptionPane.showMessageDialog(LibrarianDashboard.this,
                                "Lỗi khi xóa sách: " + (error != null ? error.getMessage() : "Không có phản hồi"),
                                "Lỗi", JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    if (resp.isOk()) {
                        loadBooks();
                        JOptionPane.showMessageDialog(LibrarianDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Đã xóa sách",
                                "Xóa thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        JOptionPane.showMessageDialog(LibrarianDashboard.this,
                                resp.getMessage() != null ? resp.getMessage() : "Không thể xóa sách",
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

        int choice = JOptionPane.showConfirmDialog(
                this,
                prompt,
                "Sửa số bản sao",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );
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
                        JOptionPane.showMessageDialog(LibrarianDashboard.this, err,
                                "Thông báo điều chỉnh bản sao", JOptionPane.WARNING_MESSAGE);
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
                // Ưu tiên xóa các bản sao AVAILABLE từ cuối lên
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
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một bản sao để xem mã QR",
                    "Chưa chọn bản sao", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        new QRCodeDialog(this, copy).setVisible(true);
    }

    public LibraryClient getClient() {
        return client;
    }

    public User getCurrentUser() {
        return currentUser;
    }
}
