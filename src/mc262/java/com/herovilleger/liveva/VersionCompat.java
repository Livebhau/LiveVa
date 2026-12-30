package com.herovilleger.liveva;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Util;

import java.io.File;

/**
 * Direct, reflection-free version adapter for Minecraft 26.2.
 */
public final class VersionCompat {

    private VersionCompat() {}

    public static void openFolder(File folder) {
        Util.getPlatform().openFile(folder);
    }

    public static void openUrl(String url) {
        try {
            Util.getPlatform().openUri(java.net.URI.create(url));
        } catch (Throwable ignored) {}
    }

    public static void submitModel(
            SubmitNodeCollector collector,
            Model<AvatarRenderState> model,
            AvatarRenderState state,
            PoseStack poseStack,
            RenderType renderType,
            int light,
            int overlay,
            int tintColor,
            int outlineColor) {
        collector.submitModel(model, state, poseStack, renderType, light, overlay, tintColor, null, outlineColor, null);
    }

    public static void setTextInputActive(Minecraft mc, Object owner, boolean active) {
        // MC 26.2 (GLFW) delivers charTyped events without TextInputManager
    }

    public static void stopTextInput(Minecraft mc, Object owner) {
    }
}
