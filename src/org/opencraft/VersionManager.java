package org.opencraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** 版本安装与解析：manifest → version json → 继承链合并 → 库/资源/原生库下载。 */
public final class VersionManager {

    public interface Listener {
        void log(String line);
        void progress(String task, int done, int total);
    }

    public static final class Resolved {
        public String id;
        public String mainClass = "net.minecraft.client.main.Main";
        public List<Map<String, Object>> libraries = new ArrayList<>();
        public List<Object> gameArgs = new ArrayList<>();
        public List<Object> jvmArgs = new ArrayList<>();
        public String assetsIndexId = "";
        public String assetIndexUrl = "";
        public long assetIndexSize;
        public String clientVersionId = "";
        public String clientJarUrl = "";
        public long clientJarSize;
        public String loggingArg = "";
        public String loggingFileUrl = "";
        public long loggingFileSize;
        /** version json 里的 javaVersion.majorVersion（0 = 没写） */
        public int javaMajor = 0;
    }

    private final Config cfg;

    public VersionManager(Config cfg) {
        this.cfg = cfg;
    }

    public Config config() { return cfg; }
    public Path root() { return cfg.rootPath(); }
    public Path versionsDir() { return root().resolve("versions"); }
    public Path librariesDir() { return root().resolve("libraries"); }
    public Path assetsDir() { return root().resolve("assets"); }
    public Path nativesDir(String id) { return root().resolve("natives").resolve(id); }

    /** 版本隔离时，游戏目录落在 versions/<id>/ ，mods 与存档都独立 */
    public Path gameDir(String id) {
        // 单版本设置优先：自定义游戏目录 > 隔离开关
        VersionSettings vs = VersionSettings.load(this, id);
        if (vs.overridesGameDir()) {
            Path custom = java.nio.file.Paths.get(vs.gameDir.trim());
            try {
                Files.createDirectories(custom);
            } catch (IOException ignored) {
            }
            return custom;
        }
        boolean isolate = vs.isolate >= 0 ? vs.isolate == 1 : cfg.isolateVersions;
        if (isolate) {
            Path d = versionsDir().resolve(id);
            try {
                Files.createDirectories(d);
            } catch (IOException ignored) {
            }
            return d;
        }
        try {
            Files.createDirectories(root());
        } catch (IOException ignored) {
        }
        return root();
    }

    public Path modsDir(String id) {
        Path d = gameDir(id).resolve("mods");
        try {
            Files.createDirectories(d);
        } catch (IOException ignored) {
        }
        return d;
    }

    // ---------------- manifest ----------------

