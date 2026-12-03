package com.wupeng.wskinloader.client.skin;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;

final class DiskTextureCache {
    static final long MAX_BYTES = 128L * 1024 * 1024;
    static final long MAX_AGE_MS = Duration.ofHours(6).toMillis();
    private static final long ACCESS_INTERVAL_MS = Duration.ofMinutes(30).toMillis();
    private static final long SWEEP_INTERVAL_MS = Duration.ofMinutes(2).toMillis();
    private static long nextSweep;
    private static long bytes;

    private DiskTextureCache() {}

    static Path root() {
        return FabricLoader.getInstance().getGameDir().resolve("cache/wskinloader");
    }

    static long freshUntil(Path path) throws IOException {
        return Math.min(Files.getLastModifiedTime(path).toMillis(), System.currentTimeMillis()) + MAX_AGE_MS;
    }

    static void touch(Path path) {
        try {
            var view = Files.getFileAttributeView(path, BasicFileAttributeView.class);
            long now = System.currentTimeMillis();
            if (view.readAttributes().lastAccessTime().toMillis() < now - ACCESS_INTERVAL_MS) {
                view.setTimes(null, FileTime.fromMillis(now), null);
            }
        } catch (IOException ignored) {
            // Cache hits remain usable on file systems that cannot update access times.
        }
    }

    static synchronized void maintain(Path active, long addedBytes) {
        bytes += addedBytes;
        long now = System.currentTimeMillis();
        if (now < nextSweep && bytes <= MAX_BYTES) return;
        nextSweep = now + SWEEP_INTERVAL_MS;

        var entries = new ArrayList<Entry>();
        try {
            for (String kind : new String[] {"skins", "capes"}) {
                Path directory = root().resolve(kind);
                if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) continue;
                try (var files = Files.find(directory, 2, (path, attrs) -> attrs.isRegularFile()
                        && path.getFileName().toString().matches("[a-f0-9]{40}|[a-f0-9]{64}"))) {
                    for (Path path : (Iterable<Path>) files::iterator) {
                        try {
                            var attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                            entries.add(new Entry(path, attrs.size(), attrs.lastAccessTime().toMillis()));
                        } catch (java.nio.file.NoSuchFileException ignored) {
                            // An explicit cache refresh can remove a file during the scan.
                        }
                    }
                }
            }
            bytes = entries.stream().mapToLong(Entry::size).sum();
            entries.sort(Comparator.comparingLong(Entry::lastAccess));
            for (Entry entry : entries) {
                if (bytes <= MAX_BYTES) break;
                if (!entry.path.equals(active) && Files.deleteIfExists(entry.path)) bytes -= entry.size;
            }
        } catch (IOException | java.io.UncheckedIOException e) {
            LoggerFactory.getLogger("wskinloader").debug("Unable to prune texture cache", e);
        }
    }

    private record Entry(Path path, long size, long lastAccess) {}
}
