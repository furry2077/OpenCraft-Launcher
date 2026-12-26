package org.opencraft;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 服务端下载与启动脚本生成。
 * 可用通道：原版（Mojang）、Purpur（Paper 系，插件通用）、Fabric 服务端。
 * 混合核心（Youer / Silkard / Mohist / Arclight）没有稳定公开 API，只给下载入口。
 *
 * 生成的 start.bat 里写的是「配置里的 Java 绝对路径」，不是裸 java，
 * 这样机器 PATH 里没有 java 也能双击起来。
 */
public final class ServerManager {

    private ServerManager() {}

    public static Path install(Config cfg, VersionManager vm, String mc, String type, int port,
                               int memoryMb, boolean eulaAgreed, boolean onlineMode,
                               VersionManager.Listener l) throws IOException {
        Path dir = vm.root().resolve("servers").resolve(mc + "-" + type);
        Files.createDirectories(dir);

        String javaExe = javaExe(cfg);
        l.log("使用 Java：" + javaExe);

        if ("purpur".equals(type)) {
            l.log("下载 Purpur " + mc);
            Http.downloadStreaming("https://api.purpurmc.org/v2/purpur/" + mc + "/latest/download",
                    dir.resolve("server.jar"), 0, progress(l, "Purpur " + mc));
        } else if ("fabric".equals(type)) {
            installFabric(cfg, mc, dir, javaExe, l);
        } else {
            l.log("下载原版服务端 " + mc);
            Map<String, Object> json = vm.versionJson(mc, false);
            Map<String, Object> server = Json.obj(Json.obj(json.get("downloads")).get("server"));
            String url = Json.str(server.get("url"));
            if (url.isEmpty()) {
                throw new IOException("该版本官方没有独立 server.jar（1.13 以前）。"
                        + "请到 minecraft.net 下官方 installer 安装，启动器暂不代装。");
            }
            long size = (long) Json.num(server.get("size"));
            Http.downloadStreaming(url, dir.resolve("server.jar"), size, progress(l, "原版服务端 " + mc));
        }

        writeFiles(dir, port, memoryMb, javaExe, eulaAgreed, onlineMode);
        l.log("服务端已就绪：" + dir);
        return dir;
    }

    /** 下载进度：大约每秒一行，带已下/总量/速度 */
    private static Http.Progress progress(VersionManager.Listener l, String what) {
        final long[] last = {0};
        final long[] lastDone = {0};
        return (done, total) -> {
            long now = System.currentTimeMillis();
            if (now - last[0] < 800 && done < total) return;
            long dt = last[0] == 0 ? 800 : Math.max(200, now - last[0]);
            double speed = (done - lastDone[0]) * 1000.0 / dt;
            last[0] = now;
            lastDone[0] = done;
            String pct = total > 0 ? (done * 100 / total) + "%" : "?";
            l.log("  " + what + "  " + pct + "  " + Downloader.human(done)
                    + (total > 0 ? " / " + Downloader.human(total) : "")
                    + "  " + Downloader.human((long) speed) + "/s");
        };
    }

