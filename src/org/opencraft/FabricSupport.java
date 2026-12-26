package org.opencraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Fabric 安装：拉 meta 的 profile json，生成本地版本并继承原版。 */
public final class FabricSupport {

    public static String latestLoader(String mc) throws IOException {
        String raw = Http.text("https://meta.fabricmc.net/v2/versions/loader/" + mc, "official");
        List<Object> list = Json.arr(Json.parse(raw));
        for (Object o : list) {
            Map<String, Object> m = Json.obj(o);
            Map<String, Object> loader = Json.obj(m.get("loader"));
            if (Json.bool(loader.get("stable"))) return Json.str(loader.get("version"));
        }
        if (!list.isEmpty()) {
            Map<String, Object> m = Json.obj(list.get(0));
            return Json.str(Json.obj(m.get("loader")).get("version"));
        }
        throw new IOException("找不到 Fabric Loader（该 MC 版本可能不支持）");
    }

    /** 返回新版本 id，形如 fabric-loader-0.16.5-1.21.1 */
    public static String install(Config cfg, VersionManager vm, String mcVersion, VersionManager.Listener l) throws IOException {
        return install(cfg, vm, mcVersion, null, l);
    }

    /** 安装指定 Fabric Loader 版本（null = 自动选最新稳定版）。 */
    public static String install(Config cfg, VersionManager vm, String mcVersion, String loaderVersion,
                                 VersionManager.Listener l) throws IOException {
        vm.versionJson(mcVersion, false); // 确保原版 json 存在（作为 inheritsFrom）
        String loader = loaderVersion == null || loaderVersion.isEmpty() ? latestLoader(mcVersion) : loaderVersion;
        String newId = "fabric-loader-" + loader + "-" + mcVersion;

        Path dest = vm.versionsDir().resolve(newId).resolve(newId + ".json");
        if (Files.exists(dest)) {
            l.log("已存在 " + newId);
            return newId;
        }

        String raw = Http.text("https://meta.fabricmc.net/v2/versions/loader/" + mcVersion + "/" + loader + "/profile/json", "official");
        Map<String, Object> profile = Json.obj(Json.parse(raw));
        profile.put("id", newId);
        profile.put("inheritsFrom", mcVersion);
        profile.put("type", "release");

        // 重新序列化（保持结构足够简单，直接改写关键字段后手工拼回更稳妥）
        String json = toJson(profile);
        Files.createDirectories(dest.getParent());
        Files.write(dest, json.getBytes(StandardCharsets.UTF_8));
        // profile 里的库只有 maven 坐标，必须自己下（fabric-loader / sponge-mixin / asm）
        Libs.ensure(vm, Json.arrObj(profile.get("libraries")), newId, l);
        l.log("已安装 Fabric " + loader + " → " + newId);
        return newId;
    }

    /** 只处理 profile json 中出现的类型：对象 / 数组 / 字符串 / 数字 / 布尔 */
    @SuppressWarnings("unchecked")
    public static String toJson(Object o) {
        StringBuilder sb = new StringBuilder();
        write(sb, o);
        return sb.toString();
    }

    private static void write(StringBuilder sb, Object o) {
        if (o == null) {
            sb.append("null");
        } else if (o instanceof String) {
            sb.append('"').append(escape((String) o)).append('"');
        } else if (o instanceof Boolean || o instanceof Number) {
            sb.append(o);
        } else if (o instanceof Map) {
            sb.append('{');
            boolean first = true;
            for (Object e : ((Map<?, ?>) o).entrySet()) {
                Map.Entry<?, ?> en = (Map.Entry<?, ?>) e;
                if (!first) sb.append(',');
                first = false;
                sb.append('"').append(escape(String.valueOf(en.getKey()))).append("\":");
                write(sb, en.getValue());
            }
            sb.append('}');
        } else if (o instanceof List) {
            sb.append('[');
            boolean first = true;
            for (Object e : (List<?>) o) {
                if (!first) sb.append(',');
                first = false;
                write(sb, e);
            }
            sb.append(']');
        } else {
            sb.append('"').append(escape(String.valueOf(o))).append('"');
        }
    }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }
}
