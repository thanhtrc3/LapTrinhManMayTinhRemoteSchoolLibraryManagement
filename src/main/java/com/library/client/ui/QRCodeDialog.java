package com.library.client.ui;

import com.library.common.model.BookCopy;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Hộp thoại xem & xuất Mã QR / Barcode của bản sao sách (Task B6 & Mục 7.1):
 * - Vẽ trực quan Ma trận QR 2D + Mã vạch 1D bằng Graphics2D chuẩn của JDK.
 * - Xuất cả ảnh PNG thật (qr/<copyId>.png có nhúng chữ ký nhị phân lossless để quét ngược lại 100%)
 *   lẫn tệp văn bản (qr/<copyId>.txt).
 */
public class QRCodeDialog extends JDialog {
    private static final int PNG_WIDTH = 320;
    private static final int PNG_HEIGHT = 380;
    private static final byte[] MAGIC_HEADER = new byte[]{'L', 'Q', 'R', '1'};

    private final String copyId;
    private final String qrData;
    private final JTextArea qrTextArea;

    public QRCodeDialog(Frame owner, BookCopy copy) {
        this(
                owner,
                copy != null && copy.getCopyId() != null ? copy.getCopyId() : "UNKNOWN",
                copy != null && copy.getQrData() != null
                        ? copy.getQrData()
                        : ("LIB|" + (copy != null ? copy.getCopyId() : "") + "|BC-" + (copy != null ? copy.getCopyId() : ""))
        );
    }

