package org.opencraft;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Forge / NeoForge 安装器。
 * 思路：官方 installer jar 支持 headless `--install client`，跑完会产出
 * versions/<id>/<id>.json 与 libraries/，复制进我们的目录即可被 resolve() 继承。
 */
public final class LoaderInstaller {

    private static final Pattern VER = Pattern.compile("<version>([^<]+)</version>");

    private LoaderInstaller() {}

    // ---------------- 版本查询 ----------------

    static String forgeBase(Config cfg) {
        return "bmclapi".equalsIgnoreCase(cfg.source)
                ? "https://bmclapi2.bangbang93.com/maven/net/minecraftforge/forge"
                : "https://maven.minecraftforge.net/net/minecraftforge/forge";
    }

    static String neoBase(Config cfg) {
        return "bmclapi".equalsIgnoreCase(cfg.source)
                ? "https://bmclapi2.bangbang93.com/maven/net/neoforged/neoforge"
                : "https://maven.neoforged.net/releases/net/neoforged/neoforge";
    }

    public static String latestForge(Config cfg, String mc) throws IOException {
        String xml = Http.text(forgeBase(cfg) + "/maven-metadata.xml", "official");
        List<String> cands = new ArrayList<>();
        Matcher m = VER.matcher(xml);
        while (m.find()) {
            String v = m.group(1).trim();
            if (v.startsWith(mc + "-")) cands.add(v);
        }
        if (cands.isEmpty()) throw new IOException("Forge 没有适配 " + mc + " 的版本");
        return cands.get(cands.size() - 1);
    }

    /** Forge 官方推荐的版本（promotions_slim.json 的 <mc>-recommended）。 */
    public static String forgeRecommended(Config cfg, String mc) {
        try {
            String base = "bmclapi".equalsIgnoreCase(cfg.source)
                    ? "https://bmclapi2.bangbang93.com/maven/net/minecraftforge/forge"
                    : "https://files.minecraftforge.net/net/minecraftforge/forge";
            String raw = Http.text(base + "/promotions_slim.json", "official");
            Map<String, Object> promos = Json.obj(Json.obj(Json.parse(raw)).get("promos"));
            String v = Json.str(promos.get(mc + "-recommended"));
            return v.isEmpty() ? null : v;
        } catch (Exception e) {
            return null;
        }
    }

    public static String latestNeoForge(Config cfg, String mc) throws IOException {
        String xml = Http.text(neoBase(cfg) + "/maven-metadata.xml", "official");
        String prefix = neoPrefix(mc);
        List<String> cands = new ArrayList<>();
        Matcher m = VER.matcher(xml);
        while (m.find()) {
            String v = m.group(1).trim();
            if (v.startsWith(prefix) && !v.contains("beta")) cands.add(v);
        }
        if (cands.isEmpty()) throw new IOException("NeoForge 没有适配 " + mc + " 的稳定版本（前缀 " + prefix + "）");
        return cands.get(cands.size() - 1);
    }

    /** 1.21.1 → 21.1.  /  1.21 → 21.0.  /  1.20.4 → 20.4. */
    public static String neoPrefix(String mc) {
        String[] p = mc.split("\\.");
        if (p.length >= 3) return p[1] + "." + p[2] + ".";
        if (p.length == 2) return p[1] + ".0.";
        return mc + ".";
    }

    // ---------------- 安装 ----------------

    public static String installForge(Config cfg, VersionManager vm, String mc, VersionManager.Listener l) throws IOException {
        return installForge(cfg, vm, mc, latestForge(cfg, mc), l);
    }

    /** 安装指定 Forge 版本（界面里选的那个）。 */
    public static String installForge(Config cfg, VersionManager vm, String mc, String version,
                                      VersionManager.Listener l) throws IOException {
        String fv = version == null || version.isEmpty() ? latestForge(cfg, mc) : version;
        if (fv.startsWith(mc + "-")) fv = fv.substring(mc.length() + 1);
        l.log("Forge 版本 " + fv);
        String url = forgeBase(cfg) + "/" + mc + "-" + fv + "/forge-" + mc + "-" + fv + "-installer.jar";
        return runInstaller(cfg, vm, url, "forge-" + mc + "-" + fv, l);
    }

    public static String installNeoForge(Config cfg, VersionManager vm, String mc, VersionManager.Listener l) throws IOException {
        return installNeoForge(cfg, vm, mc, latestNeoForge(cfg, mc), l);
    }

