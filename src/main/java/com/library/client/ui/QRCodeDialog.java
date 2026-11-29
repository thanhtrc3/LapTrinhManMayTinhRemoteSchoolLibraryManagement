package com.library.client.ui;

import com.library.common.model.BookCopy;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Hộp thoại xem dữ liệu QR của bản sao sách (Task B6 & Mục 7.1):
 * - Bên trái: Mô phỏng ma trận QR 2D vẽ bằng Graphics2D chuẩn của JDK.
 * - Bên phải: Hiển thị chuỗi định danh qrData trong JTextArea font monospace + hướng dẫn quét.
 * - Nút "Lưu thành .txt" ghi vào qr/<copyId>.txt tại thư mục chạy của client.
 */
public class QRCodeDialog extends JDialog {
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

        // Cột trái: Khung vẽ ma trận QR 2D trực quan bằng Graphics2D (thuần JDK)
        JPanel matrixWrapper = new JPanel(new BorderLayout(4, 4));
        matrixWrapper.setBorder(BorderFactory.createTitledBorder("Mã QR 2D"));
        QrMatrixPanel matrixPanel = new QrMatrixPanel(qrData);
        matrixWrapper.add(matrixPanel, BorderLayout.CENTER);
        JLabel copyBadge = new JLabel(copyId, SwingConstants.CENTER);
        copyBadge.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        matrixWrapper.add(copyBadge, BorderLayout.SOUTH);

        // Cột phải: Chuỗi dữ liệu QR (monospace) & thông tin bản sao
        JPanel infoPanel = new JPanel(new BorderLayout(6, 6));
        infoPanel.setBorder(BorderFactory.createTitledBorder("Dữ liệu định danh bản sao (qrData)"));

        qrTextArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        qrTextArea.setEditable(false);
        qrTextArea.setLineWrap(true);
        qrTextArea.setWrapStyleWord(true);
        qrTextArea.setText(qrData);

        JLabel hintLabel = new JLabel("<html>Dùng mã <b>" + copyId + "</b> hoặc <b>BC-" + copyId
                + "</b> để quét nhanh tại ô <i>Quét mã</i> trên màn hình Sinh viên.</html>");

        infoPanel.add(new JScrollPane(qrTextArea), BorderLayout.CENTER);
        infoPanel.add(hintLabel, BorderLayout.SOUTH);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        JButton saveTxtButton = new JButton("Lưu thành .txt");
        saveTxtButton.setToolTipText("Ghi dữ liệu mã QR ra tệp qr/" + copyId + ".txt");
        JButton closeButton = new JButton("Đóng");
        closeButton.setToolTipText("Đóng cửa sổ mã QR");

        saveTxtButton.addActionListener(e -> onSaveTxt());
        closeButton.addActionListener(e -> dispose());

        buttonPanel.add(saveTxtButton);
        buttonPanel.add(closeButton);

        root.add(matrixWrapper, BorderLayout.WEST);
        root.add(infoPanel, BorderLayout.CENTER);
        root.add(buttonPanel, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(saveTxtButton);
    }

    private void onSaveTxt() {
        try {
            Path file = saveQrToFile(Path.of("qr"), copyId, qrData);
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
     * Component vẽ ma trận QR 21x21 tất định từ chuỗi qrData bằng Graphics2D chuẩn của Java.
     */
    static final class QrMatrixPanel extends JPanel {
        private static final int GRID_SIZE = 21;
        private final boolean[][] modules = new boolean[GRID_SIZE][GRID_SIZE];

        QrMatrixPanel(String data) {
            setPreferredSize(new Dimension(136, 136));
            setBackground(Color.WHITE);
            buildMatrix(data == null ? "" : data);
        }

        private void buildMatrix(String data) {
            drawFinderPattern(0, 0);
            drawFinderPattern(GRID_SIZE - 7, 0);
            drawFinderPattern(0, GRID_SIZE - 7);

            for (int i = 8; i < GRID_SIZE - 8; i++) {
                modules[6][i] = (i % 2 == 0);
                modules[i][6] = (i % 2 == 0);
            }

            byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
            int bitIndex = 0;
            int hash = data.hashCode();
            for (int r = 0; r < GRID_SIZE; r++) {
                for (int c = 0; c < GRID_SIZE; c++) {
                    if (isReserved(r, c)) {
                        continue;
                    }
                    int b = bytes.length > 0 ? (bytes[(bitIndex / 8) % bytes.length] & 0xFF) : 0x5A;
                    boolean bit = ((b >> (bitIndex % 8)) & 1) == 1;
                    boolean mask = (((r * 31 + c * 17 + (hash >>> (bitIndex % 16))) & 1) == 1);
                    modules[r][c] = bit ^ mask;
                    bitIndex++;
                }
            }
        }

        private boolean isReserved(int r, int c) {
            if (r < 8 && c < 8) return true;
            if (r < 8 && c >= GRID_SIZE - 8) return true;
            if (r >= GRID_SIZE - 8 && c < 8) return true;
            return r == 6 || c == 6;
        }

        private void drawFinderPattern(int topR, int topC) {
            for (int r = 0; r < 7; r++) {
                for (int c = 0; c < 7; c++) {
                    boolean border = (r == 0 || r == 6 || c == 0 || c == 6);
                    boolean core = (r >= 2 && r <= 4 && c >= 2 && c <= 4);
                    modules[topR + r][topC + c] = border || core;
                }
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            int pad = 8;
            int avail = Math.min(getWidth(), getHeight()) - pad * 2;
            int cell = Math.max(2, avail / GRID_SIZE);
            int startX = (getWidth() - cell * GRID_SIZE) / 2;
            int startY = (getHeight() - cell * GRID_SIZE) / 2;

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
        }
    }
}