    public synchronized Map<String, Object> manifest(boolean force) throws IOException {
        Path cache = versionsDir().resolve("version_manifest_v2.json");
        if (!force && Files.exists(cache) && Files.size(cache) > 1000) {
            try {
                return Json.obj(Json.parse(new String(Files.readAllBytes(cache), java.nio.charset.StandardCharsets.UTF_8)));
            } catch (Exception ignored) {
            }
        }
        String raw = Http.text("https://launchermeta.mojang.com/mc/game/version_manifest_v2.json", cfg.source);
        Files.createDirectories(cache.getParent());
        Files.write(cache, raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return Json.obj(Json.parse(raw));
    }

    /** 返回 [id, type, releaseTime] */
    public List<String[]> listVersions(boolean force) throws IOException {
        Map<String, Object> m = manifest(force);
        List<String[]> out = new ArrayList<>();
        for (Map<String, Object> v : Json.arrObj(m.get("versions"))) {
            out.add(new String[]{Json.str(v.get("id")), Json.str(v.get("type")), Json.str(v.get("releaseTime"))});
        }
        return out;
    }

    public String urlFor(String id) throws IOException {
        for (Map<String, Object> v : Json.arrObj(manifest(false).get("versions"))) {
            if (id.equals(Json.str(v.get("id")))) return Json.str(v.get("url"));
        }
        throw new IOException("版本不存在: " + id);
    }

    public Path jsonPath(String id) {
        return versionsDir().resolve(id).resolve(id + ".json");
    }

    public Map<String, Object> versionJson(String id, boolean force) throws IOException {
        Path f = jsonPath(id);
        if (!force && Files.exists(f)) {
            try {
                return Json.obj(Json.parse(new String(Files.readAllBytes(f), java.nio.charset.StandardCharsets.UTF_8)));
            } catch (Exception ignored) {
            }
        }
        String raw = Http.text(urlFor(id), cfg.source);
        Files.createDirectories(f.getParent());
        Files.write(f, raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return Json.obj(Json.parse(raw));
    }

    // ---------------- resolve ----------------

    public Resolved resolve(String id) throws IOException {
        List<Map<String, Object>> chain = new ArrayList<>();
        List<String> chainIds = new ArrayList<>();
        String cur = id;
        while (cur != null && !cur.isEmpty() && chain.size() < 6) {
            Map<String, Object> j;
            try {
                j = versionJson(cur, false);
            } catch (IOException e) {
                throw new IOException("版本 " + cur + " 没装完整（缺少 " + cur + ".json 或下载中断），请重新下载安装这个版本");
            }
            chain.add(0, j);
            chainIds.add(0, cur);
            cur = Json.str(j.get("inheritsFrom"));
        }

        Resolved r = new Resolved();
        r.id = id;

        for (int i = 0; i < chain.size(); i++) {
            Map<String, Object> j = chain.get(i);
            String cid = chainIds.get(i);

            if (!Json.str(j.get("mainClass")).isEmpty()) r.mainClass = Json.str(j.get("mainClass"));

            // 需要哪个 Java：以 version json 为准（继承链里最具体的那层覆盖前面的）
            int jm = (int) Json.num(Json.obj(j.get("javaVersion")).get("majorVersion"));
            if (jm > 0) r.javaMajor = jm;

            Map<String, Object> ai = Json.obj(j.get("assetIndex"));
            if (!Json.str(ai.get("id")).isEmpty()) {
                r.assetsIndexId = Json.str(ai.get("id"));
                r.assetIndexUrl = Json.str(ai.get("url"));
                r.assetIndexSize = Json.num(ai.get("size"));
            }

            Map<String, Object> dl = Json.obj(j.get("downloads"));
            Map<String, Object> client = Json.obj(dl.get("client"));
            if (!Json.str(client.get("url")).isEmpty() && r.clientJarUrl.isEmpty()) {
                r.clientVersionId = cid;
                r.clientJarUrl = Json.str(client.get("url"));
                r.clientJarSize = Json.num(client.get("size"));
            }

            Map<String, Object> logging = Json.obj(Json.obj(j.get("logging")).get("client"));
            if (!Json.str(logging.get("argument")).isEmpty()) {
                r.loggingArg = Json.str(logging.get("argument"));
                Map<String, Object> file = Json.obj(logging.get("file"));
                r.loggingFileUrl = Json.str(file.get("url"));
                r.loggingFileSize = Json.num(file.get("size"));
            }

            for (Map<String, Object> lib : Json.arrObj(j.get("libraries"))) {
                r.libraries.add(lib);
            }

            Map<String, Object> args = Json.obj(j.get("arguments"));
            for (Object o : Json.arr(args.get("game"))) r.gameArgs.add(o);
            for (Object o : Json.arr(args.get("jvm"))) r.jvmArgs.add(o);

            // 老版本用 minecraftArguments 单串
            String legacy = Json.str(j.get("minecraftArguments"));
            if (!legacy.isEmpty() && r.gameArgs.isEmpty()) {
                for (String s : legacy.split(" ")) r.gameArgs.add(s);
            }
        }
        if (r.clientVersionId.isEmpty()) r.clientVersionId = id;
        return r;
    }

    // ---------------- 规则与路径 ----------------

    public static String osName() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) return "windows";
        if (os.contains("mac")) return "osx";
        return "linux";
    }

    public static String osArch() {
        String a = System.getProperty("os.arch", "").toLowerCase();
        if (a.contains("aarch64") || a.contains("arm64")) return "arm64";
        if (a.contains("64")) return "x86_64";
        return "x86";
    }

