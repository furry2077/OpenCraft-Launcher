package org.opencraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 库文件补齐：Fabric/Quilt 的 profile 里只有 maven 坐标（没有 downloads.artifact），要自己拼仓库地址下载。 */
public final class Libs {
    private Libs() {
    }

    /** 按加载器类型选仓库（顺序即优先级） */
    public static String[] bases(String versionId) {
        String id = versionId == null ? "" : versionId.toLowerCase();
        if (id.contains("quilt")) {
            return new String[]{
                    "https://maven.quiltmc.org/repository/release/",
                    "https://repo1.maven.org/maven2/",
                    "https://maven.fabricmc.net/"};
        }
        if (id.contains("neoforge")) {
            return new String[]{
                    "https://maven.neoforged.net/releases/",
                    "https://repo1.maven.org/maven2/"};
        }
        if (id.contains("forge")) {
            return new String[]{
                    "https://maven.minecraftforge.net/",
                    "https://repo1.maven.org/maven2/"};
        }
        return new String[]{
                "https://maven.fabricmc.net/",
                "https://repo1.maven.org/maven2/",
                "https://maven.minecraftforge.net/"};
    }

    /** 只统计缺口数量，不做下载 */
    public static int missing(VersionManager vm, List<Map<String, Object>> libs) {
        int n = 0;
        for (Map<String, Object> lib : libs) {
            if (!VersionManager.allowed(lib)) continue;
            String p = VersionManager.libPath(lib);
            if (p.isEmpty()) continue;
            Path dest = vm.librariesDir().resolve(p);
            try {
                if (!Files.exists(dest) || Files.size(dest) == 0) n++;
            } catch (IOException e) {
                n++;
            }
        }
        return n;
    }

    /** 下载缺失的库，返回成功补齐的数量 */
    public static int ensure(VersionManager vm, List<Map<String, Object>> libs, String versionId,
                            VersionManager.Listener l) {
        String[] bases = bases(versionId);
        int ok = 0, fail = 0;
        for (Map<String, Object> lib : libs) {
            if (!VersionManager.allowed(lib)) continue;
            String p = VersionManager.libPath(lib);
            if (p.isEmpty()) continue;
            Path dest = vm.librariesDir().resolve(p);
            try {
                if (Files.exists(dest) && Files.size(dest) > 0) continue;
            } catch (IOException ignored) {
            }
            List<String> urls = new ArrayList<>();
            String direct = VersionManager.libUrl(lib);
            if (!direct.isEmpty() && !direct.contains("libraries.minecraft.net")) urls.add(direct);
            for (String b : bases) urls.add(b.endsWith("/") ? b + p : b + "/" + p);
            boolean done = false;
            for (String u : urls) {
                try {
                    Http.download(u, dest, 0, null);
                    if (Files.exists(dest) && Files.size(dest) > 0) {
                        done = true;
                        break;
                    }
                } catch (Exception ignored) {
                }
            }
            if (done) {
                ok++;
                if (l != null) l.log("[库] 已补 " + dest.getFileName());
            } else {
                fail++;
                if (l != null) l.log("[警告] 库下载失败：" + p + "（已试 " + urls.size() + " 个仓库）");
            }
        }
        if (l != null && ok > 0) l.log("[库] 共补齐 " + ok + " 个库文件");
        if (l != null && fail > 0) l.log("[库] 还有 " + fail + " 个库没下载成功");
        return ok;
    }
}
