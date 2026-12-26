package org.opencraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 服务端下载与启动脚本生成。
 * 可用通道：原版（Mojang）、Purpur（Paper 系，插件通用）、Fabric 服务端。
 * 混合核心（Youer / Silkard / Mohist / Arclight）没有稳定公开 API，只给下载入口。
 */
public final class ServerManager {

    private ServerManager() {}

    public static Path install(Config cfg, VersionManager vm, String mc, String type, int port,
                               VersionManager.Listener l) throws IOException {
        Path dir = vm.root().resolve("servers").resolve(mc + "-" + type);
        Files.createDirectories(dir);

        if ("purpur".equals(type)) {
            l.log("下载 Purpur " + mc);
            Http.download("https://api.purpurmc.org/v2/purpur/" + mc + "/latest/download",
                    dir.resolve("server.jar"), 0, null);
        } else if ("fabric".equals(type)) {
            installFabric(cfg, vm, mc, dir, l);
        } else {
            l.log("下载原版服务端 " + mc);
            Map<String, Object> json = vm.versionJson(mc, false);
            Map<String, Object> server = Json.obj(Json.obj(json.get("downloads")).get("server"));
            String url = Json.str(server.get("url"));
            if (url.isEmpty()) throw new IOException("该版本没有独立服务端 jar（旧版本请用 installer）");
            Http.download(url, dir.resolve("server.jar"), Json.num(server.get("size")), null);
        }

        writeFiles(dir, port, cfg.memoryMb);
        l.log("服务端已就绪：" + dir);
        return dir;
    }

    private static void installFabric(Config cfg, VersionManager vm, String mc, Path dir,
                                      VersionManager.Listener l) throws IOException {
        String installerVer = latestInstaller();
        l.log("Fabric 服务端安装器 " + installerVer);
        Path jar = dir.resolve("fabric-installer.jar");
        Http.download("https://maven.fabricmc.net/net/fabricmc/fabric-installer/" + installerVer
                + "/fabric-installer-" + installerVer + ".jar", jar, 0, null);

        String loader;
        try {
            loader = FabricSupport.latestLoader(mc);
        } catch (IOException e) {
            loader = null;
            l.log("拿不到 loader 版本，交给安装器自动选择");
        }

        List<String> cmd = new java.util.ArrayList<>();
        cmd.add(javaCmd(cfg));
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
        if (!"bmclapi".equalsIgnoreCase(cfg.source)) {
            cmd.add("-noprompt");
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        pb.directory(dir.toFile());
        Process p = pb.start();
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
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
        // 安装器产物叫 fabric-server-launch.jar
        Path launch = dir.resolve("fabric-server-launch.jar");
        if (Files.exists(launch)) {
            l.log("Fabric 服务端入口：" + launch.getFileName());
        }
    }

    static String latestInstaller() throws IOException {
        String xml = Http.text("https://maven.fabricmc.net/net/fabricmc/fabric-installer/maven-metadata.xml", "official");
        Matcher m = Pattern.compile("<latest>([^<]+)</latest>").matcher(xml);
        if (m.find()) return m.group(1).trim();
        throw new IOException("拿不到 fabric-installer 版本");
    }

    private static void writeFiles(Path dir, int port, int memoryMb) throws IOException {
        String jarName;
        if (Files.exists(dir.resolve("fabric-server-launch.jar"))) jarName = "fabric-server-launch.jar";
        else jarName = "server.jar";

        String bat = "@echo off\r\ncd /d \"%~dp0\"\r\n"
                + "java -Xms" + (memoryMb / 2) + "M -Xmx" + memoryMb + "M -jar " + jarName + " nogui\r\npause\r\n";
        Files.write(dir.resolve("start.bat"), bat.getBytes(StandardCharsets.UTF_8));

        String sh = "#!/usr/bin/env bash\ncd \"$(dirname \"$0\")\" || exit 1\n"
                + "java -Xms" + (memoryMb / 2) + "M -Xmx" + memoryMb + "M -jar " + jarName + " nogui\n";
        Files.write(dir.resolve("start.sh"), sh.getBytes(StandardCharsets.UTF_8));

        String props = "server-port=" + port + "\nmotd=OpenCraft Server\nonline-mode=true\nmax-players=20\n"
                + "view-distance=8\nsimulation-distance=8\n";
        Files.write(dir.resolve("server.properties"), props.getBytes(StandardCharsets.UTF_8));

        String eula = "# 使用即表示同意 https://aka.ms/MinecraftEULA\n"
                + "# 把 false 改成 true 表示你已阅读并同意 EULA\neula=false\n";
        Files.write(dir.resolve("eula.txt"), eula.getBytes(StandardCharsets.UTF_8));
    }

    private static String javaCmd(Config cfg) {
        if (cfg.javaPath != null && !cfg.javaPath.trim().isEmpty()) {
            java.io.File f = new java.io.File(cfg.javaPath.trim());
            if (f.exists()) return f.getAbsolutePath();
        }
        Path p = java.nio.file.Paths.get(System.getProperty("java.home"), "bin",
                VersionManager.osName().equals("windows") ? "java.exe" : "java");
        return Files.exists(p) ? p.toString() : "java";
    }
}
