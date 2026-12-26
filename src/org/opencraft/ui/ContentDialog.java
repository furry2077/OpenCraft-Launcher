package org.opencraft.ui;

import org.opencraft.Config;
import org.opencraft.ContentType;
import org.opencraft.CurseForge;
import org.opencraft.Icons;
import org.opencraft.ModSearch;
import org.opencraft.Modrinth;
import org.opencraft.VersionManager;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 下载界面：模组 / 光影包 / 资源包 / 整合包。
 * 必须先选好游戏版本才能打开；下载前检测前置依赖，缺就问用户是否一起下。
 */
public final class ContentDialog extends JDialog {

    public interface Callback {
        void onContentChanged(String type);
        void onPackDownloaded(Path pack);
        void log(String line);
    }

    private static final Color CARD = new Color(0x151B24);
    private static final Color CARD_HI = new Color(0x232C39);
    private static final Color TEXT = new Color(0xE6EDF5);
    private static final Color TEXT_DIM = new Color(0x8A97A8);
    private static final Color GREEN = new Color(0x6FCF97);

    private final Config cfg;
    private final VersionManager vm;
    private String versionId;
    private String loader;
    private boolean installed;   // 游戏本体是否已下载（没下就只能另存）
    private final JComboBox<String> verBox = new JComboBox<>();  // 下载时直接选游戏版本
    private JButton pick;
    private final Callback cb;

    private final JComboBox<String> typeBox = new JComboBox<>(new String[]{
            "模组", "光影包", "资源包", "整合包"});
    private final JTextField query = new JTextField();
    private final JComboBox<String> source = new JComboBox<>(new String[]{
            "全部来源", "仅 Modrinth", "仅 CurseForge"});
    private final DefaultListModel<ModSearch.Hit> model = new DefaultListModel<>();
    private final JList<ModSearch.Hit> list = new JList<>(model);
    private final JLabel info = new JLabel();
    private final JLabel status = new JLabel();
    private final JCheckBox saveElsewhere = new JCheckBox("另存到其它文件夹");
    private final JTextField customDir = new JTextField();
    private final JLabel empty = new MainWindow.EmptyLabel("输入英文关键词后点「搜索」：图标、下载量、来源都会显示");
    private JScrollPane listScroll;
    private Path chosenDir;

