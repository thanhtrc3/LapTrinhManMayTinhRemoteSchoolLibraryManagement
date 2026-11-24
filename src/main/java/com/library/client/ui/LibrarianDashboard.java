package com.library.client.ui;

import com.library.client.net.LibraryClient;
import com.library.common.model.User;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Màn hình chính dành cho Thủ thư (1000x650).
 * Các tab chi tiết sẽ được hoàn thiện ở Task B6, B7, B8, B9.
 */
public class LibrarianDashboard extends JFrame {
    private final LibraryClient client;
    private final User currentUser;
    private final JTabbedPane tabbedPane;

    public LibrarianDashboard(LibraryClient client, User currentUser) {
        super("Thư viện Trường học - Thủ thư: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        this.client = client;
        this.currentUser = currentUser;
        this.tabbedPane = new JTabbedPane();

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1000, 650);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        tabbedPane.addTab("Quản lý sách & Bản sao", new JPanel(new BorderLayout()));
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

    public LibraryClient getClient() {
        return client;
    }

    public User getCurrentUser() {
        return currentUser;
    }
}
