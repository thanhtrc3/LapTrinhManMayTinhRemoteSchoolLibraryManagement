package com.library.client;

import com.library.client.ui.LoginFrame;

import javax.swing.*;

/**
 * Điểm vào khởi chạy ứng dụng Client (Java Swing mặc định).
 */
public class ClientMain {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new LoginFrame().setVisible(true));
    }
}
