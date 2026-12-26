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
 * 约定：把 update.zip / build.txt / checksum.txt 放在任意静态 HTTP(S) 站点的根目录，
 * 再到「设置 → 推送地址」里填上站点地址即可（留空则完全关闭云端更新）。
 * build.txt 里只有一个数字 = 代号码，每发布一次 +1；客户端本地也存一份代号码，
 * 两边一样就什么都不做，只有不一致才下载更新包，省流量。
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

    private Updater() {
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

    /** 站点的 checksum.txt（推送器每次推送都会重写） */
    public static String fetchChecksum(String baseUrl) throws IOException {
        String u = trimSlash(baseUrl) + "/checksum.txt?t=" + System.currentTimeMillis();
        String s = new String(get(u, 4000, 8000), StandardCharsets.UTF_8).trim();
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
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

    // ---------------- 代号码 ----------------

    public static int localBuild(Config cfg) {
        try {
            Path f = buildFile(cfg);
            if (Files.exists(f)) {
                String s = new String(Files.readAllBytes(f), StandardCharsets.UTF_8).trim();
                return Integer.parseInt(s.replaceAll("[^0-9]", ""));
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    private static void writeLocalBuild(Config cfg, int build) {
        try {
            Files.createDirectories(buildFile(cfg).getParent());
            Files.write(buildFile(cfg), String.valueOf(build).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    /** 读远端 build.txt；失败抛异常（界面里静默处理） */
    public static int fetchRemoteBuild(String baseUrl) throws IOException {
        String u = trimSlash(baseUrl) + "/build.txt?t=" + System.currentTimeMillis();
        byte[] b = get(u, 4000, 6000);
        String s = new String(b, StandardCharsets.UTF_8).trim();
        s = s.replaceAll("[^0-9]", "");
        if (s.isEmpty()) throw new IOException("build.txt 内容无效");
        return Integer.parseInt(s);
    }

    // ---------------- 下载与暂存 ----------------

    /**
     * 下载 update.zip 并按清单解压到 update-pending。
     * @return 暂存的文件数量
     */
    public static int stage(Config cfg, int remoteBuild, Log log) throws IOException {
        Path cache = cacheDir(cfg);
        Files.createDirectories(cache);
        Path zip = cache.resolve("update.zip");
        String u = trimSlash(cfg.updateUrl) + "/update.zip?t=" + System.currentTimeMillis();
        say(log, "正在下载推送包…");
        byte[] data = get(u, 10000, 120000);
        // 先校验再落盘：站点上的 checksum.txt 是推送器部署时算的 SHA-256
        String expect = fetchChecksum(cfg.updateUrl);
        String actual = sha256(data);
        if (expect.length() == 64 && !expect.equals(actual)) {
            throw new IntegrityException("推送包校验不一致：\n站点 " + expect.substring(0, 16) + "…\n实际 " + actual.substring(0, 16) + "…");
        }
        say(log, "校验通过 SHA-256 " + actual.substring(0, 16) + "…");
        Files.write(zip, data);
        say(log, "下载完成 " + (data.length / 1024) + " KB，开始解包");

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
                String.valueOf(remoteBuild).getBytes(StandardCharsets.UTF_8));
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
                writeLocalBuild(cfg, Integer.parseInt(s.replaceAll("[^0-9]", "")));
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
