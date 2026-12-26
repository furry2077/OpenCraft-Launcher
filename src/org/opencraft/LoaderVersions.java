package org.opencraft;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 模组加载器可用版本列表 + 推荐稳定版。 */
public final class LoaderVersions {

    public static final class V {
        public final String version;
        public final boolean recommended;
        public V(String version, boolean recommended) {
            this.version = version;
            this.recommended = recommended;
        }
        @Override public String toString() {
            return version + (recommended ? "   · 推荐稳定版" : "");
        }
    }

    private static final Pattern VER = Pattern.compile("<version>([^<]+)</version>");

    /** 按数字段比较版本号，大的在前。 */
    private static void sortDesc(List<String> list) {
        list.sort((a, b) -> compareNum(b, a));
    }

    private static int compareNum(String a, String b) {
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length && !pa[i].isEmpty() ? parseIntSafe(pa[i]) : 0;
            int y = i < pb.length && !pb[i].isEmpty() ? parseIntSafe(pb[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return a.compareTo(b);
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.length() > 9 ? s.substring(0, 9) : s);
        } catch (Exception e) {
            return 0;
        }
    }

    private LoaderVersions() {}

    /** loader: vanilla / fabric / quilt / forge / neoforge。返回顺序：推荐版在最前，其余从新到旧。 */
    public static List<V> list(Config cfg, String loader, String mc) throws IOException {
        List<V> out = new ArrayList<>();
        if (loader == null) loader = "vanilla";

        if ("vanilla".equals(loader)) {
            out.add(new V("原版", true));
            return out;
        }

        if ("fabric".equals(loader)) {
            String raw = Http.text("https://meta.fabricmc.net/v2/versions/loader/" + mc, "official");
            List<Object> list = Json.arr(Json.parse(raw));
            List<V> stable = new ArrayList<>();
            List<V> any = new ArrayList<>();
            for (Object o : list) {
                Map<String, Object> m = Json.obj(o);
                Map<String, Object> l = Json.obj(m.get("loader"));
                String v = Json.str(l.get("version"));
                if (v.isEmpty()) continue;
                any.add(new V(v, false));
                if (Json.bool(l.get("stable"))) stable.add(new V(v, false));
            }
            if (stable.isEmpty()) stable = any;
            for (int i = 0; i < stable.size(); i++) {
                out.add(new V(stable.get(i).version, i == 0));
            }
            for (V v : any) if (!out.stream().anyMatch(x -> x.version.equals(v.version))) out.add(v);
            return out;
        }

        if ("quilt".equals(loader)) {
            List<Object> list = null;
            try {
                list = Json.arr(Json.parse(Http.text("https://meta.quiltmc.org/v3/versions/loader/" + mc, "official")));
            } catch (IOException ignored) {
            }
            if (list == null || list.isEmpty()) {
                list = Json.arr(Json.parse(Http.text("https://meta.quiltmc.org/v3/versions/loader", "official")));
            }
            java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
            for (Object o : list) {
                String v = Json.str(Json.obj(o).get("version"));
                if (!v.isEmpty() && !seen.contains(v)) seen.add(v);
            }
            List<String> all = new ArrayList<>(seen);
            sortDesc(all);
            String stablePick = null;
            for (String v : all) {
                if (!v.contains("beta") && !v.contains("alpha") && !v.contains("rc")) { stablePick = v; break; }
            }
            if (stablePick == null) stablePick = all.isEmpty() ? "" : all.get(0);
            for (String v : all) out.add(new V(v, v.equals(stablePick)));
            if (out.isEmpty()) throw new IOException("Quilt 没有可用加载器版本");
            return out;
        }

        if ("forge".equals(loader)) {
            String base = "bmclapi".equalsIgnoreCase(cfg.source)
                    ? "https://bmclapi2.bangbang93.com/maven/net/minecraftforge/forge"
                    : "https://maven.minecraftforge.net/net/minecraftforge/forge";
            String raw = Http.text(base + "/maven-metadata.xml", "official");
            String rec = LoaderInstaller.forgeRecommended(cfg, mc);
            List<String> cands = new ArrayList<>();
            Matcher m = VER.matcher(raw);
            while (m.find()) {
                String v = m.group(1).trim();
                if (v.startsWith(mc + "-")) cands.add(v.substring(mc.length() + 1));
            }
            sortDesc(cands);
            boolean marked = false;
            for (String v : cands) {
                boolean isRec = rec != null && rec.equals(v);
                if (isRec) marked = true;
                out.add(new V(v, isRec));
            }
            if (out.isEmpty()) throw new IOException("Forge 没有适配 " + mc + " 的版本");
            if (!marked) out.set(0, new V(out.get(0).version, true));   // promos 缺这一版时取最新
            return out;
        }

        if ("neoforge".equals(loader)) {
            String base = "bmclapi".equalsIgnoreCase(cfg.source)
                    ? "https://bmclapi2.bangbang93.com/maven/net/neoforged/neoforge"
                    : "https://maven.neoforged.net/releases/net/neoforged/neoforge";
            String raw = Http.text(base + "/maven-metadata.xml", "official");
            String prefix = LoaderInstaller.neoPrefix(mc);
            List<String> cands = new ArrayList<>();
            Matcher m = VER.matcher(raw);
            while (m.find()) {
                String v = m.group(1).trim();
                if (v.startsWith(prefix) && !v.contains("beta")) cands.add(v);
            }
            sortDesc(cands);
            for (String v : cands) out.add(new V(v, out.isEmpty()));
            if (out.isEmpty()) throw new IOException("NeoForge 没有适配 " + mc + " 的稳定版本");
            return out;
        }

        throw new IOException("不认识的加载器：" + loader);
    }
}
