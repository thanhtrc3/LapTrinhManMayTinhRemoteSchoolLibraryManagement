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
 * - Hiển thị qrData trong JTextArea font monospace.
 * - Nút "Lưu thành .txt" ghi vào qr/<copyId>.txt tại thư mục chạy của client (không ghi vào data/ của server).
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
        super(owner, "Mã QR bản sao: " + copyId, true);
        this.copyId = copyId;
        this.qrData = qrData != null ? qrData : ("LIB|" + copyId + "|BC-" + copyId);
        this.qrTextArea = new JTextArea(6, 38);

        initComponents();
        pack();
        setLocationRelativeTo(owner);
    }

    private void initComponents() {
        setLayout(new BorderLayout(8, 8));

        JPanel contentPanel = new JPanel(new BorderLayout(6, 6));
        contentPanel.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
        contentPanel.add(new JLabel("Nội dung mã QR của bản sao " + copyId + ":"), BorderLayout.NORTH);

        qrTextArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        qrTextArea.setEditable(false);
        qrTextArea.setLineWrap(true);
        qrTextArea.setWrapStyleWord(true);
        qrTextArea.setText(qrData);

        contentPanel.add(new JScrollPane(qrTextArea), BorderLayout.CENTER);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton saveTxtButton = new JButton("Lưu thành .txt");
        saveTxtButton.setToolTipText("Ghi dữ liệu mã QR ra tệp qr/" + copyId + ".txt");
        JButton closeButton = new JButton("Đóng");
        closeButton.setToolTipText("Đóng cửa sổ mã QR");

        saveTxtButton.addActionListener(e -> onSaveTxt());
        closeButton.addActionListener(e -> dispose());

        buttonPanel.add(saveTxtButton);
        buttonPanel.add(closeButton);

        add(contentPanel, BorderLayout.CENTER);
        add(buttonPanel, BorderLayout.SOUTH);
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
}
