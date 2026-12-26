package org.opencraft;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 整合包导入。
 * .mrpack（Modrinth）：完整支持，按 index 里的下载地址拉文件 + overrides。
 * CurseForge .zip：无 API key 拿不到 fileID 的下载地址，因此只装加载器 + 解压 overrides，
 * 缺的模组列表写到 missing-mods.txt。
 */
public final class ModpackImporter {

    public static final class Info {
        public String name = "";
        public String mc = "";
        public String loader = "vanilla";
        public String loaderVersion = "";
        public int files;
        public boolean curse;
        public boolean valid;
        public String error = "";
    }

    private ModpackImporter() {}

    public static Info inspect(Path pack) {
        Info info = new Info();
        try (ZipFile zf = new ZipFile(pack.toFile())) {
            ZipEntry idx = zf.getEntry("modrinth.index.json");
            if (idx != null) {
                Map<String, Object> root = Json.obj(Json.parse(read(zf, idx)));
                info.name = Json.str(root.get("name"));
                Map<String, Object> deps = Json.obj(root.get("dependencies"));
                info.mc = Json.str(deps.get("minecraft"));
                if (deps.containsKey("fabric-loader")) {
                    info.loader = "fabric";
                    info.loaderVersion = Json.str(deps.get("fabric-loader"));
                } else if (deps.containsKey("forge")) {
                    info.loader = "forge";
                    info.loaderVersion = Json.str(deps.get("forge"));
                } else if (deps.containsKey("neoforge")) {
                    info.loader = "neoforge";
                    info.loaderVersion = Json.str(deps.get("neoforge"));
                }
                info.files = Json.arr(root.get("files")).size();
                info.valid = !info.mc.isEmpty();
                if (!info.valid) info.error = "index 里没有 minecraft 版本";
                return info;
            }

            ZipEntry man = zf.getEntry("manifest.json");
            if (man != null) {
                Map<String, Object> root = Json.obj(Json.parse(read(zf, man)));
                info.curse = true;
                info.name = Json.str(root.get("name"));
                Map<String, Object> mc = Json.obj(root.get("minecraft"));
                info.mc = Json.str(mc.get("version"));
                List<Map<String, Object>> loaders = Json.arrObj(mc.get("modLoaders"));
                if (!loaders.isEmpty()) {
                    String id = Json.str(loaders.get(0).get("id")); // forge-47.2.0 / fabric-0.16.5
                    int dash = id.indexOf('-');
                    if (dash > 0) {
                        info.loader = id.substring(0, dash).toLowerCase();
                        info.loaderVersion = id.substring(dash + 1);
                    }
                }
                info.files = Json.arr(root.get("files")).size();
                info.valid = !info.mc.isEmpty();
                if (!info.valid) info.error = "manifest 里没有 minecraft 版本";
                return info;
            }
            info.error = "既不是 .mrpack 也不是 CurseForge 整合包";
        } catch (Exception e) {
            info.error = e.getMessage();
        }
        return info;
    }

    public static String importPack(Config cfg, VersionManager vm, Path pack,
                                    VersionManager.Listener l) throws IOException {
        Info info = inspect(pack);
        if (!info.valid) throw new IOException(info.error);
        l.log("整合包：" + info.name + " / MC " + info.mc + " / " + info.loader + " " + info.loaderVersion
                + " / 文件 " + info.files);

        vm.install(info.mc, l);

        String versionId = info.mc;
        if ("fabric".equals(info.loader)) {
            versionId = FabricSupport.install(cfg, vm, info.mc, l);
        } else if ("forge".equals(info.loader)) {
            versionId = LoaderInstaller.installForge(cfg, vm, info.mc, l);
        } else if ("neoforge".equals(info.loader)) {
            versionId = LoaderInstaller.installNeoForge(cfg, vm, info.mc, l);
        }

        Path target = vm.versionsDir().resolve(versionId);
        Files.createDirectories(target);
        l.log("导入到版本目录：" + target);

        try (ZipFile zf = new ZipFile(pack.toFile())) {
            if (info.curse) {
                copyOverrides(zf, target, l);
                writeMissing(zf, target, l);
            } else {
                downloadFiles(zf, target, l);
                copyOverrides(zf, target, l);
            }
        }
        l.log("整合包导入完成，版本 id = " + versionId);
        return versionId;
    }

    private static void downloadFiles(ZipFile zf, Path target, VersionManager.Listener l) throws IOException {
        Map<String, Object> root = Json.obj(Json.parse(read(zf, zf.getEntry("modrinth.index.json"))));
        List<Map<String, Object>> files = Json.arrObj(root.get("files"));
        int done = 0;
        int skip = 0;
        for (Map<String, Object> f : files) {
            Map<String, Object> env = Json.obj(f.get("env"));
            if ("unsupported".equals(Json.str(env.get("client"))) && !env.isEmpty()) {
                skip++;
                continue;
            }
            String rel = Json.str(f.get("path"));
            if (rel.isEmpty() || rel.contains("..")) {
                skip++;
                continue;
            }
            List<Object> urls = Json.arr(f.get("downloads"));
            if (urls.isEmpty()) {
                skip++;
                continue;
            }
            Path dest = target.resolve(rel);
            Files.createDirectories(dest.getParent());
            if (Files.exists(dest) && Files.size(dest) > 0) {
                done++;
                continue;
            }
            try {
                Http.download(String.valueOf(urls.get(0)), dest, Json.num(f.get("fileSize")), null);
                done++;
                if (done % 10 == 0) l.progress("整合包文件 " + done + "/" + files.size(), done, files.size());
            } catch (IOException e) {
                l.log("[跳过] " + rel + " (" + e.getMessage() + ")");
                skip++;
            }
        }
        l.log("整合包文件完成：成功 " + done + "，跳过 " + skip);
    }

    private static void copyOverrides(ZipFile zf, Path target, VersionManager.Listener l) throws IOException {
        for (String prefix : new String[]{"overrides/", "client-overrides/"}) {
            int count = 0;
            java.util.Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory() || !e.getName().startsWith(prefix)) continue;
                String rel = e.getName().substring(prefix.length());
                if (rel.isEmpty()) continue;
                Path dest = target.resolve(rel);
                Files.createDirectories(dest.getParent());
                try (InputStream in = zf.getInputStream(e)) {
                    Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
                }
                count++;
            }
            if (count > 0) l.log("覆盖文件 " + prefix + " → " + count + " 个");
        }
    }

    private static void writeMissing(ZipFile zf, Path target, VersionManager.Listener l) throws IOException {
        Map<String, Object> root = Json.obj(Json.parse(read(zf, zf.getEntry("manifest.json"))));
        List<Map<String, Object>> files = Json.arrObj(root.get("files"));
        List<String> lines = new ArrayList<>();
        lines.add("# CurseForge 模组需要 API key 才能自动下载，下面是 projectID/fileID：");
        for (Map<String, Object> f : files) {
            lines.add("projectID=" + Json.num(f.get("projectID")) + "  fileID=" + Json.num(f.get("fileID"))
                    + "  required=" + Json.bool(f.get("required")));
        }
        Files.write(target.resolve("missing-mods.txt"), lines);
        l.log("CurseForge 整合包：已解压配置，模组清单写入 missing-mods.txt（" + files.size() + " 个）");
    }

    private static String read(ZipFile zf, ZipEntry e) throws IOException {
        try (InputStream in = zf.getInputStream(e)) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
