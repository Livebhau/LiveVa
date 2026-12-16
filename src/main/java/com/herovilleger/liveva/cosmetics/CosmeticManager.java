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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class CosmeticManager {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path LOCAL_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_cosmetics.json");
    private static final Path LOCAL_NICKS_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_local_nicks.json");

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

    public static volatile CosmeticData selfCosmetics = new CosmeticData();
    public static volatile String lastSyncStatus = "Local";
    private static final Map<UUID, CosmeticData> REMOTE_REGISTRY = new ConcurrentHashMap<>();
    // Strictly client-side nicknames for ANY player (real IGN -> custom alias); never uploaded or shared
    private static final Map<String, String> LOCAL_NICKS = new ConcurrentSkipListMap<>(String.CASE_INSENSITIVE_ORDER);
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
        // Apply client-side local nicknames for any player (strictly visible only to this client)
        for (Map.Entry<String, String> entry : LOCAL_NICKS.entrySet()) {
            String realIgn = entry.getKey();
            String alias = entry.getValue();
            if (realIgn == null || realIgn.isEmpty() || alias == null || alias.isEmpty()) continue;
            CosmeticData existing = byIgn.get(realIgn);
            if (existing != null) {
                CosmeticData merged = existing.copy();
                merged.customName = alias;
                byIgn.put(realIgn, merged);
            } else {
                CosmeticData localOnly = new CosmeticData();
                localOnly.ign = realIgn;
                localOnly.customName = alias;
                byIgn.put(realIgn, localOnly);
            }
        }
        TextReplacer.rebuild(byIgn.values());
    }

    public static String sanitizeLocalNick(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replace('§', '&').replaceAll("[\\r\\n\\t]", "").trim();
        if (cleaned.length() > 48) {
            cleaned = cleaned.substring(0, 48);
        }
        return cleaned;
    }

    /**
     * Sets or removes a strictly client-side nickname for any player IGN.
     * Returns true if set, false if removed/invalid.
     */
    public static boolean setLocalNick(String targetIgn, String rawAlias) {
        if (targetIgn == null) return false;
        String cleanIgn = targetIgn.replaceAll("[\\r\\n\\t\\s]", "").trim();
        if (cleanIgn.isEmpty() || cleanIgn.length() > 32) return false;
        String cleanAlias = sanitizeLocalNick(rawAlias);
        if (cleanAlias.isEmpty()
                || "off".equalsIgnoreCase(cleanAlias)
                || "clear".equalsIgnoreCase(cleanAlias)
                || "reset".equalsIgnoreCase(cleanAlias)
                || "remove".equalsIgnoreCase(cleanAlias)) {
            LOCAL_NICKS.remove(cleanIgn);
            saveLocalNicksAsync();
            rebuildTextReplacer();
            return false;
        }
        // Preserve latest casing of the key while replacing any existing case-insensitive entry
        LOCAL_NICKS.remove(cleanIgn);
        LOCAL_NICKS.put(cleanIgn, cleanAlias);
        saveLocalNicksAsync();
        rebuildTextReplacer();
        return true;
    }

    public static boolean removeLocalNick(String targetIgn) {
        if (targetIgn == null || targetIgn.trim().isEmpty()) return false;
        String removed = LOCAL_NICKS.remove(targetIgn.trim());
        if (removed != null) {
            saveLocalNicksAsync();
            rebuildTextReplacer();
            return true;
        }
        return false;
    }

    public static int clearLocalNicks() {
        int count = LOCAL_NICKS.size();
        if (count > 0) {
            LOCAL_NICKS.clear();
            saveLocalNicksAsync();
            rebuildTextReplacer();
        }
        return count;
    }

    public static Map<String, String> getLocalNicksSnapshot() {
        Map<String, String> copy = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        copy.putAll(LOCAL_NICKS);
        return Collections.unmodifiableMap(copy);
    }

    public static int getLocalNickCount() {
        return LOCAL_NICKS.size();
    }

    public static Component buildLocalNickPreview(String customAlias) {
        String clean = sanitizeLocalNick(customAlias);
        if (clean.isEmpty()) return Component.literal("None");
        return TextReplacer.buildNameComponent(clean, "", false, false);
    }

    private static void saveLocalNicksAsync() {
        Map<String, String> snapshot = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        snapshot.putAll(LOCAL_NICKS);
        CompletableFuture.runAsync(() -> {
            try {
                Files.writeString(LOCAL_NICKS_FILE, GSON.toJson(snapshot), StandardCharsets.UTF_8);
            } catch (Throwable ignored) {}
        });
    }

    private static void loadLocalNicks() {
        try {
            if (Files.exists(LOCAL_NICKS_FILE)) {
                String json = Files.readString(LOCAL_NICKS_FILE, StandardCharsets.UTF_8);
                JsonElement el = JsonParser.parseString(json);
                if (el != null && el.isJsonObject()) {
                    LOCAL_NICKS.clear();
                    for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                        if (e.getKey() == null || e.getValue() == null || !e.getValue().isJsonPrimitive()) continue;
                        String ign = e.getKey().replaceAll("[\\r\\n\\t\\s]", "").trim();
                        String alias = sanitizeLocalNick(e.getValue().getAsString());
                        if (!ign.isEmpty() && ign.length() <= 32 && !alias.isEmpty()) {
                            LOCAL_NICKS.put(ign, alias);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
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
        lastSyncStatus = "Syncing...";

        return CompletableFuture.supplyAsync(() -> {
            try {
                Files.writeString(LOCAL_FILE, GSON.toJson(selfCosmetics), StandardCharsets.UTF_8);
            } catch (Exception ignored) {}

            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                selfCosmetics.ign = mc.player.getName().getString();
                rebuildTextReplacer();
            }
            lastSyncStatus = "Saved Local";
            return true;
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
        loadLocalNicks();
        rebuildTextReplacer();
    }

    public static CompletableFuture<Integer> fetchAllAsync(boolean forceFull) {
        return CompletableFuture.completedFuture(0);
    }

    public static void fetchRecentChangesAsync(Minecraft mc) {
        if (mc != null) {
            mc.execute(() -> {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.literal("§7[LiveVA] Local-only cosmetics mode active."));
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

    /**
     * Fast O(N) in-memory check: returns true if another known LiveVA user is currently in our Tab List.
     */
    public static boolean hasOtherLiveVaUserInTab(Minecraft mc) {
        if (mc == null || mc.getConnection() == null || REMOTE_REGISTRY.isEmpty()) return false;
        UUID myUuid = mc.player != null ? mc.player.getUUID() : null;
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            GameProfile gp = info.getProfile();
            if (gp == null || gp.id() == null) continue;
            if (myUuid != null && myUuid.equals(gp.id())) continue;
            if (REMOTE_REGISTRY.containsKey(gp.id())) return true;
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
