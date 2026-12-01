package com.library.server.storage;

import com.library.common.model.*;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lưu trữ dữ liệu bằng file nhị phân .dat thuần Java (không dùng database ngoài).
 */
public class DataStorage {
    private final Path dataDir;
    private final Path ebooksDir;

    public DataStorage() {
        this(Paths.get("data"));
    }

    public DataStorage(Path dataDir) {
        this.dataDir = dataDir;
        this.ebooksDir = dataDir.resolve("ebooks");
        initDirectoriesAndSeed();
    }

    public DataStorage(String dirPath) {
        this(Paths.get(dirPath));
    }

    public Path getDataDir() {
        return dataDir;
    }

    public Path getEbooksDir() {
        return ebooksDir;
    }

    private void initDirectoriesAndSeed() {
        try {
            Files.createDirectories(dataDir);
            Files.createDirectories(ebooksDir);
        } catch (IOException e) {
            throw new IllegalStateException("Không thể tạo thư mục lưu trữ: " + dataDir, e);
        }

        // Tự động nạp dữ liệu mẫu ban đầu nếu users.dat chưa tồn tại hoặc rỗng
        Path usersFile = dataDir.resolve("users.dat");
        if (!Files.exists(usersFile) || loadUsers().isEmpty()) {
            seedInitialData();
        } else {
            upgradeLegacyBlankEbooksIfNeeded();
        }
    }

    public synchronized void resetSeed() {
        try {
            // Xóa toàn bộ file .dat và file pdf cũ
            if (Files.exists(dataDir)) {
                try (var stream = Files.walk(dataDir)) {
                    stream.sorted((a, b) -> b.compareTo(a))
                            .filter(p -> !p.equals(dataDir))
                            .forEach(p -> {
                                try {
                                    Files.deleteIfExists(p);
                                } catch (IOException ignored) {
                                }
                            });
                }
            }
            Files.createDirectories(dataDir);
            Files.createDirectories(ebooksDir);
            seedInitialData();
        } catch (IOException e) {
            throw new IllegalStateException("Lỗi khi reset dữ liệu mẫu: " + e.getMessage(), e);
        }
    }

    private void seedInitialData() {
        saveUsers(seedUsers());
        saveBooks(seedBooks());
        saveCopies(seedCopies());
        saveBorrows(new ArrayList<>());
        saveReservations(new ArrayList<>());
        saveAuditLogs(new ArrayList<>());
        saveSearchHistory(new ArrayList<>());
        seedEbooks();
    }

    public synchronized List<User> loadUsers() {
        return load("users.dat");
    }

    public synchronized void saveUsers(List<User> users) {
        save("users.dat", users);
    }

    public synchronized List<Book> loadBooks() {
        return load("books.dat");
    }

    public synchronized void saveBooks(List<Book> books) {
        save("books.dat", books);
    }

    public synchronized List<BookCopy> loadCopies() {
        return load("copies.dat");
    }

    public synchronized void saveCopies(List<BookCopy> copies) {
        save("copies.dat", copies);
    }

    public synchronized List<BorrowRecord> loadBorrows() {
        return load("borrows.dat");
    }

    public synchronized void saveBorrows(List<BorrowRecord> borrows) {
        save("borrows.dat", borrows);
    }

    public synchronized List<ReservationRecord> loadReservations() {
        return load("reservations.dat");
    }

    public synchronized void saveReservations(List<ReservationRecord> reservations) {
        save("reservations.dat", reservations);
    }

    public synchronized List<AuditLog> loadAuditLogs() {
        return load("audit.dat");
    }

    public synchronized void saveAuditLogs(List<AuditLog> auditLogs) {
        save("audit.dat", auditLogs);
    }

    public synchronized List<SearchHistoryItem> loadSearchHistory() {
        return load("search_history.dat");
    }

    public synchronized void saveSearchHistory(List<SearchHistoryItem> items) {
        save("search_history.dat", items);
    }

