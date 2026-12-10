package com.herovilleger.liveva.cosmetics;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

public class HaloModel extends EntityModel<AvatarRenderState> {

    private static final int[][] HALO_PIXELS = {
            {-2, -6}, {1, 5}, {0, 5}, {-1, 5}, {-2, 5}, {-2, 4}, {-3, 4}, {-4, 4},
            {-4, 3}, {-5, 3}, {-5, 2}, {-5, 1}, {-6, 1}, {-6, -2}, {-6, -1},
            {1, 4}, {2, 4}, {3, 4}, {3, 3}, {4, 3}, {4, 2}, {4, 1}, {5, 1},
            {5, 0}, {5, -1}, {5, -2}, {-6, 0}, {-5, -2}, {-5, -3}, {-5, -4},
            {-4, -4}, {-4, -5}, {-3, -5}, {-2, -5}, {4, -2}, {4, -3}, {4, -4},
            {3, -4}, {3, -5}, {2, -5}, {1, -5}, {1, -6}, {0, -6}, {-1, -6}
    };

    public HaloModel(ModelPart root) {
        super(root);
    }

    public static HaloModel create() {
        MeshDefinition mesh = new MeshDefinition();
        CubeListBuilder builder = CubeListBuilder.create();
        for (int[] px : HALO_PIXELS) {
            builder.addBox((float) px[0], 0f, (float) px[1], 1f, 1f, 1f);
        }
        mesh.getRoot().addOrReplaceChild("halo", builder, PartPose.ZERO);
        return new HaloModel(LayerDefinition.create(mesh, 16, 16).bakeRoot());
    }
}
