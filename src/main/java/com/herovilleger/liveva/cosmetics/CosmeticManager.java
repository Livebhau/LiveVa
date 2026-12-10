package com.herovilleger.liveva.cosmetics;

import com.google.gson.*;
import com.herovilleger.liveva.LiveModClient;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class CosmeticManager {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path LOCAL_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_cosmetics.json");

    public static final RenderStateDataKey<GameProfile> GAME_PROFILE_KEY =
            RenderStateDataKey.create(() -> "liveva:game_profile");
    public static final RenderStateDataKey<Boolean> SNEAKING_KEY =
            RenderStateDataKey.create(() -> "liveva:sneaking");

    public static final String[] HALO_COLOR_NAMES = {"Cyan", "Gold", "Red", "Emerald", "Purple", "Pink", "White"};
    public static final int[] HALO_COLOR_VALUES = {
            0xFF00E5FF, 0xFFFFD700, 0xFFFF5252, 0xFF00E676, 0xFFE040FB, 0xFFFF4081, 0xFFFFFFFF
    };
    public static final String[] BADGE_PRESETS = {"", "&b[LiveVA]", "&6★ VIP", "&d⚡ PRO", "&c❤"};
    public static final String[] NAME_COLOR_NAMES = {"Off", "Ocean", "Fire", "Neon", "Gold", "Mint", "Rainbow"};
    public static final String[] NAME_COLOR_VALUES = {
            "", "#00E5FF:#3B82F6", "#FF5252:#FFAB00", "#E040FB:#FF4081", "#FFD700:#FFF176", "#00E676:#00BFA5", "rainbow"
    };
    public static final int[] NAME_COLOR_SWATCH = {
            0xFF475569, 0xFF00E5FF, 0xFFFF6D00, 0xFFE040FB, 0xFFFFD700, 0xFF00E676, 0xFFFF4081
    };

    // Global feature flags (persisted in liveva_config.txt)
    public static boolean cosmeticsEnabled = true;
    public static boolean renderSizes = true;
    public static boolean renderHalos = true;
    public static boolean renderWings = true;
    public static boolean renderBadges = true;
    public static boolean renderCustomNames = true;
    public static boolean showOwnNameTag = true;
    public static boolean hideAllHypixelRanks = false;
    public static boolean notifyChanges = true;

    public static volatile CosmeticData selfCosmetics = new CosmeticData();
    public static volatile String lastSyncStatus = "Local";
    private static final Map<UUID, CosmeticData> REMOTE_REGISTRY = new ConcurrentHashMap<>();
    private static volatile long lastServerVersion = -1L;
    private static volatile boolean initialized = false;

    public static void init(ScheduledExecutorService scheduler) {
        if (initialized) return;
        initialized = true;
        loadLocal();
        // Sync quickly (2s after start), then lightweight ?v= poll every 12 seconds
        scheduler.scheduleAtFixedRate(() -> fetchAllAsync(false), 2, 12, TimeUnit.SECONDS);
    }

    public static CosmeticData getFor(UUID uuid) {
        if (uuid == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && uuid.equals(mc.player.getUUID())) {
            return selfCosmetics;
        }
        return REMOTE_REGISTRY.get(uuid);
    }

    public static void extractRenderStateHook(Avatar avatar, AvatarRenderState state) {
        if (!cosmeticsEnabled) return;
        if (avatar instanceof AbstractClientPlayer player) {
            state.setData(GAME_PROFILE_KEY, player.getGameProfile());
            state.setData(SNEAKING_KEY, player.isCrouching());
        }
    }

    public static void scaleHook(AvatarRenderState state, PoseStack poseStack) {
        if (!cosmeticsEnabled) return;
        GameProfile profile = state.getData(GAME_PROFILE_KEY);
        if (profile == null) return;
        CosmeticData data = getFor(profile.id());
        if (data == null) return;

        if (renderSizes && data.hasCustomSize()) {
            if (data.sizeY < 0f) {
                poseStack.translate(0f, data.sizeY * 2f, 0f);
            }
            poseStack.scale(data.sizeX, data.sizeY, data.sizeZ);
        }

        if (state.nameTagAttachment != null) {
            float scaleY = (renderSizes && data.hasCustomSize()) ? Math.abs(data.sizeY) : 1.0f;
            float offset = (renderHalos && data.showHalo) ? 0.15f : 0.0f;
            Vec3 pos = state.nameTagAttachment;
            state.nameTagAttachment = new Vec3(pos.x, (pos.y + 0.15) * scaleY + offset, pos.z);
        }
    }

    public static Component decorateNameTag(Component original, UUID uuid) {
        if (!cosmeticsEnabled || !renderBadges || original == null) return original;
        CosmeticData data = getFor(uuid);
        if (data == null || data.badgeText == null || data.badgeText.isEmpty()) return original;
        Component badge = Component.literal(data.badgeText.replace("&", "§") + " ")
                .withStyle(s -> s.withInsertion("liveva_badge"));
        return Component.empty().append(badge).append(Component.literal("§r")).append(original);
    }

    public static boolean shouldShowOwnNameTag(Avatar entity) {
        if (!cosmeticsEnabled || !showOwnNameTag || entity == null) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null
                && entity == mc.player
                && !mc.player.isInvisible()
                && !mc.options.getCameraType().isFirstPerson()
                && mc.gui.screen() == null;
    }

    public static String resolveSelfIgn() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            return mc.player.getName().getString();
        }
        try {
            if (mc.getUser() != null && mc.getUser().getName() != null && !mc.getUser().getName().isEmpty()) {
                return mc.getUser().getName();
            }
        } catch (Exception ignored) {}
        return selfCosmetics.ign != null ? selfCosmetics.ign : "";
    }

    public static Component buildStyledNamePreview(CosmeticData data) {
        String baseIgn = (data.ign != null && !data.ign.isEmpty()) ? data.ign : resolveSelfIgn();
        if (baseIgn.isEmpty()) baseIgn = "Player";
        String displayText = (data.customName != null && !data.customName.isEmpty()) ? data.customName : baseIgn;
        return TextReplacer.buildNameComponent(displayText, data.nameColor, data.nameBold, data.nameItalic);
    }

    public static synchronized void rebuildTextReplacer() {
        String selfIgn = resolveSelfIgn();
        if (!selfIgn.isEmpty()) {
            selfCosmetics.ign = selfIgn;
        }
        Map<String, CosmeticData> byIgn = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (CosmeticData remote : REMOTE_REGISTRY.values()) {
            if (remote != null && remote.ign != null && !remote.ign.isEmpty()) {
                CosmeticData safeRemote = remote.copy();
                safeRemote.customName = ""; // customName is strictly self-only
                byIgn.put(safeRemote.ign, safeRemote);
            }
        }
        if (selfCosmetics.ign != null && !selfCosmetics.ign.isEmpty()) {
            byIgn.put(selfCosmetics.ign, selfCosmetics);
        }
        TextReplacer.rebuild(byIgn.values());
    }

    public static void saveLocalOnly() {
        String selfIgn = resolveSelfIgn();
        if (!selfIgn.isEmpty()) selfCosmetics.ign = selfIgn;
        selfCosmetics.clampSafe();
        selfCosmetics.updatedAt = System.currentTimeMillis();
        rebuildTextReplacer();
        CompletableFuture.runAsync(() -> {
            try {
                Files.writeString(LOCAL_FILE, GSON.toJson(selfCosmetics), StandardCharsets.UTF_8);
            } catch (Exception ignored) {}
        });
    }

    public static CompletableFuture<Boolean> saveAndSyncSelf() {
        String selfIgnEarly = resolveSelfIgn();
        if (!selfIgnEarly.isEmpty()) selfCosmetics.ign = selfIgnEarly;
        selfCosmetics.clampSafe();
        selfCosmetics.updatedAt = System.currentTimeMillis();
        rebuildTextReplacer();
        lastSyncStatus = "Saving...";

        return CompletableFuture.supplyAsync(() -> {
            try {
                Files.writeString(LOCAL_FILE, GSON.toJson(selfCosmetics), StandardCharsets.UTF_8);
                lastSyncStatus = "Saved Local";
                return true;
            } catch (Exception ignored) {}
            lastSyncStatus = "Local";
            return false;
        });
    }

    public static void loadLocal() {
        try {
            if (Files.exists(LOCAL_FILE)) {
                CosmeticData loaded = GSON.fromJson(Files.readString(LOCAL_FILE, StandardCharsets.UTF_8), CosmeticData.class);
                if (loaded != null) {
                    loaded.clampSafe();
                    selfCosmetics = loaded;
                }
            }
        } catch (Exception ignored) {}
        rebuildTextReplacer();
    }

    public static CompletableFuture<Integer> fetchAllAsync(boolean forceFull) {
        // Remote cosmetics backend endpoints are omitted in the public source release.
        return CompletableFuture.completedFuture(0);
    }

    public static void fetchRecentChangesAsync(Minecraft mc) {
        if (mc != null) {
            mc.execute(() -> {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.literal("§7[LiveVA] Remote cosmetic sync backend is disabled in this public source build."));
                }
            });
        }
    }

    private static String formatAgo(long seconds) {
        if (seconds < 60) return seconds + "s ago";
        if (seconds < 3600) return (seconds / 60) + "m ago";
        return (seconds / 3600) + "h ago";
    }

    private static boolean isPlayerInTab(Minecraft mc, UUID uuid, String ign) {
        if (mc == null || mc.getConnection() == null) return false;
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            GameProfile gp = info.getProfile();
            if (gp == null) continue;
            if (uuid.equals(gp.id())) return true;
            if (ign != null && !ign.isEmpty() && gp.name() != null && gp.name().equalsIgnoreCase(ign)) return true;
        }
        return false;
    }

    public static int parseColorInput(String raw) {
        if (raw == null) return -1;
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < HALO_COLOR_NAMES.length; i++) {
            if (HALO_COLOR_NAMES[i].toLowerCase(Locale.ROOT).equals(lower)) {
                return HALO_COLOR_VALUES[i];
            }
        }
        if ("green".equals(lower)) return 0xFF00E676;
        if ("blue".equals(lower) || "aqua".equals(lower)) return 0xFF00E5FF;
        if ("yellow".equals(lower)) return 0xFFFFEB3B;
        if ("magenta".equals(lower)) return 0xFFD94FA8;
        String hex = lower.startsWith("#") ? lower.substring(1) : lower;
        if (hex.matches("[0-9a-f]{6}")) {
            return (int) (0xFF000000L | Long.parseLong(hex, 16));
        }
        return -1;
    }

    private static String getBackendHost() {
        return "";
    }
}
