package com.herovilleger.liveva;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Offline public stub for update checking (external HTTP requests omitted in public source).
 */
public final class ModrinthUpdateChecker {

    public static volatile boolean checkUpdatesEnabled = true;

    private ModrinthUpdateChecker() {}

    public static void checkOnJoinAsync() {
        // Offline in public source export
    }

    public static void checkManualAsync() {
        String currentVer = FabricLoader.getInstance()
                .getModContainer("liveva")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("26.0.5");
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(() -> {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.literal(
                            "§a[LiveVA] Local build §fv" + currentVer + "§a (network update check disabled in public source)."));
                }
            });
        }
    }
}
