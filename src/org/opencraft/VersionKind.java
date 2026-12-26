package org.opencraft;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 版本类型划分（参照 PCL 的口径）：
 * 正式版 / 预览版（快照）/ 远古版（Alpha、Beta）/ 愚人节版
 */
public final class VersionKind {
    public static final String RELEASE = "正式版";
    public static final String SNAPSHOT = "预览版";
    public static final String OLD = "远古版";
    public static final String APRIL = "愚人节版";
    public static final String UNKNOWN = "其它";

    /** Mojang 历史愚人节版本（游戏里能直接当正常版本装的那些） */
    private static final Set<String> APRIL_FOOLS = new HashSet<>(Arrays.asList(
            "15w14a", "1.rv-pre1", "3d shareware v1.34", "20w14∞",
            "22w13oneblockatatime", "20w14infinite", "23w13a_or_b", "24w14potato", "25w14craftmine"
    ));

    private VersionKind() {
    }

    /** 按 manifest 里的官方 type 分类；愚人节优先命中 */
    public static String of(String id, String mojangType) {
        String key = id == null ? "" : id.toLowerCase();
        if (APRIL_FOOLS.contains(key)) return APRIL;
        String t = mojangType == null ? "" : mojangType.toLowerCase();
        switch (t) {
            case "release":
                return RELEASE;
            case "snapshot":
                return SNAPSHOT;
            case "old_beta":
            case "old_alpha":
                return OLD;
            default:
                return byId(id);
        }
    }

    /** 清单里查不到时（比如本地自己装的版本）按 id 规则猜 */
    public static String byId(String id) {
        String s = id == null ? "" : id.trim();
        String low = s.toLowerCase();
        if (APRIL_FOOLS.contains(low)) return APRIL;
        if (s.matches("\\d+\\.\\d+(\\.\\d+)?")) return RELEASE;
        if (s.matches("\\d{2}w\\d{2}[a-z]")) return SNAPSHOT;
        if (low.startsWith("a1.") || low.startsWith("b1.") || low.startsWith("inf-")
                || low.contains("old_beta") || low.contains("old_alpha")) return OLD;
        if (low.contains("-pre") || low.contains("snapshot") || low.contains("rc")) return SNAPSHOT;
        return UNKNOWN;
    }

    /** 给状态栏/日志用的中文说明 */
    public static String describe(String kind) {
        switch (kind) {
            case RELEASE: return "正式版：稳定，推荐日常玩";
            case SNAPSHOT: return "预览版（快照）：新特性，可能有 bug";
            case OLD: return "远古版：Alpha / Beta 老版本";
            case APRIL: return "愚人节版：Mojang 每年 4 月 1 日的玩梗版本";
            default: return "其它：来源不明的版本";
        }
    }
}
