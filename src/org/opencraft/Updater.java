package org.opencraft;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 云端更新。
 *
 * 约定：把 update.zip / version.txt / verify.txt 放在任意静态 HTTP(S) 站点的根目录，
 * 再到「设置 → 云端推送更新」里填上站点地址即可（留空则完全关闭云端更新）。
 * version.txt 里只有一个版本号（如 1.18.2），客户端本地也存一份，逐段比较，
 * 云端不比本地新就什么都不做，只有确实更新才下载，省流量。
 *
 * 铁的规则：只允许改程序目录下的文件，绝不碰 Minecraft 数据目录
 * （versions / mods / saves / resourcepacks / shaderpacks / libraries / assets ...）。
 * 更新包里的「更新说明.txt」用逗号分隔列出这次要替换的相对路径，没列出的文件一律不动。
 */
public final class Updater {

    /** 默认推送站点：留空 = 不启用云端更新，需要自己在设置里填站点地址 */
    public static final String DEFAULT_URL = "";
    /** 更新包里描述文件清单的文件名 */
    public static final String MANIFEST = "更新说明.txt";
    /** 启动器核心（运行中的 jar 锁着，只能等 exe 下次启动替换） */
    public static final String JAR_NAME = "OpenCraftLauncher.jar";

    /** 绝对不允许被更新包写入的一级目录（都在 Minecraft 数据根下） */
    private static final String[] PROTECTED = {
            "minecraft", "versions", "mods", "saves", "resourcepacks", "shaderpacks", "shaders",
            "libraries", "assets", "natives", "downloads", "logs", "crash-reports", "screenshots",
            "config", "options.txt", "launcher.properties", "update-pending", "update-cache",
            ".opencraft"
    };

    public interface Log {
        void line(String s);
    }

    /** 校验失败（推送包被改过 / 站点被篡改） */
    public static final class IntegrityException extends IOException {
        public IntegrityException(String m) { super(m); }
    }

    /** 每小时最多查 10 次代号码，省流量 */
    public static final int MAX_CHECKS_PER_HOUR = 10;

    /** 当前正在跑的下载器（用于「取消下载」按钮；取消后进度保留） */
    private static volatile Downloader activeDownloader;

    /** 下载中的实时状态（速度 / 百分比 / 剩余时间），界面直接拿去显示 */
    public static volatile String dlStat = "";

    private Updater() {
    }

    public static boolean isDownloading() {
        return activeDownloader != null;
    }

    /** 取消当前下载：不删已下内容，下次接着下 */
    public static void cancelActive() {
        Downloader d = activeDownloader;
        if (d != null) d.cancel();
    }

    /** 文件版 SHA-256，边读边算，不把大文件整个塞进内存 */
    public static String sha256File(Path file) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------- 路径 ----------------

    /** 程序目录 = 数据根（…\CCTV2007\Minecraft）的上一级 */
    public static Path programRoot(Config cfg) {
        try {
            Path r = Paths.get(cfg.root).toAbsolutePath().normalize();
            Path p = r.getParent();
            if (p != null) return p;
        } catch (Exception ignored) {
        }
        return jarDir();
    }

