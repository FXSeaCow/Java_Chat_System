package com.javachat.admin;

import com.javachat.admin.ui.AdminLoginFrame;
import com.javachat.admin.ui.AdminTheme;

import javax.swing.SwingUtilities;

public final class AdminClientApp {
    private AdminClientApp() { }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            AdminTheme.installDefaults();
            new AdminLoginFrame().setVisible(true);
        });
    }
}
