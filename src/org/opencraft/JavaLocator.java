package org.opencraft;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Java 定位：扫盘找已装 JDK/JRE，按游戏版本算需要的主版本号，
 * 找不到就用 Adoptium 官方接口自动下载并解压，全程不需要管理员权限。
 */
public final class JavaLocator {

    public static final class Found implements Comparable<Found> {
        public final String path;
        public final int major;

        Found(String path, int major) {
            this.path = path;
            this.major = major;
        }

        @Override
        public int compareTo(Found o) {
            return Integer.compare(major, o.major);
        }

        @Override
        public String toString() {
            return "Java " + major + " · " + path;
        }
    }

    private JavaLocator() {}

    /** MC 版本 → 需要的最小 Java 主版本。 */
    public static int requiredMajor(String mcVersion) {
        try {
            String v = mcVersion == null ? "" : mcVersion.trim();
            if (v.isEmpty()) return 17;
            String[] p = v.split("\\.");
            int a = Integer.parseInt(p[0]);
            int b = p.length > 1 ? Integer.parseInt(digits(p[1])) : 0;
            int c = p.length > 2 ? Integer.parseInt(digits(p[2])) : 0;
            if (a >= 26) return 25;                   // 26.x 起（2026 之后的版本号）需要 Java 25
            if (a >= 2) return 21;                    // 其它新式版本号
            if (b >= 21) return 21;                   // 1.21+
            if (b == 20 && c >= 5) return 21;         // 1.20.5 / 1.20.6
            if (b >= 17) return 17;                   // 1.17 ~ 1.20.4
            return 8;                                 // 1.16.5 及以下
        } catch (Exception e) {
            return 17;
        }
    }

