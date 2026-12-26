package org.opencraft;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Modrinth 搜索与下载（免费无需 key）。支持模组 / 光影 / 资源包 / 整合包。 */
public final class Modrinth {

    /** 上一次搜索是否因为「当前版本没有任何结果」而放宽了版本过滤。 */
    public static volatile boolean lastSearchFellBack = false;

    public static final class Hit {
        public String id;
        public String slug;
        public String title;
        public String description;
        public long downloads;
        public String icon;
    }

    /** 前置依赖（required dependency）。 */
    public static final class Dep {
        public String projectId;
        public String slug;
        public String title;
        public String fileName;
        public String url;
        public long size;
    }

    /** 从版本 id 猜加载器；不是加载器版本时按 fabric 处理。 */
    public static String loaderOf(String versionId) {
        String s = versionId == null ? "" : versionId.toLowerCase();
        if (s.contains("neoforge")) return "neoforge";
        if (s.contains("quilt")) return "quilt";
        if (s.contains("forge")) return "forge";
        if (s.contains("fabric")) return "fabric";
        return "fabric";
    }

    public static List<Hit> search(String query, String mcVersion, int limit) throws IOException {
        return search(query, mcVersion, "fabric", ContentType.MOD, limit);
    }

    public static List<Hit> search(String query, String mcVersion, String loader, int limit) throws IOException {
        return search(query, mcVersion, loader, ContentType.MOD, limit);
    }

    /**
     * 先按「版本 + 加载器」精确搜；快照版/新版本常常一个结果都没有，这时自动放宽版本条件，
     * 只保留加载器，让用户至少能看到候选，并由 lastSearchFellBack 告知界面。
     */
    public static List<Hit> search(String query, String mcVersion, String loader, String type, int limit) throws IOException {
        lastSearchFellBack = false;
        if (type == null || type.isEmpty()) type = ContentType.MOD;
        if (loader == null || loader.isEmpty()) loader = "fabric";

        List<Hit> exact = query(query, mcVersion, loader, type, limit);
        if (!exact.isEmpty() || mcVersion == null || mcVersion.isEmpty()) return exact;

        lastSearchFellBack = true;
        return query(query, null, loader, type, limit);
    }

    private static List<Hit> query(String q, String mcVersion, String loader, String type, int limit) throws IOException {
        StringBuilder facets = new StringBuilder("[[\"project_type:" + type + "\"]");
        if (ContentType.MOD.equals(type)) {
            facets.append(",[\"categories:" + loader + "\"]");
        }
        if (mcVersion != null && !mcVersion.isEmpty()) {
            facets.append(",[\"versions:").append(mcVersion).append("\"]");
        }
        facets.append("]");

        String url = "https://api.modrinth.com/v2/search?limit=" + limit
                + "&index=relevance"
                + "&query=" + enc(q)
                + "&facets=" + enc(facets.toString());
        String raw = Http.text(url, "official");
        List<Hit> out = new ArrayList<>();
        for (Map<String, Object> h : Json.arrObj(Json.obj(Json.parse(raw)).get("hits"))) {
            Hit hit = new Hit();
            hit.id = Json.str(h.get("project_id"));
            hit.slug = Json.str(h.get("slug"));
            hit.title = Json.str(h.get("title"));
            hit.description = Json.str(h.get("description"));
            hit.downloads = Json.num(h.get("downloads"));
            Object icon = h.get("icon_url");
            hit.icon = icon == null ? "" : Json.str(icon);
            out.add(hit);
        }
        return out;
    }

    /** 项目的详细信息（标题 / slug / 图标）。 */
    public static Map<String, Object> project(String projectId) throws IOException {
        String raw = Http.text("https://api.modrinth.com/v2/project/" + projectId, "official");
        return Json.obj(Json.parse(raw));
    }

    /** 下载与指定 MC 版本匹配的文件，优先正式版、优先 primary 文件。 */
    public static Path download(String projectId, String mcVersion, Path dir, Consumer<String> log) throws IOException {
        return fetch(projectId, mcVersion, loaderOf(mcVersion), ContentType.MOD, dir, log);
    }

