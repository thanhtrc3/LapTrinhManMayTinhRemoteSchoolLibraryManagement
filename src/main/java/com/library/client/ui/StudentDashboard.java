package com.library.client.ui;

import com.library.client.net.LibraryClient;
import com.library.common.model.User;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Màn hình chính dành cho Sinh viên (900x600).
 */
public class StudentDashboard extends JFrame {
    private final LibraryClient client;
    private final User currentUser;
    private final JTabbedPane tabbedPane;

    public StudentDashboard(LibraryClient client, User currentUser) {
        super("Thư viện Trường học - Sinh viên: " + currentUser.getFullName() + " (" + currentUser.getUsername() + ")");
        this.client = client;
        this.currentUser = currentUser;
        this.tabbedPane = new JTabbedPane();

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(900, 600);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        tabbedPane.addTab("Tra cứu & Mượn sách", new JPanel(new BorderLayout()));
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

    public LibraryClient getClient() {
        return client;
    }

    public User getCurrentUser() {
        return currentUser;
    }
}