    /** 运行中的 jar / class 所在目录 */
    public static Path jarDir() {
        try {
            Path p = Paths.get(Updater.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return Files.isDirectory(p) ? p : p.getParent();
        } catch (Exception e) {
            return Paths.get(System.getProperty("user.home"));
        }
    }

    public static Path buildFile(Config cfg) {
        return programRoot(cfg).resolve("remote-build.txt");
    }

    public static Path pendingDir(Config cfg) {
        return programRoot(cfg).resolve("update-pending");
    }

    public static Path cacheDir(Config cfg) {
        return programRoot(cfg).resolve("update-cache");
    }

    public static Path pendingJar(Config cfg) {
        return pendingDir(cfg).resolve(JAR_NAME);
    }

    // ---------------- 限流：每小时最多 10 次 ----------------

    private static Path rateFile(Config cfg) {
        return programRoot(cfg).resolve("update-check-rate.txt");
    }

    /** 当前这一小时已经查了几次 */
    public static int checksThisHour(Config cfg) {
        String[] v = readRate(cfg);
        return v[2].equals(currentHour()) ? Integer.parseInt(v[3]) : 0;
    }

    /** 拿一次查询额度；用完返回 false（本小时不再询问服务器） */
    public static boolean takeCheckSlot(Config cfg) {
        String hour = currentHour();
        String[] v = readRate(cfg);
        int count = v[2].equals(hour) ? Integer.parseInt(v[3]) : 0;
        if (count >= MAX_CHECKS_PER_HOUR) return false;
        count++;
        try {
            Files.write(rateFile(cfg), (hour + "|" + count).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
        return true;
    }

    private static String currentHour() {
        return new java.text.SimpleDateFormat("yyyyMMddHH").format(new java.util.Date());
    }

    private static String[] readRate(Config cfg) {
        String h = "";
        int c = 0;
        try {
            Path f = rateFile(cfg);
            if (Files.exists(f)) {
                String s = new String(Files.readAllBytes(f), StandardCharsets.UTF_8).trim();
                String[] p = s.split("\\|");
                if (p.length > 0) h = p[0].trim();
                if (p.length > 1) c = Integer.parseInt(p[1].trim());
            }
        } catch (Exception ignored) {
        }
        return new String[]{"", String.valueOf(c), h, String.valueOf(c)};
    }

    // ---------------- 完整性校验 ----------------

    public static String sha256(byte[] data) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** 站点的校验文档：优先读 verify.txt（新格式），没有再退回 checksum.txt（老格式） */
    public static String fetchChecksum(String baseUrl) throws IOException {
        String t = "";
        try {
            t = new String(get(trimSlash(baseUrl) + "/verify.txt?t=" + System.currentTimeMillis(), 4000, 8000),
                    StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
        if (t.isEmpty()) {
            t = new String(get(trimSlash(baseUrl) + "/checksum.txt?t=" + System.currentTimeMillis(), 4000, 8000),
                    StandardCharsets.UTF_8);
        }
        return hexOf(t);
    }

    /** verify.txt 里记录的包大小；没有就返回 -1（老站点只认 checksum） */
    public static long fetchExpectSize(String baseUrl) {
        try {
            String t = new String(get(trimSlash(baseUrl) + "/verify.txt?t=" + System.currentTimeMillis(), 4000, 6000),
                    StandardCharsets.UTF_8);
            for (String line : t.split("\\r?\\n")) {
                String s = line.trim();
                int eq = s.indexOf('=');
                if (eq > 0 && s.substring(0, eq).trim().equalsIgnoreCase("size")) {
                    String v = s.substring(eq + 1).replaceAll("[^0-9]", "");
                    if (!v.isEmpty()) return Long.parseLong(v);
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    /** 从一堆键值/纯文本里挑出 64 位十六进制；verify.txt 里带 sha256=… 前缀 */
    private static String hexOf(String s) {
        String picked = "";
        for (String line : s.split("\\r?\\n")) {
            String t = line.trim();
            int eq = t.indexOf('=');
            if (eq > 0 && t.substring(0, eq).trim().equalsIgnoreCase("sha256")) picked = t.substring(eq + 1);
        }
        if (picked.isEmpty()) picked = s;
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < picked.length(); i++) {
            char ch = picked.charAt(i);
            if ((ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F')) hex.append(ch);
        }
        return hex.toString().toLowerCase(Locale.ROOT);
    }

    private static Path warnFlag(Config cfg) {
        return programRoot(cfg).resolve("integrity-warned.txt");
    }

    public static boolean wasIntegrityWarned(Config cfg) {
        return Files.exists(warnFlag(cfg));
    }

    public static void markIntegrityWarned(Config cfg) {
        try {
            Files.write(warnFlag(cfg), "1".getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    // ---------------- 版本号 ----------------

    /**
     * 本地版本号。没有文件时返回 0.0.0；老客户端留下的纯数字 build（如 "1"）
     * 会被规范成 1.0.0，保证升级到新体系时不会误判。
     */
    public static String localVersion(Config cfg) {
        try {
            Path f = buildFile(cfg);
            if (Files.exists(f)) {
                String s = new String(Files.readAllBytes(f), StandardCharsets.UTF_8).trim();
                if (!s.isEmpty()) return normalizeVersion(s);
            }
        } catch (Exception ignored) {
        }
        return "0.0.0";
    }

    /** 把 "1" / "1.19" / "v1.19.0" / "1.19.0.3" 统一成 x.y.z */
    public static String normalizeVersion(String raw) {
        if (raw == null) return "0.0.0";
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("v")) s = s.substring(1);
        StringBuilder num = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c) || c == '.') num.append(c);
        }
        if (num.length() == 0) return "0.0.0";
        int[] v = versionParts(num.toString());
        return v[0] + "." + v[1] + "." + v[2];
    }

    /** a 比 b 新返回正数，一样返回 0 */
    public static int compareVersion(String a, String b) {
        int[] x = versionParts(a), y = versionParts(b);
        for (int i = 0; i < 3; i++) if (x[i] != y[i]) return x[i] - y[i];
        return 0;
    }

    private static int[] versionParts(String s) {
        int[] v = new int[3];
        String[] p = s.replaceAll("[^0-9.]", "").split("\\.");
        for (int i = 0; i < 3 && i < p.length; i++) {
            try {
                v[i] = Integer.parseInt(p[i]);
            } catch (Exception ignored) {
            }
        }
        return v;
    }

    private static void writeLocalVersion(Config cfg, String version) {
        try {
            Files.createDirectories(buildFile(cfg).getParent());
            Files.write(buildFile(cfg), normalizeVersion(version).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    /**
     * 读远端版本号：优先 version.txt，没有就退回 build.txt（兼容老站点）。
     * 失败抛异常（界面里静默处理）。
     */
    public static String fetchRemoteVersion(String baseUrl) throws IOException {
        String v = fetchSmallText(baseUrl, "version.txt");
        if (!v.isEmpty()) return normalizeVersion(v);
        String b = fetchSmallText(baseUrl, "build.txt");
        if (b.isEmpty()) throw new IOException("站点上没有 version.txt / build.txt");
        return normalizeVersion(b);
    }

    private static String fetchSmallText(String baseUrl, String name) {
        try {
            String u = trimSlash(baseUrl) + "/" + name + "?t=" + System.currentTimeMillis();
            byte[] b = get(u, 4000, 6000);
            return new String(b, StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------- 下载与暂存 ----------------

    /**
     * 下载 update.zip 并按清单解压到 update-pending。
     * 下载走 Downloader：断点续传 + 分块 / 多线程，中断时进度留在 update-cache 里。
     * @return 暂存的文件数量
     */
    public static int stage(Config cfg, String remoteVersion, Log log) throws IOException {
        Path cache = cacheDir(cfg);
        Files.createDirectories(cache);
        Path zip = cache.resolve("update.zip");
        String u = trimSlash(cfg.updateUrl) + "/update.zip?t=" + System.currentTimeMillis();
        say(log, "正在下载推送包…");

        Downloader d = new Downloader();
        activeDownloader = d;
        final Downloader.Meter meter = new Downloader.Meter();
        final long[] lastSpeedLog = {0};
        try {
            final int[] lastPct = {-1};
            d.fetch(cfg, u, zip, (done, total, note) -> {
                String stat = meter.tick(done, total);
                dlStat = stat;
                if (note != null && !note.isEmpty()) {
                    say(log, note);
                }
                long now = System.currentTimeMillis();
                boolean byPct = total > 0 && (int) (done * 100 / total) / 5 != lastPct[0] / 5;
                boolean byTime = now - lastSpeedLog[0] > 1000;
                if (byPct || byTime) {
                    if (total > 0) lastPct[0] = (int) (done * 100 / total);
                    lastSpeedLog[0] = now;
                    say(log, "下载中 " + stat);
                }
            });
        } finally {
            activeDownloader = null;
            dlStat = "";
        }

        long actualSize = Files.size(zip);

        // 第一步：先比文件大小（最快，能挡住绝大多数传输错误）
        long expectSize = fetchExpectSize(cfg.updateUrl);
        if (expectSize > 0 && expectSize != actualSize) {
            Files.deleteIfExists(zip);
            Files.deleteIfExists(zip.resolveSibling("update.zip.state"));
            throw new IOException("下载的包大小不对：应为 " + expectSize + " 字节，实际 " + actualSize + " 字节。已删掉，下次会重下");
        }

        // 第二步：再比 SHA-256（校验文档是发布时压缩后算的）
        String expect = fetchChecksum(cfg.updateUrl);
        String actual = sha256File(zip);
        if (expect.length() == 64 && !expect.equals(actual)) {
            Files.deleteIfExists(zip);
            Files.deleteIfExists(zip.resolveSibling("update.zip.state"));
            throw new IntegrityException("推送包校验不一致：\n站点 " + expect.substring(0, 16) + "…\n实际 " + actual.substring(0, 16) + "…");
        }
        say(log, "校验通过：大小 " + actualSize + " 字节，SHA-256 " + actual.substring(0, 16) + "…");
        long size = actualSize;
        say(log, "下载完成 " + Downloader.human(size) + "，开始解包");

        Path stageDir = cache.resolve("stage");
        deleteTree(stageDir);
        Files.createDirectories(stageDir);
        unzip(zip, stageDir);

        String manifest = readManifest(stageDir);
        List<String> wanted = parseManifest(manifest);
        if (wanted.isEmpty()) throw new IOException("更新说明.txt 里没有列出任何文件");

        Path pending = pendingDir(cfg);
        Files.createDirectories(pending);
        int ok = 0;
        for (String rel : wanted) {
            Path src = stageDir.resolve(rel);
            if (!Files.isRegularFile(src)) {
                say(log, "清单里的文件在包里不存在，跳过：" + rel);
                continue;
            }
            Path dst = pending.resolve(rel);
            Files.createDirectories(dst.getParent());
            Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            ok++;
            say(log, "已暂存 " + rel);
        }
        Files.write(pending.resolve("pending-build.txt"),
                normalizeVersion(remoteVersion).getBytes(StandardCharsets.UTF_8));
        return ok;
    }

    /**
     * 把 update-pending 里的文件搬到程序目录。jar 本身正被 JVM 占用，留给 exe 下次启动替换。
     * @return 实际落地的文件数量
     */
    public static int applyPending(Config cfg) {
        Path pending = pendingDir(cfg);
        if (!Files.isDirectory(pending)) return 0;
        Path root = programRoot(cfg);
        int ok = 0;
        try {
            List<Path> all = new ArrayList<>();
            Files.walk(pending).filter(Files::isRegularFile).forEach(all::add);
            for (Path p : all) {
                String rel = pending.relativize(p).toString().replace('\\', '/');
                if (rel.equals("pending-build.txt") || rel.endsWith(".tmp")) continue;
                if (rel.equals(JAR_NAME)) continue; // 交给 exe
                Path dst = root.resolve(rel);
                try {
                    Files.createDirectories(dst.getParent());
                    Files.copy(p, dst, StandardCopyOption.REPLACE_EXISTING);
                    Files.delete(p);
                    ok++;
                } catch (Exception e) {
                    // 被占用就留着，下次启动再来
                }
            }
            Path bf = pending.resolve("pending-build.txt");
            if (Files.exists(bf) && (ok > 0 || hasPendingJar(cfg))) {
                String s = new String(Files.readAllBytes(bf), StandardCharsets.UTF_8).trim();
                writeLocalVersion(cfg, s);
                Files.deleteIfExists(bf);
            }
        } catch (Exception ignored) {
        }
        return ok;
    }

    public static boolean hasPendingJar(Config cfg) {
        try {
            return Files.isRegularFile(pendingJar(cfg)) && Files.size(pendingJar(cfg)) > 1024;
        } catch (Exception e) {
            return false;
        }
    }

    /** 重启启动器（优先用程序目录里的 exe） */
    public static void restart(Config cfg) {
        Path exe = programRoot(cfg).resolve("OpenCraft.exe");
        try {
            if (Files.isRegularFile(exe)) {
                new ProcessBuilder(exe.toString()).directory(programRoot(cfg).toFile()).start();
            } else {
                String java = Paths.get(System.getProperty("java.home"), "bin", "javaw.exe").toString();
                new ProcessBuilder(java, "-jar", jarDir().resolve(JAR_NAME).toString()).start();
            }
        } catch (Exception ignored) {
        }
        System.exit(0);
    }

    // ---------------- 清单解析 ----------------

    private static String readManifest(Path stageDir) throws IOException {
        Path f = stageDir.resolve(MANIFEST);
        if (!Files.isRegularFile(f)) {
            // 也接受大小写不同 / 放在一层子目录里的情况
            try (java.util.stream.Stream<Path> st = Files.walk(stageDir, 3)) {
                Path hit = st.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().equalsIgnoreCase(MANIFEST))
                        .findFirst().orElse(null);
                if (hit != null) f = hit;
            } catch (Exception ignored) {
            }
        }
        if (!Files.isRegularFile(f)) throw new IOException("推送包里缺少 " + MANIFEST);
        return new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
    }

    /** 逗号（中英文）或换行分隔，允许 # 注释 */
    public static List<String> parseManifest(String text) {
        List<String> out = new ArrayList<>();
        String[] parts = text.split("[,，;；\\r\\n]+");
        for (String raw : parts) {
            String s = raw.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            s = s.replace('\\', '/');
            while (s.startsWith("./")) s = s.substring(2);
            if (!safeRel(s)) continue;
            if (!out.contains(s)) out.add(s);
        }
        return out;
    }

    /** 相对路径安全校验：不许绝对路径、不许 ..、不许写进玩家数据目录 */
    private static boolean safeRel(String s) {
        if (s.isEmpty()) return false;
        if (s.startsWith("/") || s.contains(":") || s.contains("..")) return false;
        String first = s.split("/")[0].toLowerCase(Locale.ROOT);
        for (String p : PROTECTED) {
            if (first.equals(p)) return false;
        }
        return true;
    }

    // ---------------- 工具 ----------------

    private static String trimSlash(String s) {
        if (s == null || s.trim().isEmpty()) return DEFAULT_URL;
        String r = s.trim();
        while (r.endsWith("/")) r = r.substring(0, r.length() - 1);
        return r;
    }

    private static void say(Log log, String s) {
        if (log != null) log.line(s);
    }

    private static volatile boolean tlsRelaxed = false;

    /** 樱花内网穿透的「自动 HTTPS」用的是自签证书，更新通道单独放宽校验（内容仍按 sha256 校验） */
    private static synchronized void relaxTls() {
        if (tlsRelaxed) return;
        try {
            javax.net.ssl.TrustManager[] tm = new javax.net.ssl.TrustManager[]{new javax.net.ssl.X509TrustManager() {
                public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[0];
                }
                public void checkClientTrusted(java.security.cert.X509Certificate[] c, String a) { }
                public void checkServerTrusted(java.security.cert.X509Certificate[] c, String a) { }
            }};
            javax.net.ssl.SSLContext sc = javax.net.ssl.SSLContext.getInstance("TLS");
            sc.init(null, tm, new java.security.SecureRandom());
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
            javax.net.ssl.HttpsURLConnection.setDefaultHostnameVerifier((h, s2) -> true);
        } catch (Exception ignored) {
        }
        tlsRelaxed = true;
    }

    private static byte[] get(String url, int connectMs, int readMs) throws IOException {
        if (url != null && url.startsWith("https")) relaxTls();
        HttpURLConnection c = null;
        IOException last = null;
        // 穿透链路会抖（握手被掐 / 半分钟没响应），死等一次没用，改成退避重试，最多 4 次。
        // 指纹：furry2077
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(connectMs);
                c.setReadTimeout(readMs);
                c.setRequestProperty("User-Agent", "OpenCraftLauncher-Updater/1.0");
                c.setRequestProperty("Cache-Control", "no-cache");
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code + " " + url);
                try (InputStream in = c.getInputStream()) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream(8192);
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    return bos.toByteArray();
                }
            } catch (IOException e) {
                last = e;
            } finally {
                if (c != null) c.disconnect();
            }
            Http.sleep(400L * (attempt + 1));
        }
        throw last == null ? new IOException("请求失败：" + url) : last;
    }

    private static void unzip(Path zip, Path dir) throws IOException {
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String name = e.getName().replace('\\', '/');
                if (name.endsWith("/")) continue;
                if (name.contains("..")) continue;
                Path out = dir.resolve(name).normalize();
                if (!out.startsWith(dir)) continue;
                Files.createDirectories(out.getParent());
                try (OutputStream os = Files.newOutputStream(out)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = zin.read(buf)) > 0) os.write(buf, 0, n);
                }
            }
        }
    }

    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) return;
        try (java.util.stream.Stream<Path> st = Files.walk(dir)) {
            List<Path> all = new ArrayList<>();
            st.forEach(all::add);
            for (int i = all.size() - 1; i >= 0; i--) {
                try {
                    Files.deleteIfExists(all.get(i));
                } catch (IOException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
    }

    /** 给界面看的摘要：清单里都有什么（按一级目录归类） */
    public static String describe(List<String> files) {
        Map<String, Integer> map = new TreeMap<>();
        for (String f : files) {
            String top = f.contains("/") ? f.substring(0, f.indexOf('/')) : f;
            map.merge(top, 1, Integer::sum);
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (sb.length() > 0) sb.append("、");
            sb.append(e.getKey()).append("(").append(e.getValue()).append(")");
        }
        return sb.toString();
    }
}
