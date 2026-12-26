package org.opencraft;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** 多源搜索：Modrinth + CurseForge 合并，支持模组 / 光影 / 资源包 / 整合包。 */
public final class ModSearch {

    public static final class Hit {
        public String source;      // Modrinth / CurseForge
        public String id;
        public String title;
        public String description;
        public long downloads;
        public String icon;
        public String slug;
    }

    public static final class Report {
        public List<Hit> hits = new ArrayList<>();
        public List<String> notes = new ArrayList<>();
        public boolean fellBack;
    }

    private ModSearch() {}

    public static Report search(String query, String mcVersion, String loader, int limit, String cfKey) {
        return search(query, mcVersion, loader, ContentType.MOD, limit, cfKey);
    }

    public static Report search(String query, String mcVersion, String loader, String type,
                                int limit, String cfKey) {
        Report r = new Report();
        if (type == null || type.isEmpty()) type = ContentType.MOD;
        try {
            for (Modrinth.Hit h : Modrinth.search(query, mcVersion, loader, type, limit)) {
                Hit x = new Hit();
                x.source = "Modrinth";
                x.id = h.id;
                x.title = h.title;
                x.description = h.description;
                x.downloads = h.downloads;
                x.icon = h.icon;
                x.slug = h.slug;
                r.hits.add(x);
            }
            r.fellBack |= Modrinth.lastSearchFellBack;
        } catch (Exception e) {
            r.notes.add("Modrinth 搜索失败：" + e.getMessage());
        }

        if (CurseForge.hasKey(cfKey)) {
            try {
                for (CurseForge.Hit h : CurseForge.search(query, mcVersion, loader, type, cfKey, limit)) {
                    Hit x = new Hit();
                    x.source = "CurseForge";
                    x.id = h.id;
                    x.title = h.title;
                    x.description = h.description;
                    x.downloads = h.downloads;
                    x.icon = h.icon;
                    x.slug = h.slug;
                    r.hits.add(x);
                }
                r.fellBack |= CurseForge.lastSearchFellBack;
            } catch (Exception e) {
                r.notes.add("CurseForge 搜索失败：" + e.getMessage());
            }
        } else {
            r.notes.add("CurseForge 未配置 API Key，本页只显示 Modrinth 结果（设置里可填 key 开启第二个源）");
        }

        r.hits.sort(Comparator.comparingLong((Hit h) -> h.downloads).reversed());
        return r;
    }

    /** 按来源下载到指定目录（type=mod 时按加载器过滤）。 */
    public static Path download(Hit h, String mcVersion, String loader, String type, String cfKey,
                                Path dir, Consumer<String> log) throws IOException {
        if ("CurseForge".equals(h.source)) {
            return CurseForge.download(h.id, mcVersion, loader, type, cfKey, dir, log);
        }
        return Modrinth.fetch(h.id, mcVersion, loader, type, dir, log);
    }

    /** 兼容老调用：默认模组、默认目录。 */
    public static Path download(Hit h, String mcVersion, String loader, String cfKey,
                                Path dir, Consumer<String> log) throws IOException {
        return download(h, mcVersion, loader, ContentType.MOD, cfKey, dir, log);
    }

    /** 只有 Modrinth 源能解析前置依赖（CurseForge 依赖需要遍历 files 的 dependency 字段，先不支持）。 */
    public static List<Modrinth.Dep> missingDeps(Hit h, String mcVersion, String loader, String type,
                                                 Path installedDir) {
        List<Modrinth.Dep> out = new ArrayList<>();
        if (!"Modrinth".equals(h.source)) return out;
        if (ContentType.MODPACK.equals(type)) return out;
        try {
            out = Modrinth.missingDependencies(h.id, mcVersion, loader, type, installedDir);
        } catch (Exception ignored) {
        }
        return out;
    }
}
