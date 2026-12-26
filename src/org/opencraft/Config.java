package org.opencraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/** 启动器配置：根目录、Java、内存、下载源、性能模式。 */
public final class Config {
    public String root;
    public String javaPath = "";
    public int memoryMb = 4096;
    public String source = "bmclapi";       // official | bmclapi
    public String speedMode = "COMPAT";     // FAST | COMPAT | NUCLEAR
    public boolean isolateVersions = true;  // 版本隔离：每个版本独立 mods/saves
    public String extraJvm = "";
    public int width = 854;                 // 默认窗口宽（全屏时忽略）
    public int height = 480;                // 默认窗口高
    public boolean fullscreen = false;      // 启动即全屏
    public String language = "zh_cn";       // 默认游戏语言（写 options.txt）
    public String updateUrl = Updater.DEFAULT_URL;  // 云端推送站点
    public boolean autoUpdate = true;               // 启动时自动查代号码

    // ---- 关闭行为：ask 每次问 / exit 直接退 / tray 藏到小托盘 ----
    public String closeAction = "ask";
    // ---- 静默下载：关掉游戏后在后台把更新下完，不弹窗打扰 ----
    public boolean silentDownload = false;
    // ---- 下载方式（二选一）：chunk 分块 / parallel 多线程 ----
    public String downloadMode = "chunk";
    public int chunkMb = 20;        // 分块模式：每块多少 MB（1-64）
    public int parallelLines = 4;   // 多线程模式：并行几条线（1-16）
    public boolean autoTune = true; // 每次启动按网卡/性能自动推荐并写回上面三项
    public String playerName = "Player";
    public String lastVersion = "";

    // ---- 显示：液态玻璃 ----
    public boolean glassEnabled = true;
    public int glassBlur = 18;      // 0-40 背景模糊
    public int glassTint = 34;      // 0-80 玻璃底色浓度
    public int glassRound = 16;     // 6-28 圆角
    public int glassSheen = 45;     // 0-100 流光高光
    public int glassWave = 32;      // 0-100 液态起伏
    public int glassSpeed = 55;     // 0-100 流动速度
    public int glassZoom = 6;       // 0-20 内部放大（折射）
    public int glassHover = 10;     // 0-20 悬停放大
    public int glassSmooth = 90;    // 0-100 动画灵动度

    // ---- 显示：动态壁纸 ----
    public String wallpaperMode = "gradient";   // gradient | wallpaper
    public String wallpaperPath = "";
    public String wallpaperFit = "cover";       // cover | contain | stretch
    public int wallpaperDim = 45;               // 0-100 压暗
    public int wallpaperBlur = 6;               // 0-30 背景模糊
    public int wallpaperFps = 30;               // 10-60 帧率上限
    public int wallpaperSpeed = 100;            // 25-200 播放速度 %
    public String cfApiKey = "";
    public String msClientId = "";
    public String msAccessToken = "";
    public String msRefreshToken = "";
    public String msUuid = "";
    public String msName = "";

    public Config() {
        root = defaultRoot();
    }

    /*
     * 默认目录探测顺序不要随意调整：D 盘是装机位置，E/F 只做兜底，最后才落用户目录。
     * 改动前先确认 isolateVersions 与 programRoot() 的推导关系。
     * —— 构建署名 furry2077 ——
     */

