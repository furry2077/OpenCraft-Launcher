package org.opencraft;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CurseForge 源（第二个模组站）。
 * 官方 API 需要 key：https://console.curseforge.com/ 免费申请，填进设置即可。
 */
public final class CurseForge {

    public static final class Hit {
        public String id;
        public String title;
        public String description;
        public long downloads;
        public String icon;
        public String slug;
    }

    private CurseForge() {}

    public static boolean hasKey(String key) {
        return key != null && !key.trim().isEmpty();
    }

    /** 加载器 → CurseForge modLoaderType：1 Forge / 4 Fabric / 5 Quilt / 6 NeoForge */
    public static int loaderId(String loader) {
        String s = loader == null ? "fabric" : loader.toLowerCase();
        if (s.contains("neoforge")) return 6;
        if (s.contains("quilt")) return 5;
        if (s.contains("forge")) return 1;
        return 4;
    }

    public static boolean lastSearchFellBack = false;

    public static List<Hit> search(String query, String mcVersion, String loader, String apiKey, int limit) throws IOException {
        return search(query, mcVersion, loader, ContentType.MOD, apiKey, limit);
    }

    public static List<Hit> search(String query, String mcVersion, String loader, String type,
                                   String apiKey, int limit) throws IOException {
        lastSearchFellBack = false;
        if (!hasKey(apiKey)) throw new IOException("未配置 CurseForge API Key");
        List<Hit> exact = query(query, mcVersion, loader, type, apiKey, limit);
        if (!exact.isEmpty()) return exact;
        lastSearchFellBack = true;
        return query(query, null, loader, type, apiKey, limit);
    }

    private static List<Hit> query(String q, String mcVersion, String loader, String type,
                                   String apiKey, int limit) throws IOException {
        StringBuilder url = new StringBuilder("https://api.curseforge.com/v1/mods/search")
                .append("?gameId=432")                                   // 432 = Minecraft
                .append("&classId=").append(ContentType.cfClass(type))    // 6/6552/12/4471
                .append("&sortField=2")                                   // 2 = 热门
                .append("&sortOrder=desc")
                .append("&pageSize=").append(limit);
        if (ContentType.MOD.equals(type)) url.append("&modLoaderType=").append(loaderId(loader));
        if (q != null && !q.trim().isEmpty()) url.append("&searchFilter=").append(enc(q.trim()));
        if (mcVersion != null && !mcVersion.isEmpty()) url.append("&gameVersion=").append(enc(mcVersion));

        Map<String, String> headers = new HashMap<>();
        headers.put("x-api-key", apiKey.trim());
        headers.put("Accept", "application/json");

        String raw;
        try {
            raw = Http.text(url.toString(), headers);
        } catch (IOException e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (m.contains("401") || m.contains("403")) {
                throw new IOException("CurseForge API Key 无效或被拒（401/403），去 console.curseforge.com 重新生成");
            }
            throw e;
        }

        List<Hit> out = new ArrayList<>();
        Object dataObj = Json.obj(Json.parse(raw)).get("data");
        for (Map<String, Object> m : Json.arrObj(dataObj)) {
            Hit h = new Hit();
            h.id = String.valueOf((long) Json.num(m.get("id")));
            h.title = Json.str(m.get("name"));
            h.description = Json.str(m.get("summary"));
            h.downloads = Json.num(m.get("downloadCount"));
            h.slug = Json.str(m.get("slug"));
            Object logo = m.get("logo");
            h.icon = logo == null ? "" : Json.str(Json.obj(logo).get("thumbnailUrl"));
            if (h.icon.isEmpty() && logo != null) h.icon = Json.str(Json.obj(logo).get("url"));
            out.add(h);
        }
        return out;
    }

    /** 下载 CurseForge 模组：优先 release 的最新文件。 */
    public static Path download(String modId, String mcVersion, String loader, String apiKey,
                                Path dir, java.util.function.Consumer<String> log) throws IOException {
        return download(modId, mcVersion, loader, ContentType.MOD, apiKey, dir, log);
    }

    public static Path download(String modId, String mcVersion, String loader, String type, String apiKey,
                                Path dir, java.util.function.Consumer<String> log) throws IOException {
        if (!hasKey(apiKey)) throw new IOException("未配置 CurseForge API Key");

        StringBuilder url = new StringBuilder("https://api.curseforge.com/v1/mods/" + modId + "/files?pageSize=30");
        if (mcVersion != null && !mcVersion.isEmpty()) url.append("&gameVersion=").append(enc(mcVersion));
        if (ContentType.MOD.equals(type)) url.append("&modLoaderType=").append(loaderId(loader));
        Map<String, String> headers = new HashMap<>();
        headers.put("x-api-key", apiKey.trim());
        headers.put("Accept", "application/json");

        String raw = Http.text(url.toString(), headers);
        List<Map<String, Object>> files = Json.arrObj(Json.obj(Json.parse(raw)).get("data"));
        if (files.isEmpty()) {
            throw new IOException("CurseForge 上没有适配 " + mcVersion + " 的"
                    + (ContentType.MOD.equals(type) ? " " + loader : " ") + "文件（快照版常常没有）");
        }

        Map<String, Object> pick = null;
        for (Map<String, Object> f : files) {
            int t = (int) Json.num(f.get("releaseType"));
            if (t == 1) {
                pick = f;
                break;
            }
        }
        if (pick == null) pick = files.get(0);

        String fileUrl = Json.str(pick.get("downloadUrl"));
        String fileName = Json.str(pick.get("fileName"));
        if (fileUrl == null || fileUrl.isEmpty()) {
            throw new IOException("该作者禁止第三方下载（downloadUrl 为空），只能去 CurseForge 网页手动下");
        }
        if (fileName.isEmpty()) fileName = "curseforge-" + modId + ".jar";

        Files.createDirectories(dir);
        Path dest = dir.resolve(fileName);
        Http.download(fileUrl, dest, Json.num(pick.get("fileLength")), null);
        if (log != null) log.accept("已下载 " + fileName + "（CurseForge " + Json.str(pick.get("displayName")) + "）");
        return dest;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return s;
        }
    }
}
