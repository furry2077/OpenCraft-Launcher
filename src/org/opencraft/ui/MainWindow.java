package org.opencraft.ui;

import org.opencraft.Config;
import org.opencraft.ConnectorSupport;
import org.opencraft.ContentType;
import org.opencraft.Downloader;
import org.opencraft.FabricSupport;
import org.opencraft.JavaLocator;
import org.opencraft.CurseForge;
import org.opencraft.Icons;
import org.opencraft.NetProbe;
import org.opencraft.Updater;
import org.opencraft.LaunchBuilder;
import org.opencraft.LoaderInstaller;
import org.opencraft.LoaderVersions;
import org.opencraft.QuiltSupport;
import org.opencraft.ModManager;
import org.opencraft.ModpackImporter;
import org.opencraft.ModSearch;
import org.opencraft.MsAuth;
import org.opencraft.Modrinth;
import org.opencraft.ServerManager;
import org.opencraft.SpeedProfile;
import org.opencraft.VersionKind;
import org.opencraft.VersionManager;
import org.opencraft.VersionSettings;
import org.opencraft.Wallpaper;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.ImageIcon;
import javax.swing.JFrame;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JSlider;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.BasicStroke;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.function.IntConsumer;
import java.awt.event.MouseAdapter;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** 主窗口：PCL 风格三段布局 + 动态背景。 */
public final class MainWindow extends JFrame {

    private static final Color BG_TOP = new Color(0x0B0F14);
    private static final Color BG_BOTTOM = new Color(0x17202C);
    private static final Color CARD = new Color(0x1A212B);
    private static final Color CARD_HI = new Color(0x222B38);
    private static final Color TEXT = new Color(0xE6ECF3);
    private static final Color TEXT_DIM = new Color(0x8A97A8);
    private static final Color ACCENT = new Color(0x4F9DFF);
    private static final Color GREEN = new Color(0x5FD3A0);

    private final Config cfg;
    private final VersionManager vm;

    private final DefaultListModel<String> versionModel = new DefaultListModel<>();
    private final JList<String> versionList = new JList<>(versionModel);
    /** 版本分类筛选：全部 / 正式版 / 预览版 / 远古版 / 愚人节版 */
    private final javax.swing.JComboBox<String> versionFilter = new javax.swing.JComboBox<>(new String[]{
            "全部版本", VersionKind.RELEASE, VersionKind.SNAPSHOT, VersionKind.OLD, VersionKind.APRIL});
    private final java.util.List<String[]> allVersions = new java.util.ArrayList<>();
    private final java.util.List<String> installedIds = new java.util.ArrayList<>();
    private final DefaultListModel<ModManager.ModFile> modModel = new DefaultListModel<>();
    private final JList<ModManager.ModFile> modList = new JList<>(modModel);

    private JTextField javaField;
    private JTextField cfField;
    private JTextField msField;
    private JTextField vMemField;
    private JTextField vJvmField;
    private final JLabel vVersionInfo = new JLabel("未选择版本");
    private final JLabel vDefaults = new JLabel(" ");
    private boolean currentInstalled;
    private final JLabel msAccount = new JLabel();
    private JScrollPane versionScroll;
    private JScrollPane modScroll;
    private final EmptyLabel versionEmpty = new EmptyLabel("列表为空 · 点「刷新」或换下载源重试");
    private final EmptyLabel modEmpty = new EmptyLabel("这里还没有模组 · 选个版本或点下面导入");

    private final JTextArea logArea = new JTextArea();
    private final JLabel statusLabel = new JLabel("就绪");
    private final JLabel versionTitle = new JLabel("未选择版本");
    private final JLabel versionSub = new JLabel(" ");
    private final JProgressBar bar = new JProgressBar(0, 100);
    private javax.swing.Timer dlWatch;
    private final GlowButton launchBtn = new GlowButton("启动游戏");
    private final JLabel playerLabel = new JLabel();

    private String currentVersion;
    private boolean busy;

    private JTextField updateUrlField;
    private JCheckBox autoUpdateChk;
    private JLabel buildLabel;

    // ---- 窗口与后台下载 ----
    private JComboBox<String> closeBox;
    private JCheckBox silentChk, autoTuneChk;
    private JComboBox<String> dlModeBox;
    private JSpinner chunkSpin, lineSpin;
    private JLabel netInfoLabel;
    private volatile boolean silentBusy;

    // ----「显示」页控件 ----
    private BgPanel bgPanel;
    private JCheckBox glassChk;
    private JSlider sGlassBlur, sGlassTint, sGlassRound, sGlassSheen, sGlassWave,
            sGlassSpeed, sGlassZoom, sGlassHover, sGlassSmooth;
    private JSlider sWpDim, sWpBlur, sWpFps, sWpSpeed;
    private JComboBox<String> wModeBox, wFitBox;
    private JLabel wPathLabel, wNoteLabel;
    private JTextField displayW, displayH;
    private JCheckBox displayFs;
    private JComboBox<String> displayLangBox;
    private JLabel wallpaperState;