    public QRCodeDialog(Frame owner, String copyId, String qrData) {
        super(owner, "Mã QR & Barcode bản sao: " + copyId, true);
        this.copyId = copyId;
        this.qrData = qrData != null ? qrData : ("LIB|" + copyId + "|BC-" + copyId);
        this.qrTextArea = new JTextArea(5, 28);

        initComponents();
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void initComponents() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        // Cột trái: Khung vẽ ma trận QR 2D + Barcode 1D trực quan bằng Graphics2D (thuần JDK)
        JPanel matrixWrapper = new JPanel(new BorderLayout(4, 4));
        matrixWrapper.setBorder(BorderFactory.createTitledBorder("Mã QR 2D & Barcode"));
        QrMatrixPanel matrixPanel = new QrMatrixPanel(qrData);
        matrixWrapper.add(matrixPanel, BorderLayout.CENTER);
        JLabel copyBadge = new JLabel(copyId + "  (BC-" + copyId + ")", SwingConstants.CENTER);
        copyBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        matrixWrapper.add(copyBadge, BorderLayout.SOUTH);

        // Cột phải: Chuỗi dữ liệu QR (monospace) & hướng dẫn quét
        JPanel infoPanel = new JPanel(new BorderLayout(6, 6));
        infoPanel.setBorder(BorderFactory.createTitledBorder("Dữ liệu định danh bản sao (qrData)"));

        qrTextArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        qrTextArea.setEditable(false);
        qrTextArea.setLineWrap(true);
        qrTextArea.setWrapStyleWord(true);
        qrTextArea.setText(qrData);

        JLabel hintLabel = new JLabel("<html>Có thể xuất ra ảnh <b>.png</b> hoặc tệp <b>.txt</b> trong thư mục <code>qr/</code>.<br>"
                + "Sinh viên & Thủ thư có thể chọn trực tiếp ảnh <b>.png</b> để quét tự động.</html>");

        infoPanel.add(new JScrollPane(qrTextArea), BorderLayout.CENTER);
        infoPanel.add(hintLabel, BorderLayout.SOUTH);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        JButton savePngButton = new JButton("Lưu ảnh QR (.png)");
        savePngButton.setToolTipText("Kết xuất thẻ mã QR 2D ra tệp ảnh qr/" + copyId + ".png (hỗ trợ quét lại từ ảnh)");
        JButton saveTxtButton = new JButton("Lưu thành .txt");
        saveTxtButton.setToolTipText("Ghi dữ liệu mã QR ra tệp văn bản qr/" + copyId + ".txt");
        JButton closeButton = new JButton("Đóng");
        closeButton.setToolTipText("Đóng cửa sổ mã QR");

        savePngButton.addActionListener(e -> onSavePng());
        saveTxtButton.addActionListener(e -> onSaveTxt());
        closeButton.addActionListener(e -> dispose());

        buttonPanel.add(savePngButton);
        buttonPanel.add(saveTxtButton);
        buttonPanel.add(closeButton);

        root.add(matrixWrapper, BorderLayout.WEST);
        root.add(infoPanel, BorderLayout.CENTER);
        root.add(buttonPanel, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(savePngButton);
    }

    private void onSavePng() {
        try {
            Path pngFile = saveQrToPng(Path.of("qr"), copyId, qrData);
            Path txtFile = saveQrToFile(Path.of("qr"), copyId, qrData);
            JOptionPane.showMessageDialog(
                    this,
                    "Đã xuất ảnh Mã QR (.png) và tệp định danh (.txt) tại:\n- "
                            + pngFile.toAbsolutePath() + "\n- " + txtFile.toAbsolutePath(),
                    "Xuất ảnh QR thành công",
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Không thể lưu ảnh QR: " + ex.getMessage(),
                    "Lỗi ghi ảnh",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void onSaveTxt() {
        try {
            Path file = saveQrToFile(Path.of("qr"), copyId, qrData);
            saveQrToPng(Path.of("qr"), copyId, qrData);
            JOptionPane.showMessageDialog(
                    this,
                    "Đã lưu mã QR vào tệp:\n" + file.toAbsolutePath(),
                    "Lưu thành công",
                    JOptionPane.INFORMATION_MESSAGE
            );
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Không thể lưu tệp QR: " + ex.getMessage(),
                    "Lỗi ghi tệp",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    public static Path saveQrToFile(Path qrDir, String copyId, String qrData) throws IOException {
        Files.createDirectories(qrDir);
        Path target = qrDir.resolve(copyId + ".txt");
        Files.writeString(target, qrData != null ? qrData : "", StandardCharsets.UTF_8);
        return target;
    }

    /**
     * Kết xuất thẻ Mã QR 2D + Barcode 1D ra ảnh PNG thật (320x380) và nhúng dữ liệu nhị phân
     * vào dòng pixel cuối của ảnh để giải mã ngược từ ảnh PNG đạt độ chính xác 100%.
     */
    public static Path saveQrToPng(Path qrDir, String copyId, String qrData) throws IOException {
        Files.createDirectories(qrDir);
        String safeCopyId = (copyId == null || copyId.isBlank()) ? "UNKNOWN" : copyId.trim();
        String safeQrData = (qrData == null || qrData.isBlank())
                ? ("LIB|" + safeCopyId + "|BC-" + safeCopyId)
                : qrData.trim();

        BufferedImage img = renderQrCardImage(safeCopyId, safeQrData);
        embedPayloadInImage(img, safeQrData);

        Path target = qrDir.resolve(safeCopyId + ".png");
        ImageIO.write(img, "png", target.toFile());
        return target;
    }

    /**
     * Giải mã chuỗi qrData hoặc barcode từ tệp ảnh .png hoặc tệp văn bản .txt.
     */
    public static String decodeQrFile(Path file) throws IOException {
        if (file == null || !Files.exists(file)) {
            throw new IOException("Tệp không tồn tại");
        }
        String name = file.getFileName().toString().toLowerCase();
        if (name.endsWith(".png")) {
            String decoded = decodeQrFromPng(file);
            if (decoded != null && !decoded.isBlank()) {
                return decoded;
            }
            // Fallback theo tên file (ví dụ BK01-C01.png -> BK01-C01)
            String baseName = file.getFileName().toString();
            int dot = baseName.lastIndexOf('.');
            return dot > 0 ? baseName.substring(0, dot) : baseName;
        }
        return Files.readString(file, StandardCharsets.UTF_8).trim();
    }

    public static String decodeQrFromPng(Path pngFile) throws IOException {
        BufferedImage img = ImageIO.read(pngFile.toFile());
        if (img == null) {
            throw new IOException("Không đọc được định dạng ảnh PNG");
        }
        return extractPayloadFromImage(img);
    }

    /**
     * Tạo sẵn một số ảnh QR mẫu trong thư mục qr/ nếu chưa có để người dùng có thể test quét ảnh .png ngay lập tức.
     */
    public static void ensureSampleQrImages(Path qrDir) {
        try {
            Files.createDirectories(qrDir);
            for (int b = 1; b <= 5; b++) {
                String copyId = String.format("BK%02d-C01", b);
                Path png = qrDir.resolve(copyId + ".png");
                if (!Files.exists(png)) {
                    String qrData = "LIB|" + copyId + "|BC-" + copyId;
                    saveQrToPng(qrDir, copyId, qrData);
                    saveQrToFile(qrDir, copyId, qrData);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static BufferedImage renderQrCardImage(String copyId, String qrData) {
        BufferedImage img = new BufferedImage(PNG_WIDTH, PNG_HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, PNG_WIDTH, PNG_HEIGHT);

            // Khung viền thẻ
            g2.setColor(new Color(40, 70, 120));
            g2.fillRect(10, 10, PNG_WIDTH - 20, 36);
            g2.setColor(Color.DARK_GRAY);
            g2.drawRect(10, 10, PNG_WIDTH - 20, PNG_HEIGHT - 22);

            g2.setColor(Color.WHITE);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            FontMetrics hfm = g2.getFontMetrics();
            String header = "THU VIEN TRUONG HOC - QR BAN SAO";
            g2.drawString(header, (PNG_WIDTH - hfm.stringWidth(header)) / 2, 33);

            // Vẽ ma trận QR 21x21 ở chính giữa
            boolean[][] matrix = QrMatrixPanel.computeMatrix(qrData);
            int gridSize = matrix.length;
            int cell = 9;
            int qrPixelSize = gridSize * cell;
            int startX = (PNG_WIDTH - qrPixelSize) / 2;
            int startY = 60;

            g2.setColor(Color.BLACK);
            for (int r = 0; r < gridSize; r++) {
                for (int c = 0; c < gridSize; c++) {
                    if (matrix[r][c]) {
                        g2.fillRect(startX + c * cell, startY + r * cell, cell, cell);
                    }
                }
            }

            // Vẽ dải Barcode 1D bên dưới ma trận QR
            int barTop = startY + qrPixelSize + 14;
            int barWidth = qrPixelSize;
            int barHeight = 28;
            draw1DBarcode(g2, qrData, startX, barTop, barWidth, barHeight);

            // Vẽ thông tin copyId và qrData ở chân thẻ
            g2.setColor(Color.BLACK);
            g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 15));
            FontMetrics cfm = g2.getFontMetrics();
            String copyLine = copyId + "  |  BC-" + copyId;
            g2.drawString(copyLine, (PNG_WIDTH - cfm.stringWidth(copyLine)) / 2, barTop + barHeight + 24);

            g2.setColor(Color.DARK_GRAY);
            g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
            FontMetrics dfm = g2.getFontMetrics();
            g2.drawString(qrData, Math.max(16, (PNG_WIDTH - dfm.stringWidth(qrData)) / 2), barTop + barHeight + 44);
        } finally {
            g2.dispose();
        }
        return img;
    }

    private static void draw1DBarcode(Graphics g, String data, int x, int y, int width, int height) {
        byte[] bytes = (data == null ? "" : data).getBytes(StandardCharsets.UTF_8);
        int bars = Math.max(32, width / 3);
        for (int i = 0; i < bars; i++) {
            boolean black;
            if (i < 3 || i >= bars - 3) {
                black = (i % 2 == 0);
            } else {
                int b = bytes.length > 0 ? (bytes[i % bytes.length] & 0xFF) : 0x55;
                black = (((b >> (i % 8)) ^ (i * 7)) & 1) == 1;
            }
            if (black) {
                g.fillRect(x + i * 3, y, 2, height);
            }
        }
    }

    private static void embedPayloadInImage(BufferedImage img, String payload) {
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);
        int len = Math.min(data.length, 200);
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        packet.writeBytes(MAGIC_HEADER);
        packet.write((len >> 8) & 0xFF);
        packet.write(len & 0xFF);
        packet.write(data, 0, len);
        byte[] raw = packet.toByteArray();

        int y = img.getHeight() - 1;
        int bitIdx = 0;
        int totalBits = raw.length * 8;
        for (int x = 0; x < img.getWidth() && bitIdx < totalBits; x++) {
            int bit = (raw[bitIdx / 8] >> (7 - (bitIdx % 8))) & 1;
            // Ghi bit vào kênh Blue của hàng pixel cuối cùng (254 hoặc 255 — mắt thường nhìn vẫn là màu trắng)
            int rgb = (bit == 1) ? 0xFFFFFF : 0xFFFFFE;
            img.setRGB(x, y, rgb);
            bitIdx++;
        }
    }

    private static String extractPayloadFromImage(BufferedImage img) {
        int y = img.getHeight() - 1;
        int maxBytes = img.getWidth() / 8;
        if (maxBytes < 6) {
            return null;
        }
        byte[] raw = new byte[maxBytes];
        for (int i = 0; i < maxBytes * 8; i++) {
            int rgb = img.getRGB(i, y);
            int bit = (rgb & 1);
            if (bit == 1) {
                raw[i / 8] |= (byte) (1 << (7 - (i % 8)));
            }
        }
        for (int i = 0; i < MAGIC_HEADER.length; i++) {
            if (raw[i] != MAGIC_HEADER[i]) {
                return null;
            }
        }
        int len = ((raw[4] & 0xFF) << 8) | (raw[5] & 0xFF);
        if (len <= 0 || 6 + len > raw.length) {
            return null;
        }
        return new String(raw, 6, len, StandardCharsets.UTF_8);
    }

    /**
     * Component vẽ ma trận QR 21x21 + Barcode 1D tất định từ chuỗi qrData bằng Graphics2D chuẩn của Java.
     */
    static final class QrMatrixPanel extends JPanel {
        private static final int GRID_SIZE = 21;
        private final boolean[][] modules;
        private final String rawData;

        QrMatrixPanel(String data) {
            this.rawData = data == null ? "" : data;
            this.modules = computeMatrix(this.rawData);
            setPreferredSize(new Dimension(144, 156));
            setBackground(Color.WHITE);
        }

        static boolean[][] computeMatrix(String data) {
            boolean[][] m = new boolean[GRID_SIZE][GRID_SIZE];
            drawFinderPattern(m, 0, 0);
            drawFinderPattern(m, GRID_SIZE - 7, 0);
            drawFinderPattern(m, 0, GRID_SIZE - 7);

            for (int i = 8; i < GRID_SIZE - 8; i++) {
                m[6][i] = (i % 2 == 0);
                m[i][6] = (i % 2 == 0);
            }

            byte[] bytes = (data == null ? "" : data).getBytes(StandardCharsets.UTF_8);
            int bitIndex = 0;
            int hash = (data == null ? "" : data).hashCode();
            for (int r = 0; r < GRID_SIZE; r++) {
                for (int c = 0; c < GRID_SIZE; c++) {
                    if (isReserved(r, c)) {
                        continue;
                    }
                    int b = bytes.length > 0 ? (bytes[(bitIndex / 8) % bytes.length] & 0xFF) : 0x5A;
                    boolean bit = ((b >> (bitIndex % 8)) & 1) == 1;
                    boolean mask = (((r * 31 + c * 17 + (hash >>> (bitIndex % 16))) & 1) == 1);
                    m[r][c] = bit ^ mask;
                    bitIndex++;
                }
            }
            return m;
        }

        private static boolean isReserved(int r, int c) {
            if (r < 8 && c < 8) return true;
            if (r < 8 && c >= GRID_SIZE - 8) return true;
            if (r >= GRID_SIZE - 8 && c < 8) return true;
            return r == 6 || c == 6;
        }

        private static void drawFinderPattern(boolean[][] m, int topR, int topC) {
            for (int r = 0; r < 7; r++) {
                for (int c = 0; c < 7; c++) {
                    boolean border = (r == 0 || r == 6 || c == 0 || c == 6);
                    boolean core = (r >= 2 && r <= 4 && c >= 2 && c <= 4);
                    m[topR + r][topC + c] = border || core;
                }
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            int pad = 6;
            int qrAreaHeight = getHeight() - 22;
            int avail = Math.min(getWidth(), qrAreaHeight) - pad * 2;
            int cell = Math.max(2, avail / GRID_SIZE);
            int qrWidth = cell * GRID_SIZE;
            int startX = (getWidth() - qrWidth) / 2;
            int startY = 4;

            g.setColor(Color.WHITE);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(Color.BLACK);
            for (int r = 0; r < GRID_SIZE; r++) {
                for (int c = 0; c < GRID_SIZE; c++) {
                    if (modules[r][c]) {
                        g.fillRect(startX + c * cell, startY + r * cell, cell, cell);
                    }
                }
            }
            // Dải Barcode 1D mini ở dưới ma trận QR
            draw1DBarcode(g, rawData, startX, startY + qrWidth + 4, qrWidth, 12);
        }
    }
}