    private static void installFabric(Config cfg, String mc, Path dir,
                                      String javaExe, VersionManager.Listener l) throws IOException {
        String installerVer = latestInstaller();
        l.log("Fabric 服务端安装器 " + installerVer);
        Path jar = dir.resolve("fabric-installer.jar");
        Http.downloadStreaming("https://maven.fabricmc.net/net/fabricmc/fabric-installer/" + installerVer
                + "/fabric-installer-" + installerVer + ".jar", jar, 0, progress(l, "Fabric 安装器"));

        String loader;
        try {
            loader = FabricSupport.latestLoader(mc);
        } catch (IOException e) {
            loader = null;
            l.log("拿不到 loader 版本，交给安装器自动选择");
        }

        List<String> cmd = new java.util.ArrayList<>();
        cmd.add(javaExe);
        cmd.add("-jar");
        cmd.add(jar.toString());
        cmd.add("server");
        cmd.add("-mcversion");
        cmd.add(mc);
        if (loader != null) {
            cmd.add("-loader");
            cmd.add(loader);
        }
        cmd.add("-downloadMinecraft");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        pb.directory(dir.toFile());
        Process p = pb.start();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) l.log(line);
        }
        try {
            int code = p.waitFor();
            if (code != 0) throw new IOException("Fabric 服务端安装器退出码 " + code);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("被中断", ie);
        }
        Files.deleteIfExists(jar);

        // 2.x 安装器的产物：fabric-server-launch.jar（小启动壳）+ libraries/ + versions/
        Path launch = dir.resolve("fabric-server-launch.jar");
        if (!Files.exists(launch)) {
            throw new IOException("安装器没生成 fabric-server-launch.jar，服务端不完整");
        }
        l.log("Fabric 服务端入口：" + launch.getFileName());
    }

    static String latestInstaller() throws IOException {
        String xml = Http.text("https://maven.fabricmc.net/net/fabricmc/fabric-installer/maven-metadata.xml", "official");
        Matcher m = Pattern.compile("<latest>([^<]+)</latest>").matcher(xml);
        if (m.find()) return m.group(1).trim();
        throw new IOException("拿不到 fabric-installer 版本");
    }

    /**
     * 写 start.bat / start.sh / server.properties / eula.txt。
     * eula=true 只在用户勾了「已阅读并同意」时才写。
     */
    private static void writeFiles(Path dir, int port, int memoryMb, String javaExe,
                                   boolean eulaAgreed, boolean onlineMode) throws IOException {
        String jarName = Files.exists(dir.resolve("fabric-server-launch.jar"))
                ? "fabric-server-launch.jar" : "server.jar";

        String bat = "@echo off\r\n"
                + "chcp 65001>nul\r\n"
                + "cd /d \"%~dp0\"\r\n"
                + "if not exist \"" + jarName + "\" (\r\n"
                + "  echo [x] 缺少 " + jarName + "，请回启动器重新生成\r\n"
                + "  pause\r\n"
                + "  exit /b 1\r\n"
                + ")\r\n"
                + "echo 启动 " + jarName + "   内存 " + memoryMb + "M   端口 " + port + "\r\n"
                + "\"" + javaExe + "\" -Xms" + (memoryMb / 2) + "M -Xmx" + memoryMb + "M"
                + " -jar " + jarName + " nogui\r\n"
                + "echo.\r\n"
                + "echo 服务端已退出。\r\n"
                + "pause\r\n";
        Files.write(dir.resolve("start.bat"), bat.getBytes(StandardCharsets.UTF_8));

        String sh = "#!/usr/bin/env bash\n"
                + "cd \"$(dirname \"$0\")\" || exit 1\n"
                + "exec java -Xms" + (memoryMb / 2) + "M -Xmx" + memoryMb + "M -jar "
                + jarName + " nogui\n";
        Files.write(dir.resolve("start.sh"), sh.getBytes(StandardCharsets.UTF_8));

        String props = "server-port=" + port + "\r\n"
                + "motd=OpenCraft Server\r\n"
                + "online-mode=" + (onlineMode ? "true" : "false") + "\r\n"
                + "max-players=20\r\n"
                + "view-distance=8\r\n"
                + "simulation-distance=8\r\n"
                + "difficulty=normal\r\n"
                + "gamemode=survival\r\n"
                + "level-name=world\r\n"
                + "spawn-protection=0\r\n"
                + "allow-flight=true\r\n"
                + "enable-command-block=true\r\n";
        Files.write(dir.resolve("server.properties"), props.getBytes(StandardCharsets.UTF_8));

        String eula = "# 使用即表示同意 https://aka.ms/MinecraftEULA\r\n"
                + "# 这个值由启动器里的「我已阅读并同意 EULA」勾选项决定\r\n"
                + "eula=" + (eulaAgreed ? "true" : "false") + "\r\n";
        Files.write(dir.resolve("eula.txt"), eula.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 解析一个能直接执行的 java 绝对路径：
     * 配置项可以是 java.exe，也可以是 JDK 根目录 / bin 目录；都没配就用启动器自己的 JVM。
     */
    public static String javaExe(Config cfg) {
        boolean win = VersionManager.osName().equals("windows");
        String bin = win ? "java.exe" : "java";
        String p = cfg.javaPath == null ? "" : cfg.javaPath.trim();
        if (!p.isEmpty()) {
            File f = new File(p);
            if (f.isDirectory()) {
                File a = new File(f, bin);
                if (a.isFile()) return a.getAbsolutePath();
                File b = new File(new File(f, "bin"), bin);
                if (b.isFile()) return b.getAbsolutePath();
            } else if (f.isFile()) {
                return f.getAbsolutePath();
            }
        }
        Path home = Paths.get(System.getProperty("java.home"), "bin", bin);
        if (Files.exists(home)) return home.toString();
        return bin;
    }
}
