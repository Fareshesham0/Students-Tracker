// Students Tracker - version 3.1
package rr;

import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;

/** Start of the program. */
public final class Main {
    private static FileLock instanceLock;
    private static FileChannel lockChannel;

    private static boolean acquireInstanceLock(Path dir) {
        try {
            Files.createDirectories(dir);
            lockChannel = FileChannel.open(dir.resolve("app.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            instanceLock = lockChannel.tryLock();
            if (instanceLock == null) {
                lockChannel.close();
                return false;
            }
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try { if (instanceLock != null) instanceLock.release(); } catch (Exception ignored) { }
                try { if (lockChannel != null) lockChannel.close(); } catch (Exception ignored) { }
            }));
            return true;
        } catch (Exception e) {
            return true; // If locking isn't supported on this filesystem, don't block launch
        }
    }

    private static void installCrashLogger(Path dir) {
        Thread.setDefaultUncaughtExceptionHandler((thread, err) -> {
            try {
                Files.createDirectories(dir);
                StringWriter sw = new StringWriter();
                err.printStackTrace(new PrintWriter(sw));
                String entry = "\n=== " + LocalDateTime.now() + " [" + thread.getName() + "] ===\n" + sw;
                Path logFile = dir.resolve("error.log");
                if (Files.exists(logFile) && Files.size(logFile) > 1024L * 1024L) {
                    try { Files.move(logFile, dir.resolve("error.log.old"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) { }
                }
                Files.writeString(logFile, entry, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Exception ignored) { }
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                    "Something unexpected happened: " + (err.getMessage() == null ? err.getClass().getSimpleName() : err.getMessage())
                        + "\n\nDetails were saved to:\n" + dir.resolve("error.log"),
                    "Students Tracker", JOptionPane.ERROR_MESSAGE));
            }
        });
    }

    public static void main(String[] args) {
        Path dataDir = Store.defaultDir();
        installCrashLogger(dataDir);
        if (args.length > 0 && args[0].equals("--notify-check")) {
            if (!acquireInstanceLock(dataDir)) System.exit(0);
            Store store = new Store(dataDir);
            if (!store.loadFailed) Notifier.runCheck(store);
            System.exit(0);
        }
        if (!acquireInstanceLock(dataDir)) {
            JOptionPane.showMessageDialog(null,
                "Students Tracker is already open.\nPlease switch to the open window on your taskbar.",
                "Students Tracker", JOptionPane.INFORMATION_MESSAGE);
            System.exit(0);
        }
        Store store = new Store(dataDir);
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        SwingUtilities.invokeLater(() -> {
            App app = new App(store);
            try {
                if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) Taskbar.getTaskbar().setIconImage(Images.logo(256));
            } catch (Exception ignored) { }
            app.show();
        });
    }
}
