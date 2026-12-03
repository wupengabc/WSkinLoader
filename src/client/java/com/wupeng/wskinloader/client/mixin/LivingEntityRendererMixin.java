package com.wupeng.wskinloader.client.mixin;

import com.wupeng.wskinloader.client.config.ModConfig;
import com.wupeng.wskinloader.client.skin.PlayerSkinSourceCache;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在玩家名称标签旁显示皮肤来源
 */
@Mixin(EntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends Entity, S extends EntityRenderState> {

    @Inject(
        method = "extractRenderState",
        at = @At("TAIL")
    )
    private void onExtractRenderState(
        T entity,
        S state,
        float partialTicks,
        CallbackInfo ci
    ) {
        // 只处理玩家实体
        if (!(entity instanceof Player player)) {
            return;
        }

        // 检查配置是否启用
        ModConfig config = ModConfig.getInstance();
        if (!config.enableNameTagLabel) {
            return;
        }

        // 检查是否有名称标签
        if (state.nameTag == null) {
            return;
        }

        // 获取皮肤来源
        String source = PlayerSkinSourceCache.getSource(player.getGameProfile().id());
        if (source == null || source.isEmpty()) {
            return;
        }

        // 在名称标签后添加来源信息
        Component originalName = state.nameTag;
        Component sourceText = Component.literal(" [" + source + "]").withColor(0x4677FF); // 蓝色
        state.nameTag = originalName.copy().append(sourceText);
    }
}