    /** 安装指定 NeoForge 版本。 */
    public static String installNeoForge(Config cfg, VersionManager vm, String mc, String version,
                                         VersionManager.Listener l) throws IOException {
        String nv = version == null || version.isEmpty() ? latestNeoForge(cfg, mc) : version;
        l.log("NeoForge 版本 " + nv);
        String url = neoBase(cfg) + "/" + nv + "/neoforge-" + nv + "-installer.jar";
        return runInstaller(cfg, vm, url, "neoforge-" + nv, l);
    }

    private static String runInstaller(Config cfg, VersionManager vm, String installerUrl,
                                       String idHint, VersionManager.Listener l) throws IOException {
        Path tmp = vm.root().resolve(".install-" + idHint.replaceAll("[^A-Za-z0-9.-]", "_"));
        Files.createDirectories(tmp);
        // installer 需要 launcher_profiles.json 才肯跑
        Files.write(tmp.resolve("launcher_profiles.json"),
                "{\"profiles\":{},\"settings\":{},\"version\":1}".getBytes(StandardCharsets.UTF_8));

        Path jar = tmp.resolve("installer.jar");
        l.log("下载安装器 " + installerUrl);
        Http.download(installerUrl, jar, 0, null);

        StringBuilder tail = new StringBuilder();
        l.log("运行安装器（可能耗时数分钟）...");
        int code = exec(cfg, jar, tmp, true, l, tail);
        if (code != 0) {
            l.log("安装器不接受 --installClient，改用 --install client 重试...");
            code = exec(cfg, jar, tmp, false, l, tail);
        }
        if (code != 0) throw new IOException("安装器退出码 " + code + "：\n" + tail);

        // 找产出的版本目录
        Path versionsTmp = tmp.resolve("versions");
        if (!Files.isDirectory(versionsTmp)) throw new IOException("安装器没有产出 versions 目录");
        String producedId = null;
        try (java.util.stream.Stream<Path> s = Files.list(versionsTmp)) {
            for (Path d : s.toArray(Path[]::new)) {
                producedId = d.getFileName().toString();
            }
        }
        if (producedId == null) throw new IOException("安装器没有产出任何版本");

        // 复制 versions/<id>
        Path dest = vm.versionsDir().resolve(producedId);
        Files.createDirectories(dest);
        try (java.util.stream.Stream<Path> s = Files.walk(versionsTmp.resolve(producedId))) {
            for (Path src : s.toArray(Path[]::new)) {
                if (Files.isDirectory(src)) continue;
                Path rel = versionsTmp.resolve(producedId).relativize(src);
                Path target = dest.resolve(rel);
                Files.createDirectories(target.getParent());
                Files.copy(src, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        // 合并 libraries
        Path libsTmp = tmp.resolve("libraries");
        if (Files.isDirectory(libsTmp)) {
            try (java.util.stream.Stream<Path> s = Files.walk(libsTmp)) {
                for (Path src : s.toArray(Path[]::new)) {
                    if (Files.isDirectory(src)) continue;
                    Path rel = libsTmp.relativize(src);
                    Path target = vm.librariesDir().resolve(rel);
                    Files.createDirectories(target.getParent());
                    Files.copy(src, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }

        deleteDir(tmp);
        l.log("安装完成：" + producedId);
        return producedId;
    }


    /** forge 系安装器用 --installClient <dir>；部分分支用 --install client <dir> */
    private static int exec(Config cfg, Path jar, Path dir, boolean installClientStyle,
                            VersionManager.Listener l, StringBuilder tail) throws IOException {
        List<String> cmd = new ArrayList<>();
        cmd.add(javaCmd(cfg));
        cmd.add("-jar");
        cmd.add(jar.toString());
        if (installClientStyle) {
            cmd.add("--installClient");
            cmd.add(dir.toString());
        } else {
            cmd.add("--install");
            cmd.add("client");
            cmd.add(dir.toString());
        }
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        pb.directory(dir.toFile());
        Process p = pb.start();
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                l.log(line);
                tail.append(line).append('\n');
                if (tail.length() > 8000) tail.delete(0, tail.length() - 5000);
            }
        }
        try {
            return p.waitFor();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("安装器被中断", ie);
        }
    }

    private static String javaCmd(Config cfg) {
        if (cfg.javaPath != null && !cfg.javaPath.trim().isEmpty()) {
            File f = new File(cfg.javaPath.trim());
            if (f.exists()) return f.getAbsolutePath();
        }
        Path p = Paths.get(System.getProperty("java.home"), "bin",
                VersionManager.osName().equals("windows") ? "java.exe" : "java");
        return Files.exists(p) ? p.toString() : "java";
    }

    private static void deleteDir(Path dir) {
        try (java.util.stream.Stream<Path> s = Files.walk(dir)) {
            s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