    public MainWindow(Config cfg) {
        this.cfg = cfg;
        this.vm = new VersionManager(cfg);
        applyTabTheme();
        styleEmpty(versionEmpty);
        styleEmpty(modEmpty);
        try {
            Files.createDirectories(cfg.rootPath());
        } catch (Exception ignored) {
        }

        setTitle("OpenCraft Launcher");
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                requestClose();
            }
        });
        setSize(1120, 720);
        setMinimumSize(new Dimension(940, 580));
        try {
            java.util.List<java.awt.Image> icons = Icons.appIconSet();
            if (!icons.isEmpty()) setIconImages(icons);
        } catch (Exception ignored) {
        }
        setLocationRelativeTo(null);

        BgPanel root = new BgPanel();
        bgPanel = root;
        root.setLayout(new BorderLayout());
        root.setBorder(new EmptyBorder(14, 14, 10, 14));
        root.add(buildSidebar(), BorderLayout.WEST);
        root.add(buildCenter(), BorderLayout.CENTER);
        root.add(buildRight(), BorderLayout.EAST);
        root.add(buildStatus(), BorderLayout.SOUTH);
        setContentPane(root);
        Chrome.decorateFrame(this, "OpenCraft Launcher · v1.18");
        Glass.setBackdropSource(root);
        applyGlassOpts();
        SwingUtilities.invokeLater(root::reload);

        installVersionContextMenu();
        installPackDropTarget();
        if (cfg.autoUpdate) {
            SwingUtilities.invokeLater(this::checkUpdateAsync);
        }
        if (cfg.autoTune) {
            new Thread(this::runAutoTune, "auto-tune").start();
        }

        versionList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            String sel = versionList.getSelectedValue();
            if (sel != null && !sel.isEmpty()) onVersionSelected(clean(sel));
        });
        launchBtn.addActionListener(e -> onLaunch());
        playerLabel.setText("离线：" + cfg.playerName);

        refreshVersions(false);
        if (cfg.javaPath == null || cfg.javaPath.trim().isEmpty()) {
            SwingUtilities.invokeLater(() -> detectJava(true));
        }
        if (!cfg.lastVersion.isEmpty()) {
            SwingUtilities.invokeLater(() -> onVersionSelected(cfg.lastVersion));
        }
    }

    private static String clean(String s) {
        int i = s.indexOf(' ');
        return i > 0 ? s.substring(0, i) : s;
    }

    // ---------------- 左侧 ----------------

    private JComponentBox buildSidebar() {
        JPanel side = new JPanel();
        side.setOpaque(false);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(250, 10));
        side.setBorder(new EmptyBorder(0, 0, 0, 12));

        JPanel brand = new JPanel(new BorderLayout());
        brand.setOpaque(false);
        JLabel logo = new JLabel("OpenCraft");
        logo.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 22));
        logo.setForeground(TEXT);
        JLabel tag = new JLabel("轻量 · 开源 · 模组友好");
        tag.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        tag.setForeground(TEXT_DIM);
        JPanel bx = new JPanel();
        bx.setOpaque(false);
        bx.setLayout(new BoxLayout(bx, BoxLayout.Y_AXIS));
        bx.add(logo);
        bx.add(Box.createVerticalStrut(2));
        bx.add(tag);
        brand.add(bx, BorderLayout.WEST);
        brand.setBorder(new EmptyBorder(6, 8, 14, 0));
        side.add(brand);

        JLabel listTitle = new JLabel("游戏版本");
        listTitle.setForeground(TEXT_DIM);
        listTitle.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        listTitle.setBorder(new EmptyBorder(0, 10, 6, 0));
        side.add(listTitle);

        JPanel filterRow = new JPanel(new BorderLayout());
        filterRow.setOpaque(false);
        filterRow.setBorder(new EmptyBorder(0, 8, 8, 8));
        filterRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        darkCombo(versionFilter);
        versionFilter.setPreferredSize(new Dimension(150, 28));
        versionFilter.setMaximumSize(new Dimension(500, 28));
        versionFilter.setFocusable(false);
        versionFilter.addActionListener(e -> rebuildVersionList());
        filterRow.add(versionFilter, BorderLayout.CENTER);
        side.add(filterRow);

        versionList.setOpaque(false);
        versionList.setForeground(TEXT);
        versionList.setSelectionBackground(new Color(0x2C3A4E));
        versionList.setSelectionForeground(Color.WHITE);
        versionList.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        versionList.setFixedCellHeight(48);
        versionList.setCellRenderer(new DarkRenderer());
        JScrollPane sp = new JScrollPane(versionList);
        sp.setBorder(BorderFactory.createEmptyBorder());
        Glass.styleScroll(sp);
        sp.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        versionScroll = sp;
        sp.setViewportView(versionEmpty);
        side.add(sp);

        JPanel btns = new JPanel(new GridLayout(1, 2, 6, 0));
        btns.setOpaque(false);
        btns.setBorder(new EmptyBorder(8, 4, 0, 4));
        JButton refresh = flatBtn("刷新");
        refresh.addActionListener(e -> refreshVersions(true));
        JButton install = flatBtn("安装版本");
        install.addActionListener(e -> showInstallDialog());
        btns.add(refresh);
        btns.add(install);
        side.add(btns);

        side.add(Box.createVerticalGlue());

        JPanel player = new JPanel(new BorderLayout());
        player.setOpaque(false);
        player.setBorder(new EmptyBorder(8, 8, 4, 4));
        playerLabel.setForeground(TEXT_DIM);
        playerLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        player.add(playerLabel, BorderLayout.WEST);
        side.add(player);
        return new JComponentBox(side);
    }

    // ---------------- 中间 ----------------

    private JComponentBox buildCenter() {
        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(4, 4, 8, 12));

        JPanel hero = card();
        hero.setLayout(new BorderLayout());
        hero.setBorder(new EmptyBorder(26, 28, 22, 28));

        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        versionTitle.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 30));
        versionTitle.setForeground(TEXT);
        versionSub.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        versionSub.setForeground(TEXT_DIM);
        head.add(versionTitle);
        head.add(Box.createVerticalStrut(6));
        head.add(versionSub);
        hero.add(head, BorderLayout.NORTH);

        JPanel mid = new JPanel(new BorderLayout());
        mid.setOpaque(false);
        JPanel btnWrap = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 10));
        btnWrap.setOpaque(false);
        btnWrap.add(launchBtn);
        mid.add(btnWrap, BorderLayout.CENTER);
        hero.add(mid, BorderLayout.CENTER);

        JPanel foot = new JPanel();
        foot.setOpaque(false);
        foot.setLayout(new BoxLayout(foot, BoxLayout.Y_AXIS));
        bar.setStringPainted(false);
        bar.setBorderPainted(false);
        bar.setBackground(new Color(0x121821));
        bar.setForeground(ACCENT);
        bar.setPreferredSize(new Dimension(10, 6));
        bar.setVisible(false);
        foot.add(bar);
        foot.add(Box.createVerticalStrut(8));
        JLabel hint = new JLabel("Fabric / 模组 / 版本隔离 已内置；任何异常请先切「核选项」");
        hint.setForeground(TEXT_DIM);
        hint.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        foot.add(hint);
        hero.add(foot, BorderLayout.SOUTH);

        center.add(hero, BorderLayout.NORTH);

        JPanel logCard = card();
        logCard.setLayout(new BorderLayout());
        logCard.setBorder(new EmptyBorder(10, 14, 12, 14));
        JLabel lt = new JLabel("运行日志");
        lt.setForeground(TEXT_DIM);
        lt.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        lt.setBorder(new EmptyBorder(0, 0, 6, 0));
        logCard.add(lt, BorderLayout.NORTH);

        logArea.setEditable(false);
        logArea.setOpaque(false);
        logArea.setForeground(new Color(0xC7D3E1));
        logArea.setFont(logFont());
        logArea.setLineWrap(true);
        JScrollPane lsp = new JScrollPane(logArea);
        lsp.setBorder(BorderFactory.createEmptyBorder());
        lsp.setOpaque(false);
        lsp.getViewport().setOpaque(false);
        logCard.add(lsp, BorderLayout.CENTER);

        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.setBorder(new EmptyBorder(10, 0, 0, 0));
        wrap.add(logCard, BorderLayout.CENTER);
        center.add(wrap, BorderLayout.CENTER);
        return new JComponentBox(center);
    }

    // ---------------- 右侧 ----------------

    private JComponentBox buildRight() {
        JPanel right = new JPanel(new BorderLayout());
        right.setOpaque(false);
        right.setPreferredSize(new Dimension(362, 10));

        JPanel cardWrap = card();
        cardWrap.setLayout(new BorderLayout());
        cardWrap.setBorder(new EmptyBorder(8, 8, 8, 8));
        cardWrap.add(buildTabsPanel(), BorderLayout.CENTER);
        right.add(cardWrap, BorderLayout.CENTER);
        return new JComponentBox(right);
    }

    /** 右侧四个页签：自绘的玻璃胶囊头 + CardLayout，不再用系统那套方框页签。 */
    private JPanel buildTabsPanel() {
        JPanel area = new JPanel(new BorderLayout());
        area.setOpaque(false);
        JPanel head = new JPanel(new GridLayout(1, 4, 5, 0));
        head.setOpaque(false);
        head.setBorder(new EmptyBorder(0, 0, 8, 0));

        final java.awt.CardLayout cards = new java.awt.CardLayout();
        final JPanel stack = new JPanel(cards);
        stack.setOpaque(false);

        String[] titles = {"模组", "服务端", "整合包", "设置"};
        javax.swing.JComponent[] pages = {buildModsPanel(), buildServerPanel(), buildModpackPanel(), buildSettingsWrapper()};
        final JButton[] btns = new JButton[titles.length];
        for (int i = 0; i < titles.length; i++) {
            final int idx = i;
            JButton b = flatBtn(titles[i]);
            b.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
            b.setPreferredSize(new Dimension(10, 30));
            b.addActionListener(e -> {
                cards.show(stack, titles[idx]);
                for (int k = 0; k < btns.length; k++) {
                    btns[k].setForeground(k == idx ? new Color(0x7C, 0xC0, 0xFF) : TEXT_DIM);
                }
            });
            btns[i] = b;
            head.add(b);
            stack.add(pages[i], titles[i]);
        }
        btns[0].setForeground(new Color(0x7C, 0xC0, 0xFF));
        for (int k = 1; k < btns.length; k++) btns[k].setForeground(TEXT_DIM);

        area.add(head, BorderLayout.NORTH);
        area.add(stack, BorderLayout.CENTER);
        return area;
    }

    private JPanel buildModsPanel() {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(8, 4, 4, 4));

        modList.setOpaque(false);
        modList.setForeground(TEXT);
        modList.setSelectionBackground(new Color(0x2C3A4E));
        modList.setSelectionForeground(Color.WHITE);
        modList.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        modList.setFixedCellHeight(30);
        modList.setCellRenderer(new DarkRenderer());
        JScrollPane sp = new JScrollPane(modList);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        modScroll = sp;
        sp.setViewportView(modEmpty);
        p.add(sp, BorderLayout.CENTER);

        JPanel row1 = new JPanel(new GridLayout(1, 2, 6, 6));
        row1.setOpaque(false);
        row1.setBorder(new EmptyBorder(8, 0, 0, 0));
        JButton toggle = flatBtn("启用 / 禁用");
        toggle.addActionListener(e -> onToggleMod());
        JButton del = flatBtn("删除");
        del.addActionListener(e -> onDeleteMod());
        row1.add(toggle);
        row1.add(del);

        JPanel row2 = new JPanel(new GridLayout(1, 2, 6, 6));
        row2.setOpaque(false);
        row2.setBorder(new EmptyBorder(6, 0, 0, 0));
        JButton imp = flatBtn("导入本地 jar");
        imp.addActionListener(e -> onImportMod());
        JButton dl = flatBtn("下载模组");
        dl.addActionListener(e -> showContentDialog(ContentType.MOD));
        JButton sh = flatBtn("光影 / 资源包");
        sh.addActionListener(e -> showContentDialog(ContentType.SHADER));
        row2.setLayout(new GridLayout(1, 3, 4, 0));
        row2.add(imp);
        row2.add(dl);
        row2.add(sh);

        JPanel bottom = new JPanel();
        bottom.setOpaque(false);
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        bottom.add(row1);
        bottom.add(row2);
        p.add(bottom, BorderLayout.SOUTH);
        refreshMods();
        return p;
    }

    private JPanel buildSettingsPanel() {
        JPanel p = new ScrollPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(10, 6, 6, 6));

        // ---------------- ① 运行环境 ----------------
        p.add(left(section("① 运行环境", "给游戏分多少内存、用哪个 Java 跑")));
        p.add(Box.createVerticalStrut(4));

        JSpinner mem = new JSpinner(new SpinnerNumberModel(cfg.memoryMb, 512, 32768, 256));
        darkSpinner(mem);
        p.add(row("内存 (MB)", mem));

        javaField = new JTextField(cfg.javaPath);
        dark(javaField);
        javaField.setToolTipText("留空则启动时自动寻找；找不到会自动下载所需版本");
        JButton browse = flatBtn("浏览");
        browse.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setFileSelectionMode(JFileChooser.FILES_ONLY);
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                javaField.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });
        JButton detect = flatBtn("自动检测");
        detect.setForeground(GREEN);
        detect.addActionListener(e -> detectJava(false));
        JPanel javaBtns = new JPanel(new GridLayout(2, 1, 0, 4));
        javaBtns.setOpaque(false);
        javaBtns.add(detect);
        javaBtns.add(browse);
        JPanel javaRow = new JPanel(new BorderLayout(6, 0));
        javaRow.setOpaque(false);
        javaRow.add(javaField, BorderLayout.CENTER);
        javaRow.add(javaBtns, BorderLayout.EAST);
        p.add(row("Java 路径", javaRow));

        cfField = new JTextField(cfg.cfApiKey);
        dark(cfField);
        cfField.setToolTipText("console.curseforge.com 免费申请；留空则只用 Modrinth");
        p.add(row("CurseForge Key", cfField));

        // ---------------- ② 账号与服务 ----------------
        p.add(Box.createVerticalStrut(18));
        p.add(left(section("② 账号与服务", "微软登录、离线用户名、模组站点的 Key")));
        p.add(Box.createVerticalStrut(4));

        JTextField player = new JTextField(cfg.playerName);
        dark(player);
        p.add(row("离线用户名", player));

        msField = new JTextField(cfg.msClientId);
        dark(msField);
        msField.setToolTipText("portal.azure.com「应用注册」里复制「应用程序(客户端) ID」，只需 ID，不要 secret");
        p.add(row("微软 Client ID", msField));

        JPanel msBtns = new JPanel(new GridLayout(1, 3, 4, 0));
        msBtns.setOpaque(false);
        JButton msApply = flatBtn("去申请");
        JButton msLogin = flatBtn("微软登录");
        msLogin.setForeground(GREEN);
        JButton msOut = flatBtn("退出登录");
        msBtns.add(msApply);
        msBtns.add(msLogin);
        msBtns.add(msOut);
        p.add(msBtns);

        msAccount.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        msAccount.setForeground(TEXT_DIM);
        updateMsAccountLabel();
        p.add(left(msAccount));

        msApply.addActionListener(e -> openUrl("https://portal.azure.com/#view/Microsoft_AAD_IAM/ActiveDirectoryMenuBlade/~/RegisteredApps"));
        msLogin.addActionListener(e -> doMsLogin());
        msOut.addActionListener(e -> {
            cfg.msAccessToken = "";
            cfg.msRefreshToken = "";
            cfg.msUuid = "";
            cfg.msName = "";
            cfg.save();
            updateMsAccountLabel();
            appendLog("已退出微软账号，回到离线账号 " + cfg.playerName);
            setStatus("已退出微软账号");
        });

        // ---------------- ③ 游戏与版本 ----------------
        p.add(Box.createVerticalStrut(18));
        p.add(left(section("③ 游戏与版本", "下载源、性能模式、版本隔离、附加 JVM 参数")));
        p.add(Box.createVerticalStrut(4));

        JComboBox<String> source = new JComboBox<>(new String[]{"BMCLAPI 镜像（推荐国内）", "官方源"});
        source.setSelectedIndex("bmclapi".equals(cfg.source) ? 0 : 1);
        darkCombo(source);
        p.add(row("下载源", source));

        JComboBox<String> speed = new JComboBox<>(new String[]{"兼容（推荐）", "极速", "核选项（最大模组兼容）"});
        speed.setSelectedIndex(modeIndex(cfg.speedMode));
        darkCombo(speed);
        p.add(row("性能模式", speed));

        JLabel desc = new JLabel("<html><body style='width:250px;color:#8A97A8'>" + SpeedProfile.describe(cfg.speedMode) + "</body></html>");
        desc.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(desc);

        p.add(Box.createVerticalStrut(6));
        JCheckBox iso = new JCheckBox("版本隔离（每个版本独立 mods / 存档）");
        Glass.styleCheck(iso);
        iso.setOpaque(false);
        iso.setForeground(TEXT);
        iso.setSelected(cfg.isolateVersions);
        iso.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        p.add(left(iso));

        JTextField extra = new JTextField(cfg.extraJvm);
        dark(extra);
        p.add(row("附加 JVM 参数", extra));

        // 分辨率 / 全屏 / 语言等纯显示项已经移到设置里的「显示」页
        JLabel dispHint = new JLabel("<html><body style='width:250px;color:#8A97A8'>"
                + "窗口分辨率、全屏、语言、液态玻璃、动态壁纸都在上面的「显示」页里改。</body></html>");
        dispHint.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(dispHint);

        p.add(Box.createVerticalStrut(18));
        p.add(left(section("④ 更新与下载", "推送地址、静默下载、分块 / 多线程、网络体检")));
        p.add(Box.createVerticalStrut(4));

        updateUrlField = new JTextField(cfg.updateUrl);
        dark(updateUrlField);
        updateUrlField.setToolTipText("推送站点地址，例如 https://updates.example.com（静态站点根目录，留空则关闭云端更新）");
        p.add(row("推送地址", updateUrlField));

        autoUpdateChk = new JCheckBox("启动时自动检查新版本");
        Glass.styleCheck(autoUpdateChk);
        autoUpdateChk.setOpaque(false);
        autoUpdateChk.setForeground(TEXT);
        autoUpdateChk.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        autoUpdateChk.setSelected(cfg.autoUpdate);
        p.add(left(autoUpdateChk));

        buildLabel = new JLabel();
        buildLabel.setForeground(TEXT_DIM);
        buildLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        refreshBuildLabel();
        p.add(left(buildLabel));

        JButton checkNow = flatBtn("立即检查更新");
        checkNow.setForeground(GREEN);
        checkNow.addActionListener(e -> {
            cfg.updateUrl = updateUrlField.getText().trim().isEmpty() ? Updater.DEFAULT_URL : updateUrlField.getText().trim();
            cfg.autoUpdate = autoUpdateChk.isSelected();
            cfg.save();
            checkUpdateAsync();
        });
        p.add(left(checkNow));

        JButton cancelDl = flatBtn("取消当前下载（保留进度）");
        cancelDl.addActionListener(e -> {
            Updater.cancelActive();
            appendLog("已请求取消下载：已下的部分会保留，下次接着下");
            setStatus("已取消下载，进度已保留");
        });
        p.add(left(cancelDl));

        silentChk = new JCheckBox("静默下载：游戏退出后在后台自动下载更新");
        Glass.styleCheck(silentChk);
        silentChk.setOpaque(false);
        silentChk.setForeground(TEXT);
        silentChk.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        silentChk.setSelected(cfg.silentDownload);
        p.add(left(silentChk));

        autoTuneChk = new JCheckBox("自动优化：每次启动检测网卡与性能，自动选下载参数");
        Glass.styleCheck(autoTuneChk);
        autoTuneChk.setOpaque(false);
        autoTuneChk.setForeground(TEXT);
        autoTuneChk.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        autoTuneChk.setSelected(cfg.autoTune);
        p.add(left(autoTuneChk));

        dlModeBox = new JComboBox<>(new String[]{"分块下载（每 N MB 一块，顺序下）", "多线程下载（N 条线并行）"});
        dlModeBox.setSelectedIndex("parallel".equalsIgnoreCase(cfg.downloadMode) ? 1 : 0);
        darkCombo(dlModeBox);
        dlModeBox.setToolTipText("两种只能选一种：分块靠块大小控制节奏，多线程靠线数抢带宽");
        p.add(row("下载方式", dlModeBox));

        chunkSpin = new JSpinner(new SpinnerNumberModel(Math.max(1, Math.min(64, cfg.chunkMb)), 1, 64, 1));
        darkSpinner(chunkSpin);
        p.add(row("每块大小 (MB)", chunkSpin));

        lineSpin = new JSpinner(new SpinnerNumberModel(Math.max(1, Math.min(16, cfg.parallelLines)), 1, 16, 1));
        darkSpinner(lineSpin);
        p.add(row("并行线数", lineSpin));

        final Runnable syncDl = () -> {
            boolean chunk = dlModeBox.getSelectedIndex() == 0;
            chunkSpin.setEnabled(chunk);
            lineSpin.setEnabled(!chunk);
        };
        dlModeBox.addActionListener(e -> syncDl.run());
        syncDl.run();

        netInfoLabel = new JLabel();
        netInfoLabel.setForeground(TEXT_DIM);
        netInfoLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        netInfoLabel.setText(autoTuneText());
        p.add(left(netInfoLabel));

        JButton reProbe = flatBtn("重新检测（网卡 / 性能）");
        reProbe.setForeground(GREEN);
        reProbe.addActionListener(e -> new Thread(this::runAutoTune, "auto-tune-manual").start());
        p.add(left(reProbe));

        // ---------------- ⑤ 窗口与托盘 ----------------
        p.add(Box.createVerticalStrut(18));
        p.add(left(section("⑤ 窗口与托盘", "点右上角那个叉的时候怎么处理")));
        p.add(Box.createVerticalStrut(4));

        closeBox = new JComboBox<>(new String[]{"每次关闭都问我", "直接彻底关闭", "隐藏到小托盘"});
        closeBox.setSelectedIndex(closeIndexOf(cfg.closeAction));
        darkCombo(closeBox);
        closeBox.setToolTipText("点右上角那个叉的时候怎么办；选后两项就不再弹窗询问");
        p.add(row("点关闭按钮时", closeBox));

        // ---------------- ⑥ 本版本高级 ----------------
        p.add(Box.createVerticalStrut(18));
        p.add(left(section("⑥ 本版本高级", "只作用于当前选中的版本，留空就跟随上面")));
        p.add(Box.createVerticalStrut(2));
        vVersionInfo.setForeground(TEXT_DIM);
        vVersionInfo.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(vVersionInfo));
        p.add(Box.createVerticalStrut(4));

        vMemField = new JTextField();
        dark(vMemField);
        vMemField.setToolTipText("留空 = 用上面的全局内存；只填这里就只影响当前版本");
        p.add(row("本版内存 (MB)", vMemField));

        vJvmField = new JTextField();
        dark(vJvmField);
        vJvmField.setToolTipText("留空 = 用上面的全局附加参数；多个用空格分隔，如 -XX:+UseZGC -Xss2m");
        p.add(row("本版 JVM 参数", vJvmField));

        vDefaults.setForeground(TEXT_DIM);
        vDefaults.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 10));
        p.add(left(vDefaults));

        JButton saveV = flatBtn("保存本版本设置");
        saveV.setForeground(GREEN);
        saveV.addActionListener(e -> saveVersionSettings());
        p.add(left(saveV));

        JPanel actions = new JPanel(new GridLayout(1, 2, 6, 0));
        actions.setOpaque(false);
        actions.setBorder(new EmptyBorder(10, 0, 6, 0));
        JButton save = flatBtn("保存设置");
        JButton open = flatBtn("打开游戏目录");
        save.addActionListener(e -> {
            cfg.memoryMb = (Integer) mem.getValue();
            cfg.javaPath = javaField.getText().trim();
            cfg.source = source.getSelectedIndex() == 0 ? "bmclapi" : "official";
            cfg.speedMode = modeOf(speed.getSelectedIndex());
            cfg.isolateVersions = iso.isSelected();
            cfg.playerName = player.getText().trim().isEmpty() ? "Player" : player.getText().trim();
            cfg.extraJvm = extra.getText().trim();
            cfg.language = langCodeOf(displayLangBox == null ? 0 : displayLangBox.getSelectedIndex());
            if (updateUrlField != null) {
                cfg.updateUrl = updateUrlField.getText().trim().isEmpty() ? Updater.DEFAULT_URL : updateUrlField.getText().trim();
            }
            if (autoUpdateChk != null) cfg.autoUpdate = autoUpdateChk.isSelected();
            if (closeBox != null) cfg.closeAction = closeActionOf(closeBox.getSelectedIndex());
            if (silentChk != null) cfg.silentDownload = silentChk.isSelected();
            if (autoTuneChk != null) cfg.autoTune = autoTuneChk.isSelected();
            if (dlModeBox != null) cfg.downloadMode = dlModeBox.getSelectedIndex() == 1 ? "parallel" : "chunk";
            if (chunkSpin != null) cfg.chunkMb = (Integer) chunkSpin.getValue();
            if (lineSpin != null) cfg.parallelLines = (Integer) lineSpin.getValue();
            cfg.cfApiKey = cfField == null ? "" : cfField.getText().trim();
            cfg.msClientId = msField == null ? "" : msField.getText().trim();
            cfg.save();
            playerLabel.setText("离线：" + cfg.playerName);
            desc.setText("<html><body style='width:250px;color:#8A97A8'>" + SpeedProfile.describe(cfg.speedMode) + "</body></html>");
            appendLog("设置已保存（" + cfg.speedMode + "）");
            setStatus("设置已保存");
        });
        open.addActionListener(e -> {
            if (currentVersion != null) openDir(vm.gameDir(currentVersion));
        });
        actions.add(save);
        actions.add(open);
        p.add(actions);

        JButton nuclear = flatBtn("核选项：一键最大兼容");
        nuclear.setForeground(GREEN);
        nuclear.addActionListener(e -> {
            speed.setSelectedIndex(2);
            cfg.speedMode = "NUCLEAR";
            cfg.save();
            desc.setText("<html><body style='width:250px;color:#8A97A8'>" + SpeedProfile.describe(cfg.speedMode) + "</body></html>");
            appendLog("已切到核选项：关闭全部非常规优化，最大模组兼容");
            setStatus("核选项已启用");
        });
        p.add(left(nuclear));
        p.add(Box.createVerticalStrut(10));
        p.add(buildLinkPanel());
        p.add(Box.createVerticalGlue());
        return p;
    }

    /** 设置页：常规 / 显示 两个子页，切换时淡入 + 上移，而不是“啪”地一下换掉。 */
    private JComponent buildSettingsWrapper() {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);

        JPanel seg = new JPanel(new GridLayout(1, 2, 8, 0));
        seg.setOpaque(false);
        seg.setBorder(new EmptyBorder(8, 6, 6, 6));
        final JButton general = flatBtn("常规");
        final JButton display = flatBtn("显示");
        seg.add(general);
        seg.add(display);
        wrap.add(seg, BorderLayout.NORTH);

        final java.awt.CardLayout cards = new java.awt.CardLayout();
        JPanel stack = new JPanel(cards);
        stack.setOpaque(false);

        Glass.Fade genPage = new Glass.Fade();
        genPage.setLayout(new BorderLayout());
        genPage.add(scrollWrap(buildSettingsPanel()), BorderLayout.CENTER);

        Glass.Fade dispPage = new Glass.Fade();
        dispPage.setLayout(new BorderLayout());
        dispPage.add(scrollWrap(buildDisplayPanel()), BorderLayout.CENTER);

        stack.add(genPage, "general");
        stack.add(dispPage, "display");
        wrap.add(stack, BorderLayout.CENTER);

        general.addActionListener(e -> {
            cards.show(stack, "general");
            genPage.play();
            markSeg(general, display, true);
        });
        display.addActionListener(e -> {
            cards.show(stack, "display");
            dispPage.play();
            markSeg(general, display, false);
        });
        markSeg(general, display, true);
        return wrap;
    }

    private void markSeg(JButton a, JButton b, boolean firstActive) {
        Color on = new Color(0x7C, 0xC0, 0xFF);
        Color off = new Color(0x8A, 0x97, 0xA8);
        a.setForeground(firstActive ? on : off);
        b.setForeground(firstActive ? off : on);
    }

    /** 「显示」页：液态玻璃 + 动态壁纸 + 原来的分辨率 / 全屏 / 语言。 */
    private JPanel buildDisplayPanel() {
        JPanel p = new ScrollPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(10, 6, 12, 6));

        // ---------------- 液态玻璃 ----------------
        p.add(left(section("液态玻璃")));
        JLabel gTip = new JLabel("<html><body style='width:248px;color:#8A97A8'>"
                + "卡片背后是磨砂后的真实背景，流光会缓慢爬过去。下面每根滑杆都能边拖边看效果。</body></html>");
        gTip.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(gTip));
        p.add(Box.createVerticalStrut(4));

        glassChk = new JCheckBox("开启液态玻璃");
        Glass.styleCheck(glassChk);
        glassChk.setOpaque(false);
        glassChk.setForeground(TEXT);
        glassChk.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        glassChk.setSelected(cfg.glassEnabled);
        glassChk.addActionListener(e -> {
            cfg.glassEnabled = glassChk.isSelected();
            Glass.opts.enabled = cfg.glassEnabled;
            applyLive();
        });
        p.add(left(glassChk));

        sGlassBlur = newGlassSlider(0, 40, cfg.glassBlur);
        p.add(sliderRow("背景模糊", sGlassBlur, v -> {
            cfg.glassBlur = v;
            Glass.opts.blur = v;
        }));

        sGlassTint = newGlassSlider(0, 80, cfg.glassTint);
        p.add(sliderRow("玻璃浓度", sGlassTint, v -> {
            cfg.glassTint = v;
            Glass.opts.tint = v;
        }));

        sGlassRound = newGlassSlider(6, 28, cfg.glassRound);
        p.add(sliderRow("圆角", sGlassRound, v -> {
            cfg.glassRound = v;
            Glass.opts.round = v;
        }));

        sGlassSheen = newGlassSlider(0, 100, cfg.glassSheen);
        p.add(sliderRow("流光强度", sGlassSheen, v -> {
            cfg.glassSheen = v;
            Glass.opts.sheen = v;
        }));

        sGlassWave = newGlassSlider(0, 100, cfg.glassWave);
        p.add(sliderRow("液态起伏", sGlassWave, v -> {
            cfg.glassWave = v;
            Glass.opts.wave = v;
        }));

        sGlassSpeed = newGlassSlider(0, 100, cfg.glassSpeed);
        p.add(sliderRow("流动速度", sGlassSpeed, v -> {
            cfg.glassSpeed = v;
            Glass.opts.speed = v;
        }));

        sGlassZoom = newGlassSlider(0, 20, cfg.glassZoom);
        p.add(sliderRow("内部放大（折射）", sGlassZoom, v -> {
            cfg.glassZoom = v;
            Glass.opts.zoom = v;
        }));

        sGlassHover = newGlassSlider(0, 20, cfg.glassHover);
        p.add(sliderRow("悬停放大", sGlassHover, v -> {
            cfg.glassHover = v;
            Glass.opts.hover = v;
        }));

        sGlassSmooth = newGlassSlider(0, 100, cfg.glassSmooth);
        p.add(sliderRow("动画灵动度", sGlassSmooth, v -> {
            cfg.glassSmooth = v;
            Glass.opts.smooth = v;
        }));

        // ---------------- 动态壁纸 ----------------
        p.add(Box.createVerticalStrut(12));
        p.add(left(section("动态壁纸")));
        JLabel wTip = new JLabel("<html><body style='width:248px;color:#8A97A8'>"
                + "可以直接选 MP4 / MOV，也可以选壁纸引擎下载下来的 .pkg 或整个壁纸文件夹，"
                + "会自动找出里面的 video.mp4。WE 的「场景」类要 WE 本体渲染，这里只能放视频或图片。</body></html>");
        wTip.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(wTip));
        p.add(Box.createVerticalStrut(4));

        wModeBox = new JComboBox<>(new String[]{"内置渐变（默认）", "动态壁纸"});
        darkCombo(wModeBox);
        wModeBox.setSelectedIndex("wallpaper".equals(cfg.wallpaperMode) ? 1 : 0);
        wModeBox.addActionListener(e -> {
            cfg.wallpaperMode = wModeBox.getSelectedIndex() == 1 ? "wallpaper" : "gradient";
            reloadWallpaper();
        });
        p.add(row("背景模式", wModeBox));

        JPanel wBtns = new JPanel(new GridLayout(2, 1, 0, 6));
        wBtns.setOpaque(false);
        JButton pick = flatBtn("选择壁纸文件 / 文件夹…");
        pick.setForeground(GREEN);
        pick.addActionListener(e -> chooseWallpaper());
        JButton clear = flatBtn("恢复内置渐变背景");
        clear.addActionListener(e -> {
            cfg.wallpaperPath = "";
            cfg.wallpaperMode = "gradient";
            if (wModeBox != null) wModeBox.setSelectedIndex(0);
            reloadWallpaper();
            cfg.save();
        });
        wBtns.add(pick);
        wBtns.add(clear);
        p.add(wBtns);
        p.add(Box.createVerticalStrut(4));

        wPathLabel = new JLabel(" ");
        wPathLabel.setForeground(TEXT_DIM);
        wPathLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(wPathLabel));

        wallpaperState = new JLabel(" ");
        wallpaperState.setForeground(TEXT_DIM);
        wallpaperState.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(wallpaperState));

        wNoteLabel = new JLabel(" ");
        wNoteLabel.setForeground(new Color(0xE0, 0xA8, 0x6A));
        wNoteLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(wNoteLabel));

        sWpDim = newGlassSlider(0, 100, cfg.wallpaperDim);
        p.add(sliderRow("压暗程度", sWpDim, v -> {
            cfg.wallpaperDim = v;
        }));

        sWpBlur = newGlassSlider(0, 30, cfg.wallpaperBlur);
        p.add(sliderRow("背景模糊", sWpBlur, v -> {
            cfg.wallpaperBlur = v;
        }));

        sWpFps = newGlassSlider(10, 60, cfg.wallpaperFps);
        p.add(sliderRow("帧率上限", sWpFps, v -> {
            cfg.wallpaperFps = v;
            if (bgPanel != null) bgPanel.tuneVideo();
        }));

        sWpSpeed = newGlassSlider(25, 200, cfg.wallpaperSpeed);
        p.add(sliderRow("播放速度 %", sWpSpeed, v -> {
            cfg.wallpaperSpeed = v;
            if (bgPanel != null) bgPanel.tuneVideo();
        }));

        wFitBox = new JComboBox<>(new String[]{"铺满裁切 (cover)", "完整显示 (contain)", "拉伸铺满 (stretch)"});
        darkCombo(wFitBox);
        wFitBox.setSelectedIndex("contain".equals(cfg.wallpaperFit) ? 1 : ("stretch".equals(cfg.wallpaperFit) ? 2 : 0));
        wFitBox.addActionListener(e -> applyLive());
        p.add(row("填充方式", wFitBox));

        // ---------------- 窗口与游戏显示 ----------------
        p.add(Box.createVerticalStrut(12));
        p.add(left(section("窗口与游戏显示")));

        displayW = new JTextField(String.valueOf(cfg.width));
        displayH = new JTextField(String.valueOf(cfg.height));
        dark(displayW);
        dark(displayH);
        displayW.setPreferredSize(new Dimension(70, 28));
        displayH.setPreferredSize(new Dimension(70, 28));
        JPanel resRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        resRow.setOpaque(false);
        JLabel times = new JLabel("×");
        times.setForeground(TEXT);
        resRow.add(displayW);
        resRow.add(times);
        resRow.add(displayH);
        p.add(row("窗口分辨率", resRow));

        displayFs = new JCheckBox("启动时全屏");
        Glass.styleCheck(displayFs);
        displayFs.setOpaque(false);
        displayFs.setForeground(TEXT);
        displayFs.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        displayFs.setSelected(cfg.fullscreen);
        p.add(left(displayFs));

        displayLangBox = new JComboBox<>(new String[]{
                "简体中文 (zh_cn)", "繁體中文 (zh_tw)", "English (en_us)", "日本語 (ja_jp)"});
        displayLangBox.setSelectedIndex(langIndexOf(cfg.language));
        darkCombo(displayLangBox);
        p.add(row("默认语言", displayLangBox));

        JPanel acts = new JPanel(new GridLayout(1, 2, 6, 0));
        acts.setOpaque(false);
        acts.setBorder(new EmptyBorder(12, 0, 4, 0));
        JButton save = flatBtn("保存显示设置");
        save.setForeground(GREEN);
        save.addActionListener(e -> {
            syncDisplayToCfg();
            cfg.save();
            appendLog("显示设置已保存：玻璃 " + (cfg.glassEnabled ? "开" : "关")
                    + " · 模糊 " + cfg.glassBlur + " · 壁纸 " + ("wallpaper".equals(cfg.wallpaperMode) ? "开" : "关"));
            setStatus("显示设置已保存");
        });
        JButton reset = flatBtn("恢复默认外观");
        reset.addActionListener(e -> {
            Glass.opts.resetDefaults();
            cfg.glassEnabled = true;
            cfg.glassBlur = Glass.opts.blur;
            cfg.glassTint = Glass.opts.tint;
            cfg.glassRound = Glass.opts.round;
            cfg.glassSheen = Glass.opts.sheen;
            cfg.glassWave = Glass.opts.wave;
            cfg.glassSpeed = Glass.opts.speed;
            cfg.glassZoom = Glass.opts.zoom;
            cfg.glassHover = Glass.opts.hover;
            cfg.glassSmooth = Glass.opts.smooth;
            refillDisplayWidgets();
            cfg.save();
            applyLive();
            setStatus("外观已恢复默认");
        });
        acts.add(save);
        acts.add(reset);
        p.add(acts);

        refreshWallpaperLabels();
        p.add(Box.createVerticalGlue());
        return p;
    }

    private JSlider newGlassSlider(int min, int max, int val) {
        return new Glass.Slider(min, max, Math.max(min, Math.min(max, val)));
    }

    private JPanel sliderRow(String label, JSlider s, IntConsumer onChange) {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(2, 0, 2, 0));
        JLabel l = new JLabel(label);
        l.setForeground(TEXT_DIM);
        l.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        JLabel v = new JLabel(String.valueOf(s.getValue()));
        v.setForeground(TEXT);
        v.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        v.setHorizontalAlignment(SwingConstants.RIGHT);
        v.setPreferredSize(new Dimension(36, 18));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(l, BorderLayout.WEST);
        top.add(v, BorderLayout.EAST);
        p.add(top, BorderLayout.NORTH);
        p.add(s, BorderLayout.CENTER);
        s.addChangeListener(e -> {
            v.setText(String.valueOf(s.getValue()));
            if (onChange != null) onChange.accept(s.getValue());
            applyLive();
        });
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        return p;
    }

    private JLabel section(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(TEXT);
        l.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        l.setBorder(new EmptyBorder(0, 0, 2, 0));
        return l;
    }

    /** 分类标题 + 一行灰色说明，设置页按类别分段用 */
    private JPanel section(String title, String sub) {
        JPanel box = new JPanel();
        box.setOpaque(false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setAlignmentX(LEFT_ALIGNMENT);
        box.setBorder(new EmptyBorder(0, 0, 4, 0));
        JLabel t = new JLabel(title);
        t.setForeground(TEXT);
        t.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        JLabel s = new JLabel(sub);
        s.setForeground(TEXT_DIM);
        s.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        s.setBorder(new EmptyBorder(1, 0, 0, 0));
        box.add(t);
        box.add(s);
        return box;
    }

    /** 玻璃参数从 cfg 灌进渲染层（启动时和恢复默认时用）。 */
    private void applyGlassOpts() {
        Glass.opts.enabled = cfg.glassEnabled;
        Glass.opts.blur = cfg.glassBlur;
        Glass.opts.tint = cfg.glassTint;
        Glass.opts.round = cfg.glassRound;
        Glass.opts.sheen = cfg.glassSheen;
        Glass.opts.wave = cfg.glassWave;
        Glass.opts.speed = cfg.glassSpeed;
        Glass.opts.zoom = cfg.glassZoom;
        Glass.opts.hover = cfg.glassHover;
        Glass.opts.smooth = cfg.glassSmooth;
    }

    /** 控件的值回填（恢复默认后刷新界面上的滑杆）。 */
    private void refillDisplayWidgets() {
        glassChk.setSelected(cfg.glassEnabled);
        sGlassBlur.setValue(cfg.glassBlur);
        sGlassTint.setValue(cfg.glassTint);
        sGlassRound.setValue(cfg.glassRound);
        sGlassSheen.setValue(cfg.glassSheen);
        sGlassWave.setValue(cfg.glassWave);
        sGlassSpeed.setValue(cfg.glassSpeed);
        sGlassZoom.setValue(cfg.glassZoom);
        sGlassHover.setValue(cfg.glassHover);
        sGlassSmooth.setValue(cfg.glassSmooth);
    }

    /** 保存（显示页的所有值 → cfg，再落盘）。 */
    private void syncDisplayToCfg() {
        if (sGlassBlur == null) return;
        cfg.glassEnabled = glassChk.isSelected();
        cfg.glassBlur = sGlassBlur.getValue();
        cfg.glassTint = sGlassTint.getValue();
        cfg.glassRound = sGlassRound.getValue();
        cfg.glassSheen = sGlassSheen.getValue();
        cfg.glassWave = sGlassWave.getValue();
        cfg.glassSpeed = sGlassSpeed.getValue();
        cfg.glassZoom = sGlassZoom.getValue();
        cfg.glassHover = sGlassHover.getValue();
        cfg.glassSmooth = sGlassSmooth.getValue();
        cfg.wallpaperDim = sWpDim.getValue();
        cfg.wallpaperBlur = sWpBlur.getValue();
        cfg.wallpaperFps = sWpFps.getValue();
        cfg.wallpaperSpeed = sWpSpeed.getValue();
        cfg.wallpaperFit = wFitBox.getSelectedIndex() == 1 ? "contain"
                : (wFitBox.getSelectedIndex() == 2 ? "stretch" : "cover");
        cfg.wallpaperMode = wModeBox.getSelectedIndex() == 1 ? "wallpaper" : "gradient";
        cfg.width = parsePositiveInt(displayW.getText(), cfg.width);
        cfg.height = parsePositiveInt(displayH.getText(), cfg.height);
        cfg.fullscreen = displayFs.isSelected();
        cfg.language = langCodeOf(displayLangBox.getSelectedIndex());
        applyGlassOpts();
    }

    /** 拖动滑杆时即时重画（不落盘，点保存才写文件）。 */
    private void applyLive() {
        if (bgPanel != null) bgPanel.onOptionsChanged();
        repaint();
    }

    private void chooseWallpaper() {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        fc.setFileFilter(new FileNameExtensionFilter(
                "视频 / 图片 / 壁纸引擎包 (mp4, mov, png, jpg, gif, pkg, zip)", "mp4", "mov", "m4v", "png", "jpg", "jpeg", "gif", "webp", "pkg", "zip"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        cfg.wallpaperPath = f.getAbsolutePath();
        cfg.wallpaperMode = "wallpaper";
        if (wModeBox != null) wModeBox.setSelectedIndex(1);
        reloadWallpaper();
        cfg.save();
    }

    /** 让背景面板按 cfg 重新加载壁纸。 */
    private void reloadWallpaper() {
        if (bgPanel == null) return;
        bgPanel.reload();
        refreshWallpaperLabels();
        applyLive();
    }

    private void refreshWallpaperLabels() {
        if (wPathLabel == null) return;
        String p = cfg.wallpaperPath == null ? "" : cfg.wallpaperPath.trim();
        wPathLabel.setText(p.isEmpty() ? "未选择壁纸文件" : "当前：" + p);
        if (bgPanel == null) return;
        String state = bgPanel.stateText();
        wallpaperState.setText(state);
        String note = bgPanel.noteText();
        wNoteLabel.setText(note == null || note.trim().isEmpty() ? " " : note);
    }


    private JScrollPane scrollWrap(javax.swing.JComponent view) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(BorderFactory.createEmptyBorder());
        Glass.styleScroll(sp);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.getVerticalScrollBar().setBlockIncrement(90);
        return sp;
    }

    /** 宽度跟随视口、高度按内容的面板，放进滚动容器里不会挤压控件。 */
    private static class ScrollPanel extends JPanel implements javax.swing.Scrollable {
        ScrollPanel() { super(); }
        public java.awt.Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return 18; }
        public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return 90; }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** 极简深色滚动条。 */
    private void updateMsAccountLabel() {
        if (msAccount == null) return;
        if (cfg.msAccessToken != null && !cfg.msAccessToken.isEmpty()) {
            msAccount.setForeground(GREEN);
            msAccount.setText("正版登录：" + cfg.msName);
        } else {
            msAccount.setForeground(TEXT_DIM);
            msAccount.setText("未登录 · 启动时用离线账号 " + cfg.playerName);
        }
    }

    private void openUrl(String url) {
        try {
            java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
        } catch (Exception ex) {
            appendLog("打不开浏览器：" + url);
        }
    }

    /** 设备码登录：先在后台拿 code，再弹窗让用户去浏览器输入。 */
    private void doMsLogin() {
        String cid = msField == null ? "" : msField.getText().trim();
        if (cid.isEmpty()) {
            setStatus("先在「微软 Client ID」里填你自己的 client id");
            appendLog("缺 Client ID：portal.azure.com → 应用注册 → 复制「应用程序(客户端) ID」");
            return;
        }
        if (!cid.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            setStatus("Client ID 格式不对（应为 8-4-4-4-12 的十六进制）");
            return;
        }
        cfg.msClientId = cid;
        cfg.save();
        setStatus("正在申请登录码 ...");
        new Thread(() -> {
            try {
                MsAuth.Device dev = MsAuth.start(cid);
                SwingUtilities.invokeLater(() -> showDeviceDialog(dev, cid));
            } catch (Exception ex) {
                appendLogAsync("[微软] " + ex.getMessage());
                SwingUtilities.invokeLater(() -> setStatus("微软登录失败"));
            }
        }).start();
    }

    private void showDeviceDialog(MsAuth.Device dev, String cid) {
        JDialog dlg = new JDialog(this, "微软账号登录", true);
        dlg.setSize(470, 340);
        dlg.setLocationRelativeTo(this);
        JPanel p = new JPanel();
        p.setBackground(CARD);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(16, 18, 16, 18));

        JLabel step1 = new JLabel("1. 打开 " + dev.verifyUrl + " ，输入下面的代码");
        step1.setForeground(TEXT);
        step1.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        p.add(left(step1));
        p.add(Box.createVerticalStrut(10));

        JLabel code = new JLabel(dev.userCode);
        code.setForeground(GREEN);
        code.setFont(new Font("Consolas", Font.BOLD, 30));
        p.add(left(code));
        p.add(Box.createVerticalStrut(10));

        JLabel tip = new JLabel("<html><body style='width:330px;color:#8A97A8'>"
                + "2. 用你的微软账号登录并同意；成功后本窗口自动关闭。<br>"
                + "密码只输在微软页面上，启动器拿不到也不需要。</body></html>");
        tip.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(tip));
        p.add(Box.createVerticalStrut(12));

        JPanel btns = new JPanel(new GridLayout(1, 3, 6, 0));
        btns.setOpaque(false);
        JButton open = flatBtn("打开浏览器");
        JButton copy = flatBtn("复制代码");
        JButton cancel = flatBtn("取消");
        btns.add(open);
        btns.add(copy);
        btns.add(cancel);
        p.add(btns);

        final boolean[] cancelled = {false};
        open.addActionListener(e -> openUrl(dev.verifyUrl));
        copy.addActionListener(e -> {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(dev.userCode), null);
            setStatus("登录码已复制");
        });
        cancel.addActionListener(e -> {
            cancelled[0] = true;
            dlg.dispose();
        });

        dlg.setContentPane(p);
        Chrome.decorateDialog(dlg, "微软账号登录");
        dlg.setLocationRelativeTo(this);

        new Thread(() -> {
            try {
                MsAuth.Account a = MsAuth.await(dev, cid, () -> cancelled[0], this::appendLogAsync);
                if (cancelled[0]) return;
                cfg.msAccessToken = a.accessToken;
                cfg.msUuid = a.uuid;
                cfg.msName = a.name;
                cfg.save();
                SwingUtilities.invokeLater(() -> {
                    updateMsAccountLabel();
                    playerLabel.setText("正版：" + a.name);
                    setStatus("微软登录成功：" + a.name);
                    dlg.dispose();
                });
            } catch (Exception ex) {
                if (cancelled[0]) return;
                appendLogAsync("[微软] " + ex.getMessage());
                SwingUtilities.invokeLater(() -> {
                    setStatus("微软登录失败");
                    dlg.dispose();
                });
            }
        }).start();

        dlg.setVisible(true);
    }

    private JPanel buildLinkPanel() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(12, 8, 8, 8));

        JLabel t = new JLabel("联机房间");
        t.setForeground(TEXT);
        t.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        p.add(left(t));
        p.add(Box.createVerticalStrut(8));

        JLabel d = new JLabel("<html><body style='width:260px;color:#8A97A8'>本版本内置局域网直连（正版/离线均可）。<br>陶瓦中继需填入服务端地址与端口，启动时自动拼 --quickPlayMultiplayer。</body></html>");
        d.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(d));
        p.add(Box.createVerticalStrut(10));

        JTextField host = new JTextField();
        dark(host);
        host.setToolTipText("房间地址，如 127.0.0.1");
        p.add(row("房间地址", host));

        JTextField port = new JTextField("25565");
        dark(port);
        p.add(row("端口", port));

        JPanel btns = new JPanel(new GridLayout(1, 2, 6, 0));
        btns.setOpaque(false);
        JButton save = flatBtn("保存到本版本");
        JButton join = flatBtn("启动并入服");
        save.addActionListener(e -> saveLink(host.getText().trim(), port.getText().trim(), false));
        join.addActionListener(e -> saveLink(host.getText().trim(), port.getText().trim(), true));
        btns.add(save);
        btns.add(join);
        p.add(btns);
        p.add(Box.createVerticalGlue());

        JLabel note = new JLabel("联机参数写入 versions/<版本>/link.txt，可随时删除还原");
        note.setForeground(TEXT_DIM);
        note.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 10));
        p.add(left(note));
        return p;
    }

    private void saveLink(String host, String port, boolean launchNow) {
        if (currentVersion == null) {
            setStatus("先选择版本");
            return;
        }
        try {
            Path f = vm.gameDir(currentVersion).resolve("link.txt");
            Files.write(f, (host + ":" + port).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            appendLog("联机地址已保存：" + host + ":" + port);
            if (launchNow) onLaunch();
        } catch (Exception e) {
            appendLog("保存失败：" + e);
        }
    }

    // ---------------- 底部 ----------------

    private JPanel buildStatus() {
        JPanel s = new JPanel(new BorderLayout());
        s.setOpaque(false);
        s.setBorder(new EmptyBorder(6, 8, 0, 8));
        statusLabel.setForeground(TEXT_DIM);
        statusLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        s.add(statusLabel, BorderLayout.WEST);
        JLabel right = new JLabel("Java 17+ 运行启动器 · MC 1.21 需 Java 21");
        right.setForeground(TEXT_DIM);
        right.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        s.add(right, BorderLayout.EAST);
        return s;
    }

    // ---------------- 行为 ----------------

    private void refreshVersions(boolean force) {
        setStatus("读取版本列表...");
        new Thread(() -> {
            try {
                List<String[]> list = vm.listVersions(force);
                List<String> local = localVersionIds();
                SwingUtilities.invokeLater(() -> {
                    installedIds.clear();
                    installedIds.addAll(local);
                    allVersions.clear();
                    allVersions.addAll(list);
                    rebuildVersionList();
                    if (versionList.getSelectedIndex() < 0 && !versionModel.isEmpty()) {
                        String def = cfg.lastVersion;
                        for (int i = 0; i < versionModel.size(); i++) {
                            if (!def.isEmpty() && versionModel.get(i).startsWith(def + " ")) {
                                versionList.setSelectedIndex(i);
                                break;
                            }
                        }
                        if (versionList.getSelectedIndex() < 0) versionList.setSelectedIndex(0);
                    }
                });
            } catch (Exception e) {
                String raw = e.getMessage() == null ? e.toString() : e.getMessage();
                String shortMsg = raw.length() > 48 ? raw.substring(0, 48) + "…" : raw;
                SwingUtilities.invokeLater(() -> {
                    setStatus("清单读取失败：" + shortMsg);
                    appendLog("版本清单错误：" + raw);
                    appendLog("排查：1) 设置里换「官方源 / BMCLAPI」重试  2) 关掉加速器或代理  3) 确认能打开 launchermeta.mojang.com");
                });
            }
        }).start();
    }

    /** 把页签/内容区的默认浅色主题压成深色，避免白底白字看不见。 */
    private static void applyTabTheme() {
        UIManager.put("TabbedPane.background", CARD);
        UIManager.put("TabbedPane.foreground", TEXT);
        UIManager.put("TabbedPane.selected", CARD_HI);
        UIManager.put("TabbedPane.focus", CARD_HI);
        UIManager.put("TabbedPane.contentAreaColor", CARD);
        UIManager.put("TabbedPane.highlight", CARD_HI);
        UIManager.put("TabbedPane.light", CARD_HI);
        UIManager.put("TabbedPane.shadow", CARD);
        UIManager.put("TabbedPane.darkShadow", CARD);
    }

    /** 日志要显示中文，Consolas 没有中文字形会变成方框，这里挑一个带中文的字体。 */
    private static Font logFont() {
        String[] prefer = {
            "Microsoft YaHei UI", "Microsoft YaHei", "微软雅黑",
            "PingFang SC", "Noto Sans CJK SC", "Source Han Sans SC",
            "WenQuanYi Micro Hei", "Sarasa Mono SC", "Dialog"
        };
        java.util.Set<String> available = new java.util.HashSet<>(java.util.Arrays.asList(
                java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String name : prefer) {
            if (available.contains(name)) return new Font(name, Font.PLAIN, 12);
        }
        return new Font("SansSerif", Font.PLAIN, 12);
    }

    private static void styleEmpty(JLabel l) {
        l.setForeground(TEXT_DIM);
        l.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        l.setOpaque(false);
    }

    /** 扫描本机 Java 并写进设置页。 */
    private void detectJava(boolean silent) {
        if (!silent) setStatus("正在扫描本机 Java ...");
        new Thread(() -> {
            List<JavaLocator.Found> all = JavaLocator.scan();
            SwingUtilities.invokeLater(() -> {
                if (all.isEmpty()) {
                    appendLog("[Java] 本机没有找到 Java，启动游戏时会自动下载所需版本");
                    setStatus("未检测到 Java（启动时自动下载）");
                    return;
                }
                int need = currentVersion != null
                        ? JavaLocator.requiredMajor(currentVersion)
                        : all.get(all.size() - 1).major;
                for (JavaLocator.Found f : all) appendLog("[Java] 发现 " + f.toString());
                JavaLocator.Found pick = JavaLocator.best(all, need);
                if (pick == null) pick = all.get(all.size() - 1);
                if (javaField != null) javaField.setText(pick.path);
                cfg.javaPath = pick.path;
                cfg.save();
                appendLog("[Java] 选用 " + pick.toString() + "（当前版本需要 " + need + "）");
                setStatus("检测到 " + all.size() + " 个 Java，已选 " + pick.major);
            });
        }).start();
    }

    private void onVersionSelected(String id) {
        currentVersion = id;
        cfg.lastVersion = id;
        cfg.save();
        versionTitle.setText(id);
        Path dir = vm.gameDir(id);
        currentInstalled = isInstalled(id);
        versionSub.setText((currentInstalled ? "已下载 · 目录：" : "未下载 · 下载后会放到：") + dir);
        launchBtn.setText(currentInstalled ? "启动游戏" : "下载此版本");
        refreshMods();
        refreshVersionSettings();
        setStatus("已选择 " + id + (currentInstalled ? "" : "（尚未下载）"));
    }

    /** 版本列表右键菜单：版本设置 / 打开版本文件夹 / 打开 Mod 文件夹 */
    private void installVersionContextMenu() {
        MouseAdapter popup = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybePopup(e);
            }

            private void maybePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int idx = versionList.locationToIndex(e.getPoint());
                if (idx < 0 || idx >= versionModel.size()) return;
                versionList.setSelectedIndex(idx);
                final String id = clean(versionModel.getElementAt(idx));
                final boolean installed = isInstalled(id);

                JPopupMenu menu = new JPopupMenu();
                menu.setBackground(CARD);
                menu.setBorder(BorderFactory.createLineBorder(new Color(0x2C3A4E), 1));

                JMenuItem settings = menuItem("版本设置…  (内存 / JVM / 分辨率 / 语言)");
                settings.addActionListener(a -> {
                    VersionSettingsDialog.show(MainWindow.this, cfg, vm, id, () -> {
                        refreshVersionSettings();
                        setStatus("已保存 " + id + " 的独立设置");
                    });
                });
                menu.add(settings);
                menu.addSeparator();

                JMenuItem openVer = menuItem("打开版本文件夹");
                openVer.addActionListener(a -> openDir(vm.versionsDir().resolve(id)));
                menu.add(openVer);

                JMenuItem openMods = menuItem("打开 Mod 文件夹");
                openMods.addActionListener(a -> openDir(vm.modsDir(id)));
                menu.add(openMods);

                JMenuItem openSaves = menuItem("打开存档文件夹");
                openSaves.addActionListener(a -> openDir(vm.gameDir(id).resolve("saves")));
                menu.add(openSaves);

                if (!installed) {
                    settings.setEnabled(true); // 没下载的版本也能先设好参数
                    openMods.setEnabled(false);
                    openSaves.setEnabled(false);
                }
                menu.show(versionList, e.getX(), e.getY());
            }
        };
        versionList.addMouseListener(popup);
    }

    private JMenuItem menuItem(String text) {
        JMenuItem item = new JMenuItem(text);
        item.setOpaque(true);
        item.setBackground(CARD);
        item.setForeground(TEXT);
        item.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        item.setBorder(new EmptyBorder(6, 12, 6, 16));
        return item;
    }

    /** 把 .zip / .mrpack 整合包直接拖进窗口就能装 */
    private void installPackDropTarget() {
        TransferHandler handler = new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override
            @SuppressWarnings("unchecked")
            public boolean importData(TransferSupport support) {
                if (!canImport(support)) return false;
                try {
                    Transferable t = support.getTransferable();
                    List<File> files = (List<File>) t.getTransferData(DataFlavor.javaFileListFlavor);
                    if (files == null || files.isEmpty()) return false;
                    for (File f : files) {
                        String n = f.getName().toLowerCase();
                        if (n.endsWith(".mrpack") || n.endsWith(".zip")) {
                            appendLog("拖入整合包：" + f.getName());
                            importPackPath(f.toPath());
                            return true;
                        }
                    }
                    appendLog("只支持拖入 .mrpack / .zip 整合包");
                    return false;
                } catch (Exception ex) {
                    appendLog("拖入失败：" + ex.getMessage());
                    return false;
                }
            }
        };
        setTransferHandler(handler);
        if (getContentPane() instanceof javax.swing.JComponent) {
            ((javax.swing.JComponent) getContentPane()).setTransferHandler(handler);
        }
        versionList.setTransferHandler(handler);
    }

    /** 目录里有 json 且客户端 jar 已落地才算「已下载」。 */
    private boolean isInstalled(String id) {
        try {
            return Files.exists(vm.jsonPath(id)) && Files.exists(vm.clientJar(id));
        } catch (Exception e) {
            return false;
        }
    }

    /** versions/ 下已经装好的版本 id（按名字倒序，加载器版排前面）。 */
    /** 按「全部/正式版/预览版/远古版/愚人节版」重建左侧列表 */
    private void rebuildVersionList() {
        String filter = (String) versionFilter.getSelectedItem();
        if (filter == null || filter.isEmpty()) filter = "全部版本";
        boolean all = "全部版本".equals(filter);
        versionModel.clear();
        int shown = 0;

        for (String id : installedIds) {
            String kind = kindOf(id);
            if (!all && !kind.equals(filter)) continue;
            versionModel.addElement(id + "   ·   " + kind + "   ✓ 已装");
            shown++;
        }
        java.util.Set<String> seen = new java.util.HashSet<>(installedIds);
        for (String[] v : allVersions) {
            if (seen.contains(v[0])) continue;
            String kind = VersionKind.of(v[0], v[1]);
            if (!all && !kind.equals(filter)) continue;
            versionModel.addElement(v[0] + "   ·   " + kind);
            shown++;
        }
        if (versionScroll != null) {
            versionScroll.setViewportView(versionModel.isEmpty() ? versionEmpty : versionList);
        }
        versionEmpty.setText("「" + filter + "」下没有版本 · 换成「全部版本」看看");
        setStatus("已下载 " + installedIds.size() + " 个 · 可下载 " + allVersions.size()
                + " 个 · " + filter + " " + shown + " 个");
    }

    /** 本地已装版本的类型：清单里有就用官方 type，没有就按 id 规则判断 */
    private String kindOf(String id) {
        for (String[] v : allVersions) {
            if (v[0].equals(id)) return VersionKind.of(id, v[1]);
        }
        return VersionKind.byId(id);
    }

    private List<String> localVersionIds() {
        List<String> out = new ArrayList<>();
        Path dir = vm.versionsDir();
        if (!Files.isDirectory(dir)) return out;
        try (java.util.stream.Stream<Path> st = Files.list(dir)) {
            for (Path d : st.toArray(Path[]::new)) {
                String id = d.getFileName().toString();
                if (Files.exists(d.resolve(id + ".json"))) out.add(id);
            }
        } catch (Exception ignored) {
        }
        out.sort(java.util.Comparator.reverseOrder());
        return out;
    }

    private void saveVersionSettings() {
        if (currentVersion == null) {
            setStatus("先在左侧选一个版本");
            return;
        }
        try {
            VersionSettings vs = VersionSettings.load(vm, currentVersion);
            String mem = vMemField.getText().trim();
            vs.memoryMb = mem.isEmpty() ? 0 : Math.max(512, Integer.parseInt(mem));
            vs.extraJvm = vJvmField.getText().trim();
            vs.save(vm, currentVersion);
            appendLog("已保存 " + currentVersion + " 的独立设置：内存 "
                    + (vs.memoryMb == 0 ? "继承全局" : vs.memoryMb + " MB")
                    + " · JVM " + (vs.extraJvm.isEmpty() ? "继承全局" : vs.extraJvm));
            setStatus("本版本设置已保存");
            refreshVersionSettings();
        } catch (NumberFormatException e) {
            setStatus("内存要填数字（单位 MB，可留空）");
        } catch (Exception e) {
            appendLog("保存本版本设置失败：" + e.getMessage());
        }
    }

    private void refreshVersionSettings() {
        if (vVersionInfo == null || vMemField == null) return;
        if (currentVersion == null) {
            vVersionInfo.setText("先在左侧选一个游戏版本");
            vMemField.setText("");
            vJvmField.setText("");
            vDefaults.setText(" ");
            return;
        }
        VersionSettings vs = VersionSettings.load(vm, currentVersion);
        vVersionInfo.setText("当前版本：" + currentVersion + (currentInstalled ? "（已下载）" : "（未下载）"));
        vMemField.setText(vs.overridesMemory() ? String.valueOf(vs.memoryMb) : "");
        vJvmField.setText(vs.extraJvm);
        int mem = vs.overridesMemory() ? vs.memoryMb : cfg.memoryMb;
        String args = String.join(" ", SpeedProfile.defaultArgs(cfg.speedMode, mem));
        vDefaults.setText("默认参数：" + (args.length() > 46 ? args.substring(0, 46) + "…" : args));
    }

    private void onLaunch() {
        if (busy) return;
        if (currentVersion == null) {
            setStatus("先选择一个版本");
            return;
        }
        if (!isInstalled(currentVersion)) {
            setStatus(currentVersion + " 还没下载，先选加载器下载下来");
            showInstallDialog(currentVersion);
            return;
        }
        busy = true;
        launchBtn.setText("启动中...");
        launchBtn.setEnabled(false);
        bar.setVisible(true);
        bar.setIndeterminate(true);
        String id = currentVersion;
        new Thread(() -> {
            try {
                Path jar = vm.clientJar(id);
                if (!Files.exists(jar)) {
                    appendLog("首次启动，开始安装 " + id + " ...");
                    vm.install(id, new UiListener());
                }
                appendLog("正在解析运行环境 ...");
                String javaExe = JavaLocator.ensure(cfg, id, this::appendLogAsync);
                cfg.javaPath = javaExe;
                cfg.save();
                appendLog("正在启动 " + id);
                Process p = LaunchBuilder.launch(cfg, vm, id, this::appendLogAsync);
                appendLog("游戏已启动，PID " + p.pid());
                int code = p.waitFor();
                appendLog("游戏进程退出，退出码 " + code);
                SwingUtilities.invokeLater(this::maybeSilentUpdate);
            } catch (Exception e) {
                appendLogAsync("启动失败：" + e.getMessage());
            } finally {
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    bar.setIndeterminate(false);
                    bar.setVisible(false);
                    launchBtn.setText("启动游戏");
                    launchBtn.setEnabled(true);
                });
            }
        }).start();
    }

    private void showInstallDialog() {
        showInstallDialog(null);
    }

    /** 下载游戏窗口：选 MC 版本 → 选加载器 → 选加载器版本（默认推荐稳定版）。 */
    private void showInstallDialog(String presetMc) {
        JDialog d = new JDialog(this, "下载游戏版本", true);
        d.setSize(500, 470);
        d.setLocationRelativeTo(this);

        JPanel p = new JPanel();
        p.setBackground(CARD);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(16, 18, 16, 18));

        JLabel t = new JLabel("1. 选择 Minecraft 版本");
        t.setForeground(TEXT);
        t.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 12));
        p.add(left(t));
        p.add(Box.createVerticalStrut(6));
        JComboBox<String> combo = new JComboBox<>();
        darkCombo(combo);
        p.add(combo);
        p.add(Box.createVerticalStrut(12));

        JLabel t2 = new JLabel("2. 选择模组加载器");
        t2.setForeground(TEXT);
        t2.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 12));
        p.add(left(t2));
        p.add(Box.createVerticalStrut(6));
        JComboBox<String> loader = new JComboBox<>(new String[]{
                "Fabric（推荐，模组生态最大）", "Quilt", "NeoForge", "Forge", "不装加载器（纯原版）"});
        darkCombo(loader);
        p.add(loader);
        p.add(Box.createVerticalStrut(10));

        JLabel t3 = new JLabel("3. 选择加载器版本（默认最新稳定版）");
        t3.setForeground(TEXT);
        t3.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 12));
        p.add(left(t3));
        p.add(Box.createVerticalStrut(6));
        JComboBox<LoaderVersions.V> loaderVer = new JComboBox<>();
        darkCombo(loaderVer);
        p.add(loaderVer);
        p.add(Box.createVerticalStrut(4));

        JLabel rec = new JLabel(" ");
        rec.setForeground(TEXT_DIM);
        rec.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(rec));
        p.add(Box.createVerticalStrut(8));

        JCheckBox connector = new JCheckBox("同时装 Sinytra Connector（Fabric 模组跑在 NeoForge 上）");
        Glass.styleCheck(connector);
        connector.setOpaque(false);
        connector.setForeground(TEXT);
        connector.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        connector.setEnabled(false);
        p.add(left(connector));
        p.add(Box.createVerticalStrut(12));

        JPanel row = new JPanel(new GridLayout(1, 2, 8, 0));
        row.setOpaque(false);
        JButton ok = flatBtn("下载并安装");
        JButton cancel = flatBtn("取消");
        cancel.addActionListener(e -> d.dispose());
        row.add(ok);
        row.add(cancel);
        p.add(row);
        d.setContentPane(p);
        Chrome.decorateDialog(d, "下载游戏版本");
        d.setLocationRelativeTo(this);

        Runnable loadLoaders = () -> {
            String mc = (String) combo.getSelectedItem();
            if (mc == null) return;
            int idx = loader.getSelectedIndex();
            loaderVer.removeAllItems();
            if (idx == 4) {
                loaderVer.addItem(new LoaderVersions.V("原版（不需要加载器）", true));
                rec.setText("纯原版：不装任何加载器，模组装不了");
                return;
            }
            String key = idx == 0 ? "fabric" : idx == 1 ? "quilt" : idx == 2 ? "neoforge" : "forge";
            rec.setText("正在读取 " + key + " 可用版本…");
            final String mcId = mc;
            new Thread(() -> {
                try {
                    List<LoaderVersions.V> vers = LoaderVersions.list(cfg, key, mcId);
                    SwingUtilities.invokeLater(() -> {
                        loaderVer.removeAllItems();
                        for (LoaderVersions.V v : vers) loaderVer.addItem(v);
                        if (!vers.isEmpty()) {
                            loaderVer.setSelectedIndex(0);
                            rec.setText("推荐稳定版：" + vers.get(0).version + " · 共 " + vers.size() + " 个可选");
                        }
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> rec.setText("读取版本失败：" + ex.getMessage()));
                }
            }).start();
        };
        loader.addActionListener(e -> {
            connector.setEnabled(loader.getSelectedIndex() == 2);
            loadLoaders.run();
        });

        new Thread(() -> {
            try {
                List<String[]> all = vm.listVersions(false);
                SwingUtilities.invokeLater(() -> {
                    for (String[] v : all) {
                        if ("release".equals(v[1])) combo.addItem(v[0]);
                    }
                    if (presetMc != null && !presetMc.isEmpty()) {
                        boolean found = false;
                        for (int i = 0; i < combo.getItemCount(); i++) {
                            if (presetMc.equals(combo.getItemAt(i))) { combo.setSelectedIndex(i); found = true; break; }
                        }
                        if (!found) {
                            combo.insertItemAt(presetMc, 0);
                            combo.setSelectedIndex(0);
                        }
                    } else {
                        for (int i = 0; i < combo.getItemCount(); i++) {
                            if ("1.21.1".equals(combo.getItemAt(i))) { combo.setSelectedIndex(i); break; }
                        }
                    }
                    loadLoaders.run();
                });
            } catch (Exception e) {
                appendLog("版本列表失败：" + e.getMessage());
            }
        }).start();

        ok.addActionListener(e -> {
            String mc = (String) combo.getSelectedItem();
            if (mc == null) return;
            int li = loader.getSelectedIndex();
            LoaderVersions.V lv = (LoaderVersions.V) loaderVer.getSelectedItem();
            String ver = lv == null ? "" : lv.version;
            boolean conn = connector.isSelected() && li == 2;
            d.dispose();
            installVersion(mc, li, ver, conn);
        });
        d.setVisible(true);
    }

    private void installVersion(String mc, int loaderIdx, String loaderVersion, boolean withConnector) {
        setStatus("安装 " + mc + " ...");
        appendLog("[下载] " + mc + " · 加载器 " + (loaderIdx == 0 ? "Fabric" : loaderIdx == 1 ? "Quilt"
                : loaderIdx == 2 ? "NeoForge" : loaderIdx == 3 ? "Forge" : "原版")
                + (loaderVersion == null || loaderVersion.isEmpty() ? "" : " " + loaderVersion));
        new Thread(() -> {
            try {
                vm.install(mc, new UiListener());
                String target = mc;
                if (loaderIdx == 0) {
                    target = FabricSupport.install(cfg, vm, mc, loaderVersion, new UiListener());
                } else if (loaderIdx == 1) {
                    target = QuiltSupport.install(cfg, vm, mc, loaderVersion, new UiListener());
                } else if (loaderIdx == 2) {
                    target = LoaderInstaller.installNeoForge(cfg, vm, mc, loaderVersion, new UiListener());
                } else if (loaderIdx == 3) {
                    target = LoaderInstaller.installForge(cfg, vm, mc, loaderVersion, new UiListener());
                }
                if (withConnector && loaderIdx == 2) {
                    ConnectorSupport.install(cfg, vm, mc, target, new UiListener());
                }
                final String t = target;
                SwingUtilities.invokeLater(() -> {
                    refreshVersions(false);
                    onVersionSelected(t);
                    setStatus("安装完成：" + t);
                    appendLog("安装完成：" + t + "，可以直接启动");
                });
            } catch (Exception e) {
                appendLogAsync("安装失败：" + e.getMessage());
                SwingUtilities.invokeLater(() -> setStatus("安装失败"));
            }
        }).start();
    }

    private void refreshMods() {
        modModel.clear();
        if (currentVersion != null) {
            for (ModManager.ModFile m : ModManager.list(vm.modsDir(currentVersion))) modModel.addElement(m);
        }
        if (modScroll != null) {
            modScroll.setViewportView(modModel.isEmpty() ? modEmpty : modList);
        }
    }

    private void onToggleMod() {
        ModManager.ModFile m = modList.getSelectedValue();
        if (m == null || currentVersion == null) return;
        try {
            ModManager.toggle(vm.modsDir(currentVersion), m);
            refreshMods();
        } catch (Exception e) {
            appendLog("操作失败：" + e);
        }
    }

    private void onDeleteMod() {
        ModManager.ModFile m = modList.getSelectedValue();
        if (m == null) return;
        if (!Chrome.confirm(this, "删除模组", "删除 " + m.name + " ？删掉就是真没了，只能重新下载。", "删除", "取消")) return;
        try {
            ModManager.delete(m);
            refreshMods();
        } catch (Exception e) {
            appendLog("删除失败：" + e);
        }
    }

    private void onImportMod() {
        if (currentVersion == null) {
            setStatus("先选择版本");
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setMultiSelectionEnabled(true);
        fc.setFileFilter(new FileNameExtensionFilter("模组 jar", "jar"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            for (File f : fc.getSelectedFiles()) {
                ModManager.importJar(f.toPath(), vm.modsDir(currentVersion));
                appendLog("已导入 " + f.getName());
            }
            refreshMods();
        } catch (Exception e) {
            appendLog("导入失败：" + e);
        }
    }

    /** 打开统一下载界面：模组 / 光影包 / 资源包 / 整合包。 */
    private void showContentDialog(String initialType) {
        boolean noVersion = currentVersion == null;
        if (noVersion && !ContentType.MODPACK.equals(initialType)) {
            setStatus("先选一个游戏版本，再下载内容");
            Chrome.info(this, "还差一步", "先在左侧选一个游戏版本，才能下载" + ContentType.label(initialType)
                    + "。\n下载后会自动放进这个版本的 " + ContentType.folder(initialType) + " 文件夹。");
            return;
        }
        if (noVersion) {
            appendLog("整合包不需要先选版本：下载完会自动按包里的 MC 版本与加载器装好");
        } else if (!currentInstalled) {
            appendLog("提示：" + currentVersion + " 还没下载：下载界面会默认切到「另存到其它文件夹」，先下游戏本体再装进版本里");
        }
        final String vid = currentVersion == null ? "" : currentVersion;
        String loader = noVersion ? "fabric" : Modrinth.loaderOf(currentVersion);
        ContentDialog.Callback cb = new ContentDialog.Callback() {
            public void onContentChanged(String type) {
                if (ContentType.MOD.equals(type)) refreshMods();
            }

            public void onPackDownloaded(Path pack) {
                SwingUtilities.invokeLater(() -> importPackPath(pack));
            }

            public void log(String line) {
                appendLogAsync(line);
            }
        };
        new ContentDialog(this, cfg, vm, vid, loader, initialType, cb);
    }

    /** 模组卡片：左侧图标 + 标题 + 简介 + 来源/下载量。 */
    static final class ModCardRenderer implements javax.swing.ListCellRenderer<ModSearch.Hit> {
        private final JList<ModSearch.Hit> owner;
        private final JPanel card = new JPanel(new BorderLayout(10, 0));
        private final JLabel icon = new JLabel();
        private final JLabel title = new JLabel();
        private final JLabel desc = new JLabel();
        private final JLabel meta = new JLabel();

        ModCardRenderer(JList<ModSearch.Hit> owner) {
            this.owner = owner;
            card.setBorder(new EmptyBorder(8, 10, 8, 10));
            icon.setPreferredSize(new Dimension(48, 48));
            icon.setHorizontalAlignment(SwingConstants.CENTER);
            icon.setOpaque(true);
            icon.setBackground(new Color(0x1E2733));
            card.add(icon, BorderLayout.WEST);

            title.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 13));
            desc.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
            desc.setForeground(new Color(0x9AA7B8));
            meta.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 10));
            JPanel text = new JPanel();
            text.setOpaque(false);
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            text.add(title);
            text.add(Box.createVerticalStrut(2));
            text.add(desc);
            text.add(Box.createVerticalStrut(3));
            text.add(meta);
            card.add(text, BorderLayout.CENTER);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends ModSearch.Hit> l, ModSearch.Hit h,
                                                      int index, boolean sel, boolean focus) {
            card.setBackground(sel ? new Color(0x2C3A4E) : new Color(0x151B24));
            card.setOpaque(true);
            title.setForeground(TEXT);
            int w = owner.getWidth();
            if (w <= 0) w = 640;
            int textW = Math.max(160, w - 96);
            title.setText(fit(h.title, textW, title.getFont(), card));
            desc.setText(fit(h.description, textW, desc.getFont(), card));
            meta.setForeground(h.source.equals("CurseForge") ? new Color(0xF2A85C) : new Color(0x6FCF97));
            meta.setText(h.source + " · " + fmt(h.downloads) + " 次下载");

            ImageIcon cachedIcon = Icons.cached(h.icon, 48);
            if (cachedIcon != null) {
                icon.setIcon(cachedIcon);
                icon.setText("");
            } else {
                icon.setIcon(null);
                icon.setText(h.title == null || h.title.isEmpty() ? "?" : h.title.substring(0, 1).toUpperCase());
                icon.setForeground(TEXT_DIM);
                icon.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 16));
                if (h.icon != null && !h.icon.isEmpty()) {
                    Icons.load(h.icon, 48, x -> {
                        if (x != null) owner.repaint();
                    });
                }
            }
            return card;
        }

        /** 按字体真实像素宽度截断并加省略号，保证永不撑宽、不被裁。 */
        static String fit(String s, int maxPx, java.awt.Font f, javax.swing.JComponent host) {
            String t = s == null ? "" : s.replaceAll("\\s+", " ").trim();
            if (t.isEmpty()) return "";
            java.awt.FontMetrics fm = host.getFontMetrics(f);
            int ell = fm.stringWidth("\u2026");
            int w = 0, i = 0;
            for (; i < t.length(); i++) {
                int cw = fm.charWidth(t.charAt(i));
                if (w + cw > maxPx - ell - 2) break;
                w += cw;
            }
            if (i >= t.length()) return t;
            return t.substring(0, i) + "\u2026";
        }

        private static String esc(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }

        private static String fmt(long n) {
            if (n >= 1_000_000) return String.format("%.1fM", n / 1_000_000.0);
            if (n >= 1_000) return String.format("%.1fK", n / 1_000.0);
            return String.valueOf(n);
        }
    }

    private JPanel buildServerPanel() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(12, 6, 6, 6));

        JLabel t = new JLabel("服务端核心");
        t.setForeground(TEXT);
        t.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        p.add(left(t));
        p.add(Box.createVerticalStrut(8));

        JTextField mc = new JTextField(currentVersion == null ? "1.21.1" : currentVersion);
        dark(mc);
        p.add(row("MC 版本", mc));

        JComboBox<String> type = new JComboBox<>(new String[]{
                "原版服务端", "Purpur（Paper 系，插件通用）", "Fabric 服务端"});
        darkCombo(type);
        p.add(row("核心类型", type));

        JSpinner port = new JSpinner(new SpinnerNumberModel(25565, 1024, 65535, 1));
        darkSpinner(port);
        p.add(row("端口", port));

        JSpinner mem = new JSpinner(new SpinnerNumberModel(2048, 512, 16384, 256));
        darkSpinner(mem);
        p.add(row("服务端内存", mem));

        JCheckBox online = new JCheckBox("正版验证 online-mode");
        Glass.styleCheck(online);
        online.setOpaque(false);
        online.setForeground(TEXT);
        online.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        online.setSelected(true);
        online.setToolTipText("关掉后离线账号也能进（盗版服）");
        p.add(left(online));

        JCheckBox agree = new JCheckBox("我已阅读并同意 EULA");
        Glass.styleCheck(agree);
        agree.setOpaque(false);
        agree.setForeground(TEXT);
        agree.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        agree.setSelected(false);
        agree.setToolTipText("勾上才会写 eula=true，否则服务端第一次启动会自己退出");
        p.add(left(agree));

        JButton go = flatBtn("下载核心 + 生成启动脚本");
        go.setForeground(GREEN);
        go.addActionListener(e -> {
            String mcId = mc.getText().trim();
            int idx = type.getSelectedIndex();
            String kind = idx == 0 ? "vanilla" : (idx == 1 ? "purpur" : "fabric");
            installServer(mcId, kind, (Integer) port.getValue(), (Integer) mem.getValue(),
                    agree.isSelected(), online.isSelected());
        });
        p.add(left(go));
        p.add(Box.createVerticalStrut(8));

        JLabel note = new JLabel("<html><body style='width:198px;color:#8A97A8'>"
                + "生成：server.jar / start.bat / start.sh / server.properties / eula.txt。<br>"
                + "start.bat 里已写死 Java 绝对路径，PATH 里没有 java 也能双击。<br>"
                + "不勾 EULA 的话 eula=false，服务端首启会自己退出。</body></html>");
        note.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(note));
        p.add(Box.createVerticalStrut(10));

        JLabel hybrid = new JLabel("<html><body style='width:198px;color:#8A97A8'>"
                + "混合核心没有稳定公开 API，点名字去下载：<br>"
                + "<a href='https://mohistmc.com/'>Youer（NeoForge+Paper）/ Silkard（Fabric+Spigot）/ Mohist（Forge+Spigot）</a><br>"
                + "<a href='https://github.com/IzzelAliz/Arclight'>Arclight（Bukkit API on NeoForge/Fabric）</a>"
                + "</body></html>");
        hybrid.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        hybrid.setForeground(TEXT_DIM);
        hybrid.setCursor(new Cursor(Cursor.HAND_CURSOR));
        hybrid.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                try {
                    java.awt.Desktop.getDesktop().browse(new java.net.URI("https://mohistmc.com/"));
                } catch (Exception ignored) {
                }
            }
        });
        p.add(left(hybrid));
        p.add(Box.createVerticalGlue());
        return p;
    }

    private JPanel buildModpackPanel() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(12, 6, 6, 6));

        JLabel t = new JLabel("整合包导入");
        t.setForeground(TEXT);
        t.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        p.add(left(t));
        p.add(Box.createVerticalStrut(8));

        JLabel d = new JLabel("<html><body style='width:198px;color:#8A97A8'>"
                + ".mrpack（Modrinth）：自动装对应加载器、下载全部模组、解压 overrides，可直接启动。<br><br>"
                + "CurseForge .zip：无 API key 拿不到 fileID 下载地址，会装好加载器 + 解压配置，"
                + "模组清单写入 missing-mods.txt。</body></html>");
        d.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(d));
        p.add(Box.createVerticalStrut(12));

        JButton pick = flatBtn("选择整合包并导入");
        pick.setForeground(GREEN);
        pick.addActionListener(e -> onImportPack());
        p.add(left(pick));
        p.add(Box.createVerticalStrut(6));

        JButton online = flatBtn("在线下载整合包");
        online.addActionListener(e -> showContentDialog(ContentType.MODPACK));
        p.add(left(online));
        p.add(Box.createVerticalStrut(10));

        JLabel tip = new JLabel("<html><body style='width:198px;color:#8A97A8'>"
                + "导入会先补全该版本本体与资源，再装加载器，耗时取决于包大小。</body></html>");
        tip.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        p.add(left(tip));
        p.add(Box.createVerticalGlue());
        return p;
    }

    // ---------------- 工具 ----------------

    private final class UiListener implements VersionManager.Listener {
        public void log(String line) {
            appendLogAsync(line);
        }

        public void progress(String task, int done, int total) {
            SwingUtilities.invokeLater(() -> {
                bar.setVisible(true);
                bar.setIndeterminate(false);
                bar.setMaximum(Math.max(total, 1));
                bar.setValue(Math.min(done, total));
                setStatus(task);
            });
        }
    }

    private void appendLogAsync(String s) {
        SwingUtilities.invokeLater(() -> appendLog(s));
    }

    private void appendLog(String s) {
        logArea.append(s + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private void refreshBuildLabel() {
        if (buildLabel == null) return;
        buildLabel.setText("当前版本 v" + Updater.localVersion(cfg)
                + "　｜　本小时已检测 " + Updater.checksThisHour(cfg) + "/" + Updater.MAX_CHECKS_PER_HOUR + " 次"
                + (Updater.hasPendingJar(cfg) ? "　｜　有核心文件待重启替换" : ""));
    }

    /** 后台查云端版本号；比本地新就问一句要不要更新 */
    private void checkUpdateAsync() {
        String url = cfg.updateUrl == null || cfg.updateUrl.trim().isEmpty() ? Updater.DEFAULT_URL : cfg.updateUrl.trim();
        if (url.isEmpty()) {
            setStatus("未配置推送地址，已跳过云端更新检查");
            refreshBuildLabel();
            return;
        }
        String local = Updater.localVersion(cfg);
        if (!Updater.takeCheckSlot(cfg)) {
            setStatus("本小时检测额度已用完（" + Updater.MAX_CHECKS_PER_HOUR + "/" + Updater.MAX_CHECKS_PER_HOUR + "），下个小时自动恢复");
            appendLog("已跳过本次检测：每小时最多查 " + Updater.MAX_CHECKS_PER_HOUR + " 次，省流量用");
            refreshBuildLabel();
            return;
        }
        setStatus("正在检查云端推送…（本小时第 " + Updater.checksThisHour(cfg) + "/" + Updater.MAX_CHECKS_PER_HOUR + " 次）");
        new Thread(() -> {
            String remote;
            try {
                remote = Updater.fetchRemoteVersion(url);
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    setStatus("云端推送未连接（" + url + "）");
                    appendLog("推送检查失败：" + e.getMessage());
                });
                return;
            }
            SwingUtilities.invokeLater(() -> {
                setStatus("云端版本 v" + remote + "（本地 v" + local + "）");
                if (Updater.compareVersion(remote, local) <= 0) {
                    appendLog("已是最新（v" + local + "），无需更新");
                    refreshBuildLabel();
                    return;
                }
                boolean go = Chrome.confirm(this, "发现新版本推送",
                        "云端版本 v" + remote + "，本地 v" + local + "。\n\n"
                                + "只会替换程序文件（jar / 图标 / 资源），\n"
                                + "已下载的游戏版本、mod、光影、资源包、存档一律不动。\n\n现在更新吗？",
                        "立即更新", "以后再说");
                if (!go) {
                    appendLog("本次跳过推送 v" + remote);
                    return;
                }
                doUpdate(url, remote);
            });
        }, "update-check").start();
    }

    private void doUpdate(String url, String remote) {
        setStatus("正在拉取推送包…");
        SwingUtilities.invokeLater(this::startDlWatch);
        new Thread(() -> {
            try {
                int staged = Updater.stage(cfg, remote, msg ->
                        SwingUtilities.invokeLater(() -> appendLog(msg)));
                int applied = Updater.applyPending(cfg);
                boolean jarPending = Updater.hasPendingJar(cfg);
                SwingUtilities.invokeLater(() -> {
                    appendLog("更新完成：暂存 " + staged + " 个文件，落地 " + applied + " 个，版本 → v" + remote);
                    refreshBuildLabel();
                    stopDlWatch();
                    setStatus("已更新到 v" + remote);
                    if (jarPending) {
                        boolean now = Chrome.confirm(this, "更新已就绪",
                                "启动器核心文件已就绪，需要重启启动器才能替换。现在重启吗？",
                                "现在重启", "稍后");
                        if (now) Updater.restart(cfg);
                    } else {
                        Chrome.info(this, "更新完成", "已更新到 v" + remote + "，无需重启。");
                    }
                });
            } catch (Downloader.CancelledException ce) {
                SwingUtilities.invokeLater(() -> {
                    stopDlWatch();
                    appendLog("下载已取消：" + ce.getMessage());
                    setStatus("下载已取消，进度已保留，下次接着下");
                });
            } catch (Updater.IntegrityException ie) {
                boolean first = !Updater.wasIntegrityWarned(cfg);
                Updater.markIntegrityWarned(cfg);
                SwingUtilities.invokeLater(() -> {
                    stopDlWatch();
                    appendLog("校验失败，已中止更新：" + ie.getMessage());
                    setStatus("推送包校验失败");
                    if (first) {
                        Chrome.info(this, "警告：推送包校验不通过",
                                "站点上的更新包和它自己的校验值对不上，可能被人改过。\n\n"
                                        + "本次已中止，不会替换任何文件。\n"
                                        + "请让推送端重新推送一次；此警告只提示这一次。");
                    } else {
                        appendLog("（校验失败警告已提示过，不再弹窗）");
                    }
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    stopDlWatch();
                    appendLog("更新失败：" + e.getMessage());
                    setStatus("更新失败");
                    Chrome.info(this, "更新失败", String.valueOf(e.getMessage()));
                });
            }
        }, "update-apply").start();
    }

    private void setStatus(String s) {
        statusLabel.setText(s);
    }

    /** 下载中每 0.4 秒刷一次速度：底栏文字 + 进度条 */
    private void startDlWatch() {
        if (dlWatch == null) {
            dlWatch = new javax.swing.Timer(400, e -> {
                String s = Updater.dlStat;
                if (s == null || s.isEmpty()) return;
                setStatus("下载中　" + s);
                bar.setIndeterminate(false);
                bar.setValue(pctOf(s));
            });
        }
        bar.setValue(0);
        dlWatch.start();
    }

    private void stopDlWatch() {
        if (dlWatch != null) dlWatch.stop();
        bar.setValue(0);
    }

    /** 从「12.3 MB/s · 45% · …」里抠出 45 */
    private static int pctOf(String s) {
        int p = s.indexOf('%');
        if (p <= 0) return 0;
        int i = p - 1;
        while (i >= 0 && Character.isDigit(s.charAt(i))) i--;
        try {
            return Integer.parseInt(s.substring(i + 1, p));
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------------- 关闭 / 小托盘 ----------------

    private static int closeIndexOf(String a) {
        if ("exit".equalsIgnoreCase(a)) return 1;
        if ("tray".equalsIgnoreCase(a)) return 2;
        return 0;
    }

    private static String closeActionOf(int idx) {
        if (idx == 1) return "exit";
        if (idx == 2) return "tray";
        return "ask";
    }

    /** 点右上角叉：按设置决定询问 / 直接退 / 藏托盘 */
    private void requestClose() {
        String act = cfg.closeAction == null ? "ask" : cfg.closeAction.trim().toLowerCase();
        if ("exit".equals(act)) {
            quitApp();
            return;
        }
        if ("tray".equals(act)) {
            hideToTray();
            return;
        }
        int r = askCloseDialog();
        if (r == 0) quitApp();
        else if (r == 1) hideToTray();
    }

    /** 0 = 彻底关闭，1 = 隐藏到小托盘，-1 = 取消 */
    private int askCloseDialog() {
        final int[] result = {-1};
        JDialog d = new JDialog(this, "关闭 OpenCraft", true);

        JPanel p = new JPanel();
        p.setBackground(new Color(0x151B24));
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(18, 20, 16, 20));

        JLabel body = new JLabel("<html><body style='width:360px;color:#C6D2E2'>"
                + "要彻底关掉启动器，还是先收进右下角的小托盘？<br><br>"
                + "收进托盘的启动器还在后台跑，双击图标就能再打开。</body></html>");
        body.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        p.add(body);
        p.add(Box.createVerticalStrut(12));

        final JCheckBox always = new JCheckBox("始终这样，以后不再问");
        Glass.styleCheck(always);
        always.setOpaque(false);
        always.setForeground(TEXT);
        always.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        p.add(always);
        p.add(Box.createVerticalStrut(14));

        JPanel rowBtns = new JPanel(new GridLayout(1, 3, 8, 0));
        rowBtns.setOpaque(false);
        JButton quit = flatBtn("彻底关闭");
        JButton tray = flatBtn("隐藏到小托盘");
        tray.setForeground(GREEN);
        JButton cancel = flatBtn("取消");
        quit.addActionListener(e -> {
            result[0] = 0;
            d.dispose();
        });
        tray.addActionListener(e -> {
            result[0] = 1;
            d.dispose();
        });
        cancel.addActionListener(e -> {
            result[0] = -1;
            d.dispose();
        });
        rowBtns.add(quit);
        rowBtns.add(tray);
        rowBtns.add(cancel);
        p.add(rowBtns);

        d.setContentPane(p);
        Chrome.decorateDialog(d, "关闭 OpenCraft");
        d.pack();
        d.setSize(440, p.getPreferredSize().height + 54);
        d.setLocationRelativeTo(this);
        d.setVisible(true);

        if (result[0] >= 0 && always.isSelected()) {
            cfg.closeAction = result[0] == 0 ? "exit" : "tray";
            cfg.save();
            if (closeBox != null) closeBox.setSelectedIndex(closeIndexOf(cfg.closeAction));
            appendLog("已记住关闭行为：" + (result[0] == 0 ? "直接彻底关闭" : "隐藏到小托盘"));
        }
        return result[0];
    }

    private void hideToTray() {
        boolean ok = Tray.install(this, this::restoreWindow, this::quitApp,
                () -> SwingUtilities.invokeLater(this::checkUpdateAsync));
        if (!ok) {
            // 系统托盘用不了就别假装藏起来，否则窗口会凭空消失找不回来
            appendLog("这台机器没有系统托盘，改为直接退出");
            quitApp();
            return;
        }
        setVisible(false);
        Tray.notifyMsg("OpenCraft 还在运行", "已收进小托盘，双击图标可以重新打开。");
    }

    private void restoreWindow() {
        SwingUtilities.invokeLater(() -> {
            setVisible(true);
            setExtendedState(getExtendedState() & ~java.awt.Frame.ICONIFIED);
            toFront();
            requestFocus();
        });
    }

    private void quitApp() {
        Tray.uninstall();
        Updater.cancelActive();
        dispose();
        System.exit(0);
    }

    // ---------------- 网络体检 / 静默下载 ----------------

    private NetProbe.Info lastProbe;

    private void runAutoTune() {
        String url = cfg.updateUrl == null || cfg.updateUrl.trim().isEmpty() ? Updater.DEFAULT_URL : cfg.updateUrl.trim();
        NetProbe.Info info = NetProbe.probe(url);
        lastProbe = info;
        if (cfg.autoTune) NetProbe.apply(cfg, info);
        cfg.save();
        SwingUtilities.invokeLater(() -> {
            if (dlModeBox != null) {
                dlModeBox.setSelectedIndex("parallel".equals(info.mode) ? 1 : 0);
                chunkSpin.setValue(info.chunkMb);
                lineSpin.setValue(info.lines);
                chunkSpin.setEnabled("chunk".equals(info.mode));
                lineSpin.setEnabled(!"chunk".equals(info.mode));
            }
            if (netInfoLabel != null) netInfoLabel.setText(autoTuneText());
            appendLog("网络体检：" + info.summary);
            appendLog("　　　　　" + info.reason);
        });
    }

    private String autoTuneText() {
        NetProbe.Info i = lastProbe;
        if (i != null) return "网络体检：" + i.summary;
        return cfg.autoTune ? "网络体检：正在检测网卡与性能…" : "自动优化已关闭，按下面的设置下载";
    }

    /** 游戏退出后，若开了静默下载且云端版本更新，就悄悄下完暂存 */
    private void maybeSilentUpdate() {
        if (!cfg.silentDownload || silentBusy) return;
        silentBusy = true;
        final String url = cfg.updateUrl == null || cfg.updateUrl.trim().isEmpty() ? Updater.DEFAULT_URL : cfg.updateUrl.trim();
        if (url.isEmpty()) { silentBusy = false; return; }
        appendLog("静默下载已启用：检查云端版本…");
        new Thread(() -> {
            try {
                SwingUtilities.invokeLater(this::startDlWatch);
                String local = Updater.localVersion(cfg);
                if (!Updater.takeCheckSlot(cfg)) {
                    appendLogAsync("静默下载跳过：本小时检测额度用完了");
                    return;
                }
                String remote = Updater.fetchRemoteVersion(url);
                if (Updater.compareVersion(remote, local) <= 0) {
                    appendLogAsync("静默下载：已是最新 v" + local);
                    return;
                }
                appendLogAsync("静默下载开始：v" + local + " → v" + remote);
                int staged = Updater.stage(cfg, remote, msg -> appendLogAsync("　" + msg));
                int applied = Updater.applyPending(cfg);
                boolean jar = Updater.hasPendingJar(cfg);
                SwingUtilities.invokeLater(() -> {
                    appendLog("静默下载完成：暂存 " + staged + " 个，落地 " + applied + " 个");
                    refreshBuildLabel();
                    setStatus("静默下载完成 v" + remote);
                    Tray.notifyMsg("更新已下好",
                            jar ? "启动器核心已就绪，下次打开时替换生效。" : "已更新到 v" + remote + "，无需重启。");
                });
            } catch (Downloader.CancelledException ce) {
                appendLogAsync("静默下载被取消，进度已保留");
            } catch (Exception e) {
                appendLogAsync("静默下载中断：" + e.getMessage() + "（进度已保留，下次继续）");
            } finally {
                silentBusy = false;
                SwingUtilities.invokeLater(this::stopDlWatch);
            }
        }, "silent-update").start();
    }

    private void installServer(String mc, String kind, int port, int mem, boolean eula, boolean online) {
        if (mc.isEmpty()) {
            setStatus("先填 MC 版本");
            return;
        }
        setStatus("下载服务端 " + mc + " ...");
        new Thread(() -> {
            try {
                vm.versionJson(mc, false);
                Path dir = ServerManager.install(cfg, vm, mc, kind, port, mem, eula, online, new UiListener());
                appendLogAsync("服务端目录：" + dir);
                appendLogAsync("双击 start.bat 启动（里面已写死 Java：" + ServerManager.javaExe(cfg) + "）");
                if (port != 25565) appendLogAsync("端口用的是 " + port + "，客户端要改成一样的");
                SwingUtilities.invokeLater(() -> setStatus("服务端就绪：" + dir.getFileName()));
            } catch (Exception e) {
                appendLogAsync("服务端安装失败：" + e.getMessage());
                SwingUtilities.invokeLater(() -> setStatus("服务端安装失败"));
            }
        }).start();
    }

    private void onImportPack() {
        JFileChooser fc = new JFileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("整合包 (mrpack / zip)", "mrpack", "zip"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        importPackPath(fc.getSelectedFile().toPath());
    }

    /** 本地或在线下载回来的整合包，统一走这里：识别 → 确认 → 装加载器 + 下模组。 */
    private void importPackPath(Path packFile) {
        final Path pack = packFile;
        final ModpackImporter.Info info = ModpackImporter.inspect(pack);
        if (!info.valid) {
            appendLog("整合包无法识别：" + info.error);
            setStatus("整合包无法识别");
            return;
        }
        String msg = "名称：" + info.name + "\nMC：" + info.mc + "\n加载器：" + info.loader + " " + info.loaderVersion
                + "\n文件数：" + info.files + (info.curse ? "\n（CurseForge 包：模组需手动补）" : "\n（将自动下载全部文件）");
        if (!Chrome.confirm(this, "确认导入整合包", msg, "开始导入", "取消")) return;

        setStatus("导入整合包 " + info.name + " ...");
        new Thread(() -> {
            try {
                String id = ModpackImporter.importPack(cfg, vm, pack, new UiListener());
                appendLogAsync("整合包导入完成：" + id);
                SwingUtilities.invokeLater(() -> {
                    refreshVersions(false);
                    onVersionSelected(id);
                    setStatus("整合包已导入：" + id);
                });
            } catch (Exception e) {
                appendLogAsync("整合包导入失败：" + e.getMessage());
                SwingUtilities.invokeLater(() -> setStatus("整合包导入失败"));
            }
        }).start();
    }

    private void openDir(Path p) {
        try {
            java.awt.Desktop.getDesktop().open(p.toFile());
        } catch (Exception e) {
            appendLog("打开目录失败：" + p);
        }
    }

    private static int parsePositiveInt(String s, int def) {
        try {
            int v = Integer.parseInt(s.trim());
            return v > 0 ? v : def;
        } catch (Exception e) {
            return def;
        }
    }

    private static int langIndexOf(String code) {
        if (code == null) return 0;
        switch (code.trim()) {
            case "zh_tw": return 1;
            case "en_us": return 2;
            case "ja_jp": return 3;
            default: return 0;
        }
    }

    private static String langCodeOf(int idx) {
        switch (idx) {
            case 1: return "zh_tw";
            case 2: return "en_us";
            case 3: return "ja_jp";
            default: return "zh_cn";
        }
    }

    private static int modeIndex(String mode) {
        if ("FAST".equals(mode)) return 1;
        if ("NUCLEAR".equals(mode)) return 2;
        return 0;
    }

    private static String modeOf(int idx) {
        if (idx == 1) return "FAST";
        if (idx == 2) return "NUCLEAR";
        return "COMPAT";
    }

    private JPanel card() {
        return new Glass.Card();
    }

    private JButton flatBtn(String text) {
        Glass.Button b = new Glass.Button(text);
        b.setForeground(TEXT);
        b.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        return b;
    }

    private void dark(JTextField f) {
        f.setOpaque(false);
        f.setBackground(new Color(0x131A24));
        f.setForeground(TEXT);
        f.setCaretColor(TEXT);
        f.setSelectionColor(new Color(0x2C4A72));
        f.setSelectedTextColor(Color.WHITE);
        f.setBorder(Glass.input());
        f.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
    }

    private void darkCombo(JComboBox<?> c) {
        final Color bg = new Color(0x0C, 0x12, 0x1A, 160);
        c.setBackground(new Color(0x131A24));
        c.setForeground(TEXT);
        c.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        c.setOpaque(false);
        c.setBorder(new javax.swing.border.EmptyBorder(1, 2, 1, 2));
        c.setUI(new javax.swing.plaf.basic.BasicComboBoxUI() {
            @Override
            public void paintCurrentValueBackground(java.awt.Graphics g, java.awt.Rectangle b, boolean hasFocus) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(b.x, b.y, b.width, b.height, 10, 10);
                g2.setColor(new java.awt.Color(255, 255, 255, 26));
                g2.drawRoundRect(b.x, b.y, b.width - 1, b.height - 1, 10, 10);
                g2.dispose();
            }

            @Override
            protected javax.swing.JButton createArrowButton() {
                javax.swing.JButton b = new javax.swing.JButton("\u25BE");
                b.setBackground(bg);
                b.setForeground(TEXT);
                b.setBorder(null);
                b.setFocusPainted(false);
                b.setOpaque(false);
                b.setContentAreaFilled(false);
                b.setPreferredSize(new Dimension(26, 26));
                return b;
            }
        });
        c.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                                                          boolean sel, boolean focus) {
                JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, sel, focus);
                l.setOpaque(true);
                l.setBackground(sel ? new Color(0x2C3A4E) : bg);
                l.setForeground(TEXT);
                l.setBorder(new EmptyBorder(2, 8, 2, 8));
                return l;
            }
        });
    }

    /** 数字输入框深色化：去掉千分位、自绘底色。 */
    private void darkSpinner(JSpinner s) {
        s.setOpaque(false);
        s.setBackground(new Color(0x131A24));
        s.setForeground(TEXT);
        s.setBorder(Glass.input());
        s.setUI(new javax.swing.plaf.basic.BasicSpinnerUI() {
            @Override
            protected Component createNextButton() {
                Glass.Arrow a = new Glass.Arrow(true);
                installNextButtonListeners(a);
                return a;
            }

            @Override
            protected Component createPreviousButton() {
                Glass.Arrow a = new Glass.Arrow(false);
                installPreviousButtonListeners(a);
                return a;
            }
        });
        s.setEditor(new JSpinner.NumberEditor(s, "0"));
        javax.swing.JComponent ed = s.getEditor();
        if (ed instanceof JSpinner.DefaultEditor) {
            ed.setOpaque(false);
            javax.swing.JFormattedTextField tf = ((JSpinner.DefaultEditor) ed).getTextField();
            tf.setOpaque(false);
            tf.setBackground(new Color(0x131A24));
            tf.setForeground(TEXT);
            tf.setCaretColor(TEXT);
            tf.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
            tf.setBorder(new EmptyBorder(3, 6, 3, 6));
        }
    }

    private JPanel row(String label, Component comp) {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(4, 0, 4, 0));
        JLabel l = new JLabel(label);
        l.setForeground(TEXT_DIM);
        l.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        l.setPreferredSize(new Dimension(96, 22));
        p.add(l, BorderLayout.WEST);
        p.add(comp, BorderLayout.CENTER);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        return p;
    }

    private JPanel left(Component c) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        p.setOpaque(false);
        p.add(c);
        return p;
    }

    // ---------------- 视觉组件 ----------------

    /** 把宽度固定，方便 BorderLayout.WEST/EAST 使用 */
    static final class JComponentBox extends JPanel {
        JComponentBox(Component c) {
            setOpaque(false);
            setLayout(new BorderLayout());
            add(c, BorderLayout.CENTER);
        }
    }

    /** 版本行：第一行版本名，第二行「类型 + 是否已装」，选中是圆角高亮块。 */
    static final class DarkRenderer extends JPanel implements javax.swing.ListCellRenderer<Object> {
        private final JLabel name = new JLabel();
        private final JLabel meta = new JLabel();

        DarkRenderer() {
            super(new BorderLayout(0, 1));
            setOpaque(false);
            setBorder(new EmptyBorder(7, 11, 7, 8));
            name.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 12));
            meta.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 10));
            add(name, BorderLayout.NORTH);
            add(meta, BorderLayout.SOUTH);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean sel = getClientProperty("sel") == Boolean.TRUE;
            if (sel) {
                g2.setColor(new Color(0x4F, 0x9D, 0xFF, 62));
                g2.fillRoundRect(4, 2, getWidth() - 8, getHeight() - 4, 10, 10);
                g2.setColor(new Color(0x7C, 0xC0, 0xFF, 130));
                g2.setStroke(new BasicStroke(1f));
                g2.drawRoundRect(4, 2, getWidth() - 9, getHeight() - 5, 10, 10);
            } else {
                g2.setColor(new Color(0xFF, 0xFF, 0xFF, 9));
                g2.fillRoundRect(4, 2, getWidth() - 8, getHeight() - 4, 10, 10);
            }
            g2.dispose();
            super.paintComponent(g);
        }

        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
            String s = String.valueOf(value);
            String left = s;
            String right = "";
            int k = s.indexOf("   ·   ");
            if (k > 0) {
                left = s.substring(0, k);
                right = s.substring(k + 7);
            }
            name.setText(left);
            name.setForeground(sel ? Color.WHITE : TEXT);
            name.setToolTipText(left);
            meta.setText(right.isEmpty() ? " " : right.replace("✓", "·"));
            meta.setForeground(sel ? new Color(0xDC, 0xEC, 0xFF) : TEXT_DIM);
            putClientProperty("sel", sel);
            return this;
        }
    }

    /** 列表空态：撑满视口并居中的提示文字。 */
    static final class EmptyLabel extends JLabel implements javax.swing.Scrollable {
        EmptyLabel(String text) {
            super(text, SwingConstants.CENTER);
            setVerticalAlignment(SwingConstants.CENTER);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return true;
        }
    }

    /** 背景：内置渐变 + 漂浮光斑，或用户选的动态壁纸；每帧渲染成一张整窗底图，供玻璃采样。 */
    final class BgPanel extends JPanel {
        private final Blob[] blobs;
        private BufferedImage canvas;
        private BufferedImage softBuf;
        private Wallpaper.Player video;
        private BufferedImage still;
        private String note = "";
        private String state = "内置渐变背景";
        private final Timer ticker;
        private double t;

        BgPanel() {
            setOpaque(true);
            blobs = new Blob[]{
                    new Blob(0.15, 0.25, 260, ACCENT, 0.012, 0.008),
                    new Blob(0.80, 0.20, 300, new Color(0x5FD3A0), -0.010, 0.012),
                    new Blob(0.55, 0.85, 340, new Color(0x8A6BFF), 0.008, -0.010),
                    new Blob(0.30, 0.70, 200, new Color(0x4FD1E0), -0.014, -0.006),
            };
            ticker = new Timer(33, e -> {
                t += 0.033;
                for (Blob b : blobs) b.step();
                repaint();
            });
            ticker.setCoalesce(true);
            ticker.start();
        }

        void onOptionsChanged() {
            tuneVideo();
            repaint();
        }

        void tuneVideo() {
            if (video == null) return;
            video.setFpsCap(cfg.wallpaperFps);
            video.setSpeed(cfg.wallpaperSpeed);
            ticker.setDelay(Math.max(16, 1000 / Math.max(24, cfg.wallpaperFps)));
        }

        String stateText() {
            return state;
        }

        String noteText() {
            return note;
        }

        /** 按 cfg 重新加载壁纸；解包 / 解码都扔后台，别卡住窗口。 */
        void reload() {
            final Wallpaper.Player old = video;
            video = null;
            still = null;
            note = "";
            String path = cfg.wallpaperPath == null ? "" : cfg.wallpaperPath.trim();
            if (!"wallpaper".equals(cfg.wallpaperMode) || path.isEmpty()) {
                state = "内置渐变背景";
                ticker.setDelay(33);
                if (old != null) old.close();
                refreshWallpaperLabels();
                repaint();
                return;
            }
            state = "正在准备壁纸…";
            refreshWallpaperLabels();
            new Thread(() -> {
                Wallpaper.Source src;
                try {
                    src = Wallpaper.resolve(java.nio.file.Paths.get(path),
                            cfg.rootPath().resolve("cache").resolve("wallpaper"));
                } catch (Throwable e) {
                    src = new Wallpaper.Source();
                    src.note = "读取失败：" + e.getMessage();
                }
                final Wallpaper.Source s = src;
                SwingUtilities.invokeLater(() -> {
                    if (old != null) old.close();
                    if (s.video != null) {
                        video = new Wallpaper.Player(s.video);
                        video.setFpsCap(cfg.wallpaperFps);
                        video.setSpeed(cfg.wallpaperSpeed);
                        video.start();
                        state = "正在播放：" + s.label;
                        note = s.note == null ? "" : s.note;
                        ticker.setDelay(Math.max(16, 1000 / Math.max(24, cfg.wallpaperFps)));
                    } else if (s.image != null) {
                        still = Wallpaper.loadImage(s.image);
                        state = still == null ? "图片读不出来" : "静态壁纸：" + s.label;
                        note = s.note == null ? "" : s.note;
                        ticker.setDelay(33);
                    } else {
                        state = "壁纸不可用";
                        note = s.note == null ? "" : s.note;
                        ticker.setDelay(33);
                    }
                    refreshWallpaperLabels();
                    repaint();
                });
            }, "wallpaper-load").start();
        }

        private BufferedImage currentWallpaper() {
            Wallpaper.Player v = video;
            if (v != null) {
                BufferedImage f = v.frame();
                String err = v.error();
                if (err != null) {
                    note = err;
                    state = "视频解码失败（已停在最后一帧）";
                }
                if (f != null) return f;
            }
            return still;
        }

        @Override
        protected void paintComponent(Graphics g) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (canvas == null || canvas.getWidth() != w || canvas.getHeight() != h) {
                canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            }
            Graphics2D g2 = canvas.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setPaint(new java.awt.GradientPaint(0, 0, BG_TOP, w, h, BG_BOTTOM));
            g2.fillRect(0, 0, w, h);

            BufferedImage frame = currentWallpaper();
            if (frame != null) {
                drawWallpaper(g2, frame, w, h);
            } else {
                drawBlobs(g2, w, h);
            }
            g2.dispose();

            Glass.publish(canvas);
            g.drawImage(canvas, 0, 0, null);
        }

        private void drawWallpaper(Graphics2D g2, BufferedImage src, int w, int h) {
            BufferedImage img = soften(src, cfg.wallpaperBlur);
            int iw = img.getWidth(), ih = img.getHeight();
            String fit = cfg.wallpaperFit == null ? "cover" : cfg.wallpaperFit;
            int dw, dh, dx, dy;
            if ("stretch".equals(fit)) {
                dw = w;
                dh = h;
                dx = 0;
                dy = 0;
            } else {
                double s = "contain".equals(fit)
                        ? Math.min(w / (double) iw, h / (double) ih)
                        : Math.max(w / (double) iw, h / (double) ih);
                dw = (int) Math.round(iw * s);
                dh = (int) Math.round(ih * s);
                dx = (w - dw) / 2;
                dy = (h - dh) / 2;
            }
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.drawImage(img, dx, dy, dw, dh, null);

            int dim = Math.max(0, Math.min(100, cfg.wallpaperDim));
            if (dim > 0) {
                g2.setColor(new Color(4, 7, 11, (int) (dim * 2.3)));
                g2.fillRect(0, 0, w, h);
            }
            // 底部稍微压深一点，让标题栏和状态栏上的字更清楚
            g2.setPaint(new java.awt.GradientPaint(0, h * 0.55f, new Color(4, 7, 11, 0),
                    0, h, new Color(4, 7, 11, 120)));
            g2.fillRect(0, (int) (h * 0.55), w, h);
        }

        /** 缩放往返一次当模糊用，比真卷积便宜得多，壁纸又是背景，看不出差别。 */
        private BufferedImage soften(BufferedImage src, int blur) {
            int b = Math.max(0, Math.min(30, blur));
            if (b <= 0) return src;
            int f = 1 + b / 5;
            int w = Math.max(8, src.getWidth() / f);
            int h = Math.max(8, src.getHeight() / f);
            if (softBuf == null || softBuf.getWidth() != w || softBuf.getHeight() != h) {
                softBuf = new BufferedImage(w, h, BufferedImage.TYPE_3BYTE_BGR);
            }
            Graphics2D g2 = softBuf.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(src, 0, 0, w, h, null);
            g2.dispose();
            return softBuf;
        }

        private void drawBlobs(Graphics2D g2, int w, int h) {
            // 一层斜向极光：让整块背景不是纯平渐变，玻璃磨砂才有东西可磨
            g2.setPaint(new java.awt.LinearGradientPaint(
                    0f, 0f, (float) w, (float) (h * 0.95),
                    new float[]{0f, 0.30f, 0.62f, 1f},
                    new Color[]{
                            new Color(0x1E, 0x44, 0x7C, 210),
                            new Color(0x0A, 0x12, 0x1C, 0),
                            new Color(0x33, 0x23, 0x66, 190),
                            new Color(0x08, 0x0E, 0x16, 0)}));
            g2.fillRect(0, 0, w, h);

            for (Blob b : blobs) {
                float cx = (float) (b.x * w);
                float cy = (float) (b.y * h);
                float r = (float) b.r * (1f + 0.05f * (float) Math.sin(t * 0.7 + b.r));
                Color c = b.color;
                float[] dist = {0f, 0.55f, 1f};
                Color[] colors = {
                        new Color(c.getRed(), c.getGreen(), c.getBlue(), 124),
                        new Color(c.getRed(), c.getGreen(), c.getBlue(), 50),
                        new Color(c.getRed(), c.getGreen(), c.getBlue(), 0)
                };
                g2.setPaint(new RadialGradientPaint(new Point2D.Float(cx, cy), r, dist, colors,
                        MultipleGradientPaint.CycleMethod.NO_CYCLE));
                g2.fillOval((int) (cx - r), (int) (cy - r), (int) (r * 2), (int) (r * 2));
            }
        }

        final class Blob {
            double x, y, r, dx, dy;
            Color color;

            Blob(double x, double y, double r, Color c, double dx, double dy) {
                this.x = x;
                this.y = y;
                this.r = r;
                this.color = c;
                this.dx = dx;
                this.dy = dy;
            }

            void step() {
                x += dx;
                y += dy;
                if (x < 0.05 || x > 0.95) dx = -dx;
                if (y < 0.05 || y > 0.95) dy = -dy;
            }
        }
    }

    /** 主启动按钮：玻璃外壳 + 渐变核心，悬停有弹簧式的呼吸和流动高光。 */
    static final class GlowButton extends JButton {
        private final Anim.Spring hover = new Anim.Spring(0);
        private final Anim.Tick tick = dt -> {
            double[] p = Anim.springParams(Glass.opts.smooth);
            hover.update(dt, p[0], p[1]);
            if (hover.moving()) repaint();
        };

        GlowButton(String text) {
            super(text);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setForeground(Color.WHITE);
            setFont(new Font("Microsoft YaHei UI", Font.BOLD, 20));
            setCursor(new Cursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(300, 72));
            addMouseListener(new MouseAdapter() {
                public void mouseEntered(MouseEvent e) {
                    hover.to(1);
                    Anim.add(tick);
                }

                public void mouseExited(MouseEvent e) {
                    hover.to(0);
                }
            });
        }

        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            double hv = Math.max(0, Math.min(1, hover.value));
            double scale = 0.97 + 0.03 * hv;
            double inset = (1 - scale) * w / 2.0;
            java.awt.geom.RoundRectangle2D shape = new java.awt.geom.RoundRectangle2D.Double(
                    inset, (1 - scale) * h / 2.0, w * scale, h * scale, 22, 22);

            if (hv > 0.02) {
                g2.setColor(new Color(0x4F, 0x9D, 0xFF, (int) (hv * 70)));
                g2.setStroke(new BasicStroke(14f));
                g2.draw(shape);
            }

            g2.setPaint(new java.awt.GradientPaint(
                    0, 0, new Color(0x5A, 0xA6, 0xFF),
                    w, h, new Color(0x33, 0x6F, 0xD8)));
            g2.fill(shape);

            // 顶部一层玻璃反光
            g2.setPaint(new java.awt.GradientPaint(
                    0, 0, new Color(255, 255, 255, 96),
                    0, h * 0.55f, new Color(255, 255, 255, 10)));
            g2.fill(new java.awt.geom.RoundRectangle2D.Double(inset + 1, (1 - scale) * h / 2.0 + 1,
                    w * scale - 2, h * scale * 0.5, 22, 22));

            // 缓慢扫过的高光
            double ph = (Anim.clock() * 0.11) % 1.0;
            float x1 = (float) ((ph * 2.2 - 0.6) * w);
            g2.setPaint(new java.awt.LinearGradientPaint(
                    x1, 0f, x1 + w * 0.55f, (float) h,
                    new float[]{0f, 0.5f, 1f},
                    new Color[]{new Color(255, 255, 255, 0), new Color(255, 255, 255, 58),
                            new Color(255, 255, 255, 0)}));
            g2.fill(shape);

            g2.setColor(new Color(255, 255, 255, (int) (30 + hv * 40)));
            g2.setStroke(new BasicStroke(1.2f));
            g2.draw(shape);
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
