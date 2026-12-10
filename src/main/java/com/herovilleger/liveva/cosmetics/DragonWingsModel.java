package com.herovilleger.liveva.cosmetics;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

public class DragonWingsModel extends EntityModel<AvatarRenderState> {

    private final ModelPart rightWing;
    private final ModelPart leftWing;
    private final ModelPart rightTip;
    private final ModelPart leftTip;

    public DragonWingsModel(ModelPart root) {
        super(root);
        this.rightWing = root.getChild("right_wing");
        this.leftWing = root.getChild("left_wing");
        this.rightTip = this.rightWing.getChild("tip");
        this.leftTip = this.leftWing.getChild("tip");
    }

    @Override
    public void setupAnim(AvatarRenderState state) {
        super.setupAnim(state);
        float phase = (state.ageInTicks % 30f) / 30f * ((float) Math.PI * 2f);
        float degToRad = (float) Math.PI / 180f;

        rightWing.xRot = -80f * degToRad - (float) Math.cos(phase) * 0.2f;
        rightWing.yRot = 20f * degToRad + (float) Math.sin(phase) * 0.4f;
        rightWing.zRot = 20f * degToRad;
        rightTip.zRot = -((float) Math.sin(phase + 2f) + 0.5f) * 0.75f;

        leftWing.xRot = rightWing.xRot;
        leftWing.yRot = -rightWing.yRot;
        leftWing.zRot = -rightWing.zRot;
        leftTip.zRot = -rightTip.zRot;
    }

    public static DragonWingsModel create() {
        MeshDefinition mesh = new MeshDefinition();
        boolean[] sides = {false, true};
        for (boolean isLeft : sides) {
            float boxX = isLeft ? 0f : -56f;
            PartDefinition wing = mesh.getRoot().addOrReplaceChild(
                    isLeft ? "left_wing" : "right_wing",
                    CubeListBuilder.create().mirror(isLeft)
                            .texOffs(112, 88).addBox(boxX, -4f, -4f, 56f, 8f, 8f)
                            .texOffs(-56, 88).addBox(boxX, 0f, 2f, 56f, 0f, 56f),
                    PartPose.offset(isLeft ? 12f : -12f, 5f, 2f)
            );
            wing.addOrReplaceChild(
                    "tip",
                    CubeListBuilder.create().mirror(isLeft)
                            .texOffs(112, 136).addBox(boxX, -2f, -2f, 56f, 4f, 4f)
                            .texOffs(-56, 144).addBox(boxX, 0f, 2f, 56f, 0f, 56f),
                    PartPose.offset(isLeft ? 56f : -56f, 0f, 0f)
            );
        }
        return new DragonWingsModel(LayerDefinition.create(mesh, 256, 256).bakeRoot());
    }
}