    public static Path download(String projectId, String mcVersion, String loader, Path dir,
                                Consumer<String> log) throws IOException {
        return fetch(projectId, mcVersion, loader, ContentType.MOD, dir, log);
    }

    /** 通用下载：type 为 mod 时按加载器过滤，光影/资源包/整合包不看加载器。 */
    public static Path fetch(String projectId, String mcVersion, String loader, String type,
                             Path dir, Consumer<String> log) throws IOException {
        Map<String, Object> v = pickMatchingVersion(projectId, mcVersion, loader, type);
        List<Map<String, Object>> files = Json.arrObj(v.get("files"));
        if (files.isEmpty()) throw new IOException("该版本没有可下载文件");
        Map<String, Object> file = pickFile(files);
        String fileUrl = Json.str(file.get("url"));
        String fileName = Json.str(file.get("filename"));
        if (fileName.isEmpty()) fileName = projectId + ".jar";

        Files.createDirectories(dir);
        Path dest = dir.resolve(fileName);
        Http.download(fileUrl, dest, Json.num(file.get("size")), null);
        if (log != null) {
            log.accept("已下载 " + fileName + "（版本 " + Json.str(v.get("version_number")) + "）");
        }
        return dest;
    }

    /** 按 slug 下载（connector / forgified-fabric-api 这类） */
    public static Path downloadBySlug(String slug, String mcVersion, String loader, Path dir,
                                      Consumer<String> log) throws IOException {
        String url = "https://api.modrinth.com/v2/project/" + slug + "/version"
                + "?game_versions=" + enc("[\"" + mcVersion + "\"]")
                + "&loaders=" + enc("[\"" + loader + "\"]");
        String raw = Http.text(url, "official");
        List<Object> versions = Json.arr(Json.parse(raw));
        if (versions.isEmpty()) throw new IOException(slug + " 没有适配 " + mcVersion + " / " + loader + " 的文件");

        Map<String, Object> v = pickVersion(versions);
        List<Map<String, Object>> files = Json.arrObj(v.get("files"));
        if (files.isEmpty()) throw new IOException(slug + " 版本无文件");
        Map<String, Object> file = pickFile(files);
        String fileUrl = Json.str(file.get("url"));
        String fileName = Json.str(file.get("filename"));
        if (fileName.isEmpty()) fileName = slug + ".jar";

        Files.createDirectories(dir);
        Path dest = dir.resolve(fileName);
        Http.download(fileUrl, dest, Json.num(file.get("size")), null);
        if (log != null) log.accept("已下载 " + fileName);
        return dest;
    }

    /** 列出该项目匹配当前版本的文件版本。 */
    public static List<Object> versions(String projectId, String mcVersion, String loader, String type) throws IOException {
        StringBuilder url = new StringBuilder("https://api.modrinth.com/v2/project/")
                .append(projectId).append("/version");
        if (mcVersion != null && !mcVersion.isEmpty()) {
            url.append("?game_versions=").append(enc("[\"" + mcVersion + "\"]"));
        }
        if (ContentType.MOD.equals(type) && loader != null && !loader.isEmpty()) {
            url.append(url.indexOf("?") < 0 ? "?" : "&").append("loaders=").append(enc("[\"" + loader + "\"]"));
        }
        String raw = Http.text(url.toString(), "official");
        return Json.arr(Json.parse(raw));
    }

    public static Map<String, Object> pickMatchingVersion(String projectId, String mcVersion, String loader,
                                                          String type) throws IOException {
        List<Object> list = versions(projectId, mcVersion, loader, type);
        if (list.isEmpty()) {
            throw new IOException("没有适配 " + mcVersion + " 的"
                    + (ContentType.MOD.equals(type) ? " " + loader : "") + " 版本文件");
        }
        return pickVersion(list);
    }

