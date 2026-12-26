package org.opencraft;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 断点续传 + 分块 / 多线程下载器。
 *
 * 两种模式互斥（设置里二选一）：
 *   chunk    —— 每 N MB 一块，一块一块顺序下；块越大越省切换、越小越抗断。
 *   parallel —— 固定 1 MB 一格，N 条线同时抢格子下。
 *
 * 断点续传靠一个 .state 侧车文件：里面记着 ETag / 总长 / 块大小 / 已完成的块号。
 * 下载被掐断（断网、关窗口、点取消）都不删 .state，下次同地址续传；只有
 * 服务器那边的文件变了（ETag 或总长不一致）才整包重来。
 */
public final class Downloader {

    public interface Progress {
        /**
         * @param done  已完成字节
         * @param total 总字节（未知为 -1）
         * @param note  给界面看的补充说明
         */
        void update(long done, long total, String note);
    }

    /** 速度表：滑动平均算当前速度、百分比、已下/总量和剩余时间，界面上直接显示 */
    public static final class Meter {
        private long lastT = 0, lastB = 0, startT = 0;
        private double ema = 0;

        public synchronized String tick(long done, long total) {
            long now = System.currentTimeMillis();
            if (startT == 0) {
                startT = now;
                lastT = now;
                lastB = done;
            }
            long dt = now - lastT;
            if (dt >= 250) {
                double inst = (done - lastB) * 1000.0 / dt;
                ema = ema <= 0 ? inst : ema * 0.7 + inst * 0.3;
                lastT = now;
                lastB = done;
            }
            double avg = done * 1000.0 / Math.max(1, now - startT);
            double spd = ema > 0 ? ema : avg;
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(java.util.Locale.ROOT, "%.1f MB/s", spd / UNIT));
            if (total > 0) {
                int pct = (int) Math.min(100, done * 100 / total);
                sb.append(" · ").append(pct).append("%");
                sb.append(" · ").append(human(done)).append(" / ").append(human(total));
                if (spd > 1024) {
                    long left = (long) ((total - done) / spd);
                    sb.append(" · 剩 ").append(clock(left));
                }
            } else {
                sb.append(" · ").append(human(done));
            }
            return sb.toString();
        }

        public synchronized void reset() {
            lastT = lastB = startT = 0;
            ema = 0;
        }

