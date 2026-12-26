package org.opencraft;

import java.io.PrintStream;

/** 程序入口。支持无界面自检： java -jar OpenCraftLauncher.jar launch <版本id> */
public final class Main {
    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        Config cfg = Config.load();

        if (args.length >= 2 && "launch".equals(args[0])) {
            consoleLaunch(cfg, args[1]);
            return;
        }
        if (args.length >= 1 && "update".equals(args[0])) {
            consoleUpdate(cfg);
            return;
        }
        if (args.length >= 1 && "list".equals(args[0])) {
            java.nio.file.Path vdir = cfg.rootPath().resolve("versions");
            if (java.nio.file.Files.isDirectory(vdir)) {
                try (java.util.stream.Stream<java.nio.file.Path> st = java.nio.file.Files.list(vdir)) {
                    st.filter(java.nio.file.Files::isDirectory).forEach(d -> System.out.println(d.getFileName()));
                } catch (java.io.IOException e) {
                    System.out.println("[错误] " + e);
                }
            }
            return;
        }
        Updater.applyPending(cfg);   // 先把上次暂存的更新落地，再开界面
        javax.swing.SwingUtilities.invokeLater(() -> new org.opencraft.ui.MainWindow(cfg).setVisible(true));
    }

    /** 控制台更新：java -jar OpenCraftLauncher.jar update [站点] */
    private static void consoleUpdate(Config cfg) {
        try {
            if (cfg.updateUrl != null && !cfg.updateUrl.trim().isEmpty()) { /* 用配置里的地址 */ }
            String remote = Updater.fetchRemoteVersion(cfg.updateUrl);
            String local = Updater.localVersion(cfg);
            System.out.println("[本地版本] v" + local + "   [云端版本] v" + remote);
            if (Updater.compareVersion(remote, local) <= 0) {
                System.out.println("[结论] 已是最新，无需更新");
                return;
            }
            int n = Updater.stage(cfg, remote, System.out::println);
            int applied = Updater.applyPending(cfg);
            System.out.println("[暂存] " + n + " 个文件，[落地] " + applied + " 个，版本号写入 v" + remote);
            System.out.println("[提示] 启动器 core jar 需要重启 exe 才会替换：" + Updater.pendingJar(cfg));
        } catch (Throwable t) {
            System.out.println("[更新失败] " + t);
        }
    }

    /** 控制台启动：把游戏输出原样打出来，用于排查退出码问题 */
    private static void consoleLaunch(Config cfg, String id) {
        PrintStream out = System.out;
        out.println("[根目录] " + cfg.root);
        try {
            VersionManager vm = new VersionManager(cfg);
            Process p = LaunchBuilder.launch(cfg, vm, id, out::println);
            int code = p.waitFor();
            out.println("[退出码] " + code);
        } catch (Throwable t) {
            out.println("[启动异常] " + t);
            t.printStackTrace(out);
        }
    }
}