    static boolean ruleMatches(Map<String, Object> rule) {
        Map<String, Object> os = Json.obj(rule.get("os"));
        if (!os.isEmpty()) {
            String name = Json.str(os.get("name"));
            if (!name.isEmpty() && !name.equals(osName())) return false;
            String arch = Json.str(os.get("arch"));
            if (!arch.isEmpty() && !arch.equals(osArch())) return false;
        }
        // features 有两种写法：新格式是对象 {"is_demo_user": true}，老格式是数组 [{name,value}]
        Object feats = rule.get("features");
        if (feats instanceof Map) {
            for (Object v : Json.obj(feats).values()) {
                if (Json.bool(v)) return false;   // 我们不开 demo/quickPlay 等特性
            }
        } else {
            for (Object o : Json.arr(feats)) {
                Map<String, Object> f = Json.obj(o);
                if (Json.bool(f.get("value"))) return false;
            }
        }
        return true;
    }

    public static boolean allowed(Map<String, Object> lib) {
        List<Object> rules = Json.arr(lib.get("rules"));
        if (rules.isEmpty()) return true;
        boolean allow = false;
        for (Object o : rules) {
            Map<String, Object> r = Json.obj(o);
            if (!ruleMatches(r)) continue;
            allow = "allow".equals(Json.str(r.get("action")));
        }
        return allow;
    }

    public static String libPath(Map<String, Object> lib) {
        Map<String, Object> dl = Json.obj(lib.get("downloads"));
        Map<String, Object> art = Json.obj(dl.get("artifact"));
        String path = Json.str(art.get("path"));
        if (!path.isEmpty()) return path;

        String name = Json.str(lib.get("name"));
        String[] parts = name.split(":");
        if (parts.length >= 3) {
            String group = parts[0].replace('.', '/');
            String artifact = parts[1];
            String version = parts[2];
            String classifier = parts.length > 3 ? parts[3] : "";
            return group + "/" + artifact + "/" + version + "/" + artifact + "-" + version
                    + (classifier.isEmpty() ? "" : "-" + classifier) + ".jar";
        }
        return "";
    }

    public static String libUrl(Map<String, Object> lib) {
        Map<String, Object> dl = Json.obj(lib.get("downloads"));
        Map<String, Object> art = Json.obj(dl.get("artifact"));
        String url = Json.str(art.get("url"));
        if (!url.isEmpty()) return url;
        String p = libPath(lib);
        return p.isEmpty() ? "" : "https://libraries.minecraft.net/" + p;
    }

    // ---------------- install ----------------

    private static final class Task {
        final String url;
        final Path dest;
        final long size;
        final boolean extract;

        Task(String url, Path dest, long size, boolean extract) {
            this.url = url;
            this.dest = dest;
            this.size = size;
            this.extract = extract;
        }
    }