    public byte[] getEbookBytes(int bookId, boolean siteLocal) {
        String fileName = siteLocal ? (bookId + "_full.pdf") : (bookId + "_preview.pdf");
        Path file = ebooksDir.resolve(fileName);
        if (siteLocal && !Files.exists(file)) {
            // Chỉ nhánh nội bộ (siteLocal) mới fallback sang <id>.pdf (vì <id>.pdf là bản đầy đủ)
            Path legacyFull = ebooksDir.resolve(bookId + ".pdf");
            if (Files.exists(legacyFull)) {
                file = legacyFull;
            }
        }
        if (!Files.exists(file)) {
            // Tự sinh PDF đúng quyền (full hoặc preview 5 trang) nếu chưa có file tương ứng
            String bookTitle = resolveBookTitle(bookId);
            byte[] generated = createSamplePdf(bookTitle, siteLocal);
            try {
                Files.createDirectories(ebooksDir);
                Files.write(file, generated);
                if (siteLocal) {
                    Path legacyFull = ebooksDir.resolve(bookId + ".pdf");
                    if (!Files.exists(legacyFull)) {
                        Files.write(legacyFull, generated);
                    }
                }
            } catch (IOException ignored) {
            }
            return generated;
        }
        try {
            byte[] existing = Files.readAllBytes(file);
            if (existing.length > 0 && existing.length < 350) {
                // Tự động nâng cấp file PDF rỗng thế hệ cũ (< 350 bytes) thành PDF có nội dung trang đầy đủ
                String bookTitle = resolveBookTitle(bookId);
                byte[] upgraded = createSamplePdf(bookTitle, siteLocal);
                Files.write(file, upgraded);
                return upgraded;
            }
            return existing;
        } catch (IOException e) {
            return new byte[0];
        }
    }

    @SuppressWarnings("unchecked")
    private <T> List<T> load(String fileName) {
        Path file = dataDir.resolve(fileName);
        if (!Files.exists(file)) {
            return new ArrayList<>();
        }
        try (ObjectInputStream ois = new ObjectInputStream(Files.newInputStream(file))) {
            Object obj = ois.readObject();
            if (obj instanceof List) {
                return new ArrayList<>((List<T>) obj);
            }
            throw new IllegalStateException("Định dạng file dữ liệu không hợp lệ: " + fileName);
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Không thể đọc file dữ liệu " + fileName + " (file có thể bị hỏng): " + e.getMessage(), e);
        }
    }

