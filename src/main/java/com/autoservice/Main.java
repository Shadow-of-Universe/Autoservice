package com.autoservice;

import com.autoservice.config.AppConfig;
import com.autoservice.db.AdminRepository;
import com.autoservice.db.AuthRepository;
import com.autoservice.db.BackupAndSystemService;
import com.autoservice.db.CatalogRepository;
import com.autoservice.db.ClientRepository;
import com.autoservice.db.DbConnectionManager;
import com.autoservice.db.OrderRepository;
import com.autoservice.db.ReportRepository;
import com.autoservice.ui.DesktopStyle;
import com.autoservice.ui.Dialogs;
import com.autoservice.ui.MainFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Точка входа настольного приложения «Автосервис».
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            installLookAndFeel();
            DesktopStyle.install();

            AppConfig config;
            try {
                config = AppConfig.load();
            } catch (Exception ex) {
                Dialogs.showError(null, ex);
                return;
            }

            DbConnectionManager db = new DbConnectionManager(config);
            AuthRepository authRepo = new AuthRepository(db);
            OrderRepository orderRepo = new OrderRepository(db);
            ClientRepository clientRepo = new ClientRepository(db);
            CatalogRepository catalogRepo = new CatalogRepository(db);
            ReportRepository reportRepo = new ReportRepository(db);
            AdminRepository adminRepo = new AdminRepository(db);
            BackupAndSystemService backupService = new BackupAndSystemService(config, db);

            MainFrame frame = new MainFrame(
                    authRepo,
                    orderRepo,
                    clientRepo,
                    catalogRepo,
                    reportRepo,
                    adminRepo,
                    backupService
            );
            frame.setVisible(true);
            frame.focusLogin();
        });
    }

    private static void installLookAndFeel() {
        try {
            // Кроссплатформенный L&F уважает все тёмные цвета кнопок, вкладок и списков на Windows
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
            // Используем тему оформления по умолчанию
        }
    }
}
