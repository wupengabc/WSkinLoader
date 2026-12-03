package com.wupeng.wskinloader.client.mixin;

import com.wupeng.wskinloader.client.util.SkinTextureHelper;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void wskinloader$applyPlayerSkin(Avatar avatar, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        if (avatar instanceof AbstractClientPlayer player) {
            state.skin = SkinTextureHelper.apply(player, state.skin);
        }
    }
}
