package com.library.server.storage;

import com.library.common.model.*;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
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

        // Tự động nạp dữ liệu mẫu ban đầu nếu users.dat chưa tồn tại
        Path usersFile = dataDir.resolve("users.dat");
        if (!Files.exists(usersFile)) {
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
        if (!Files.exists(file)) {
            // Thử file dự phòng <id>.pdf nếu không có _full
            file = ebooksDir.resolve(bookId + ".pdf");
        }
        if (!Files.exists(file)) {
            // Sách mới được Thủ thư thêm sau khi seed: tự sinh PDF mẫu có nội dung trang thật để tải E-Book luôn mở đọc được
            String bookTitle = resolveBookTitle(bookId);
            byte[] generated = createSamplePdf(bookTitle, true);
            byte[] generatedPreview = createSamplePdf(bookTitle, false);
            try {
                Files.createDirectories(ebooksDir);
                Files.write(ebooksDir.resolve(bookId + "_full.pdf"), generated);
                Files.write(ebooksDir.resolve(bookId + "_preview.pdf"), generatedPreview);
                Files.write(ebooksDir.resolve(bookId + ".pdf"), generated);
            } catch (IOException ignored) {
            }
            return siteLocal ? generated : generatedPreview;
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
            return new ArrayList<>();
        } catch (IOException | ClassNotFoundException e) {
            return new ArrayList<>();
        }
    }

    private <T> void save(String fileName, List<T> list) {
        Path file = dataDir.resolve(fileName);
        try (ObjectOutputStream oos = new ObjectOutputStream(Files.newOutputStream(file))) {
            oos.writeObject(new ArrayList<>(list));
        } catch (IOException e) {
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
     * Sinh tệp PDF chuẩn 1.4 có đầy đủ Content Stream (/Font /Helvetica, khung tiêu đề, nội dung chương mục)
     * và bảng xref tính offset byte chính xác để mở xem trực tiếp trên mọi trình đọc PDF (Edge, Chrome, Acrobat).
     */
    private static byte[] createSamplePdf(String rawTitle, boolean isFull) {
        String asciiTitle = toAsciiSafe(rawTitle);
        String editionBadge = isFull
                ? "BAN DAY DU (FULL CAMPUS LAN EDITION - UNLOCKED ALL CHAPTERS)"
                : "BAN XEM TRUOC (PREVIEW INTERNET/TUNNEL EDITION - 5 PAGES LIMIT)";

        StringBuilder stream = new StringBuilder();
        // Vẽ khung nền header trên trang PDF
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
            stream.append("0.75 0.20 0.10 rg /F2 11 Tf 0 -38 Td ([PHAN QUYEN INTERNET NGOAI: ")
                    .append(escapePdfText(editionBadge)).append("]) Tj\n");
        }
        stream.append("0.15 0.15 0.15 rg /F1 10 Tf 0 -16 Td (Kiem tra vi tri mang: InetAddress.isSiteLocalAddress() = ")
                .append(isFull ? "TRUE (LAN / Localhost)" : "FALSE (Public / TCP Tunnel)").append(") Tj\n");

        stream.append("0 0 0 rg /F2 14 Tf 0 -42 Td (Tai lieu: ")
                .append(escapePdfText(asciiTitle)).append(") Tj\n");

        stream.append("/F2 11 Tf 0 -30 Td (1. GIOI THIEU TONG QUAN HOC PHAN) Tj\n");
        stream.append("/F1 10.5 Tf 0 -18 Td (- Tai lieu dien tu duoc truyen truc tiep qua luong TCP Socket (ObjectOutputStream).) Tj\n");
        stream.append("0 -16 Td (- He thong tu dong phan quyen ban Full hoac Preview dua tren dia chi IP cua Client.) Tj\n");
        stream.append("0 -16 Td (- Moi luot tai E-Book deu duoc ghi nhan vao Nhat ky He thong (AuditLog: EBOOK_DOWNLOAD)) Tj\n");
        stream.append("0 -16 Td (  va cong don bang thong truyen tai tren Bo giam sat Server (ServerStatsTracker).) Tj\n");

        if (isFull) {
            stream.append("/F2 11 Tf 0 -30 Td (2. NOI DUNG CHI TIET BAN DAY DU (FULL CONTENT)) Tj\n");
            stream.append("/F1 10.5 Tf 0 -18 Td (- Chuong 1: Tong quan Kien truc Mang Khach/Chu (Client/Server) va Da luong Thread Pool.) Tj\n");
            stream.append("0 -16 Td (- Chuong 2: Giao thuc TCP Persistent Connection va Quy tac chong Deadlock ObjectStream.) Tj\n");
            stream.append("0 -16 Td (- Chuong 3: Ky thuat Khoa hat min (Fine-grained ReentrantLock) xu ly tranh chap dong thoi.) Tj\n");
            stream.append("0 -16 Td (- Chuong 4: Tu dong kham pha dich vu LAN bang UDP Broadcast (DatagramSocket Port 8889).) Tj\n");
            stream.append("0 -16 Td (- Chuong 5: Phat thanh thong bao toan truong qua UDP Multicast Group (224.0.0.100:9999).) Tj\n");
            stream.append("0 -16 Td (- Chuong 6: Thuat toan Tim kiem mo (Fuzzy Search NFD + Levenshtein Distance <= 2).) Tj\n");
            stream.append("0 -16 Td (- Chuong 7: Hang doi Dat truoc FIFO 48h, Canh bao 6h va Quy tac Xu phat 3-Strike.) Tj\n");
            stream.append("0.05 0.45 0.15 rg /F2 11 Tf 0 -32 Td (>>> BAN DANG XEM TOAN BO NOI DUNG DAY DU CUA TAI LIEU NAY <<<) Tj\n");
        } else {
            stream.append("/F2 11 Tf 0 -30 Td (2. NOI DUNG BAN XEM TRUOC (PREVIEW ONLY)) Tj\n");
            stream.append("/F1 10.5 Tf 0 -18 Td (- Chuong 1: Tong quan Kien truc Mang Khach/Chu (Client/Server) [XEM TRUOC].) Tj\n");
            stream.append("0 -16 Td (- Cac chuong 2 -> 7 da bi an do ban dang ket noi tu mang ben ngoai (Internet/Ngrok).) Tj\n");
            stream.append("0.75 0.20 0.10 rg /F2 11 Tf 0 -32 Td (>>> VUI LONG KET NOI WI-FI/LAN TRUONG HOC DE TAI BAN FULL PDF <<<) Tj\n");
        }

        stream.append("0.4 0.4 0.4 rg /F1 9 Tf 0 -60 Td (Generated by Remote School Library Management System - Java 17 Standard Library) Tj\n");
        stream.append("ET\n");

        byte[] streamBytes = stream.toString().getBytes(StandardCharsets.ISO_8859_1);

        String obj1 = "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n";
        String obj2 = "2 0 obj\n<< /Type /Pages /Count 1 /Kids [3 0 R] >>\nendobj\n";
        String obj3 = "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R /F2 6 0 R >> >> >>\nendobj\n";
        String obj4Header = "4 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n";
        String obj4Footer = "\nendstream\nendobj\n";
        String obj5 = "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n";
        String obj6 = "6 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n";

        String header = "%PDF-1.4\n";
        int off1 = header.length();
        int off2 = off1 + obj1.length();
        int off3 = off2 + obj2.length();
        int off4 = off3 + obj3.length();
        int off5 = off4 + obj4Header.length() + streamBytes.length + obj4Footer.length();
        int off6 = off5 + obj5.length();
        int xrefOffset = off6 + obj6.length();

        StringBuilder pdf = new StringBuilder();
        pdf.append(header).append(obj1).append(obj2).append(obj3).append(obj4Header);
        pdf.append(new String(streamBytes, StandardCharsets.ISO_8859_1));
        pdf.append(obj4Footer).append(obj5).append(obj6);
        pdf.append("xref\n0 7\n");
        pdf.append("0000000000 65535 f \n");
        pdf.append(String.format(Locale.ROOT, "%010d 00000 n \n", off1));
        pdf.append(String.format(Locale.ROOT, "%010d 00000 n \n", off2));
        pdf.append(String.format(Locale.ROOT, "%010d 00000 n \n", off3));
        pdf.append(String.format(Locale.ROOT, "%010d 00000 n \n", off4));
        pdf.append(String.format(Locale.ROOT, "%010d 00000 n \n", off5));
        pdf.append(String.format(Locale.ROOT, "%010d 00000 n \n", off6));
        pdf.append("trailer\n<< /Size 7 /Root 1 0 R >>\n");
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
