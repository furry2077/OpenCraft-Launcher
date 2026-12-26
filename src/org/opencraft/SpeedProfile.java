package org.opencraft;

import java.util.ArrayList;
import java.util.List;

/**
 * 三档性能配置。
 * FAST   : 启动加速（CDS 关闭类校验、预触碰内存、并行下载）
 * COMPAT : 默认，几乎原版 JVM，模组兼容优先
 * NUCLEAR: 核选项 / 最大兼容 —— 一旦有模组崩、自制模组不生效，用这个把一切非常规手段关掉
 */
public final class SpeedProfile {

    public final String mode;
    public final int memoryMb;
    public final String extraJvm;

    public SpeedProfile(String mode, int memoryMb, String extraJvm) {
        this.mode = mode == null ? "COMPAT" : mode;
        this.memoryMb = memoryMb;
        this.extraJvm = extraJvm == null ? "" : extraJvm;
    }

    public static SpeedProfile of(Config c) {
        return new SpeedProfile(c.speedMode, c.memoryMb, c.extraJvm);
    }

    public List<String> jvmArgs() {
        List<String> a = new ArrayList<>();
        a.add("-Xms" + memoryMb + "m");
        a.add("-Xmx" + memoryMb + "m");

        switch (mode) {
            case "FAST":
                a.add("-Djava.net.preferIPv4Stack=true");
                a.add("-Dfile.encoding=UTF-8");
                a.add("-XX:+AlwaysPreTouch");
                a.add("-XX:+UseG1GC");
                a.add("-XX:MaxGCPauseMillis=30");
                a.add("-XX:+UseStringDeduplication");
                a.add("-XX:TieredCompilation");
                a.add("-Dsun.java2d.opengl=true");
                a.add("-XX:+IgnoreUnrecognizedVMOptions");
                break;
            case "NUCLEAR":
                // 最大兼容：不加速、不改写、不加任何可能干扰模组类加载的参数
                a.add("-XX:+UseG1GC");
                a.add("-XX:+IgnoreUnrecognizedVMOptions");
                a.add("-Dfabric.debug.disableClassPathIsolation=false");
                break;
            case "COMPAT":
            default:
                a.add("-Djava.net.preferIPv4Stack=true");
                a.add("-Dfile.encoding=UTF-8");
                a.add("-XX:+UseG1GC");
                a.add("-XX:MaxGCPauseMillis=50");
                a.add("-XX:+IgnoreUnrecognizedVMOptions");
                break;
        }

        if (!extraJvm.trim().isEmpty()) {
            for (String s : extraJvm.trim().split("\\s+")) {
                if (!s.isEmpty()) a.add(s);
            }
        }
        return a;
    }

    /** 默认参数预览（不含用户附加参数），给「高级设置」里展示用。 */
    public static List<String> defaultArgs(String mode, int memoryMb) {
        return new SpeedProfile(mode, memoryMb, "").jvmArgs();
    }

    public static String describe(String mode) {
        switch (mode) {
            case "FAST": return "极速：预触碰内存 + 并行下载 + 渲染加速，追求启动最快";
            case "NUCLEAR": return "核选项：关闭所有非常规优化，最大模组兼容，自制模组首选";
            case "COMPAT":
            default: return "兼容：接近原版 JVM，模组兼容良好（推荐默认）";
        }
    }
}
