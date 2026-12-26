package org.opencraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** 单个游戏版本的独立设置：内存 / 附加 JVM 参数。0 与空串表示继承全局。 */
public final class VersionSettings {
    public int memoryMb = 0;
    public String extraJvm = "";
    public String javaPath = "";
    public int width = 0;              // 0=跟随全局
    public int height = 0;
    public int fullscreen = -1;        // -1 跟随全局, 0 关, 1 开
    public String language = "";       // ""=跟随全局
    public String gameDir = "";        // ""=按隔离规则
    public int isolate = -1;           // -1 跟随全局, 0 不隔离, 1 隔离

    public static Path file(VersionManager vm, String id) {
        return vm.versionsDir().resolve(id).resolve("opencraft-version.properties");
    }

    public static VersionSettings load(VersionManager vm, String id) {
        VersionSettings s = new VersionSettings();
        Path f = file(vm, id);
        if (id == null || id.isEmpty() || !Files.exists(f)) return s;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(f)) {
            p.load(in);
        } catch (IOException ignored) {
        }
        try {
            s.memoryMb = Integer.parseInt(p.getProperty("memoryMb", "0").trim());
        } catch (Exception ignored) {
        }
        s.extraJvm = p.getProperty("extraJvm", "");
        s.javaPath = p.getProperty("javaPath", "");
        s.width = intOr(p.getProperty("width"), 0);
        s.height = intOr(p.getProperty("height"), 0);
        s.fullscreen = intOr(p.getProperty("fullscreen"), -1);
        s.language = p.getProperty("language", "");
        s.gameDir = p.getProperty("gameDir", "");
        s.isolate = intOr(p.getProperty("isolate"), -1);
        return s;
    }

    public void save(VersionManager vm, String id) throws IOException {
        Path f = file(vm, id);
        Files.createDirectories(f.getParent());
        Properties p = new Properties();
        p.setProperty("memoryMb", String.valueOf(memoryMb));
        p.setProperty("extraJvm", extraJvm == null ? "" : extraJvm);
        p.setProperty("javaPath", javaPath == null ? "" : javaPath);
        p.setProperty("width", String.valueOf(width));
        p.setProperty("height", String.valueOf(height));
        p.setProperty("fullscreen", String.valueOf(fullscreen));
        p.setProperty("language", language == null ? "" : language);
        p.setProperty("gameDir", gameDir == null ? "" : gameDir);
        p.setProperty("isolate", String.valueOf(isolate));
        try (OutputStream out = Files.newOutputStream(f)) {
            p.store(out, "OpenCraft per-version settings: " + id);
        }
    }

    private static int intOr(String v, int def) {
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception e) {
            return def;
        }
    }

    public boolean overridesPath() { return javaPath != null && !javaPath.trim().isEmpty(); }
    public boolean overridesGameDir() { return gameDir != null && !gameDir.trim().isEmpty(); }
    public boolean overridesMemory() { return memoryMb > 0; }
    public boolean overridesJvm() { return extraJvm != null && !extraJvm.trim().isEmpty(); }
}
