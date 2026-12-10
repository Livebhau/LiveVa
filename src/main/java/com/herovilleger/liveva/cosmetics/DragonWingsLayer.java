package com.herovilleger.liveva.cosmetics;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

public class DragonWingsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    private final DragonWingsModel wingsModel = DragonWingsModel.create();
    private final RenderType renderType = RenderTypes.entityCutout(
            Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon.png"));

    public DragonWingsLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light,
                       AvatarRenderState state, float yRot, float xRot) {
        if (!CosmeticManager.cosmeticsEnabled || !CosmeticManager.renderWings) return;
        if (state.isInvisible || state.isSpectator) return;

        GameProfile profile = state.getData(CosmeticManager.GAME_PROFILE_KEY);
        if (profile == null) return;
        CosmeticData data = CosmeticManager.getFor(profile.id());
        if (data == null || !data.showWings) return;

        float scale = 0.2f * data.wingsScale;

        poseStack.pushPose();
        this.getParentModel().body.translateAndRotate(poseStack);
        poseStack.translate(0f, 0.09f, 0.15f);
        poseStack.scale(scale, scale, scale);
        com.herovilleger.liveva.VersionCompat.submitModel(
                collector,
                wingsModel,
                state,
                poseStack,
                renderType,
                light,
                OverlayTexture.NO_OVERLAY,
                -1,
                state.outlineColor
        );
        poseStack.popPose();
    }
}
