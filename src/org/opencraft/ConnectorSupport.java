package org.opencraft;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Sinytra Connector：跨加载器层，让 Fabric 模组跑在 NeoForge 上。
 * 需要同时装 Forgified Fabric API，否则 Fabric 模组会因为缺 API 直接崩。
 */
public final class ConnectorSupport {

    private ConnectorSupport() {}

    public static void install(Config cfg, VersionManager vm, String mcVersion, String versionId,
                               VersionManager.Listener l) throws IOException {
        Path mods = vm.modsDir(versionId);
        l.log("安装 Sinytra Connector（Fabric 模组 → NeoForge）...");
        Modrinth.downloadBySlug("connector", mcVersion, "neoforge", mods, l::log);
        Modrinth.downloadBySlug("forgified-fabric-api", mcVersion, "neoforge", mods, l::log);
        l.log("Connector 就绪：现在可以把 Fabric 模组丢进 mods 目录");
    }
}
