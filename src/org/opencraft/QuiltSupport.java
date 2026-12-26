package org.opencraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Quilt 安装：与 Fabric 同构，profile json 来自 quilt meta。 */
public final class QuiltSupport {

    private QuiltSupport() {}

    public static String install(Config cfg, VersionManager vm, String mc, String loaderVersion,
                                 VersionManager.Listener l) throws IOException {
        vm.versionJson(mc, false);
        String loader = loaderVersion;
        if (loader == null || loader.isEmpty()) {
            java.util.List<LoaderVersions.V> list = LoaderVersions.list(cfg, "quilt", mc);
            loader = list.get(0).version;
        }
        String newId = "quilt-loader-" + loader + "-" + mc;
        Path dest = vm.versionsDir().resolve(newId).resolve(newId + ".json");
        if (Files.exists(dest)) {
            l.log("已存在 " + newId);
            return newId;
        }
        String raw = Http.text("https://meta.quiltmc.org/v3/versions/loader/" + mc + "/" + loader + "/profile/json", "official");
        Map<String, Object> profile = Json.obj(Json.parse(raw));
        profile.put("id", newId);
        profile.put("inheritsFrom", mc);
        profile.put("type", "release");
        Files.createDirectories(dest.getParent());
        Files.write(dest, FabricSupport.toJson(profile).getBytes(StandardCharsets.UTF_8));
        Libs.ensure(vm, Json.arrObj(profile.get("libraries")), newId, l);
        l.log("已安装 Quilt " + loader + " → " + newId);
        return newId;
    }
}
