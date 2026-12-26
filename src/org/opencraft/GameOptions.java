package org.opencraft;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 启动前修 options.txt：语言、全屏等「游戏内设置」也由启动器统一管，
 * 这样下载完第一次进游戏就是中文，而不是英文。
 */
public final class GameOptions {

    private GameOptions() {}

    /** 确保 options.txt 存在，并把语言/全屏写成指定值 */
    public static void ensure(Path gameDir, String lang, boolean fullscreen) {
        try {
            Files.createDirectories(gameDir);
            Path f = gameDir.resolve("options.txt");
            List<String> lines = new ArrayList<>();
            if (Files.exists(f)) {
                lines.addAll(Files.readAllLines(f, StandardCharsets.UTF_8));
            } else {
                lines.add("version:3955");
                lines.add("renderDistance:8");
                lines.add("guiScale:0");
                lines.add("fov:0.0");
            }
            String code = (lang == null || lang.trim().isEmpty()) ? "zh_cn" : lang.trim();
            lines = set(lines, "lang", code);
            if (fullscreen) lines = set(lines, "fullscreen", "true");
            Files.write(f, lines, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    /** 替换 key:value 行，没有就追加 */
    private static List<String> set(List<String> lines, String key, String value) {
        List<String> out = new ArrayList<>();
        boolean done = false;
        for (String line : lines) {
            if (line.startsWith(key + ":")) {
                out.add(key + ":" + value);
                done = true;
            } else {
                out.add(line);
            }
        }
        if (!done) out.add(key + ":" + value);
        return out;
    }
}
