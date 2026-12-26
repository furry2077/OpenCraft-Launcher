package org.opencraft;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** 组装并启动游戏进程。 */
public final class LaunchBuilder {

    public static Process launch(Config cfg, VersionManager vm, String id, Consumer<String> sink) throws IOException {
        List<String> cmd = buildCommand(cfg, vm, id, sink);
        // 调试用：把完整命令行和游戏输出都留档，界面吞了也能查
        try {
            java.nio.file.Path cache = vm.root().resolve("cache");
            java.nio.file.Files.createDirectories(cache);
            StringBuilder sb = new StringBuilder();
            for (String c : cmd) sb.append(c).append('\n');
            java.nio.file.Files.write(cache.resolve("last-launch.txt"),
                    sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
        sink.accept("[启动] " + String.join(" ", cmd.stream().limit(12).toArray(String[]::new)) + " ...");
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(vm.gameDir(id).toFile());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        Thread reader = new Thread(() -> {
            java.io.PrintWriter pw = null;
            try {
                java.nio.file.Path logPath = vm.root().resolve("cache").resolve("last-game.log");
                java.nio.file.Files.createDirectories(logPath.getParent());
                pw = new java.io.PrintWriter(java.nio.file.Files.newBufferedWriter(logPath, StandardCharsets.UTF_8), true);
            } catch (Exception ignored) {
            }
            try (java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sink.accept(line);
                    if (pw != null) pw.println(line);
                }
            } catch (IOException ignored) {
            } finally {
                if (pw != null) pw.close();
            }
        });
        reader.setDaemon(true);
        reader.start();
        return p;
    }

    /** 只组装命令行，不启动进程（便于自检与日志） */
    public static List<String> buildCommand(Config cfg, VersionManager vm, String id, Consumer<String> sink) throws IOException {
        VersionManager.Resolved r = vm.resolve(id);
        Path gameDir = vm.gameDir(id);
        Path natives = vm.nativesDir(id);
        Files.createDirectories(natives);
        Files.createDirectories(gameDir);

        // 库文件缺失时自动补齐（Fabric/Quilt 的 profile 不带下载地址，历史上会漏）
        if (Libs.missing(vm, r.libraries) > 0) {
            sink.accept("[库] 检测到缺失，正在自动补齐…");
            Libs.ensure(vm, r.libraries, id, new VersionManager.Listener() {
                public void log(String line) { sink.accept(line); }
                public void progress(String task, int done, int total) { }
            });
        }

        // 原生库解压 + classpath 组装
        List<String> cp = new ArrayList<>();
        for (Map<String, Object> lib : r.libraries) {
            if (!VersionManager.allowed(lib)) continue;
            String path = VersionManager.libPath(lib);
            if (path.isEmpty()) continue;
            Path jar = vm.librariesDir().resolve(path);
            if (!Files.exists(jar)) {
                sink.accept("[警告] 缺少库文件 " + path + "，请先点安装");
                continue;
            }
            if (path.contains("natives-")) {
                // 只取与当前系统架构匹配的原生包，避免 arm64/x86 的 dll 互相覆盖
                if (!nativeJarMatches(path)) continue;
                VersionManager.extractNatives(jar, natives);
            }
            cp.add(jar.toString());
        }
        Path clientJar = vm.clientJar(id);
        if (!Files.exists(clientJar)) throw new IOException("客户端 jar 缺失，请先安装版本");
        cp.add(clientJar.toString());

        Map<String, String> vars = new LinkedHashMap<>();
        boolean msa = cfg.msAccessToken != null && !cfg.msAccessToken.isEmpty()
                && cfg.msName != null && !cfg.msName.isEmpty();
        vars.put("auth_player_name", msa ? cfg.msName : cfg.playerName);
        vars.put("version_name", id);
        vars.put("game_directory", gameDir.toString());
        vars.put("assets_root", vm.assetsDir().toString());
        vars.put("assets_index_name", r.assetsIndexId);
        vars.put("game_assets", vm.assetsDir().resolve("virtual").resolve("legacy").toString());
        vars.put("auth_uuid", msa ? cfg.msUuid.replace("-", "") : offlineUuid(cfg.playerName));
        vars.put("auth_access_token", msa ? cfg.msAccessToken : "0");
        vars.put("auth_session", msa ? cfg.msAccessToken : "-");
        vars.put("user_type", msa ? "msa" : "legacy");
        vars.put("version_type", "release");
        vars.put("natives_directory", natives.toString());
        vars.put("launcher_name", "OpenCraft");
        vars.put("launcher_version", "1.0");
        vars.put("classpath", String.join(File.pathSeparator, cp));
        vars.put("library_directory", vm.librariesDir().toString());
        vars.put("classpath_separator", File.pathSeparator);
        vars.put("clientid", "opencraft");
        vars.put("auth_xuid", "0");
        vars.put("user_properties", "{}");
        vars.put("resolution_width", "854");
        vars.put("resolution_height", "480");

        if (!r.loggingFileUrl.isEmpty()) {
            Path logXml = vm.assetsDir().resolve("log_configs").resolve("client-" + id + ".xml");
            if (Files.exists(logXml)) vars.put("path", logXml.toString());
        }

        VersionSettings vs = VersionSettings.load(vm, id);
        int mem = vs.overridesMemory() ? vs.memoryMb : cfg.memoryMb;
        int pw = vs.width > 0 ? vs.width : cfg.width;
        int ph = vs.height > 0 ? vs.height : cfg.height;
        boolean fs = vs.fullscreen >= 0 ? vs.fullscreen == 1 : cfg.fullscreen;
        String lang = vs.language != null && !vs.language.trim().isEmpty() ? vs.language.trim() : cfg.language;
        vars.put("resolution_width", String.valueOf(pw));
        vars.put("resolution_height", String.valueOf(ph));
        GameOptions.ensure(gameDir, lang, fs);
        String extra = vs.overridesJvm() ? vs.extraJvm : cfg.extraJvm;
        sink.accept("[内存] " + mem + " MB" + (vs.overridesMemory() ? "（本版本单独设置）" : "（全局设置）"));
        List<String> jvm = new ArrayList<>(new SpeedProfile(cfg.speedMode, mem, extra).jvmArgs());
        jvm.add("-Djava.library.path=" + natives);
        for (Object o : r.jvmArgs) {
            String raw = String.valueOf(o).trim();
            // 必须在替换前判断：${classpath} 替换后就变成真实路径了，会被当成主类
            if (raw.equals("-cp") || raw.equals("-classpath") || raw.equals("${classpath}")) continue;
            String a = substitute(o, vars);
            if (a == null || a.isEmpty()) continue;
            if (a.startsWith("-Djava.library.path=")) continue;
            jvm.add(a);
        }

        List<String> game = new ArrayList<>();
        for (Object o : r.gameArgs) game.addAll(expandArg(o, vars));

        // 联机：link.txt 里存 host:port，1.20+ 用 quickPlay 直接进服
        Path linkFile = gameDir.resolve("link.txt");
        if (Files.exists(linkFile) && quickPlaySupported(id)) {
            String addr = new String(Files.readAllBytes(linkFile), StandardCharsets.UTF_8).trim();
            if (!addr.isEmpty()) {
                game.add("--quickPlayMultiplayer");
                game.add(addr);
                sink.accept("[联机] quickPlay → " + addr);
            }
        }

        int needJava = r.javaMajor > 0 ? r.javaMajor : JavaLocator.requiredMajor(mcVersionOf(id));
        String javaCmd = resolveJava(cfg, vs.javaPath, needJava, id, sink);
        List<String> cmd = new ArrayList<>();
        cmd.add(javaCmd);
        cmd.addAll(jvm);
        cmd.add("-cp");
        cmd.add(vars.get("classpath"));
        cmd.add(r.mainClass);
        cmd.add("--width");
        cmd.add(String.valueOf(pw));
        cmd.add("--height");
        cmd.add(String.valueOf(ph));
        cmd.addAll(game);

        return cmd;
    }

    /** 展开游戏参数：字符串直接替换；带 rules 的对象先判条件，再取 value 列表 */
    @SuppressWarnings("unchecked")
    private static List<String> expandArg(Object o, Map<String, String> vars) {
        List<String> out = new ArrayList<>();
        if (o instanceof String) {
            String a = substitute(o, vars);
            if (a != null && !a.trim().isEmpty()) out.add(a);
            return out;
        }
        if (o instanceof List) {
            for (Object item : (List<Object>) o) out.addAll(expandArg(item, vars));
            return out;
        }
        Map<String, Object> m = Json.obj(o);
        if (m.isEmpty()) return out;
        List<Object> rules = Json.arr(m.get("rules"));
        if (!rules.isEmpty()) {
            boolean allow = false;
            for (Object raw : rules) {
                Map<String, Object> rule = Json.obj(raw);
                if (VersionManager.ruleMatches(rule)) allow = "allow".equals(Json.str(rule.get("action")));
            }
            if (!allow) return out;
        }
        for (Object item : Json.arr(m.get("value"))) out.addAll(expandArg(item, vars));
        return out;
    }

    /** 原生库 jar 是否匹配当前系统架构 */
    private static boolean nativeJarMatches(String path) {
        String arch = VersionManager.osArch();
        boolean arm = path.contains("-arm64");
        boolean x86 = path.contains("-x86");
        if ("arm64".equals(arch)) return arm;
        if ("x86".equals(arch)) return x86 && !arm;
        return !arm && !x86;
    }

    /** quickPlayMultiplayer 需要 1.20+ */
    private static boolean quickPlaySupported(String id) {
        try {
            if (!id.startsWith("1.")) return false;
            String rest = id.substring(2);
            int dot = rest.indexOf('.');
            String minor = dot > 0 ? rest.substring(0, dot) : rest;
            int n = Integer.parseInt(minor.replaceAll("[^0-9].*$", ""));
            return n >= 20;
        } catch (Exception e) {
            return false;
        }
    }

    /** 选 Java：单版本指定 > 全局指定(版本够才用) > 按 version json 的 javaVersion 精确匹配 > 兜底 */
    private static String resolveJava(Config cfg, String versionJava, int needJava, String id, Consumer<String> sink) {
        // 单版本指定的 Java 优先，用户自己选的就得听
        if (versionJava != null && !versionJava.trim().isEmpty()) {
            File vf = new File(versionJava.trim());
            if (vf.exists()) {
                int m = JavaLocator.majorOf(vf.getAbsolutePath());
                sink.accept("[Java] 本版本指定 Java " + (m > 0 ? String.valueOf(m) : "?") + " → " + vf.getAbsolutePath());
                return vf.getAbsolutePath();
            }
            sink.accept("[警告] 本版本指定的 Java 不存在: " + versionJava);
        }
        // 全局指定的 Java 只有在版本够用时才采纳，否则按版本要求重新选（26.x 要 25，用 21 会直接崩）
        if (cfg.javaPath != null && !cfg.javaPath.trim().isEmpty()) {
            File f = new File(cfg.javaPath.trim());
            if (f.exists()) {
                int m = JavaLocator.majorOf(f.getAbsolutePath());
                if (m >= needJava) {
                    sink.accept("[Java] 使用设置里的 Java " + m + "（" + id + " 需要 " + needJava + "）");
                    return f.getAbsolutePath();
                }
                sink.accept("[Java] 设置里的 Java 是 " + (m > 0 ? String.valueOf(m) : "?")
                        + "，" + id + " 需要 " + needJava + "，改为自动匹配");
            }
        }
        try {
            return JavaLocator.ensureMajor(cfg, needJava, id, sink);
        } catch (Throwable t) {
            sink.accept("[Java] 运行时匹配失败：" + t.getMessage());
        }
        String home = System.getProperty("java.home");
        Path p = java.nio.file.Paths.get(home, "bin", VersionManager.osName().equals("windows") ? "java.exe" : "java");
        if (Files.exists(p)) return p.toString();
        return "java";
    }

    /** 从版本 id 里猜 MC 版本号：fabric-loader-0.20.1-1.21.1 → 1.21.1 */
    private static String mcVersionOf(String id) {
        if (id == null) return "";
        String best = "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(1\\.[0-9]{1,2}(?:\\.[0-9]{1,2})?|2[0-9]\\.[0-9]+[a-z0-9.\\-]*)").matcher(id);
        while (m.find()) {
            if (m.group().length() >= best.length()) best = m.group();
        }
        return best;
    }

    private static String offlineUuid(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8))
                .toString().replace("-", "");
    }

    @SuppressWarnings("unchecked")
    private static String substitute(Object entry, Map<String, String> vars) {
        if (entry instanceof String) return fill((String) entry, vars);
        if (entry instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) entry;
            if (!VersionManager.allowed(m)) return null;
            Object v = m.get("value");
            if (v instanceof String) return fill((String) v, vars);
            if (v instanceof List && !((List<?>) v).isEmpty()) {
                Object first = ((List<?>) v).get(0);
                return fill(String.valueOf(first), vars);
            }
        }
        return null;
    }

    private static String fill(String s, Map<String, String> vars) {
        String out = s;
        for (Map.Entry<String, String> e : vars.entrySet()) {
            out = out.replace("${" + e.getKey() + "}", e.getValue());
        }
        return out;
    }
}