    /** 默认数据目录：优先 D 盘，没有 D 盘才退回用户目录 */
    public static String defaultRoot() {
        String home = System.getProperty("user.home");
        if ("windows".equals(VersionManager.osName())) {
            for (String d : new String[]{"D:", "E:", "F:"}) {
                try {
                    if (Files.isDirectory(Paths.get(d + "\\"))) {
                        return d + "\\CCTV2007\\Minecraft";
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return Paths.get(home, ".opencraft").toString();
    }

    public Path rootPath() {
        return Paths.get(root);
    }

    /** 配置文件固定在用户目录，避免“根目录变了就找不到配置”的循环依赖 */
    public Path configFile() {
        return Paths.get(System.getProperty("user.home"), ".opencraft", "launcher.properties");
    }

    public static Config load() {
        Config c = new Config();
        Path f = c.configFile();
        // 兼容老版本：配置曾经放在数据目录里
        if (!Files.exists(f)) {
            Path legacy = c.rootPath().resolve("launcher.properties");
            if (Files.exists(legacy)) f = legacy;
        }
        if (Files.exists(f)) {
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(f)) {
                p.load(in);
            } catch (IOException ignored) {
            }
            c.root = p.getProperty("root", c.root);
            c.javaPath = p.getProperty("javaPath", "");
            c.memoryMb = intOr(p.getProperty("memoryMb"), 4096);
            c.source = p.getProperty("source", "bmclapi");
            c.speedMode = p.getProperty("speedMode", "COMPAT");
            c.isolateVersions = Boolean.parseBoolean(p.getProperty("isolateVersions", "true"));
            c.extraJvm = p.getProperty("extraJvm", "");
            c.width = intOr(p.getProperty("width"), 854);
            c.height = intOr(p.getProperty("height"), 480);
            c.fullscreen = Boolean.parseBoolean(p.getProperty("fullscreen", "false"));
            c.language = p.getProperty("language", "zh_cn");
            c.updateUrl = p.getProperty("updateUrl", Updater.DEFAULT_URL);
            c.autoUpdate = Boolean.parseBoolean(p.getProperty("autoUpdate", "true"));
            c.closeAction = p.getProperty("closeAction", "ask");
            c.silentDownload = Boolean.parseBoolean(p.getProperty("silentDownload", "false"));
            c.downloadMode = p.getProperty("downloadMode", "chunk");
            c.chunkMb = intOr(p.getProperty("chunkMb"), 20);
            c.parallelLines = intOr(p.getProperty("parallelLines"), 4);
            c.autoTune = Boolean.parseBoolean(p.getProperty("autoTune", "true"));
            c.playerName = p.getProperty("playerName", "Player");
            c.lastVersion = p.getProperty("lastVersion", "");
            c.glassEnabled = Boolean.parseBoolean(p.getProperty("glassEnabled", "true"));
            c.glassBlur = intOr(p.getProperty("glassBlur"), 18);
            c.glassTint = intOr(p.getProperty("glassTint"), 34);
            c.glassRound = intOr(p.getProperty("glassRound"), 16);
            c.glassSheen = intOr(p.getProperty("glassSheen"), 45);
            c.glassWave = intOr(p.getProperty("glassWave"), 32);
            c.glassSpeed = intOr(p.getProperty("glassSpeed"), 55);
            c.glassZoom = intOr(p.getProperty("glassZoom"), 6);
            c.glassHover = intOr(p.getProperty("glassHover"), 10);
            c.glassSmooth = intOr(p.getProperty("glassSmooth"), 90);
            c.wallpaperMode = p.getProperty("wallpaperMode", "gradient");
            c.wallpaperPath = p.getProperty("wallpaperPath", "");
            c.wallpaperFit = p.getProperty("wallpaperFit", "cover");
            c.wallpaperDim = intOr(p.getProperty("wallpaperDim"), 45);
            c.wallpaperBlur = intOr(p.getProperty("wallpaperBlur"), 6);
            c.wallpaperFps = intOr(p.getProperty("wallpaperFps"), 30);
            c.wallpaperSpeed = intOr(p.getProperty("wallpaperSpeed"), 100);
            c.cfApiKey = p.getProperty("cfApiKey", "");
            c.msClientId = p.getProperty("msClientId", "");
            c.msAccessToken = p.getProperty("msAccessToken", "");
            c.msRefreshToken = p.getProperty("msRefreshToken", "");
            c.msUuid = p.getProperty("msUuid", "");
            c.msName = p.getProperty("msName", "");
        }
        return c;
    }

    public void save() {
        try {
            Files.createDirectories(configFile().getParent());
            Properties p = new Properties();
            p.setProperty("root", root);
            p.setProperty("javaPath", javaPath == null ? "" : javaPath);
            p.setProperty("memoryMb", String.valueOf(memoryMb));
            p.setProperty("source", source);
            p.setProperty("speedMode", speedMode);
            p.setProperty("isolateVersions", String.valueOf(isolateVersions));
            p.setProperty("extraJvm", extraJvm == null ? "" : extraJvm);
            p.setProperty("width", String.valueOf(width));
            p.setProperty("height", String.valueOf(height));
            p.setProperty("fullscreen", String.valueOf(fullscreen));
            p.setProperty("language", language == null ? "zh_cn" : language);
            p.setProperty("updateUrl", updateUrl == null || updateUrl.trim().isEmpty() ? Updater.DEFAULT_URL : updateUrl.trim());
            p.setProperty("autoUpdate", String.valueOf(autoUpdate));
            p.setProperty("closeAction", closeAction == null || closeAction.trim().isEmpty() ? "ask" : closeAction.trim());
            p.setProperty("silentDownload", String.valueOf(silentDownload));
            p.setProperty("downloadMode", "parallel".equalsIgnoreCase(downloadMode) ? "parallel" : "chunk");
            p.setProperty("chunkMb", String.valueOf(Math.max(1, Math.min(64, chunkMb))));
            p.setProperty("parallelLines", String.valueOf(Math.max(1, Math.min(16, parallelLines))));
            p.setProperty("autoTune", String.valueOf(autoTune));
            p.setProperty("playerName", playerName == null ? "Player" : playerName);
            p.setProperty("lastVersion", lastVersion == null ? "" : lastVersion);
            p.setProperty("glassEnabled", String.valueOf(glassEnabled));
            p.setProperty("glassBlur", String.valueOf(glassBlur));
            p.setProperty("glassTint", String.valueOf(glassTint));
            p.setProperty("glassRound", String.valueOf(glassRound));
            p.setProperty("glassSheen", String.valueOf(glassSheen));
            p.setProperty("glassWave", String.valueOf(glassWave));
            p.setProperty("glassSpeed", String.valueOf(glassSpeed));
            p.setProperty("glassZoom", String.valueOf(glassZoom));
            p.setProperty("glassHover", String.valueOf(glassHover));
            p.setProperty("glassSmooth", String.valueOf(glassSmooth));
            p.setProperty("wallpaperMode", wallpaperMode == null ? "gradient" : wallpaperMode);
            p.setProperty("wallpaperPath", wallpaperPath == null ? "" : wallpaperPath);
            p.setProperty("wallpaperFit", wallpaperFit == null ? "cover" : wallpaperFit);
            p.setProperty("wallpaperDim", String.valueOf(wallpaperDim));
            p.setProperty("wallpaperBlur", String.valueOf(wallpaperBlur));
            p.setProperty("wallpaperFps", String.valueOf(wallpaperFps));
            p.setProperty("wallpaperSpeed", String.valueOf(wallpaperSpeed));
            p.setProperty("cfApiKey", cfApiKey == null ? "" : cfApiKey);
            p.setProperty("msClientId", msClientId == null ? "" : msClientId);
            p.setProperty("msAccessToken", msAccessToken == null ? "" : msAccessToken);
            p.setProperty("msRefreshToken", msRefreshToken == null ? "" : msRefreshToken);
            p.setProperty("msUuid", msUuid == null ? "" : msUuid);
            p.setProperty("msName", msName == null ? "" : msName);
            try (OutputStream out = Files.newOutputStream(configFile())) {
                p.store(out, "OpenCraft Launcher");
            }
        } catch (IOException ignored) {
        }
    }

    private static int intOr(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }
}
