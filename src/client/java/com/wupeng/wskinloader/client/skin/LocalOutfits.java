package com.wupeng.wskinloader.client.skin;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import com.wupeng.wskinloader.client.mixin.PlayerSkinProviderAccessor;
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerModelType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

public final class LocalOutfits {
    public record Preview(UUID id, ClientAsset.Texture skin, ClientAsset.Texture cape, PlayerModelType model) {
        public void close() {
            SafeTextureDownloader.release(id);
        }
    }

    private LocalOutfits() {}

    private static Path root() {
        return FabricLoader.getInstance().getConfigDir().resolve("wskinloader/outfits");
    }

    public static String identifier(String name) {
        if (name == null || !name.matches("[a-zA-Z0-9_-]{1,32}")) return null;
        return name.toLowerCase(Locale.ROOT);
    }

    static Path image(String name, boolean skin) {
        String id = identifier(name);
        if (id == null) return null;
        Path directory = root().resolve(id);
        if (Files.isSymbolicLink(root()) || Files.isSymbolicLink(directory)) return null;
        return directory.resolve(skin ? "skin.png" : "cape.png");
    }

    public static boolean hasImage(String name, boolean skin) {
        Path path = image(name, skin);
        return path != null && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
    }

    public static void importImage(String name, String filename, boolean skin) throws IOException {
        Path destination = image(name, skin);
        if (destination == null) throw new IOException("Invalid outfit name");
        if (filename.length() >= 2 && filename.charAt(0) == '"' && filename.charAt(filename.length() - 1) == '"') {
            filename = filename.substring(1, filename.length() - 1);
        }
        Path source = Path.of(filename);
        if (!source.isAbsolute()) source = FabricLoader.getInstance().getGameDir().resolve(source);
        if (!Files.isRegularFile(source)) throw new IOException("File not found");
        SafeTextureDownloader.importPng(source, destination, skin);
    }

    public static List<String> list() throws IOException {
        if (!Files.isDirectory(root(), LinkOption.NOFOLLOW_LINKS)) return List.of();
        try (var directories = Files.list(root())) {
            return directories.map(path -> path.getFileName().toString())
                    .filter(name -> hasImage(name, true) || hasImage(name, false))
                    .sorted().toList();
        }
    }

    public static CompletableFuture<Preview> preview(String name, BooleanSupplier active) {
        var accessor = (PlayerSkinProviderAccessor) (Object) Minecraft.getInstance().getSkinManager();
        var downloader = accessor.getDownloader();
        UUID id = UUID.randomUUID();
        return SafeTextureDownloader.loadLocal(downloader, SkinLoader.textureId(id, 0, true), image(name, true), true, active)
                .thenCompose(body -> SafeTextureDownloader.loadLocal(downloader, SkinLoader.textureId(id, 0, false),
                        image(name, false), false, active).thenApply(cape -> {
                    if (!active.getAsBoolean() || body == null && cape == null) return null;
                    if (body != null) SafeTextureDownloader.accept(body.asset());
                    if (cape != null) SafeTextureDownloader.accept(cape.asset());
                    return new Preview(id, body == null ? null : body.asset(), cape == null ? null : cape.asset(),
                            body == null ? null : body.model());
                })).whenComplete((preview, error) -> {
                    if (preview == null) SafeTextureDownloader.release(id);
                });
    }
}
