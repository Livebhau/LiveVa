package com.herovilleger.liveva;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Local-only stub for the public source export (external update checks disabled).
 */
public final class ModrinthUpdateChecker {

    public static volatile boolean checkUpdatesEnabled = false;

    private ModrinthUpdateChecker() {}

    public static void checkOnJoinAsync() {
        // Disabled in public offline source build
    }

    public static void checkManualAsync() {
        Minecraft mc = Minecraft.getInstance();
        String currentVer = FabricLoader.getInstance()
                .getModContainer("liveva")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("26.0.6");
        if (mc != null) {
            mc.execute(() -> {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.literal(
                            "§7[LiveVA] Offline/public build (v" + currentVer + ") — remote update check disabled."));
                }
            });
        }
    }
}
