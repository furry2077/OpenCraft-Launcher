package org.opencraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 模组目录管理：启用/禁用靠改名 .disabled，永不删用户文件。 */
public final class ModManager {

    public static final class ModFile {
        public final Path path;
        public final String name;
        public final boolean enabled;
        public final long size;

        ModFile(Path path, boolean enabled, long size) {
            this.path = path;
            this.name = path.getFileName().toString();
            this.enabled = enabled;
            this.size = size;
        }

        @Override
        public String toString() {
            return display();
        }

        public String display() {
            String mb = String.format("%.1f MB", size / 1024.0 / 1024.0);
            return (enabled ? "" : "[已禁用] ") + name + "  ·  " + mb;
        }
    }

    public static List<ModFile> list(Path modsDir) {
        List<ModFile> out = new ArrayList<>();
        if (!Files.isDirectory(modsDir)) return out;
        try (java.util.stream.Stream<Path> s = Files.list(modsDir)) {
            s.filter(Files::isRegularFile).forEach(p -> {
                String n = p.getFileName().toString().toLowerCase();
                if (n.endsWith(".jar")) add(out, p, true);
                else if (n.endsWith(".jar.disabled")) add(out, p, false);
            });
        } catch (IOException ignored) {
        }
        out.sort(Comparator.comparing(m -> m.name.toLowerCase()));
        return out;
    }

    private static void add(List<ModFile> out, Path p, boolean enabled) {
        try {
            out.add(new ModFile(p, enabled, Files.size(p)));
        } catch (IOException ignored) {
        }
    }

    public static ModFile toggle(Path modsDir, ModFile m) throws IOException {
        Path p = m.path;
        String n = p.getFileName().toString();
        Path target;
        if (n.endsWith(".disabled")) {
            target = p.resolveSibling(n.substring(0, n.length() - ".disabled".length()));
        } else {
            target = p.resolveSibling(n + ".disabled");
        }
        Files.move(p, target, StandardCopyOption.REPLACE_EXISTING);
        return new ModFile(target, !m.enabled, Files.size(target));
    }

    public static void delete(ModFile m) throws IOException {
        Files.deleteIfExists(m.path);
    }

    public static Path importJar(Path src, Path modsDir) throws IOException {
        Files.createDirectories(modsDir);
        Path dest = modsDir.resolve(src.getFileName().toString());
        Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
        return dest;
    }
}
