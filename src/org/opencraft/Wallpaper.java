package org.opencraft;

import org.jcodec.api.awt.AWTFrameGrab;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 自定义动态壁纸。
 * <p>
 * 支持：直接选 MP4 / MOV / M4V；静态图片 PNG / JPG / GIF / WebP；
 * 也支持 Wallpaper Engine 下载下来的 .pkg / .zip —— 里面是 zip 容器，自动找出 video.mp4 这类视频。
 * （WE 的 Scene 场景壁纸要 WE 自己的引擎渲染，这里会明确提示不支持，只取视频/图片类。）
 * <p>
 * 解码用 jcodec（纯 Java，不依赖系统解码器），后台线程一帧一帧解，UI 线程只取最新一帧来画。
 */
public final class Wallpaper {

    private Wallpaper() {
    }

    /** 解析出来的壁纸来源。 */
    public static final class Source {
        public Path video;
        public Path image;
        public String label = "";
        public String note = "";
        public boolean sceneOnly;
    }

    public static boolean isVideoFile(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".mp4") || n.endsWith(".m4v") || n.endsWith(".mov");
    }

    public static boolean isImageFile(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
                || n.endsWith(".gif") || n.endsWith(".webp") || n.endsWith(".bmp");
    }

    /**
     * 把用户选的文件（或文件夹 / WE 包）解析成可以直接播放的来源。
     */
    public static Source resolve(Path picked, Path cacheDir) {
        Source s = new Source();
        if (picked == null || !Files.exists(picked)) {
            s.note = "壁纸文件不存在";
            return s;
        }
        String name = picked.getFileName().toString();
        if (Files.isDirectory(picked)) {
            return scanDir(picked, s, name);
        }
        String lower = name.toLowerCase();
        if (isVideoFile(lower)) {
            s.video = picked;
            s.label = name;
            return s;
        }
        if (isImageFile(lower)) {
            s.image = picked;
            s.label = name;
            return s;
        }
        if (lower.endsWith(".webm")) {
            s.note = "WebM（VP9）暂时解不了，请换成 MP4 或直接选壁纸引擎包";
            return s;
        }
        if (lower.endsWith(".pkg") || lower.endsWith(".zip") || lower.endsWith(".pk3")) {
            try {
                Path out = extract(picked, cacheDir);
                Source inner = scanDir(out, s, name);
                inner.label = name + (inner.label.isEmpty() ? "" : " · " + inner.label);
                return inner;
            } catch (Exception e) {
                s.note = "解包失败：" + e.getMessage();
                return s;
            }
        }
        s.note = "不认识的文件类型：" + name;
        return s;
    }

    /** 在目录里找 video.mp4 / 图片；同时识别 WE 的 project.json 说明。 */
    private static Source scanDir(Path dir, Source s, String label) {
        List<Path> videos = new ArrayList<>();
        List<Path> images = new ArrayList<>();
        final boolean[] scene = {false};
        try (java.util.stream.Stream<Path> st = Files.walk(dir, 3)) {
            st.filter(Files::isRegularFile).forEach(p -> {
                String n = p.getFileName().toString().toLowerCase();
                if (isVideoFile(n)) videos.add(p);
                else if (isImageFile(n) && !n.startsWith("preview") && !n.startsWith("thumb")) images.add(p);
                else if (n.equals("scene.pkg") || n.endsWith(".scene")) scene[0] = true;
            });
        } catch (Exception ignored) {
        }
        if (!videos.isEmpty()) {
            // 优先 video.mp4
            Path best = videos.get(0);
            for (Path v : videos) {
                if (v.getFileName().toString().equalsIgnoreCase("video.mp4")) {
                    best = v;
                    break;
                }
            }
            s.video = best;
            s.label = best.getFileName().toString();
            return s;
        }
        if (!images.isEmpty()) {
            s.image = images.get(0);
            s.label = s.image.getFileName().toString();
            return s;
        }
        s.sceneOnly = scene[0];
        s.note = scene[0] ? "这是壁纸引擎的「场景」类壁纸，要 WE 本体才能渲染；请换视频类壁纸" : "包里没找到视频或图片";
        s.label = label;
        return s;
    }

    private static Path extract(Path pkg, Path cacheDir) throws IOException {
        Files.createDirectories(cacheDir);
        String tag = pkg.getFileName().toString().replaceAll("[^A-Za-z0-9._-]", "_")
                + "-" + Integer.toHexString(pkg.toString().hashCode());
        Path out = cacheDir.resolve(tag);
        Path done = out.resolve(".ok");
        if (Files.exists(done)) return out;
        deleteTree(out);
        Files.createDirectories(out);
        try (ZipFile zf = new ZipFile(pkg.toFile())) {
            java.util.Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                String n = e.getName();
                String low = n.toLowerCase();
                // 只要可能有用的：视频 / 图片 / 工程说明
                if (!(isVideoFile(low) || isImageFile(low) || low.endsWith("project.json"))) continue;
                Path target = out.resolve(n);
                try {
                    Files.createDirectories(target.getParent());
                    try (InputStream in = zf.getInputStream(e)) {
                        Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (Exception ignored) {
                }
            }
        }
        Files.write(done, new byte[]{1});
        return out;
    }

    private static void deleteTree(Path p) {
        if (!Files.exists(p)) return;
        try (java.util.stream.Stream<Path> st = Files.walk(p)) {
            st.sorted(Comparator.reverseOrder()).forEach(x -> {
                try {
                    Files.deleteIfExists(x);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    // ---------------- 播放器 ----------------

    /** 视频播放器：后台解码，前台只要最新一帧。 */
    public static final class Player {
        private final Path file;
        private volatile boolean running = true;
        private volatile boolean paused;
        private volatile BufferedImage current;
        private volatile BufferedImage previous;
        private volatile String error;
        private volatile int fpsCap = 30;
        private volatile int speedPct = 100;
        private Thread thread;

        public Player(Path file) {
            this.file = file;
        }

        public void setFpsCap(int v) {
            fpsCap = Math.max(10, Math.min(60, v));
        }

        public void setSpeed(int pct) {
            speedPct = Math.max(25, Math.min(200, pct));
        }

        public void setPaused(boolean p) {
            paused = p;
        }

        public BufferedImage frame() {
            return current;
        }

        public BufferedImage previousFrame() {
            return previous;
        }

        public String error() {
            return error;
        }

        public void close() {
            running = false;
            paused = false;
            if (thread != null) thread.interrupt();
        }

        public void start() {
            thread = new Thread(this::loop, "wallpaper-video");
            thread.setDaemon(true);
            thread.start();
        }

        private void loop() {
            while (running) {
                SeekableByteChannel ch = null;
                try {
                    ch = NIOUtils.readableChannel(file.toFile());
                    AWTFrameGrab grab = AWTFrameGrab.createAWTFrameGrab(ch);
                    double nativeFps = 30;
                    try {
                        org.jcodec.common.model.Size dim = grab.getMediaInfo().getDim();
                        if (dim != null) { /* 尺寸只用于日志 */ }
                    } catch (Exception ignored) {
                    }
                    long next = System.nanoTime();
                    while (running) {
                        if (paused) {
                            sleepQuiet(60);
                            next = System.nanoTime();
                            continue;
                        }
                        BufferedImage raw = grab.getFrame();
                        if (raw == null) break;              // 到头了，重开一遍循环播放
                        BufferedImage shown = raw;
                        if (raw.getWidth() > 1600) shown = scaled(raw, 1600);
                        previous = current;
                        current = shown;

                        double fps = Math.min(60, Math.max(10, fpsCap));
                        double step = 1e9 / (fps * (speedPct / 100.0));
                        next += (long) step;
                        long now = System.nanoTime();
                        if (next < now) next = now;          // 解码跟不上就不排队，直接丢帧
                        long sleepMs = (next - now) / 1_000_000L;
                        if (sleepMs > 0) Thread.sleep(Math.min(sleepMs, 200));
                    }
                } catch (Throwable e) {
                    if (running) {
                        error = friendly(e);
                        try {
                            Thread.sleep(1500);
                        } catch (InterruptedException ignored) {
                        }
                    }
                } finally {
                    try {
                        if (ch != null) ch.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        private static String friendly(Throwable e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            if (e instanceof NoClassDefFoundError) {
                return "缺少视频解码组件（libs 目录里的 jcodec），动态壁纸暂不可用";
            }
            if (m.contains("NotSupported") || m.contains("H265") || m.contains("HEVC")) {
                return "这段视频的编码解不了（可能是 H.265/HEVC），请导出成 H.264 的 MP4";
            }
            return "视频解码失败：" + m;
        }

        private static void sleepQuiet(long ms) {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException ignored) {
            }
        }

        private static BufferedImage scaled(BufferedImage src, int maxW) {
            int w = maxW;
            int h = (int) Math.round(src.getHeight() * (maxW / (double) src.getWidth()));
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_3BYTE_BGR);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, w, h, null);
            g.dispose();
            return out;
        }
    }

    /** 静态图（含 GIF 第一帧）。 */
    public static BufferedImage loadImage(Path p) {
        try {
            BufferedImage img = ImageIO.read(new File(p.toString()));
            if (img == null) return null;
            if (img.getWidth() > 1920) {
                int w = 1920;
                int h = (int) Math.round(img.getHeight() * (1920 / (double) img.getWidth()));
                BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_3BYTE_BGR);
                Graphics2D g = out.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(img, 0, 0, w, h, null);
                g.dispose();
                return out;
            }
            return img;
        } catch (Exception e) {
            return null;
        }
    }
}