        private static String clock(long sec) {
            if (sec < 0) sec = 0;
            long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
            if (h > 0) return h + ":" + String.format(java.util.Locale.ROOT, "%02d:%02d", m, s);
            return m + ":" + String.format(java.util.Locale.ROOT, "%02d", s);
        }
    }

    /** 用户主动取消（保留进度，下次继续） */
    public static final class CancelledException extends IOException {
        public CancelledException(String m) { super(m); }
    }

    private static final int UNIT = 1024 * 1024;
    private static final int MAX_CHUNK_MB = 64;

    private volatile boolean cancelled;

    public void cancel() {
        cancelled = true;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    // ---------------- 元信息 ----------------

    private static final class Meta {
        long total = -1;
        String etag = "";
        String lastModified = "";
        boolean ranges;
    }

    /** 先 HEAD，有些站点不认 HEAD 再用 Range 探一次 */
    private static Meta head(String url) throws IOException {
        Meta m = probe(url, "HEAD");
        if (m.total <= 0 || !m.ranges) {
            Meta m2 = probe(url, "GET");
            if (m2.total > 0) {
                if (m2.etag.isEmpty()) m2.etag = m.etag;
                return m2;
            }
        }
        return m;
    }

    private static Meta probe(String url, String method) throws IOException {
        Meta m = new Meta();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", "OpenCraftLauncher-Downloader/1.0");
            c.setRequestProperty("Range", "bytes=0-0");
            c.setRequestProperty("Cache-Control", "no-cache");
            int code = c.getResponseCode();
            if (code != 200 && code != 206) throw new IOException("HTTP " + code);
            String cr = c.getHeaderField("Content-Range");
            String ar = c.getHeaderField("Accept-Ranges");
            long cl = c.getContentLengthLong();
            m.etag = safe(c.getHeaderField("ETag"));
            m.lastModified = safe(c.getHeaderField("Last-Modified"));
            if (cr != null && cr.contains("/")) {
                String t = cr.substring(cr.indexOf('/') + 1).trim();
                if (!"*".equals(t)) {
                    try { m.total = Long.parseLong(t); } catch (Exception ignored) { }
                }
            }
            if (m.total <= 0) m.total = cl;
            m.ranges = code == 206 || "bytes".equalsIgnoreCase(ar) || cr != null;
        } finally {
            if (c != null) c.disconnect();
        }
        return m;
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    // ---------------- 入口 ----------------

    /** 下载到 dest；返回文件总字节数。被取消时抛 CancelledException，进度保留在 .state。 */
    public long fetch(Config cfg, String url, Path dest, Progress cb) throws IOException {
        cancelled = false;
        Path abs = dest.toAbsolutePath();
        if (abs.getParent() != null) Files.createDirectories(abs.getParent());

        String cleanUrl = stripQuery(url);
        Meta m = head(url);
        if (m.total <= 0) throw new IOException("服务器没有返回文件大小，无法分段下载");

        boolean chunkMode = !"parallel".equalsIgnoreCase(cfg.downloadMode);
        int chunkMb = Math.max(1, Math.min(MAX_CHUNK_MB, cfg.chunkMb));
        int chunk = chunkMode ? chunkMb * UNIT : UNIT;
        int workers = chunkMode ? 1 : Math.max(1, Math.min(16, cfg.parallelLines));
        String modeNote = chunkMode ? ("分块 " + chunkMb + " MB/块") : ("多线程 " + workers + " 线");

        if (!m.ranges) {
            say(cb, 0, m.total, "服务器不支持分段，改为整包顺序下载（不支持断点续传）");
            return plain(url, abs, m.total, cb, modeNote);
        }

        Path state = abs.resolveSibling(abs.getFileName().toString() + ".state");
        int nChunks = (int) ((m.total + chunk - 1) / chunk);

        Set<Integer> done = new LinkedHashSet<>();
        boolean resume = false;
        String stTotal = "", stEtag = "", stChunk = "";
        if (Files.isRegularFile(abs) && Files.isRegularFile(state)) {
            for (String line : Files.readAllLines(state, StandardCharsets.UTF_8)) {
                line = line.trim();
                if (line.startsWith("total ")) stTotal = line.substring(6).trim();
                else if (line.startsWith("etag ")) stEtag = line.substring(5).trim();
                else if (line.startsWith("chunk ")) stChunk = line.substring(6).trim();
                else if (line.startsWith("d ")) {
                    try { done.add(Integer.parseInt(line.substring(2).trim())); } catch (Exception ignored) { }
                }
            }
            resume = stTotal.equals(String.valueOf(m.total))
                    && stEtag.equals(m.etag)
                    && stChunk.equals(String.valueOf(chunk));
        }
        if (!resume) {
            done.clear();
            Files.deleteIfExists(abs);
            Files.deleteIfExists(state);
        }

        long already = 0;
        for (int i : done) {
            long s = (long) i * chunk;
            already += Math.min(chunk, m.total - s);
        }
        if (resume && already > 0) {
            say(cb, already, m.total, "断点续传：已完成 " + pct(already, m.total) + "%，接着下（" + modeNote + "）");
        } else {
            say(cb, 0, m.total, "开始下载 " + human(m.total) + "（" + modeNote + "）");
        }

        try (RandomAccessFile raf = new RandomAccessFile(abs.toFile(), "rw")) {
            if (raf.length() != m.total) raf.setLength(m.total);
            writeState(state, m, chunk, done);

            ConcurrentLinkedQueue<Integer> queue = new ConcurrentLinkedQueue<>();
            for (int i = 0; i < nChunks; i++) if (!done.contains(i)) queue.add(i);

            AtomicLong progress = new AtomicLong(already);
            AtomicLong lastSay = new AtomicLong(0);
            List<Thread> pool = new ArrayList<>();
            final Object ioLock = new Object();
            final IOException[] fatal = new IOException[1];

            for (int w = 0; w < workers; w++) {
                Thread t = new Thread(() -> {
                    while (!cancelled && fatal[0] == null) {
                        Integer idx = queue.poll();
                        if (idx == null) return;
                        long start = (long) idx * chunk;
                        long end = Math.min(m.total, start + chunk) - 1;
                        byte[] data;
                        try {
                            data = getRange(url, start, end, 4);
                        } catch (IOException e) {
                            fatal[0] = e;
                            return;
                        }
                        try {
                            synchronized (ioLock) {
                                raf.seek(start);
                                raf.write(data);
                            }
                        } catch (IOException e) {
                            fatal[0] = e;
                            return;
                        }
                        synchronized (done) {
                            done.add(idx);
                        }
                        try {
                            writeState(state, m, chunk, done);
                        } catch (IOException ignored) {
                        }
                        long p = progress.addAndGet(data.length);
                        long now = System.currentTimeMillis();
                        if (now - lastSay.get() > 400) {
                            lastSay.set(now);
                            say(cb, p, m.total, null);
                        }
                    }
                }, "dl-" + w);
                t.setDaemon(true);
                pool.add(t);
                t.start();
            }
            for (Thread t : pool) {
                try { t.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
            if (fatal[0] != null) throw fatal[0];
            if (cancelled) {
                throw new CancelledException("下载已取消，进度已保留（" + pct(progress.get(), m.total) + "%）");
            }
            say(cb, m.total, m.total, "下载完成");
        }

        Files.deleteIfExists(state);
        return m.total;
    }

    /** 服务器不支持 Range 时的退路：整包顺序下，没法续传 */
    private long plain(String url, Path dest, long total, Progress cb, String note) throws IOException {
        Path tmp = dest.resolveSibling(dest.getFileName().toString() + ".tmp");
        Files.deleteIfExists(tmp);
        HttpURLConnection c = null;
        long done = 0;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "OpenCraftLauncher-Downloader/1.0");
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream();
                 java.io.OutputStream out = Files.newOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int n;
                long last = 0;
                while ((n = in.read(buf)) > 0) {
                    if (cancelled) throw new CancelledException("下载已取消");
                    out.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (now - last > 400) {
                        last = now;
                        say(cb, done, total, null);
                    }
                }
            }
        } finally {
            if (c != null) c.disconnect();
        }
        Files.move(tmp, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        say(cb, done, total, "下载完成（" + note + "）");
        return done;
    }

    /** 取一段字节；失败按次数退避重试 */
    private byte[] getRange(String url, long start, long end, int attempts) throws IOException {
        IOException last = null;
        for (int i = 0; i < attempts; i++) {
            if (cancelled) throw new CancelledException("下载已取消");
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "OpenCraftLauncher-Downloader/1.0");
                c.setRequestProperty("Range", "bytes=" + start + "-" + end);
                c.setRequestProperty("Cache-Control", "no-cache");
                int code = c.getResponseCode();
                if (code == 416) {
                    // 服务器认为越界：文件可能变小了
                    throw new IOException("HTTP 416，服务器上的文件变化了");
                }
                if (code != 206 && code != 200) throw new IOException("HTTP " + code);
                long want = end - start + 1;
                ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.min(want, 8 * UNIT));
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancelled) throw new CancelledException("下载已取消");
                        bos.write(buf, 0, n);
                        if (bos.size() >= want) break;
                    }
                }
                byte[] out = bos.toByteArray();
                if (out.length == 0) throw new IOException("响应为空");
                return out;
            } catch (CancelledException ce) {
                throw ce;
            } catch (IOException e) {
                last = e;
                try { Thread.sleep(300L * (i + 1)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            } finally {
                if (c != null) c.disconnect();
            }
        }
        throw last == null ? new IOException("下载失败") : last;
    }

    private void writeState(Path state, Meta m, int chunk, Set<Integer> done) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("v1\n");
        sb.append("total ").append(m.total).append('\n');
        sb.append("etag ").append(m.etag).append('\n');
        sb.append("chunk ").append(chunk).append('\n');
        synchronized (done) {
            for (int i : done) sb.append("d ").append(i).append('\n');
        }
        Path tmp = state.resolveSibling(state.getFileName().toString() + ".tmp");
        Files.write(tmp, sb.toString().getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(tmp, state, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Files.write(state, sb.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String stripQuery(String url) {
        int q = url.indexOf('?');
        return q > 0 ? url.substring(0, q) : url;
    }

    private static void say(Progress cb, long done, long total, String note) {
        if (cb == null) return;
        if (note == null) note = "";
        cb.update(done, total, note);
    }

    public static String pct(long done, long total) {
        if (total <= 0) return "?";
        return String.valueOf(Math.min(100, done * 100 / total));
    }

    public static String human(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < UNIT) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * UNIT) return String.format("%.1f MB", bytes / (double) UNIT);
        return String.format("%.2f GB", bytes / (1024.0 * UNIT));
    }
}
