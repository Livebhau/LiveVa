package com.herovilleger.liveva.mixin;

import com.herovilleger.liveva.cosmetics.CosmeticManager;
import com.herovilleger.liveva.cosmetics.DragonWingsLayer;
import com.herovilleger.liveva.cosmetics.HaloLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AvatarRenderer.class)
public class MixinAvatarRenderer {

    @SuppressWarnings("unchecked")
    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;Z)V", at = @At("TAIL"))
    private void addLiveVaCosmeticLayers(EntityRendererProvider.Context context, boolean slimSteve, CallbackInfo ci) {
        var accessor = (LivingEntityRendererAccessor<AvatarRenderState, PlayerModel>) (Object) this;
        var parent = (RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) this;

        accessor.liveva$addLayer(new HaloLayer(parent));
        accessor.liveva$addLayer(new DragonWingsLayer(parent));
    }

    @Inject(method = "scale(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("HEAD"))
    private void applyLiveVaScale(AvatarRenderState state, PoseStack poseStack, CallbackInfo ci) {
        CosmeticManager.scaleHook(state, poseStack);
    }

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/Avatar;D)Z", at = @At("HEAD"), cancellable = true)
    private void showOwnLiveVaNameTag(Avatar entity, double distanceToCameraSq, CallbackInfoReturnable<Boolean> cir) {
        if (CosmeticManager.shouldShowOwnNameTag(entity)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("HEAD"))
    private void extractLiveVaState(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        CosmeticManager.extractRenderStateHook(entity, state);
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void decorateLiveVaNameTag(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        if (entity instanceof AbstractClientPlayer && state.nameTag != null) {
            state.nameTag = CosmeticManager.decorateNameTag(state.nameTag, entity.getUUID());
        }
    }
}