    public void install(String id, Listener l) throws IOException {
        Map<String, Object> rootJson = versionJson(id, false);
        Resolved r = resolve(id);
        l.log("版本 " + id + "，主类 " + r.mainClass + "，库 " + r.libraries.size() + " 个");

        List<Task> tasks = new ArrayList<>();

        // 客户端 jar
        if (!r.clientJarUrl.isEmpty()) {
            Path jar = versionsDir().resolve(r.clientVersionId).resolve(r.clientVersionId + ".jar");
            tasks.add(new Task(r.clientJarUrl, jar, r.clientJarSize, false));
        }

        // 库文件 + 原生库
        Path natives = nativesDir(id);
        for (Map<String, Object> lib : r.libraries) {
            if (!allowed(lib)) continue;
            String path = libPath(lib);
            if (path.isEmpty()) continue;
            String url = libUrl(lib);
            Path dest = librariesDir().resolve(path);
            boolean isNative = path.contains("natives-");
            tasks.add(new Task(url, dest, 0, isNative));
        }

        // 资源索引
        if (!r.assetIndexUrl.isEmpty()) {
            Path idx = assetsDir().resolve("indexes").resolve(r.assetsIndexId + ".json");
            tasks.add(new Task(r.assetIndexUrl, idx, r.assetIndexSize, false));
        }

        // 日志配置
        if (!r.loggingFileUrl.isEmpty()) {
            Path log = assetsDir().resolve("log_configs").resolve("client-" + id + ".xml");
            tasks.add(new Task(r.loggingFileUrl, log, r.loggingFileSize, false));
        }

        int total = tasks.size();
        AtomicInteger done = new AtomicInteger();
        l.progress("准备下载", 0, total);

        int threads = "FAST".equals(cfg.speedMode) ? 16 : 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        AtomicInteger fails = new AtomicInteger();
        for (Task t : tasks) {
            pool.submit(() -> {
                try {
                    Http.download(t.url, t.dest, t.size, null);
                    if (t.extract) extractNatives(t.dest, natives);
                } catch (Exception e) {
                    fails.incrementAndGet();
                    l.log("下载失败: " + t.url + " (" + e.getMessage() + ")");
                } finally {
                    int d = done.incrementAndGet();
                    l.progress("下载 " + d + "/" + total, d, total);
                }
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(30, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // 资源对象（数量大，单独处理并跳过已存在）
        if (!r.assetsIndexId.isEmpty()) {
            installAssets(r.assetsIndexId, l);
        }

        if (fails.get() > 0) throw new IOException("有 " + fails.get() + " 个文件下载失败，请换下载源重试");
        l.progress("完成", total, total);
        l.log("安装完成：" + id);
    }

    private void installAssets(String indexId, Listener l) throws IOException {
        Path idx = assetsDir().resolve("indexes").resolve(indexId + ".json");
        if (!Files.exists(idx)) return;
        Map<String, Object> index = Json.obj(Json.parse(new String(Files.readAllBytes(idx), java.nio.charset.StandardCharsets.UTF_8)));
        Map<String, Object> objects = Json.obj(index.get("objects"));
        List<Task> tasks = new ArrayList<>();
        for (Map.Entry<String, Object> e : objects.entrySet()) {
            Map<String, Object> o = Json.obj(e.getValue());
            String hash = Json.str(o.get("hash"));
            if (hash.isEmpty()) continue;
            String sub = hash.substring(0, 2);
            tasks.add(new Task("https://resources.download.minecraft.net/" + sub + "/" + hash,
                    assetsDir().resolve("objects").resolve(sub).resolve(hash), Json.num(o.get("size")), false));
        }
        int total = tasks.size();
        AtomicInteger done = new AtomicInteger();
        AtomicInteger fails = new AtomicInteger();
        l.log("资源文件 " + total + " 个");
        ExecutorService pool = Executors.newFixedThreadPool(16);
        for (Task t : tasks) {
            pool.submit(() -> {
                try {
                    Http.download(t.url, t.dest, t.size, null);
                } catch (Exception e) {
                    fails.incrementAndGet();
                } finally {
                    int d = done.incrementAndGet();
                    if (d % 50 == 0 || d == total) l.progress("资源 " + d + "/" + total, d, total);
                }
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(60, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static void extractNatives(Path jar, Path dest) {
        try {
            Files.createDirectories(dest);
            try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(jar))) {
                ZipEntry e;
                while ((e = zin.getNextEntry()) != null) {
                    String name = e.getName();
                    if (e.isDirectory() || name.startsWith("META-INF/")) continue;
                    if (!name.endsWith(".dll") && !name.endsWith(".so") && !name.endsWith(".dylib") && !name.endsWith(".jnilib")) continue;
                    Path out = dest.resolve(Paths.get(name).getFileName().toString());
                    // 已存在且正常大小就跳过；只有 1 字节的残缺文件要重新解压
                    if (Files.exists(out) && Files.size(out) > 1024) continue;
                    try (OutputStream os = Files.newOutputStream(out)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = zin.read(buf)) > 0) os.write(buf, 0, n);
                    }
                }
            }
        } catch (IOException ignored) {
        }
    }

    public Path clientJar(String id) throws IOException {
        Resolved r = resolve(id);
        return versionsDir().resolve(r.clientVersionId).resolve(r.clientVersionId + ".jar");
    }
}