    /**
     * 找出该项目在当前版本下「必需但还没装」的前置。
     * 已装判定用文件名近似匹配（去掉 - _ 空格后比较），不需要解析 jar。
     */
    public static List<Dep> missingDependencies(String projectId, String mcVersion, String loader,
                                               String type, Path installedDir) throws IOException {
        List<Dep> out = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        collectDeps(projectId, mcVersion, loader, type, installedDir, out, visited, 0);
        return out;
    }

    private static void collectDeps(String projectId, String mcVersion, String loader, String type,
                                    Path installedDir, List<Dep> out, Set<String> visited, int depth) throws IOException {
        if (depth > 2 || !visited.add(projectId)) return;
        Map<String, Object> v;
        try {
            v = pickMatchingVersion(projectId, mcVersion, loader, type);
        } catch (IOException e) {
            return;
        }
        for (Object o : Json.arr(v.get("dependencies"))) {
            Map<String, Object> d = Json.obj(o);
            if (!"required".equals(Json.str(d.get("dependency_type"))) && !d.containsKey("dependency_type")) continue;
            if (!"required".equals(Json.str(d.get("dependency_type")))) continue;
            String depProject = Json.str(d.get("project_id"));
            if (depProject.isEmpty()) continue;
            if (!filePresent(installedDir, depProject)) {
                Dep dep = new Dep();
                dep.projectId = depProject;
                try {
                    Map<String, Object> info = project(depProject);
                    dep.slug = Json.str(info.get("slug"));
                    dep.title = Json.str(info.get("title"));
                } catch (IOException ignored) {
                }
                try {
                    Map<String, Object> dv = pickMatchingVersion(depProject, mcVersion, loader, type);
                    List<Map<String, Object>> files = Json.arrObj(dv.get("files"));
                    if (!files.isEmpty()) {
                        Map<String, Object> f = pickFile(files);
                        dep.url = Json.str(f.get("url"));
                        dep.fileName = Json.str(f.get("filename"));
                        dep.size = Json.num(f.get("size"));
                    }
                } catch (IOException ignored) {
                }
                if (dep.fileName != null && !dep.fileName.isEmpty() && !dep.url.isEmpty()) {
                    out.add(dep);
                }
                collectDeps(depProject, mcVersion, loader, type, installedDir, out, visited, depth + 1);
            } else {
                collectDeps(depProject, mcVersion, loader, type, installedDir, out, visited, depth + 1);
            }
        }
    }

    /** 目录里是否已有该项目（按别名/slug 做近似匹配）。 */
    private static boolean filePresent(Path dir, String projectId) {
        if (dir == null || !Files.isDirectory(dir)) return false;
        String slug = "";
        try {
            Map<String, Object> info = project(projectId);
            slug = Json.str(info.get("slug"));
        } catch (IOException ignored) {
        }
        String needle = norm(slug.isEmpty() ? projectId : slug);
        if (needle.isEmpty()) return false;
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            for (Path p : s.toArray(Path[]::new)) {
                if (!Files.isRegularFile(p)) continue;
                String name = norm(p.getFileName().toString());
                if (name.contains(needle)) return true;
            }
        } catch (IOException ignored) {
        }
        return false;
    }

    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    public static Path downloadDep(Dep dep, Path dir, Consumer<String> log) throws IOException {
        Files.createDirectories(dir);
        Path dest = dir.resolve(dep.fileName);
        Http.download(dep.url, dest, dep.size, null);
        if (log != null) log.accept("已下载前置 " + dep.fileName);
        return dest;
    }

    public static Map<String, Object> pickVersion(List<Object> versions) {
        Map<String, Object> firstAny = null;
        for (Object o : versions) {
            Map<String, Object> v = Json.obj(o);
            if (firstAny == null) firstAny = v;
            if ("release".equals(Json.str(v.get("version_type")))) return v;
        }
        return firstAny;
    }

    public static Map<String, Object> pickFile(List<Map<String, Object>> files) {
        for (Map<String, Object> f : files) {
            if (Json.bool(f.get("primary"))) return f;
        }
        return files.get(0);
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return s;
        }
    }
}
