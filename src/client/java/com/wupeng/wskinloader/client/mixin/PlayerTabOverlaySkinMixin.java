package com.wupeng.wskinloader.client.mixin;

import com.wupeng.wskinloader.client.SuppressedHeadState;
import com.wupeng.wskinloader.client.config.ModConfig;
import com.wupeng.wskinloader.client.util.ComponentFaceDetector;
import com.wupeng.wskinloader.client.util.SkinTextureHelper;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Makes the tab list head use the skin resolved by WSkinLoader.
 *
 * <p>{@link PlayerTabOverlay} draws each head from
 * {@code info.getSkin().body().texturePath()}. On offline / third-party servers
 * that skin is the default one, so the head would not match the custom skin that
 * is already shown on the player model. Redirecting the call site feeds the
 * cached skin instead.
 *
 * <p>This is the only redirect on that call site. Duplicate-head suppression is
 * decided here as well, because the draw call immediately follows it in the same
 * per-player loop iteration: see {@link PlayerFaceExtractorMixin}.
 */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlaySkinMixin {

    @Redirect(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/PlayerInfo;getSkin()Lnet/minecraft/world/entity/player/PlayerSkin;"
            )
    )
    private PlayerSkin wskinloader$tabListSkin(PlayerInfo info) {
        PlayerSkin original = info.getSkin();
        ModConfig config = ModConfig.getInstance();

        if (original == null || !config.enableTabListHeads) {
            SuppressedHeadState.clear();
            return original;
        }

        PlayerSkin skin = SkinTextureHelper.apply(info.getProfile(), original);
        boolean duplicate = config.skipDuplicateTabHead
                && ComponentFaceDetector.containsPlayerFace(ComponentFaceDetector.renderableTabName(info));

        // The suppressed texture is the one the head draw will actually use, so
        // it must be resolved after the custom skin is known.
        Identifier headTexture = skin.body().texturePath();
        if (duplicate) {
            SuppressedHeadState.set(headTexture);
        } else {
            SuppressedHeadState.clear();
        }

        return skin;
    }
}
