package org.opencraft.ui;

import org.opencraft.Config;
import org.opencraft.VersionManager;
import org.opencraft.VersionSettings;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 单个版本的独立设置窗口：右键版本列表里的条目打开。 */
public final class VersionSettingsDialog {

    private static final Color BG = new Color(0x101620);
    private static final Color CARD = new Color(0x18202C);
    private static final Color LINE = new Color(0x2C3A4E);
    private static final Color TEXT = new Color(0xDCE6F2);
    private static final Color DIM = new Color(0x8A97A8);
    private static final Color ACCENT = new Color(0x3B82F6);

    private VersionSettingsDialog() {}

    public static void show(Window owner, Config cfg, VersionManager vm, String id, Runnable onSaved) {
        VersionSettings vs = VersionSettings.load(vm, id);
        JDialog d = new JDialog(owner, "版本设置 · " + id, JDialog.ModalityType.APPLICATION_MODAL);

        JPanel form = new JPanel(new GridLayout(0, 1, 0, 8));
        form.setBackground(BG);
        form.setBorder(new EmptyBorder(14, 16, 10, 16));

        JLabel tip = new JLabel("留空 = 跟随全局设置；单独填写 = 只影响这个版本");
        tip.setForeground(DIM);
        tip.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        form.add(tip);

        JTextField mem = field(vs.memoryMb > 0 ? String.valueOf(vs.memoryMb) : "");
        mem.setToolTipText("例如 6144；留空用全局 " + cfg.memoryMb + " MB");
        form.add(row("内存 (MB)", mem));

        JTextField jvm = field(vs.extraJvm == null ? "" : vs.extraJvm);
        jvm.setToolTipText("留空用全局参数；可写 -XX:+UseZGC -Xss2m 之类");
        form.add(row("附加 JVM 参数", jvm));

        JTextField javaPath = field(vs.javaPath == null ? "" : vs.javaPath);
        JButton browseJava = button("浏览");
        browseJava.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setFileSelectionMode(JFileChooser.FILES_ONLY);
            if (fc.showOpenDialog(d) == JFileChooser.APPROVE_OPTION) {
                javaPath.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });
        JPanel javaRow = new JPanel(new BorderLayout(6, 0));
        javaRow.setOpaque(false);
        javaRow.add(javaPath, BorderLayout.CENTER);
        javaRow.add(browseJava, BorderLayout.EAST);
        form.add(row("本版 Java", javaRow));

        JTextField w = field(vs.width > 0 ? String.valueOf(vs.width) : "");
        JTextField h = field(vs.height > 0 ? String.valueOf(vs.height) : "");
        JPanel resRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        resRow.setOpaque(false);
        w.setPreferredSize(new Dimension(70, 26));
        h.setPreferredSize(new Dimension(70, 26));
        JLabel x = new JLabel("×");
        x.setForeground(TEXT);
        resRow.add(w);
        resRow.add(x);
        resRow.add(h);
        resRow.add(dim("留空 = 全局 " + cfg.width + "×" + cfg.height));
        form.add(row("窗口分辨率", resRow));

        JCheckBox fs = new JCheckBox("启动时全屏");
        fs.setOpaque(false);
        fs.setForeground(TEXT);
        fs.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        fs.setSelected(vs.fullscreen == 1 || (vs.fullscreen < 0 && cfg.fullscreen));
        JPanel fsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        fsRow.setOpaque(false);
        fsRow.add(fs);
        fsRow.add(dim("  （会影响该版本 options.txt）"));
        form.add(row("全屏", fsRow));

        JComboBox<String> lang = combo(new String[]{"跟随全局", "简体中文 (zh_cn)", "繁體中文 (zh_tw)", "English (en_us)", "日本語 (ja_jp)"});
        lang.setSelectedIndex(langIndex(vs.language));
        form.add(row("游戏语言", lang));

