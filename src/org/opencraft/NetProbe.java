package org.opencraft;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 机器体检 + 下载参数推荐。
 *
 * 每次启动跑一遍：挑出真正在用的那块网卡（排掉 VMware / Radmin / Teredo / 回环），
 * 量一下到推送站点的 TCP 往返，再看核数和内存，给出一组「分块 / 多线程」参数。
 * 用户没在设置里关掉「自动优化」时，这组参数直接写进配置当默认值。
 */
public final class NetProbe {

    public static final class Info {
        public String iface = "未检测";
        public boolean wifi;
        public int mtu = -1;
        public int rttMs = -1;
        public int cores = Runtime.getRuntime().availableProcessors();
        public int maxMemMb = (int) (Runtime.getRuntime().maxMemory() / (1024 * 1024));
        public String mode = "chunk";
        public int chunkMb = 20;
        public int lines = 4;
        public String reason = "";
        public String summary = "";
    }

    private NetProbe() {
    }

    public static Info probe(String baseUrl) {
        Info in = new Info();

        NetworkInterface best = null;
        for (NetworkInterface ni : interfaces()) {
            if (best == null) best = ni;
        }
        if (best != null) {
            in.iface = name(best);
            in.wifi = isWifi(in.iface);
            try { in.mtu = best.getMTU(); } catch (Exception ignored) { }
        }

        String host = hostOf(baseUrl);
        int port = portOf(baseUrl);
        if (host != null) {
            in.rttMs = ping(host, port);
        }

        decide(in);
        in.summary = buildSummary(in);
        return in;
    }

    /** 把推荐值写回配置 */
    public static void apply(Config cfg, Info in) {
        cfg.downloadMode = in.mode;
        cfg.chunkMb = in.chunkMb;
        cfg.parallelLines = in.lines;
    }

    // ---------------- 网卡 ----------------

    private static List<NetworkInterface> interfaces() {
        List<NetworkInterface> list = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String n = name(ni).toLowerCase(Locale.ROOT);
                if (n.contains("vmware") || n.contains("vmnet") || n.contains("virtualbox")
                        || n.contains("radmin") || n.contains("teredo") || n.contains("isatap")
                        || n.contains("tap") || n.contains("tun") || n.contains("loopback")
                        || n.contains("bluetooth") || n.contains("vethernet")) continue;
                if (!ni.isVirtual()) {
                    // 还得真有一个能用的 IPv4，才说明这块网卡在干活
                    boolean has4 = false;
                    for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                        if (a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress()) {
                            has4 = true;
                            break;
                        }
                    }
                    if (has4) list.add(ni);
                }
            }
        } catch (Exception ignored) {
        }
        // 有线优先（同样的 RTT 下线更稳）
        list.sort((a, b) -> Boolean.compare(isWifi(name(b)), isWifi(name(a))));
        return list;
    }

    private static String name(NetworkInterface ni) {
        String d = ni.getDisplayName();
        return d == null || d.trim().isEmpty() ? ni.getName() : d;
    }

    private static boolean isWifi(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        return s.contains("wlan") || s.contains("wi-fi") || s.contains("wifi")
                || s.contains("wireless") || s.contains("无线");
    }

    // ---------------- 测速 ----------------

    private static String hostOf(String url) {
        try {
            return new URL(url).getHost();
        } catch (Exception e) {
            return null;
        }
    }

    private static int portOf(String url) {
        try {
            URL u = new URL(url);
            return u.getPort() > 0 ? u.getPort() : ("https".equalsIgnoreCase(u.getProtocol()) ? 443 : 80);
        } catch (Exception e) {
            return 80;
        }
    }

    /** TCP 握手耗时，取三次里最好的一次；连不上返回 -1 */
    private static int ping(String host, int port) {
        int best = -1;
        for (int i = 0; i < 3; i++) {
            long t0 = System.nanoTime();
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(host, port), 2500);
                int ms = (int) ((System.nanoTime() - t0) / 1000000L);
                if (best < 0 || ms < best) best = ms;
            } catch (IOException e) {
                // 一次失败不代表全错，继续试
            }
        }
        return best;
    }

    // ---------------- 推荐规则 ----------------

    private static void decide(Info in) {
        int cores = in.cores;
        int rtt = in.rttMs;

        if (cores <= 2) {
            in.mode = "chunk";
            in.chunkMb = 16;
            in.reason = "CPU 只有 " + cores + " 核，多线程反而抢资源，用 16 MB 分块顺序下";
            return;
        }
        if (rtt < 0) {
            in.mode = in.wifi ? "chunk" : "parallel";
            in.chunkMb = in.wifi ? 20 : 16;
            in.lines = in.wifi ? 2 : 4;
            in.reason = "连不上推送站，按「" + (in.wifi ? "无线" : "有线") + "」网络的保守值来（连上后下次启动会自动修正）";
            return;
        }
        if (rtt > 300) {
            in.mode = "chunk";
            in.chunkMb = 8;
            in.reason = "往返 " + rtt + " ms 太远，小块 8 MB 才不会一断就白下";
            return;
        }
        if (in.wifi) {
            if (rtt <= 80) {
                in.mode = "parallel";
                in.lines = Math.min(4, Math.max(2, cores / 2));
                in.reason = "无线信号好（" + rtt + " ms），" + in.lines + " 线并行能跑满带宽";
            } else {
                in.mode = "chunk";
                in.chunkMb = 12;
                in.reason = "无线往返 " + rtt + " ms 偏慢且容易抖，改 12 MB 分块顺序下";
            }
            return;
        }
        if (rtt <= 60) {
            in.mode = "parallel";
            in.lines = Math.min(8, Math.max(4, cores));
            in.reason = "有线 + 低延迟（" + rtt + " ms），" + in.lines + " 线并行最快";
        } else if (rtt <= 150) {
            in.mode = "parallel";
            in.lines = 4;
            in.reason = "有线 + 中等延迟（" + rtt + " ms），4 线并行比较稳";
        } else {
            in.mode = "chunk";
            in.chunkMb = 16;
            in.reason = "有线但延迟偏高（" + rtt + " ms），16 MB 分块顺序下更抗断";
        }

        if (in.maxMemMb > 0 && in.maxMemMb < 512 && in.mode.equals("chunk")) {
            in.chunkMb = Math.min(in.chunkMb, 8);
            in.reason += "；内存偏小，块降到 " + in.chunkMb + " MB";
        }
    }

    private static String buildSummary(Info in) {
        StringBuilder sb = new StringBuilder();
        sb.append(in.iface);
        sb.append(" · ");
        sb.append(in.rttMs >= 0 ? (in.rttMs + " ms") : "延迟未知");
        sb.append(" · ").append(in.cores).append(" 核");
        sb.append(" → ");
        if ("parallel".equals(in.mode)) {
            sb.append("多线程 ").append(in.lines).append(" 线");
        } else {
            sb.append("分块 ").append(in.chunkMb).append(" MB");
        }
        return sb.toString();
    }
}
