package com.herovilleger.liveva.cosmetics;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;

public class HaloLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    private static Identifier whiteTexture = null;
    private final HaloModel haloModel = HaloModel.create();

    public HaloLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    private static Identifier getWhiteTexture() {
        if (whiteTexture == null) {
            Identifier id = Identifier.fromNamespaceAndPath("liveva", "textures/cosmetics/halo_white.png");
            DynamicTexture texture = new DynamicTexture("liveva_halo", 1, 1, false);
            NativeImage pixels = texture.getPixels();
            if (pixels != null) {
                pixels.setPixel(0, 0, -1);
            }
            texture.upload();
            Minecraft.getInstance().getTextureManager().register(id, texture);
            whiteTexture = id;
        }
        return whiteTexture;
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light,
                       AvatarRenderState state, float yRot, float xRot) {
        if (!CosmeticManager.cosmeticsEnabled || !CosmeticManager.renderHalos) return;
        if (state.isInvisibleToPlayer) return;

        GameProfile profile = state.getData(CosmeticManager.GAME_PROFILE_KEY);
        if (profile == null) return;
        CosmeticData data = CosmeticManager.getFor(profile.id());
        if (data == null || !data.showHalo) return;

        float bob = ((float) Math.sin((System.currentTimeMillis() % 2000L) / 2000.0 * Math.PI * 2.0) + 1.0f) * 0.5f * 0.08f;
        Boolean sneaking = state.getData(CosmeticManager.SNEAKING_KEY);
        float baseY = (sneaking != null && sneaking) ? 0.5f : 0.7f;

        poseStack.pushPose();
        poseStack.translate(0f, -baseY - (bob * 2f), 0f);
        com.herovilleger.liveva.VersionCompat.submitModel(
                collector,
                haloModel,
                state,
                poseStack,
                RenderTypes.entitySolid(getWhiteTexture()),
                LightCoordsUtil.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY,
                data.haloColor,
                0
        );
        poseStack.popPose();
    }
}
