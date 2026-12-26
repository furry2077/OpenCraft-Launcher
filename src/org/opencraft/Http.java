package org.opencraft;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** 网络层：统一处理镜像改写、重试、断点跳过。 */
public final class Http {

    public interface Progress {
        void update(long done, long total);
    }

    private Http() {}

    public static String mirror(String url, String source) {
        if (source == null) source = "official";
        if (!"bmclapi".equalsIgnoreCase(source)) return url;
        return url
                .replace("https://launchermeta.mojang.com", "https://bmclapi2.bangbang93.com")
                .replace("https://piston-meta.mojang.com", "https://bmclapi2.bangbang93.com")
                .replace("https://piston-data.mojang.com", "https://bmclapi2.bangbang93.com")
                .replace("https://launcher.mojang.com", "https://bmclapi2.bangbang93.com")
                .replace("https://resources.download.minecraft.net", "https://bmclapi2.bangbang93.com/assets");
    }

    public static String text(String url, String source) throws IOException {
        return new String(bytes(mirror(url, source)), StandardCharsets.UTF_8);
    }

    /** 带自定义请求头（CurseForge 要 x-api-key）。 */
    public static String text(String url, java.util.Map<String, String> headers) throws IOException {
        return new String(bytes(url, headers), StandardCharsets.UTF_8);
    }

    /** POST，非 2xx 也返回响应体，方便调用方读 error / XErr 字段。 */
    public static String post(String url, String body, String contentType,
                              java.util.Map<String, String> headers) throws IOException {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(40000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", contentType);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "OpenCraftLauncher/1.6");
            if (headers != null) {
                for (java.util.Map.Entry<String, String> e : headers.entrySet()) {
                    c.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            byte[] data = (body == null ? "" : body).getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream out = c.getOutputStream()) {
                out.write(data);
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in == null) throw new IOException("HTTP " + code + " for " + url);
            try (InputStream stream = in) {
                return new String(readAll(stream), StandardCharsets.UTF_8);
            }
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public static byte[] bytes(String url) throws IOException {
        return bytes(url, null);
    }

    public static byte[] bytes(String url, java.util.Map<String, String> headers) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            java.net.HttpURLConnection c = null;
            try {
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "OpenCraftLauncher/1.3");
                if (headers != null) {
                    for (java.util.Map.Entry<String, String> e : headers.entrySet()) {
                        c.setRequestProperty(e.getKey(), e.getValue());
                    }
                }
                int code = c.getResponseCode();
                if (code >= 200 && code < 300) {
                    try (InputStream in = c.getInputStream()) {
                        return readAll(in);
                    }
                }
                last = new IOException("HTTP " + code + " for " + url);
            } catch (IOException e) {
                last = e;
            } finally {
                if (c != null) c.disconnect();
            }
            sleep(400L * (attempt + 1));
        }
        throw last == null ? new IOException("download failed: " + url) : last;
    }

    public static void download(String url, Path dest, long expectedSize, Progress p) throws IOException {
        if (Files.exists(dest) && expectedSize > 0 && Files.size(dest) == expectedSize) {
            if (p != null) p.update(expectedSize, expectedSize);
            return;
        }
        Files.createDirectories(dest.getParent());
        byte[] data = bytes(url);
        // 直接写到目标文件：Windows 上 .part 改名经常被杀软短暂占用（AccessDenied），
        // 内存里已经拿到完整字节，直写更稳。
        try (OutputStream out = Files.newOutputStream(dest)) {
            out.write(data);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(dest);
            } catch (IOException ignored) {
            }
            throw e;
        }
        if (p != null) p.update(data.length, data.length);
    }

    /**
     * 流式下载大文件（服务端 jar 这类几十 MB 的）：边下边写盘、边报进度，
     * 不会把整包读进内存。失败重试 3 次。
     */
    public static void downloadStreaming(String url, Path dest, long expectedSize, Progress p) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(60000);
                c.setRequestProperty("User-Agent", "OpenCraftLauncher/1.3");
                c.setRequestProperty("Accept-Encoding", "identity");
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code + " for " + url);
                long total = c.getContentLengthLong();
                if (total <= 0) total = expectedSize;
                Files.createDirectories(dest.getParent());
                long done = 0;
                try (InputStream in = c.getInputStream();
                     OutputStream out = Files.newOutputStream(dest)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (p != null) p.update(done, total);
                    }
                }
                if (total > 0 && done != total) {
                    throw new IOException("下载不完整：" + done + " / " + total + " 字节");
                }
                if (p != null) p.update(done, total > 0 ? total : done);
                return;
            } catch (IOException e) {
                last = e;
                try {
                    Files.deleteIfExists(dest);
                } catch (IOException ignored) {
                }
            } finally {
                if (c != null) c.disconnect();
            }
            sleep(600L * (attempt + 1));
        }
        throw last == null ? new IOException("download failed: " + url) : last;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(8192);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    public static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
