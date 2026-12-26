package org.opencraft.ui;

import org.opencraft.Icons;

import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.Window;
import java.awt.image.BufferedImage;

/**
 * 小托盘。关窗口时选择「隐藏到小托盘」就走这里：图标留着，双击或右键菜单能再打开。
 * 托盘不可用（极少数精简系统）时返回 false，调用方会退回「直接退出」，不会让窗口凭空消失。
 */
public final class Tray {

    private static TrayIcon icon;
    private static boolean installed;

    private Tray() {
    }

    public static boolean installed() {
        return installed;
    }

    public static boolean install(Window owner, Runnable show, Runnable exit, Runnable check) {
        if (!SystemTray.isSupported()) return false;
        if (installed && icon != null) return true;
        try {
            BufferedImage img = Icons.appIcon(16);
            if (img == null) img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            Image image = img;

            PopupMenu menu = new PopupMenu();
            MenuItem miShow = new MenuItem("打开 OpenCraft");
            miShow.addActionListener(e -> show.run());
            MenuItem miCheck = new MenuItem("检查更新");
            miCheck.addActionListener(e -> check.run());
            MenuItem miExit = new MenuItem("彻底退出");
            miExit.addActionListener(e -> exit.run());
            menu.add(miShow);
            menu.add(miCheck);
            menu.addSeparator();
            menu.add(miExit);

            TrayIcon ti = new TrayIcon(image, "OpenCraft Launcher", menu);
            ti.setImageAutoSize(true);
            ti.addActionListener(e -> show.run());
            SystemTray.getSystemTray().add(ti);
            icon = ti;
            installed = true;
            return true;
        } catch (Exception e) {
            installed = false;
            icon = null;
            return false;
        }
    }

    /** 托盘气泡提示（静默下载完、更新就绪时用） */
    public static void notifyMsg(String title, String message) {
        if (!installed || icon == null) return;
        try {
            icon.displayMessage(title, message, TrayIcon.MessageType.INFO);
        } catch (Exception ignored) {
        }
    }

    public static void uninstall() {
        try {
            if (icon != null && SystemTray.isSupported()) SystemTray.getSystemTray().remove(icon);
        } catch (Exception ignored) {
        }
        icon = null;
        installed = false;
    }
}
