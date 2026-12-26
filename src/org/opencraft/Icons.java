package org.opencraft;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 模组图标加载：后台下载 → 缩放 → 内存缓存 + 磁盘缓存（~/.opencraft/cache/icons）。
 * Modrinth 的图标是 webp，打包时内置了 TwelveMonkeys 解码器，否则 ImageIO 读不出来。
 */
public final class Icons {

    private static final Map<String, ImageIcon> CACHE = new ConcurrentHashMap<>();
    private static final Map<String, List<Consumer<ImageIcon>>> WAITERS = new ConcurrentHashMap<>();
    private static final Set<String> STARTED = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    private Icons() {}

    /** 应用图标（打包时内置在 jar 里，路径 /icons/app256.png）。 */
    public static BufferedImage appIcon(int size) {
        if (APP_ICONS.containsKey(size)) return APP_ICONS.get(size);
        BufferedImage src = appIconSource();
        if (src == null) return null;
        BufferedImage out = scale(src, size);
        APP_ICONS.put(size, out);
        return out;
    }

    /** 任务栏/标题栏用的一整组尺寸。 */
    public static List<java.awt.Image> appIconSet() {
        List<java.awt.Image> out = new ArrayList<>();
        for (int s : new int[]{16, 24, 32, 48, 64, 128, 256}) {
            BufferedImage i = appIcon(s);
            if (i != null) out.add(i);
        }
        return out;
    }

    private static BufferedImage appIconSource() {
        if (APP_SRC != null) return APP_SRC;
        try {
            byte[] raw = readResource("/icons/app256.png");
            if (raw == null) return null;
            APP_SRC = ImageIO.read(new ByteArrayInputStream(raw));
        } catch (Exception ignored) {
        }
        return APP_SRC;
    }

    private static byte[] readResource(String path) {
        try (java.io.InputStream in = Icons.class.getResourceAsStream(path)) {
            if (in == null) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static BufferedImage APP_SRC;
    private static final Map<Integer, BufferedImage> APP_ICONS = new ConcurrentHashMap<>();

    public static ImageIcon cached(String url, int size) {
        return (url == null || url.isEmpty()) ? null : CACHE.get(key(url, size));
    }

    /** 异步取图标；拿不到时回调 null，界面画占位块。 */
    public static void load(String url, int size, Consumer<ImageIcon> cb) {
        if (url == null || url.isEmpty()) {
            cb.accept(null);
            return;
        }
        String k = key(url, size);
        if (FAILED.contains(k)) {
            cb.accept(null);
            return;
        }
        ImageIcon hit = CACHE.get(k);
        if (hit != null) {
            cb.accept(hit);
            return;
        }
        WAITERS.computeIfAbsent(k, x -> Collections.synchronizedList(new ArrayList<>())).add(cb);
        if (STARTED.add(k)) new Thread(() -> fetch(url, size, k)).start();
    }

    private static void fetch(String url, int size, String k) {
        try {
            BufferedImage src = fromDiskCache(k);
            if (src == null) {
                byte[] raw = Http.bytes(url);
                src = ImageIO.read(new ByteArrayInputStream(raw));
                if (src == null) throw new IOException("无法解码图片");
                saveCache(k, src);
            }
            CACHE.put(k, new ImageIcon(scale(src, size)));
        } catch (Exception e) {
            FAILED.add(k);
        } finally {
            List<Consumer<ImageIcon>> list = WAITERS.remove(k);
            ImageIcon ic = CACHE.get(k);
            if (list != null && !list.isEmpty()) {
                for (Consumer<ImageIcon> cb : list) {
                    SwingUtilities.invokeLater(() -> cb.accept(ic));
                }
            }
        }
    }

    private static BufferedImage scale(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        int w = src.getWidth();
        int h = src.getHeight();
        double s = Math.min((double) size / w, (double) size / h);
        int dw = Math.max(1, (int) Math.round(w * s));
        int dh = Math.max(1, (int) Math.round(h * s));
        g.drawImage(src, (size - dw) / 2, (size - dh) / 2, dw, dh, null);
        g.dispose();
        return out;
    }

    private static Path cacheDir() {
        return Paths.get(System.getProperty("user.home"), ".opencraft", "cache", "icons");
    }

    private static String key(String url, int size) {
        return size + "@" + url;
    }

    private static String hash(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static Path diskFile(String key) {
        return cacheDir().resolve(hash(key) + ".png");
    }

    private static BufferedImage fromDiskCache(String key) {
        try {
            Path f = diskFile(key);
            if (Files.exists(f)) return ImageIO.read(f.toFile());
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void saveCache(String key, BufferedImage img) {
        try {
            Files.createDirectories(cacheDir());
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bos);
            Files.write(diskFile(key), bos.toByteArray());
        } catch (Exception ignored) {
        }
    }
}
