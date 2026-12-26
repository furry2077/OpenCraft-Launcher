package org.opencraft;

/** 四类可下载内容：模组 / 光影包 / 资源包 / 整合包。 */
public final class ContentType {

    public static final String MOD = "mod";
    public static final String SHADER = "shader";
    public static final String PACK = "resourcepack";
    public static final String MODPACK = "modpack";

    private ContentType() {}

    public static String label(String type) {
        if (SHADER.equals(type)) return "光影包";
        if (PACK.equals(type)) return "资源包";
        if (MODPACK.equals(type)) return "整合包";
        return "模组";
    }

    /** 落在游戏目录下的子文件夹名。 */
    public static String folder(String type) {
        if (SHADER.equals(type)) return "shaderpacks";
        if (PACK.equals(type)) return "resourcepacks";
        if (MODPACK.equals(type)) return "modpacks";
        return "mods";
    }

    /** CurseForge classId：6 模组 / 6552 光影 / 12 资源包 / 4471 整合包。 */
    public static int cfClass(String type) {
        if (SHADER.equals(type)) return 6552;
        if (PACK.equals(type)) return 12;
        if (MODPACK.equals(type)) return 4471;
        return 6;
    }

    public static boolean is(String type, String other) {
        return other != null && other.equals(type);
    }
}