    public ContentDialog(Window owner, Config cfg, VersionManager vm, String vId, String vLoader,
                         String initialType, Callback cb) {
        super(owner, ContentType.label(initialType) + "下载 · Modrinth + CurseForge", ModalityType.APPLICATION_MODAL);
        this.cfg = cfg;
        this.vm = vm;
        this.versionId = vId;
        this.loader = vLoader;
        this.cb = cb;
        this.installed = isInstalled(vm, vId);

        setSize(940, 720);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBackground(CARD);
        root.setBorder(new EmptyBorder(12, 12, 12, 12));

        typeBox.setSelectedIndex(indexOfType(initialType));
        darkCombo(typeBox);
        typeBox.setPreferredSize(new Dimension(104, 30));

        // 版本选择：下载前就能选装到哪个游戏版本（PCL 同款思路）
        darkCombo(verBox);
        verBox.setPreferredSize(new Dimension(170, 30));
        java.util.List<String> installedList = installedVersionIds();
        if (versionId != null && !versionId.isEmpty() && !installedList.contains(versionId)) {
            installedList.add(0, versionId);
        }
        for (String v : installedList) verBox.addItem(v);
        if (versionId != null && !versionId.isEmpty()) verBox.setSelectedItem(versionId);
        verBox.addActionListener(e -> {
            Object sel = verBox.getSelectedItem();
            if (sel == null) return;
            versionId = String.valueOf(sel);
            loader = Modrinth.loaderOf(versionId);
            installed = isInstalled(vm, versionId);
            updateInfo();
            if (!installed && !ContentType.MODPACK.equals(typeOf(typeBox.getSelectedIndex()))) {
                saveElsewhere.setSelected(true);
                customDir.setEnabled(true);
                pick.setEnabled(true);
                status.setText("这个版本还没下载：只能另存，先点「选择…」挑目录");
            }
        });

        query.setBackground(new Color(0x131A24));
        query.setForeground(TEXT);
        query.setCaretColor(TEXT);
        query.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x2A3546)), new EmptyBorder(6, 8, 6, 8)));
        darkCombo(source);
        JButton search = flatBtn("搜索");

        JPanel row1 = new JPanel(new BorderLayout(6, 0));
        row1.setOpaque(false);
        JPanel leftTypes = new JPanel(new BorderLayout(6, 0));
        leftTypes.setOpaque(false);
        leftTypes.add(verBox, BorderLayout.WEST);
        leftTypes.add(typeBox, BorderLayout.WEST);
        leftTypes.add(query, BorderLayout.CENTER);
        row1.add(leftTypes, BorderLayout.CENTER);

        JPanel rightSrc = new JPanel(new BorderLayout(6, 0));
        rightSrc.setOpaque(false);
        rightSrc.add(source, BorderLayout.CENTER);
        rightSrc.add(search, BorderLayout.EAST);
        row1.add(rightSrc, BorderLayout.EAST);

        info.setForeground(TEXT_DIM);
        info.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        info.setBorder(new EmptyBorder(6, 2, 0, 0));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(row1, BorderLayout.NORTH);
        head.add(info, BorderLayout.SOUTH);
        root.add(head, BorderLayout.NORTH);

        list.setOpaque(false);
        list.setFixedCellHeight(80);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setSelectionBackground(CARD_HI);
        list.setCellRenderer(new MainWindow.ModCardRenderer(list));
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(new java.awt.Color(0x101620));
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
        empty.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        empty.setForeground(TEXT_DIM);
        sp.setViewportView(empty);
        listScroll = sp;
        root.add(sp, BorderLayout.CENTER);

        JPanel bottom = new JPanel();
        bottom.setOpaque(false);
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));

        JPanel saveRow = new JPanel(new BorderLayout(6, 0));
        saveRow.setOpaque(false);
        saveElsewhere.setOpaque(false);
        saveElsewhere.setForeground(TEXT);
        saveElsewhere.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        customDir.setBackground(new Color(0x131A24));
        customDir.setForeground(TEXT);
        customDir.setCaretColor(TEXT);
        customDir.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x2A3546)), new EmptyBorder(5, 6, 5, 6)));
        customDir.setEnabled(false);
        pick = flatBtn("选择…");
        pick.setEnabled(false);
        JPanel dirWrap = new JPanel(new BorderLayout(6, 0));
        dirWrap.setOpaque(false);
        dirWrap.add(customDir, BorderLayout.CENTER);
        dirWrap.add(pick, BorderLayout.EAST);
        saveRow.add(saveElsewhere, BorderLayout.WEST);
        saveRow.add(dirWrap, BorderLayout.CENTER);
        saveElsewhere.addActionListener(e -> {
            boolean on = saveElsewhere.isSelected();
            customDir.setEnabled(on);
            pick.setEnabled(on);
        });
        pick.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                chosenDir = fc.getSelectedFile().toPath();
                customDir.setText(chosenDir.toString());
            }
        });

        JPanel actionRow = new JPanel(new BorderLayout(8, 0));
        actionRow.setOpaque(false);
        status.setForeground(TEXT_DIM);
        status.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        JButton download = flatBtn("下载选中");
        download.setForeground(GREEN);
        actionRow.add(status, BorderLayout.CENTER);
        actionRow.add(download, BorderLayout.EAST);

        bottom.add(saveRow);
        bottom.add(Box.createVerticalStrut(6));
        bottom.add(actionRow);
        root.add(bottom, BorderLayout.SOUTH);

        setContentPane(root);
        Chrome.decorateDialog(this, ContentType.label(initialType) + "下载 · Modrinth + CurseForge");
        setLocationRelativeTo(owner);

        Runnable doSearch = () -> {
            String kw = query.getText().trim();
            String type = typeOf(typeBox.getSelectedIndex());
            int mode = source.getSelectedIndex();
            status.setText("搜索中…");
            updateInfo();
            new Thread(() -> {
                ModSearch.Report rep = ModSearch.search(kw, versionId, loader, type, 20, cfg.cfApiKey);
                List<ModSearch.Hit> shown = new ArrayList<>();
                for (ModSearch.Hit h : rep.hits) {
                    if (mode == 1 && !"Modrinth".equals(h.source)) continue;
                    if (mode == 2 && !"CurseForge".equals(h.source)) continue;
                    shown.add(h);
                }
                SwingUtilities.invokeLater(() -> {
                    model.clear();
                    for (ModSearch.Hit h : shown) model.addElement(h);
                    if (listScroll != null) listScroll.setViewportView(shown.isEmpty() ? empty : list);
                    status.setText("共 " + shown.size() + " 个结果");
                    for (String n : rep.notes) cb.log(n);
                    if (rep.fellBack) {
                        cb.log("注意：" + versionId + " 下没有条目标注支持，已放宽版本过滤，装之前先确认它支持哪些版本");
                    }
                    if (shown.isEmpty()) cb.log("没有结果：换英文关键词，或把来源切到「全部来源」");
                    list.repaint();
                });
            }).start();
        };
        search.addActionListener(e -> doSearch.run());
        query.addActionListener(e -> doSearch.run());
        typeBox.addActionListener(e -> {
            updateInfo();
            model.clear();
            status.setText("已切换到 " + ContentType.label(typeOf(typeBox.getSelectedIndex())));
        });

        download.addActionListener(e -> {
            ModSearch.Hit h = list.getSelectedValue();
            if (h == null) {
                status.setText("先在列表里点一行");
                return;
            }
            String type = typeOf(typeBox.getSelectedIndex());
            if (!ContentType.MODPACK.equals(type) && (versionId == null || versionId.isEmpty())) {
                status.setText("先在左侧选一个游戏版本，再下载" + ContentType.label(type));
                return;
            }
            if (!ContentType.MODPACK.equals(type) && !installed && !saveElsewhere.isSelected()) {
                status.setText("这个版本还没下载：先下游戏本体，或勾「另存到其它文件夹」");
                return;
            }
            download.setEnabled(false);
            status.setText("准备下载…");
            new Thread(() -> downloadFlow(h, type, download, status)).start();
        });

        updateInfo();
        if (!installed && versionId != null && !versionId.isEmpty()
                && !ContentType.MODPACK.equals(typeOf(typeBox.getSelectedIndex()))) {
            saveElsewhere.setSelected(true);
            customDir.setEnabled(true);
            pick.setEnabled(true);
            updateInfo();
            status.setText("该版本还没下载：只能另存，请点「选择…」挑个目录");
        }
        setVisible(true);
    }

    private void updateInfo() {
        String type = typeOf(typeBox.getSelectedIndex());
        String where;
        if (ContentType.MODPACK.equals(type) || versionId == null || versionId.isEmpty()) {
            where = vm.root().resolve("downloads").toString();
        } else {
            if (saveElsewhere.isSelected())
                where = chosenDir != null ? chosenDir.toString() : "另存目录（还没选）";
            else
                where = versionDir(vm, versionId).resolve(ContentType.folder(type)).toString();
        }
        String ver = versionId == null || versionId.isEmpty() ? "未选版本（整合包自带版本信息）" : ("版本 " + versionId);
        info.setText(ver + (installed ? "" : "（未下载）") + " · 加载器 " + loader
                + (CurseForge.hasKey(cfg.cfApiKey) ? " · 两源已开启" : " · CurseForge 未配 key")
                + " · 落盘位置 " + where);
        saveElsewhere.setToolTipText("默认放 " + ContentType.folder(type) + " 文件夹，勾选可改到别处");
    }

    private void downloadFlow(ModSearch.Hit h, String type, JButton btn, JLabel st) {
        try {
            Path dir = targetDir(type);
            if (ContentType.MODPACK.equals(type)) {
                Path tmp = vm.root().resolve("downloads");
                Files.createDirectories(tmp);
                st.setText("正在下载整合包…");
                Path pack = ModSearch.download(h, versionId, loader, type, cfg.cfApiKey, tmp, cb::log);
                SwingUtilities.invokeLater(() -> {
                    btn.setEnabled(true);
                    st.setText("整合包已下载：" + pack.getFileName());
                    cb.onPackDownloaded(pack);
                    dispose();
                });
                return;
            }

            List<Modrinth.Dep> missing = ModSearch.missingDeps(h, versionId, loader, type, dir);
            if (!missing.isEmpty()) {
                StringBuilder sb = new StringBuilder("检测到 " + missing.size() + " 个必需前置还没装：\n");
                int i = 0;
                for (Modrinth.Dep d : missing) {
                    if (i++ >= 8) {
                        sb.append("…还有 ").append(missing.size() - 8).append(" 个\n");
                        break;
                    }
                    sb.append("· ").append(d.title == null || d.title.isEmpty() ? d.fileName : d.title)
                            .append("（").append(d.fileName).append("）\n");
                }
                sb.append("\n要把它们一起下载下来吗？\n选「否」只下载你刚才选的那一个。");
                final boolean[] yes = {false};
                final boolean[] answered = {false};
                try {
                    SwingUtilities.invokeAndWait(() -> {
                        yes[0] = Chrome.confirm(this, "缺少前置依赖", sb.toString(), "一起下载", "只下当前");
                        answered[0] = true;
                    });
                } catch (Exception ignored) {
                }
                if (answered[0] && yes[0]) {
                    int n = 0;
                    for (Modrinth.Dep d : missing) {
                        st.setText("下载前置 " + (++n) + "/" + missing.size() + "：" + d.fileName);
                        try {
                            Modrinth.downloadDep(d, dir, cb::log);
                        } catch (Exception ex) {
                            cb.log("[前置失败] " + d.fileName + "：" + ex.getMessage());
                        }
                    }
                } else {
                    cb.log("已跳过前置，只下当前这一个（缺前置时游戏可能报 NoClassDefFoundError）");
                }
            }

            st.setText("正在下载 " + h.title + " …");
            Path f = ModSearch.download(h, versionId, loader, type, cfg.cfApiKey, dir, cb::log);
            SwingUtilities.invokeLater(() -> {
                btn.setEnabled(true);
                st.setText("已保存 " + f.getFileName());
                cb.log("已下载 " + f.getFileName() + " → " + dir);
                cb.onContentChanged(type);
            });
        } catch (Exception ex) {
            cb.log("下载失败：" + ex.getMessage());
            SwingUtilities.invokeLater(() -> {
                btn.setEnabled(true);
                String why = ex.getClass().getSimpleName() + " · "
                        + (ex.getMessage() == null ? ex.toString() : ex.getMessage());
                st.setText("下载失败：" + why);
            });
        }
    }

    private Path targetDir(String type) throws java.io.IOException {
        if (saveElsewhere.isSelected()) {
            if (chosenDir == null)
                throw new java.io.IOException("已勾选另存，但还没选目录：点右边「选择…」挑一个文件夹");
            Files.createDirectories(chosenDir);
            return chosenDir;
        }
        if (!installed && !ContentType.MODPACK.equals(type))
            throw new java.io.IOException("这个版本还没下载：只能另存，请勾「另存到其它文件夹」并选目录");
        Path dir = vm.gameDir(versionId).resolve(ContentType.folder(type));
        Files.createDirectories(dir);
        return dir;
    }

    /** 已装好的版本列表（有 json + client jar 才算） */
    private java.util.List<String> installedVersionIds() {
        java.util.List<String> out = new java.util.ArrayList<>();
        Path dir = vm.versionsDir();
        if (!Files.isDirectory(dir)) return out;
        try (java.util.stream.Stream<Path> st = Files.list(dir)) {
            for (Path d : st.toArray(Path[]::new)) {
                String id = d.getFileName().toString();
                if (isInstalled(vm, id)) out.add(id);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 判断版本是否真的装好（json + 客户端 jar 都在） */
    private static boolean isInstalled(VersionManager vm, String id) {
        if (id == null || id.isEmpty()) return false;
        try {
            return Files.exists(vm.jsonPath(id)) && Files.exists(vm.clientJar(id));
        } catch (Exception e) {
            return false;
        }
    }

    /** 版本目录文本，不主动创建目录 */
    private static Path versionDir(VersionManager vm, String id) {
        if (vm.config().isolateVersions) return vm.versionsDir().resolve(id);
        return vm.root();
    }

    private static String typeOf(int idx) {
        switch (idx) {
            case 1: return ContentType.SHADER;
            case 2: return ContentType.PACK;
            case 3: return ContentType.MODPACK;
            default: return ContentType.MOD;
        }
    }

    private static int indexOfType(String type) {
        if (ContentType.SHADER.equals(type)) return 1;
        if (ContentType.PACK.equals(type)) return 2;
        if (ContentType.MODPACK.equals(type)) return 3;
        return 0;
    }

    private JButton flatBtn(String text) {
        JButton b = new JButton(text) {
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getModel().isRollover() ? CARD_HI : new Color(0x232C39));
                g2.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 8, 8));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setForeground(TEXT);
        b.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        return b;
    }

    private void darkCombo(JComboBox<?> c) {
        final Color bg = new Color(0x131A24);
        c.setBackground(bg);
        c.setForeground(TEXT);
        c.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        c.setOpaque(true);
        c.setUI(new javax.swing.plaf.basic.BasicComboBoxUI() {
            @Override
            public void paintCurrentValueBackground(java.awt.Graphics g, java.awt.Rectangle bb, boolean focus) {
                g.setColor(bg);
                g.fillRect(bb.x, bb.y, bb.width, bb.height);
            }

            @Override
            protected JButton createArrowButton() {
                JButton b = new JButton("\u25BE");
                b.setBackground(bg);
                b.setForeground(TEXT);
                b.setBorder(null);
                b.setFocusPainted(false);
                b.setOpaque(true);
                return b;
            }
        });
        c.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(javax.swing.JList<?> l, Object v, int i,
                                                          boolean sel, boolean focus) {
                JLabel lab = (JLabel) super.getListCellRendererComponent(l, v, i, sel, focus);
                lab.setOpaque(true);
                lab.setBackground(sel ? CARD_HI : bg);
                lab.setForeground(TEXT);
                lab.setBorder(new EmptyBorder(2, 8, 2, 8));
                return lab;
            }
        });
    }
}