    private static String digits(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (Character.isDigit(ch)) sb.append(ch);
            else break;
        }
        return sb.length() == 0 ? "0" : sb.toString();
    }

    private static boolean isWin() {
        return "windows".equals(VersionManager.osName());
    }

    private static String exeName() {
        return isWin() ? "java.exe" : "java";
    }

    /** 读 java -version 的第一行拿主版本；失败返回 -1。 */
    public static int majorOf(String javaExe) {
        if (javaExe == null || javaExe.trim().isEmpty()) return -1;
        Process p = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(javaExe, "-version");
            pb.redirectErrorStream(true);
            p = pb.start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            if (line == null) return -1;
            int i = line.indexOf('"');
            int j = i >= 0 ? line.indexOf('"', i + 1) : -1;
            String ver = (i >= 0 && j > i) ? line.substring(i + 1, j) : line.trim();
            String[] parts = ver.split("[.\\-_]");
            int first = Integer.parseInt(digits(parts[0]));
            if (first == 1 && parts.length > 1) return Integer.parseInt(digits(parts[1]));
            return first;
        } catch (Exception e) {
            return -1;
        } finally {
            if (p != null) try { p.destroy(); } catch (Exception ignored) {}
        }
    }

    /** 扫一遍本机所有可能的 Java。 */
    public static List<Found> scan() {
        Set<String> candidates = new LinkedHashSet<>();
        String home = System.getProperty("user.home");
        String exe = exeName();

        // 1) JAVA_HOME
        String jh = System.getenv("JAVA_HOME");
        if (jh != null && !jh.trim().isEmpty()) candidates.add(Paths.get(jh.trim(), "bin", exe).toString());

        // 2) PATH
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String part : pathEnv.split(java.io.File.pathSeparator)) {
                if (part == null || part.trim().isEmpty()) continue;
                candidates.add(Paths.get(part.trim(), exe).toString());
            }
        }

        // 3) 常见安装根目录
        List<String> roots = new ArrayList<>();
        if (isWin()) {
            String pf = System.getenv("ProgramFiles");
            String pf86 = System.getenv("ProgramFiles(x86)");
            String local = System.getenv("LOCALAPPDATA");
            // Windows 上 MC 在 %APPDATA%\\.minecraft，不是 user.home
            String appData = System.getenv("APPDATA");
            String mcBase = (appData != null && !appData.trim().isEmpty() ? appData : home) + "\\.minecraft";
            String mcHome = mcBase + "\\runtime";
            if (pf != null) {
                roots.add(pf + "\\Java");
                roots.add(pf + "\\Eclipse Adoptium");
                roots.add(pf + "\\BellSoft");
                roots.add(pf + "\\Zulu");
                roots.add(pf + "\\Amazon Corretto");
                roots.add(pf + "\\Microsoft");
                roots.add(pf + "\\Semeru");
                roots.add(pf + "\\JetBrains");
                roots.add(pf + "\\ojdkbuild");
            }
            if (pf86 != null) {
                roots.add(pf86 + "\\Java");
                roots.add(pf86 + "\\Eclipse Adoptium");
            }
            if (local != null) {
                roots.add(local + "\\Programs");
                roots.add(local + "\\Programs\\Eclipse Adoptium");
            }
            roots.add(mcHome);
            for (String r : new String[]{"java-runtime-epsilon", "java-runtime-delta",
                    "java-runtime-gamma", "java-runtime-beta", "jre-legacy"}) {
                candidates.add(mcHome + "\\" + r + "\\bin\\" + exe);
            }
            candidates.add(System.getProperty("user.dir") + "\\runtime\\bin\\" + exe);
            candidates.addAll(osCandidates());
        } else if ("osx".equals(VersionManager.osName())) {
            roots.add("/Library/Java/JavaVirtualMachines");
            roots.add("/System/Volumes/Data/Library/Java/JavaVirtualMachines");
            roots.add(home + "/Library/Java/JavaVirtualMachines");
        } else {
            roots.add("/usr/lib/jvm");
            roots.add("/usr/java");
            roots.add("/opt");
            roots.add(home + "/.jdks");
            roots.add(home + "/.sdkman/candidates/java");
        }

        for (String r : roots) {
            Path rp = Paths.get(r);
            if (!Files.isDirectory(rp)) continue;
            try {
                Files.walk(rp, 4)
                        .filter(Files::isRegularFile)
                        .filter(f -> f.getFileName().toString().equals(exe))
                        .forEach(f -> candidates.add(f.toString()));
            } catch (Exception ignored) {
            }
        }

        List<Found> out = new ArrayList<>();
        Set<String> seenMajorPath = new LinkedHashSet<>();
        for (String c : candidates) {
            Path p = Paths.get(c);
            if (!Files.isRegularFile(p)) continue;
            String key;
            try {
                key = p.toRealPath().toString();   // /usr/bin/java 与 /bin/java 是同一份
            } catch (Exception e) {
                key = p.toAbsolutePath().toString();
            }
            if (!seenMajorPath.add(key)) continue;
            int major = majorOf(p.toString());
            if (major > 0) out.add(new Found(p.toAbsolutePath().toString(), major));
        }
        Collections.sort(out);
        return out;
    }

    /** Windows 注册表里登记的 Java（reg.exe 查询，失败就跳过）。 */
    private static List<String> osCandidates() {
        List<String> res = new ArrayList<>();
        String[] queries = {
            "HKLM\\SOFTWARE\\JavaSoft\\JDK",
            "HKLM\\SOFTWARE\\JavaSoft\\Java Runtime Environment",
            "HKLM\\SOFTWARE\\WOW6432Node\\JavaSoft\\JDK",
            "HKCU\\SOFTWARE\\JavaSoft\\JDK"
        };
        for (String q : queries) {
            try {
                ProcessBuilder pb = new ProcessBuilder("reg", "query", q, "/s", "/v", "JavaHome");
                pb.redirectErrorStream(true);
                Process p = pb.start();
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                while ((line = r.readLine()) != null) {
                    String t = line.trim();
                    int idx = t.indexOf("REG_SZ");
                    if (idx < 0) continue;
                    String homeVal = t.substring(idx + 6).trim();
                    if (!homeVal.isEmpty()) res.add(Paths.get(homeVal, "bin", "java.exe").toString());
                }
                p.waitFor();
            } catch (Exception ignored) {
            }
        }
        return res;
    }

    /** 在已装列表里挑最合适的：优先正好等于需要的版本，其次是最小的更高版本。 */
    public static Found best(List<Found> all, int need) {
        Found exact = null;
        Found higher = null;
        for (Found f : all) {
            if (f.major == need) {
                if (exact == null) exact = f;
            } else if (f.major > need && (higher == null || f.major < higher.major)) {
                higher = f;
            }
        }
        return exact != null ? exact : higher;
    }

    /**
     * 保证有能用的 Java：本机有就返回，没有就自动下载。
     * 返回 java 可执行文件路径。
     */
    public static String ensure(Config cfg, String mcVersion, Consumer<String> sink) throws IOException {
        int need = requiredMajor(mcVersion);

        // 用户手动指定且存在的，优先用
        if (cfg.javaPath != null && !cfg.javaPath.trim().isEmpty()) {
            Path p = Paths.get(cfg.javaPath.trim());
            if (Files.isRegularFile(p)) {
                int m = majorOf(p.toString());
                if (m >= need && m > 0) {
                    if (sink != null) sink.accept("[Java] 使用手动指定的 Java " + m + " → " + p);
                    return p.toString();
                }
                if (sink != null) {
                    sink.accept("[Java] 手动指定的版本是 " + (m > 0 ? String.valueOf(m) : "未知")
                            + "，" + mcVersion + " 需要 " + need + "，改为自动寻找");
                }
            }
        }

        if (sink != null) sink.accept("[Java] 扫描本机 Java ...");
        List<Found> all = scan();
        if (sink != null) {
            if (all.isEmpty()) sink.accept("[Java] 本机没有找到任何 Java");
            else for (Found f : all) sink.accept("[Java] 发现 " + f.major + " → " + f.path);
        }
        Found f = best(all, need);
        // 只有「高太多」的版本时（比如只装了 Java 25 而游戏要 21），模组/ASM 容易炸，
        // 这种情况优先下精确版本，而不是硬用高版本。
        if (f != null && f.major != need && f.major > need + 1) {
            if (sink != null) {
                sink.accept("[Java] 本机只有 Java " + f.major + "，比 " + mcVersion + " 需要的 " + need
                        + " 高太多，改下精确版本更稳");
            }
            f = null;
        }
        if (f != null) {
            if (sink != null) sink.accept("[Java] 选用 Java " + f.major + "（" + mcVersion + " 需要 " + need + "）");
            return f.path;
        }

        if (sink != null) sink.accept("[Java] 没有满足 Java " + need + " 的运行时，开始自动下载（约 40-90MB）...");
        String downloaded = download(cfg, need, sink);
        if (sink != null) sink.accept("[Java] 自动下载完成 → " + downloaded);
        return downloaded;
    }

    private static final java.util.Map<Integer, String> CACHE = new java.util.HashMap<>();

    /**
     * 按版本 json 里声明的 javaVersion 选运行时（HMCL / PCL 都是这么干的）。
     * 顺序：本机正好需要的 → 本机最低的更高版本 → 自动下载需要的版本。
     */
    public static String ensureMajor(Config cfg, int need, String label, Consumer<String> sink) {
        if (need <= 0) need = 21;
        synchronized (CACHE) {
            String hit = CACHE.get(need);
            if (hit != null && Files.isRegularFile(Paths.get(hit))) return hit;
        }
        // 用户手动指定且版本够，就用手动指定的
        if (cfg.javaPath != null && !cfg.javaPath.trim().isEmpty()) {
            Path p = Paths.get(cfg.javaPath.trim());
            if (Files.isRegularFile(p)) {
                int m = majorOf(p.toString());
                if (m >= need) {
                    if (sink != null) sink.accept("[Java] " + label + " 需要 " + need + "，用手动指定的 Java " + m);
                    synchronized (CACHE) { CACHE.put(need, p.toString()); }
                    return p.toString();
                }
            }
        }
        if (sink != null) sink.accept("[Java] " + label + " 需要 Java " + need + "，扫描本机 ...");
        List<Found> all = scan();
        if (sink != null) {
            if (all.isEmpty()) sink.accept("[Java] 本机没有找到任何 Java，准备自动下载 " + need);
            else for (Found f : all) sink.accept("[Java] 发现 " + f.major + " → " + f.path);
        }
        Found f = best(all, need);
        if (f != null) {
            if (sink != null) sink.accept("[Java] 选用 Java " + f.major + "（" + label + " 需要 " + need + "）");
            synchronized (CACHE) { CACHE.put(need, f.path); }
            return f.path;
        }
        try {
            if (sink != null) sink.accept("[Java] 没有满足 Java " + need + " 的运行时，自动下载 Temurin " + need + " ...");
            String got = download(cfg, need, sink);
            synchronized (CACHE) { CACHE.put(need, got); }
            return got;
        } catch (Exception e) {
            if (sink != null) sink.accept("[Java] 自动下载失败：" + e.getMessage() + "（先退回本机任意可用 Java）");
            if (!all.isEmpty()) {
                Found any = all.get(all.size() - 1);
                synchronized (CACHE) { CACHE.put(need, any.path); }
                return any.path;
            }
            String home = System.getProperty("java.home");
            return Paths.get(home, "bin", exeName()).toString();
        }
    }

    /** 从 Adoptium 下载 Temurin JRE 并解压到 ~/.opencraft/java/<major>。 */
    public static String download(Config cfg, int major, Consumer<String> sink) throws IOException {
        String os = VersionManager.osName();
        String apiOs = "osx".equals(os) ? "mac" : os;
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String apiArch = (arch.contains("aarch64") || arch.contains("arm64")) ? "aarch64" : "x64";

        String url = "https://api.adoptium.net/v3/binary/latest/" + major + "/ga/"
                + apiOs + "/" + apiArch + "/jre/hotspot/normal/eclipse?project=jdk";

        Path base = cfg.rootPath().resolve("java");
        Files.createDirectories(base);
        // Adoptium 在 Windows 给 zip，Linux/macOS 给 tar.gz
        String ext = isWin() ? ".zip" : ".tar.gz";
        Path archive = base.resolve("temurin-" + major + ext);

        downloadFile(url, archive, sink);
        if (sink != null) sink.accept("[Java] 下载完成，解压中 ...");
        String exe = installArchive(cfg, archive, major);
        try { Files.deleteIfExists(archive); } catch (IOException ignored) {}
        return exe;
    }

    /** 把下载好的归档解到 ~/.opencraft/java/&lt;major&gt; 并返回 java 路径。 */
    public static String installArchive(Config cfg, Path archive, int major) throws IOException {
        Path base = cfg.rootPath().resolve("java");
        Files.createDirectories(base);
        Path dir = base.resolve(String.valueOf(major));
        if (Files.exists(dir)) deleteTree(dir);
        Files.createDirectories(dir);

        if (isWin()) unzip(archive, dir);
        else untar(archive, dir);

        String exe = findJava(dir);
        if (exe == null) throw new IOException("解压后没找到 java 可执行文件，目录: " + dir);
        if (!isWin()) {
            try {
                Files.setPosixFilePermissions(Paths.get(exe),
                        java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
            } catch (Exception ignored) {}
        }
        return exe;
    }

    private static void downloadFile(String url, Path dest, Consumer<String> sink) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", "OpenCraftLauncher/1.2");
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                long total = c.getContentLengthLong();
                long done = 0;
                long nextReport = 0;
                try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(dest)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (sink != null && done >= nextReport) {
                            nextReport = done + 8L * 1024 * 1024;
                            int pct = total > 0 ? (int) (done * 100 / total) : -1;
                            sink.accept("[Java] 已下载 " + (done / 1048576) + "MB"
                                    + (pct >= 0 ? " / " + (total / 1048576) + "MB (" + pct + "%)" : ""));
                        }
                    }
                }
                if (total > 0 && done < total) throw new IOException("下载不完整: " + done + "/" + total);
                return;
            } catch (IOException e) {
                last = e;
            } finally {
                if (c != null) c.disconnect();
            }
            Http.sleep(500L * (attempt + 1));
        }
        throw last == null ? new IOException("下载失败: " + url) : last;
    }

    /** Linux / macOS 用系统自带 tar 解 tar.gz。 */
    private static void untar(Path archive, Path target) throws IOException {
        Process p = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("tar", "-xzf", archive.toAbsolutePath().toString(),
                    "-C", target.toAbsolutePath().toString());
            pb.redirectErrorStream(true);
            p = pb.start();
            String out = new String(p.getInputStream().readAllBytes());
            int code = p.waitFor();
            if (code != 0) throw new IOException("解压失败(" + code + "): " + out.trim());
        } catch (IOException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("解压被中断");
        } finally {
            if (p != null) try { p.destroy(); } catch (Exception ignored) {}
        }
    }

    private static void unzip(Path zip, Path target) throws IOException {        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            byte[] buf = new byte[64 * 1024];
            while ((entry = zis.getNextEntry()) != null) {
                Path out = target.resolve(entry.getName()).normalize();
                if (!out.startsWith(target)) {
                    zis.closeEntry();
                    continue;
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    try (OutputStream os = Files.newOutputStream(out)) {
                        int n;
                        while ((n = zis.read(buf)) > 0) os.write(buf, 0, n);
                    }
                    if (!isWin() && entry.getName().endsWith("java")) {
                        try {
                            Files.setPosixFilePermissions(out,
                                    java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
                        } catch (Exception ignored) {}
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private static String findJava(Path dir) {
        try {
            return Files.walk(dir, 5)
                    .filter(Files::isRegularFile)
                    .filter(f -> f.getFileName().toString().equals(exeName()))
                    .filter(f -> f.getParent() != null && "bin".equals(f.getParent().getFileName().toString()))
                    .map(Path::toString)
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static void deleteTree(Path dir) {
        try {
            Files.walk(dir)
                    .sorted((a, b) -> b.getNameCount() - a.getNameCount())
                    .forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} });
        } catch (IOException ignored) {}
    }
}
