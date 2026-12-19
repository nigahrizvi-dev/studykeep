package com.studykeep.ui;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;

/**
 * The StudyKeep icon in the system tray (bottom-right on Windows) and the Windows pop-up notifications.
 * If the desktop has no tray, {@link #available()} is false and the app behaves as before.
 */
public final class TrayNotifier {

    private final TrayIcon icon;   // null when there is no tray

    private TrayNotifier(TrayIcon icon) { this.icon = icon; }

    public static TrayNotifier none() { return new TrayNotifier(null); }

    /** @param open runs when the student opens the app from the tray (double-click or menu)
     *  @param quit runs when the student picks Quit from the tray menu */
    public static TrayNotifier install(Runnable open, Runnable quit) {
        if (!SystemTray.isSupported()) return none();
        try {
            BufferedImage img = null;
            var url = TrayNotifier.class.getResource("/com/studykeep/images/icon.png");
            if (url != null) img = ImageIO.read(url);
            if (img == null) img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);

            TrayIcon ti = new TrayIcon(img, "StudyKeep");
            ti.setImageAutoSize(true);

            PopupMenu menu = new PopupMenu();
            MenuItem openItem = new MenuItem("Open StudyKeep");
            openItem.addActionListener(e -> open.run());
            MenuItem quitItem = new MenuItem("Quit");
            quitItem.addActionListener(e -> quit.run());
            menu.add(openItem);
            menu.addSeparator();
            menu.add(quitItem);
            ti.setPopupMenu(menu);
            ti.addActionListener(e -> open.run());          // double-click opens the window

            SystemTray.getSystemTray().add(ti);
            return new TrayNotifier(ti);
        } catch (AWTException | IOException | RuntimeException e) {
            return none();
        }
    }

    public boolean available() { return icon != null; }

    /** Shows a Windows notification. It also stays in the Action Center. */
    public void show(String title, String text) {
        if (icon != null) icon.displayMessage(title, text, TrayIcon.MessageType.INFO);
    }

    public void remove() {
        if (icon != null) SystemTray.getSystemTray().remove(icon);
    }
}
