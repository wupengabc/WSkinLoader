package com.wupeng.wskinloader.client.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.wupeng.wskinloader.client.config.ModConfig;
import com.wupeng.wskinloader.client.config.screen.SkinPreviewScreen;
import com.wupeng.wskinloader.client.skin.LocalOutfits;
import com.wupeng.wskinloader.client.skin.SkinLoader;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

final class OutfitCommand {
    private OutfitCommand() {}

    static LiteralArgumentBuilder<FabricClientCommandSource> create() {
        return ClientCommands.literal("outfit")
                .then(ClientCommands.literal("import").then(importSlot("skin", true)).then(importSlot("cape", false)))
                .then(ClientCommands.literal("list").executes(OutfitCommand::list))
                .then(ClientCommands.literal("use").then(ClientCommands.argument("outfit", StringArgumentType.word())
                        .executes(OutfitCommand::equip)))
                .then(ClientCommands.literal("preview").then(ClientCommands.argument("outfit", StringArgumentType.word())
                        .executes(OutfitCommand::preview)));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> importSlot(String slot, boolean skin) {
        return ClientCommands.literal(slot).then(ClientCommands.argument("outfit", StringArgumentType.word())
                .then(ClientCommands.argument("path", StringArgumentType.greedyString())
                        .executes(context -> importImage(context, skin))));
    }

    private static int importImage(CommandContext<FabricClientCommandSource> context, boolean skin) {
        var source = context.getSource();
        String name = outfitName(context);
        if (name == null) return 0;
        String path = StringArgumentType.getString(context, "path");
        var connection = source.getClient().getConnection();
        CompletableFuture.runAsync(() -> {
            try {
                LocalOutfits.importImage(name, path, skin);
            } catch (IOException | InvalidPathException e) {
                throw new CompletionException(e);
            }
        }).whenCompleteAsync((ignored, error) -> {
            if (source.getClient().getConnection() != connection) return;
            if (error != null) {
                source.sendError(Component.translatable("wskinloader.outfit.import_error"));
                return;
            }
            source.sendFeedback(Component.translatable("wskinloader.outfit.imported", name));
            var player = source.getPlayer();
            if (player == null) return;
            var profile = player.getGameProfile();
            var override = ModConfig.getInstance().getPlayerOverride(profile.name());
            if (override != null && name.equals(skin ? override.skin.localOutfit : override.cape.localOutfit)) {
                SkinLoader.reloadFromCache(profile);
            }
        }, source.getClient());
        return 1;
    }

    private static int list(CommandContext<FabricClientCommandSource> context) {
        var source = context.getSource();
        try {
            var names = LocalOutfits.list();
            source.sendFeedback(names.isEmpty() ? Component.translatable("wskinloader.outfit.empty")
                    : Component.translatable("wskinloader.outfit.list", String.join(", ", names)));
            return names.size();
        } catch (IOException e) {
            source.sendError(Component.translatable("wskinloader.outfit.read_error"));
            return 0;
        }
    }

    private static int equip(CommandContext<FabricClientCommandSource> context) {
        var source = context.getSource();
        String name = outfitName(context);
        if (name == null) return 0;
        var player = source.getPlayer();
        if (player == null) {
            source.sendError(Component.translatable("wskinloader.command.error.no_player"));
            return 0;
        }
        boolean skin = LocalOutfits.hasImage(name, true);
        boolean cape = LocalOutfits.hasImage(name, false);
        if (!skin && !cape) {
            source.sendError(Component.translatable("wskinloader.outfit.not_found", name));
            return 0;
        }
        var profile = player.getGameProfile();
        var override = WSkinCommand.getOrCreateOverride(profile.name());
        override.skin.localOutfit = skin ? name : "";
        override.cape.localOutfit = cape ? name : "";
        ModConfig.getInstance().save();
        SkinLoader.reloadFromCache(profile);
        source.sendFeedback(Component.translatable("wskinloader.outfit.equipped", name));
        return 1;
    }

    private static int preview(CommandContext<FabricClientCommandSource> context) {
        var source = context.getSource();
        String name = outfitName(context);
        if (name == null) return 0;
        var client = source.getClient();
        var connection = client.getConnection();
        LocalOutfits.preview(name, () -> client.getConnection() == connection).whenCompleteAsync((preview, error) -> {
            if (client.getConnection() != connection) {
                if (preview != null) preview.close();
                return;
            }
            if (error != null || preview == null) {
                source.sendError(Component.translatable("wskinloader.outfit.preview_error", name));
            } else {
                client.setScreenAndShow(new SkinPreviewScreen(client.gui.screen(), name, preview));
            }
        }, client);
        return 1;
    }

    private static String outfitName(CommandContext<FabricClientCommandSource> context) {
        String name = LocalOutfits.identifier(StringArgumentType.getString(context, "outfit"));
        if (name == null) context.getSource().sendError(Component.translatable("wskinloader.outfit.invalid_name"));
        return name;
    }
}