    private <T> void save(String fileName, List<T> list) {
        Path file = dataDir.resolve(fileName);
        Path tmpFile = dataDir.resolve(fileName + ".tmp");
        try {
            try (ObjectOutputStream oos = new ObjectOutputStream(Files.newOutputStream(tmpFile))) {
                oos.writeObject(new ArrayList<>(list));
                oos.flush();
            }
            try {
                Files.move(tmpFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmpFile, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            try {
                Files.deleteIfExists(tmpFile);
            } catch (IOException ignored) {
            }
            throw new IllegalStateException("Lỗi ghi dữ liệu ra file " + fileName + ": " + e.getMessage(), e);
        }
    }

    private static List<User> seedUsers() {
        List<User> list = new ArrayList<>();
        list.add(new User("admin", "admin123", "Thủ thư Trung tâm", Role.LIBRARIAN, "admin@library.edu.vn", 3, 0, false));
        list.add(new User("sv001", "123", "Nguyễn Văn An", Role.STUDENT, "sv001@student.edu.vn", 3, 0, false));
        list.add(new User("sv002", "123", "Trần Thị Bình", Role.STUDENT, "sv002@student.edu.vn", 3, 0, false));
        list.add(new User("sv003", "123", "Lê Minh Châu", Role.STUDENT, "sv003@student.edu.vn", 3, 0, false));
        return list;
    }

    private static List<Book> seedBooks() {
        List<Book> list = new ArrayList<>();
        list.add(new Book(1, "978-604-0-01", "Lập trình mạng máy tính", "Nguyễn Gia Hiếu", "Mạng máy tính", 2021, 3, 3, true, "1_full.pdf"));
        list.add(new Book(2, "978-604-0-02", "Cấu trúc dữ liệu và Giải thuật", "Đỗ Xuân Lôi", "Cấu trúc dữ liệu", 2020, 3, 3, true, "2_full.pdf"));
        list.add(new Book(3, "978-604-0-03", "Lập trình Java căn bản", "Phạm Quang Dũng", "Lập trình", 2022, 3, 3, true, "3_full.pdf"));
        list.add(new Book(4, "978-604-0-04", "Cơ sở dữ liệu nâng cao", "Lê Văn Phùng", "Cơ sở dữ liệu", 2019, 3, 3, true, "4_full.pdf"));
        list.add(new Book(5, "978-604-0-05", "Toán rời rạc ứng dụng", "Nguyễn Hữu Điển", "Toán học", 2018, 3, 3, true, "5_full.pdf"));
        return list;
    }

    private static List<BookCopy> seedCopies() {
        List<BookCopy> list = new ArrayList<>();
        String[] titles = {
                "Lập trình mạng máy tính",
                "Cấu trúc dữ liệu và Giải thuật",
                "Lập trình Java căn bản",
                "Cơ sở dữ liệu nâng cao",
                "Toán rời rạc ứng dụng"
        };
        for (int b = 1; b <= 5; b++) {
            String prefix = String.format("BK%02d", b);
            for (int c = 1; c <= 3; c++) {
                String copyId = String.format("%s-C%02d", prefix, c);
                String barcode = "BC-" + copyId;
                String qrData = "LIB|" + copyId + "|" + barcode;
                list.add(new BookCopy(copyId, b, barcode, qrData, CopyStatus.AVAILABLE));
            }
        }
        return list;
    }

    private void seedEbooks() {
        List<Book> books = loadBooks();
        for (int i = 1; i <= 5; i++) {
            final int id = i;
            String title = books.stream()
                    .filter(b -> b.getId() == id)
                    .map(Book::getTitle)
                    .findFirst()
                    .orElse("Tai lieu Hoc phan ID " + i);
            byte[] fullPdf = createSamplePdf("ID #" + i + " - " + title, true);
            byte[] previewPdf = createSamplePdf("ID #" + i + " - " + title, false);

            try {
                Files.write(ebooksDir.resolve(i + "_full.pdf"), fullPdf);
                Files.write(ebooksDir.resolve(i + "_preview.pdf"), previewPdf);
                Files.write(ebooksDir.resolve(i + ".pdf"), fullPdf);
            } catch (IOException e) {
                throw new IllegalStateException("Lỗi khi ghi file PDF mẫu cho sách " + i, e);
            }
        }
    }

    private void upgradeLegacyBlankEbooksIfNeeded() {
        try {
            Path firstFull = ebooksDir.resolve("1_full.pdf");
            if (Files.exists(firstFull) && Files.size(firstFull) < 350) {
                seedEbooks();
            }
        } catch (IOException ignored) {
        }
    }

    private String resolveBookTitle(int bookId) {
        return loadBooks().stream()
                .filter(b -> b.getId() == bookId)
                .map(b -> "ID #" + bookId + " - " + b.getTitle() + " (" + b.getAuthor() + ")")
                .findFirst()
                .orElse("ID #" + bookId + " - Tai lieu Thu vien Truong hoc");
    }

    /**
     * Sinh tệp PDF chuẩn 1.4 nhiều trang (bản Preview: đúng 5 trang; bản Full: 7 trang đầy đủ)
     * với bảng xref tính offset byte chính xác để mở xem trực tiếp trên mọi trình đọc PDF.
     */
    private static byte[] createSamplePdf(String rawTitle, boolean isFull) {
        String asciiTitle = toAsciiSafe(rawTitle);
        String editionBadge = isFull
                ? "BAN DAY DU (FULL CAMPUS LAN EDITION - UNLOCKED ALL CHAPTERS)"
                : "BAN XEM TRUOC (PREVIEW EDITION - 5 PAGES LIMIT)";
        int totalPages = isFull ? 7 : 5;

        List<String> pageStreams = new ArrayList<>();
        pageStreams.add(buildCoverPageStream(asciiTitle, editionBadge, isFull, totalPages));

        String[] chapterTitles = {
                "Chuong 1: Tong quan Kien truc Mang Khach/Chu (Client/Server) va Da luong Thread Pool",
                "Chuong 2: Giao thuc TCP Persistent Connection va Quy tac chong Deadlock ObjectStream",
                "Chuong 3: Ky thuat Khoa hat min (Fine-grained ReentrantLock) xu ly tranh chap dong thoi",
                "Chuong 4: Tu dong kham pha dich vu LAN bang UDP Broadcast (DatagramSocket Port 8889)",
                "Chuong 5: Phat thanh thong bao toan truong qua UDP Multicast Group (224.0.0.100:9999)",
                "Chuong 6: Thuat toan Tim kiem mo (Fuzzy Search NFD + Levenshtein Distance <= 2)"
        };

        for (int page = 2; page <= totalPages; page++) {
            String chapter = chapterTitles[page - 2];
            pageStreams.add(buildChapterPageStream(asciiTitle, chapter, page, totalPages, isFull));
        }
        return buildMultiPagePdf(pageStreams);
    }

    private static String buildCoverPageStream(String asciiTitle, String editionBadge, boolean isFull, int totalPages) {
        StringBuilder stream = new StringBuilder();
        stream.append("0.15 0.28 0.48 rg 40 700 532 58 re f\n");
        stream.append("0.92 0.95 0.99 rg 40 650 532 42 re f\n");
        stream.append("0.75 0.80 0.88 RG 1 w 40 80 532 612 re S\n");
        stream.append("BT\n");
        stream.append("1 1 1 rg /F2 15 Tf 54 734 Td (HE THONG THU VIEN SO TRUONG DAI HOC - E-BOOK) Tj\n");
        stream.append("/F1 10 Tf 0 -18 Td (Remote School Library Management System - Network Socket Stream) Tj\n");
        if (isFull) {
            stream.append("0.05 0.45 0.15 rg /F2 11 Tf 0 -38 Td ([PHAN QUYEN MANG NOI BO: ")
                    .append(escapePdfText(editionBadge)).append("]) Tj\n");
        } else {
            stream.append("0.75 0.20 0.10 rg /F2 11 Tf 0 -38 Td ([PHAN QUYEN NGOAI LAN: ")
                    .append(escapePdfText(editionBadge)).append("]) Tj\n");
        }
        stream.append("0.15 0.15 0.15 rg /F1 10 Tf 0 -16 Td (Kiem tra vi tri mang: InetAddress.isSiteLocalAddress() = ")
                .append(isFull ? "TRUE (LAN / Localhost)" : "FALSE (Public / External)").append(") Tj\n");
        stream.append("0 0 0 rg /F2 14 Tf 0 -42 Td (Tai lieu: ").append(escapePdfText(asciiTitle)).append(") Tj\n");
        stream.append("/F2 11 Tf 0 -30 Td (1. GIOI THIEU TONG QUAN HOC PHAN) Tj\n");
        stream.append("/F1 10.5 Tf 0 -18 Td (- Tai lieu dien tu duoc truyen truc tiep qua luong TCP Socket (ObjectOutputStream).) Tj\n");
        stream.append("0 -16 Td (- He thong tu dong phan quyen ban Full (7 trang) hoac Preview (5 trang) theo dia chi IP.) Tj\n");
        stream.append("0 -16 Td (- Moi luot tai E-Book deu duoc ghi nhan vao AuditLog (EBOOK_DOWNLOAD) va ServerStatsTracker.) Tj\n");
        if (isFull) {
            stream.append("0.05 0.45 0.15 rg /F2 11 Tf 0 -34 Td (>>> BAN DANG XEM TOAN BO NOI DUNG DAY DU (7 TRANG) <<<) Tj\n");
        } else {
            stream.append("0.75 0.20 0.10 rg /F2 11 Tf 0 -34 Td (>>> BAN XEM TRUOC GIOI HAN 5 TRANG - KET NOI LAN DE MO KHOA BAN FULL <<<) Tj\n");
        }
        stream.append("0.4 0.4 0.4 rg /F1 9 Tf 0 -220 Td (Trang 1 / ").append(totalPages)
                .append(" - Generated by Remote School Library Management System) Tj\n");
        stream.append("ET\n");
        return stream.toString();
    }

    private static String buildChapterPageStream(String asciiTitle, String chapter, int page, int totalPages, boolean isFull) {
        StringBuilder stream = new StringBuilder();
        stream.append("0.92 0.95 0.99 rg 40 725 532 32 re f\n");
        stream.append("0.75 0.80 0.88 RG 1 w 40 80 532 645 re S\n");
        stream.append("BT\n");
        stream.append("0.15 0.28 0.48 rg /F2 11 Tf 54 737 Td (").append(escapePdfText(asciiTitle))
                .append(isFull ? " [FULL]" : " [PREVIEW]").append(") Tj\n");
        stream.append("0 0 0 rg /F2 12 Tf 0 -46 Td (").append(escapePdfText(chapter)).append(") Tj\n");
        stream.append("/F1 10.5 Tf 0 -24 Td (- Noi dung trinh bay nguyen ly hoat dong, giao thuc trao doi goi tin va vi du minh hoa.) Tj\n");
        stream.append("0 -18 Td (- Ap dung trong he thong Quan ly Thu vien Truong hoc Tu xa (Java 17 Socket/UDP/Swing).) Tj\n");
        if (!isFull && page == totalPages) {
            stream.append("0.75 0.20 0.10 rg /F2 11 Tf 0 -36 Td (--- HET 5 TRANG XEM TRUOC: VUI LONG KET NOI LAN TRUONG HOC DE TAI BAN DAY DU ---) Tj\n");
        }
        stream.append("0.4 0.4 0.4 rg /F1 9 Tf 0 -460 Td (Trang ").append(page).append(" / ").append(totalPages)
                .append(" - Remote School Library Management System) Tj\n");
        stream.append("ET\n");
        return stream.toString();
    }

    private static byte[] buildMultiPagePdf(List<String> pageStreams) {
        int pageCount = pageStreams.size();
        // Object layout: 1=Catalog, 2=Pages, 3=Font F1, 4=Font F2, sau đó mỗi trang có 2 object (Page, Content)
        int totalObjects = 4 + pageCount * 2;
        List<String> objects = new ArrayList<>(totalObjects);

        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pageCount; i++) {
            if (i > 0) kids.append(' ');
            kids.append(5 + i * 2).append(" 0 R");
        }

        objects.add("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        objects.add("2 0 obj\n<< /Type /Pages /Count " + pageCount + " /Kids [" + kids + "] >>\nendobj\n");
        objects.add("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");
        objects.add("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n");

        for (int i = 0; i < pageCount; i++) {
            int pageObjId = 5 + i * 2;
            int contentObjId = pageObjId + 1;
            byte[] streamBytes = pageStreams.get(i).getBytes(StandardCharsets.ISO_8859_1);
            String streamBody = new String(streamBytes, StandardCharsets.ISO_8859_1);
            objects.add(pageObjId + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents "
                    + contentObjId + " 0 R /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> >>\nendobj\n");
            objects.add(contentObjId + " 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n"
                    + streamBody + "\nendstream\nendobj\n");
        }

        String header = "%PDF-1.4\n";
        StringBuilder pdf = new StringBuilder(header);
        int[] offsets = new int[totalObjects];
        for (int i = 0; i < totalObjects; i++) {
            offsets[i] = pdf.length();
            pdf.append(objects.get(i));
        }

        int xrefOffset = pdf.length();
        pdf.append("xref\n0 ").append(totalObjects + 1).append("\n");
        pdf.append("0000000000 65535 f \n");
        for (int off : offsets) {
            pdf.append(String.format(Locale.ROOT, "%010d 00000 n \n", off));
        }
        pdf.append("trailer\n<< /Size ").append(totalObjects + 1).append(" /Root 1 0 R >>\n");
        pdf.append("startxref\n").append(xrefOffset).append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    private static String toAsciiSafe(String input) {
        if (input == null) return "";
        String norm = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
        return norm.replaceAll("[^\\x20-\\x7E]", "");
    }

    private static String escapePdfText(String text) {
        return text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
    }
}