        JTextField gameDir = field(vs.gameDir == null ? "" : vs.gameDir);
        JButton browseDir = button("浏览");
        browseDir.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(d) == JFileChooser.APPROVE_OPTION) {
                gameDir.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });
        JPanel dirRow = new JPanel(new BorderLayout(6, 0));
        dirRow.setOpaque(false);
        dirRow.add(gameDir, BorderLayout.CENTER);
        dirRow.add(browseDir, BorderLayout.EAST);
        form.add(row("游戏目录", dirRow));

        JComboBox<String> iso = combo(new String[]{"跟随全局", "隔离（mods/存档在本版本目录）", "不隔离（共用根目录 mods/存档）"});
        iso.setSelectedIndex(vs.isolate < 0 ? 0 : (vs.isolate == 1 ? 1 : 2));
        form.add(row("版本隔离", iso));

        JPanel bar = new JPanel(new GridLayout(1, 3, 8, 0));
        bar.setBackground(BG);
        bar.setBorder(new EmptyBorder(6, 16, 14, 16));
        JButton reset = button("恢复默认");
        JButton cancel = button("取消");
        JButton save = button("保存");
        save.setForeground(ACCENT);
        bar.add(reset);
        bar.add(cancel);
        bar.add(save);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG);
        root.add(form, BorderLayout.CENTER);
        root.add(bar, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.setSize(520, 540);

        reset.addActionListener(e -> {
            VersionSettings def = new VersionSettings();
            try {
                def.save(vm, id);
                if (onSaved != null) onSaved.run();
            } catch (IOException ignored) {
            }
            d.dispose();
        });
        cancel.addActionListener(e -> d.dispose());
        save.addActionListener(e -> {
            VersionSettings n = new VersionSettings();
            n.memoryMb = parseInt(mem.getText());
            n.extraJvm = jvm.getText().trim();
            n.javaPath = javaPath.getText().trim();
            n.width = parseInt(w.getText());
            n.height = parseInt(h.getText());
            n.fullscreen = fs.isSelected() ? 1 : 0;
            n.language = langIndexCode(lang.getSelectedIndex());
            n.gameDir = gameDir.getText().trim();
            n.isolate = iso.getSelectedIndex() == 0 ? -1 : (iso.getSelectedIndex() == 1 ? 1 : 0);
            if (n.overridesGameDir()) {
                try {
                    Files.createDirectories(Path.of(n.gameDir));
                } catch (Exception ex) {
                    Chrome.info(d, "目录不可用", "这个目录无法创建：" + n.gameDir);
                    return;
                }
            }
            try {
                n.save(vm, id);
                if (onSaved != null) onSaved.run();
            } catch (Exception ex) {
                Chrome.info(d, "保存失败", String.valueOf(ex.getMessage()));
                return;
            }
            d.dispose();
        });

        Chrome.decorateDialog(d, "版本设置 · " + id);
        d.setLocationRelativeTo(owner);
        d.setVisible(true);
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static int langIndex(String code) {
        if (code == null || code.trim().isEmpty()) return 0;
        switch (code.trim()) {
            case "zh_cn": return 1;
            case "zh_tw": return 2;
            case "en_us": return 3;
            case "ja_jp": return 4;
            default: return 0;
        }
    }

    private static String langIndexCode(int idx) {
        switch (idx) {
            case 1: return "zh_cn";
            case 2: return "zh_tw";
            case 3: return "en_us";
            case 4: return "ja_jp";
            default: return "";
        }
    }

    private static JTextField field(String text) {
        JTextField f = new JTextField(text);
        f.setBackground(CARD);
        f.setForeground(TEXT);
        f.setCaretColor(TEXT);
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LINE, 1), new EmptyBorder(4, 8, 4, 8)));
        f.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        return f;
    }

    private static JComboBox<String> combo(String[] items) {
        JComboBox<String> c = new JComboBox<>(items);
        c.setBackground(CARD);
        c.setForeground(TEXT);
        c.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        return c;
    }

    private static JButton button(String text) {
        JButton b = new JButton(text);
        b.setBackground(CARD);
        b.setForeground(TEXT);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LINE, 1), new EmptyBorder(5, 10, 5, 10)));
        b.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        return b;
    }

    private static JLabel dim(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(DIM);
        l.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        return l;
    }

    private static JPanel row(String label, Component comp) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setOpaque(false);
        JLabel l = new JLabel(label);
        l.setForeground(TEXT);
        l.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        l.setPreferredSize(new Dimension(96, 26));
        p.add(l, BorderLayout.WEST);
        p.add(comp, BorderLayout.CENTER);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        return p;
    }
}
