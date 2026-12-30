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
    public static final String[] SHADOW_COLOR_NAMES = {
            "Auto (Default)", "No Shadow", "Pure Black", "Neon Cyan", "Hot Pink",
            "Electric Purple", "Crimson Red", "Ocean Glow", "Cyber Neon", "Fire Glow", "Rainbow"
    };
    public static final String[] SHADOW_COLOR_VALUES = {
            "", "none", "#000000", "#00E5FF", "#FF007F",
            "#A855F7", "#FF1744", "#00E5FF:#3B82F6", "#00E5FF:#FF007F", "#FF1744:#FFAB00", "rainbow"
    };
    public static final String[] AURA_NAMES = {
            "Off", "Orbit Ring", "Flame Halo", "Enchant Crown", "Hearts", "Dragon Portal", "Cherry Petals", "Snowfall"
    };
    public static final String[] AURA_VALUES = {
            "", "orbit", "flame", "enchant", "hearts", "portal", "cherry", "snow"
    };

    // Global feature flags (persisted in liveva_config.txt)
    public static boolean cosmeticsEnabled = true;
    public static boolean renderSizes = true;
    public static boolean renderHalos = true;
    public static boolean renderWings = true;
    public static boolean renderAuras = true;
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
    private static volatile boolean cachedInDungeon = false;
    private static volatile long lastDungeonCheckMs = 0L;
    private static volatile Object lastCheckedLevel = null;

    public static void init(ScheduledExecutorService scheduler) {
        if (initialized) return;
        initialized = true;
        loadLocal();
        // Sync quickly (2s after start), then lightweight ?v= poll every 12 seconds
        scheduler.scheduleAtFixedRate(() -> fetchAllAsync(false), 2, 12, TimeUnit.SECONDS);
    }

    /**
     * Fast 250ms-cached check returning true ONLY inside an active Catacombs / Master Mode Dungeon run
     * (never in Dungeon Hub or regular islands).
     */
    public static boolean isInDungeon() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            cachedInDungeon = false;
            lastCheckedLevel = null;
            return false;
        }
        if (LiveModClient.currentPhase > 0) {
            cachedInDungeon = true;
            lastCheckedLevel = mc.level;
            return true;
        }
        long now = System.currentTimeMillis();
        if (mc.level == lastCheckedLevel && (now - lastDungeonCheckMs) < 250L) {
            return cachedInDungeon;
        }
        lastCheckedLevel = mc.level;
        lastDungeonCheckMs = now;

        boolean detected = false;
        boolean prevSuppress = TextReplacer.suppress;
        TextReplacer.suppress = true;
        try {
            net.minecraft.world.scores.Scoreboard sb = mc.level.getScoreboard();
            if (sb != null) {
                net.minecraft.world.scores.Objective sidebar = sb.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
                if (sidebar != null) {
                    for (net.minecraft.world.scores.PlayerScoreEntry entry : sb.listPlayerScores(sidebar)) {
                        String raw = null;
                        if (entry.display() != null) {
                            raw = entry.display().getString();
                        } else {
                            net.minecraft.world.scores.PlayerTeam team = sb.getPlayersTeam(entry.owner());
                            if (team != null) {
                                raw = team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString();
                            }
                        }
                        if (raw != null && isCatacombsLine(raw)) {
                            detected = true;
                            break;
                        }
                    }
                }
                if (!detected) {
                    for (net.minecraft.world.scores.PlayerTeam team : sb.getPlayerTeams()) {
                        String raw = team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString();
                        if (isCatacombsLine(raw)) {
                            detected = true;
                            break;
                        }
                    }
                }
            }
            if (!detected && mc.getConnection() != null) {
                for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                    if (info.getTabListDisplayName() != null) {
                        String tab = net.minecraft.ChatFormatting.stripFormatting(info.getTabListDisplayName().getString());
                        if (tab != null) {
                            String tl = tab.trim().toLowerCase(Locale.ROOT);
                            if (tl.contains("area: catacombs") || tl.contains("dungeon: catacombs")) {
                                detected = true;
                                break;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            TextReplacer.suppress = prevSuppress;
        }

        cachedInDungeon = detected;
        return detected;
    }

    private static boolean isCatacombsLine(String raw) {
        String clean = net.minecraft.ChatFormatting.stripFormatting(raw);
        if (clean == null || clean.isEmpty()) return false;
        String lower = clean.toLowerCase(Locale.ROOT);
        return lower.contains("the catacombs")
                || lower.contains("catacombs (")
                || lower.contains("time elapsed:")
                || lower.contains("cleared:");
    }

    public static CosmeticData getFor(UUID uuid) {
        if (uuid == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && uuid.equals(mc.player.getUUID())) {
            return selfCosmetics;
        }
        return REMOTE_REGISTRY.get(uuid);
    }

    private static boolean isSelfUuid(UUID uuid) {
        if (uuid == null) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && uuid.equals(mc.player.getUUID());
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

        // Inside Dungeons: keep all other players at normal 1.0x size (only apply custom size/flip to ourselves!)
        boolean allowSize = renderSizes && data.hasCustomSize() && (isSelfUuid(profile.id()) || !isInDungeon());
        if (allowSize) {
            if (data.sizeY < 0f) {
                poseStack.translate(0f, data.sizeY * 2f, 0f);
            }
            poseStack.scale(data.sizeX, data.sizeY, data.sizeZ);
        }

        if (state.nameTagAttachment != null) {
            float scaleY = allowSize ? Math.abs(data.sizeY) : 1.0f;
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
        return TextReplacer.buildNameComponent(displayText, data.nameColor, data.shadowColor, data.nameBold, data.nameItalic);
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
                CosmeticData localNick = new CosmeticData();
                localNick.ign = realIgn;
                localNick.customName = alias;
                byIgn.put(realIgn, localNick);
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
            if (mc.player == null) {
                lastSyncStatus = "Saved Local";
                return false;
            }
            String uuidStr = mc.player.getUUID().toString();
            String ign = mc.player.getName().getString();
            selfCosmetics.ign = ign;
            rebuildTextReplacer();

            // Public build: cosmetics remain saved locally (remote sync stripped)
            lastSyncStatus = "Saved Local";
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
        loadLocalNicks();
        rebuildTextReplacer();
    }

    public static CompletableFuture<Integer> fetchAllAsync(boolean forceFull) {
        // Public build: local-only registry (no remote network sync)
        return CompletableFuture.completedFuture(0);
    }

    public static void fetchRecentChangesAsync(Minecraft mc) {
        if (mc == null) return;
        mc.execute(() -> {
            if (mc.player != null) {
                mc.player.sendSystemMessage(Component.literal("§7[LiveVA] Local-only public build — remote cosmetic logs are disabled."));
            }
        });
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
        if ("black".equals(lower)) return 0xFF000000;
        if ("dark".equals(lower)) return 0xFF111827;
        if ("orange".equals(lower)) return 0xFFFF6D00;
        String hex = lower.startsWith("#") ? lower.substring(1) : lower;
        if (hex.matches("[0-9a-f]{6}")) {
            return (int) (0xFF000000L | Long.parseLong(hex, 16));
        }
        return -1;
    }

    private static int auraTickCounter = 0;

    /**
     * Spawns lightweight client-side 3D particle auras around online LiveVA players (0 FPS impact).
     */
    public static void tickParticleAuras(Minecraft mc) {
        if (!cosmeticsEnabled || !renderAuras || mc == null || mc.level == null || mc.player == null) return;
        auraTickCounter++;
        if ((auraTickCounter & 1) != 0) return; // Run every 2 ticks (~10 Hz) for ultra-clean smooth trails

        double phase = (auraTickCounter * 0.22) % (Math.PI * 2.0);
        boolean isFirstPerson = mc.options.getCameraType().isFirstPerson();

        for (net.minecraft.world.entity.player.Player player : mc.level.players()) {
            if (player == null || player.isInvisible() || player.isSpectator()) continue;
            if (player == mc.player && isFirstPerson) continue; // Never block own first-person crosshair
            if (player.distanceToSqr(mc.player) > 784.0) continue; // > 28 blocks away

            CosmeticData data = getFor(player.getUUID());
            if (data == null || data.auraType == null || data.auraType.isEmpty()) continue;

            double px = player.getX();
            double py = player.getY();
            double pz = player.getZ();
            float scaleY = (renderSizes && data.hasCustomSize() && (isSelfUuid(player.getUUID()) || !isInDungeon()))
                    ? Math.abs(data.sizeY) : 1.0f;

            try {
                switch (data.auraType) {
                    case "orbit" -> {
                        double r = 0.72;
                        double x1 = px + Math.cos(phase) * r;
                        double z1 = pz + Math.sin(phase) * r;
                        double y1 = py + (0.95 + Math.sin(phase * 2.0) * 0.25) * scaleY;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD, x1, y1, z1, 0, 0.01, 0);
                        double x2 = px + Math.cos(phase + Math.PI) * r;
                        double z2 = pz + Math.sin(phase + Math.PI) * r;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, x2, y1, z2, 0, 0.01, 0);
                    }
                    case "flame" -> {
                        double r = 0.65;
                        double x1 = px + Math.cos(phase * 1.4) * r;
                        double z1 = pz + Math.sin(phase * 1.4) * r;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME, x1, py + 0.25 * scaleY, z1, 0, 0.025, 0);
                        double x2 = px + Math.cos(phase * 1.4 + Math.PI) * r;
                        double z2 = pz + Math.sin(phase * 1.4 + Math.PI) * r;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, x2, py + 0.25 * scaleY, z2, 0, 0.025, 0);
                    }
                    case "enchant" -> {
                        double r = 0.58;
                        double x1 = px + Math.cos(phase * 1.2) * r;
                        double z1 = pz + Math.sin(phase * 1.2) * r;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.ENCHANT, x1, py + 1.85 * scaleY, z1, 0, 0.05, 0);
                    }
                    case "hearts" -> {
                        if (auraTickCounter % 4 == 0) {
                            double r = 0.62;
                            double x1 = px + Math.cos(phase) * r;
                            double z1 = pz + Math.sin(phase) * r;
                            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.HEART, x1, py + 1.75 * scaleY, z1, 0, 0.02, 0);
                        }
                    }
                    case "portal" -> {
                        double r = 0.70;
                        double x1 = px + Math.cos(phase * 1.5) * r;
                        double z1 = pz + Math.sin(phase * 1.5) * r;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.PORTAL, x1, py + 0.75 * scaleY, z1, 0, 0.03, 0);
                        if (auraTickCounter % 4 == 0) {
                            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.WITCH, px + Math.cos(phase + Math.PI) * r, py + 1.1 * scaleY, pz + Math.sin(phase + Math.PI) * r, 0, 0.02, 0);
                        }
                    }
                    case "cherry" -> {
                        double r = 0.68;
                        double x1 = px + Math.cos(phase) * r;
                        double z1 = pz + Math.sin(phase) * r;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.CHERRY_LEAVES, x1, py + 1.95 * scaleY, z1, 0, -0.02, 0);
                    }
                    case "snow" -> {
                        double r = 0.72;
                        double x1 = px + Math.cos(phase * 1.3) * r;
                        double z1 = pz + Math.sin(phase * 1.3) * r;
                        mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE, x1, py + 2.0 * scaleY, z1, 0, -0.02, 0);
                    }
                    default -> {}
                }
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Encodes the local cosmetic style into a compact 1-click shareable preset code ("LV1-...").
     */
    public static String exportShareCode(CosmeticData d) {
        if (d == null) d = selfCosmetics;
        JsonObject o = new JsonObject();
        if (d.nameColor != null && !d.nameColor.isEmpty()) o.addProperty("nc", d.nameColor);
        if (d.shadowColor != null && !d.shadowColor.isEmpty()) o.addProperty("sc", d.shadowColor);
        if (d.nameBold) o.addProperty("b", 1);
        if (d.nameItalic) o.addProperty("i", 1);
        if (d.hideRank) o.addProperty("hr", 1);
        if (d.badgeText != null && !d.badgeText.isEmpty()) o.addProperty("bg", d.badgeText);
        if (d.showHalo) {
            o.addProperty("h", 1);
            o.addProperty("hc", d.haloColor & 0xFFFFFF);
        }
        if (d.showWings) {
            o.addProperty("w", Math.round(d.wingsScale * 100) / 100.0);
        }
        if (d.auraType != null && !d.auraType.isEmpty()) o.addProperty("a", d.auraType);
        if (d.hasCustomSize()) o.addProperty("sz", Math.round(d.sizeY * 100) / 100.0);
        byte[] bytes = o.toString().getBytes(StandardCharsets.UTF_8);
        return "LV1-" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Imports a "LV1-..." share code into selfCosmetics, saves & syncs to Cloud.
     * Returns true if valid and applied.
     */
    public static boolean importShareCode(String rawCode) {
        if (rawCode == null) return false;
        String clean = rawCode.trim();
        if (!clean.startsWith("LV1-") || clean.length() < 8 || clean.length() > 512) return false;
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(clean.substring(4));
            String json = new String(decoded, StandardCharsets.UTF_8);
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (o == null) return false;

            CosmeticData d = selfCosmetics;
            d.nameColor = o.has("nc") ? o.get("nc").getAsString() : "";
            d.shadowColor = o.has("sc") ? o.get("sc").getAsString() : "";
            d.nameBold = o.has("b") && o.get("b").getAsInt() == 1;
            d.nameItalic = o.has("i") && o.get("i").getAsInt() == 1;
            d.hideRank = o.has("hr") && o.get("hr").getAsInt() == 1;
            d.badgeText = o.has("bg") ? o.get("bg").getAsString() : "";
            d.showHalo = o.has("h") && o.get("h").getAsInt() == 1;
            if (o.has("hc")) d.haloColor = 0xFF000000 | (o.get("hc").getAsInt() & 0xFFFFFF);
            d.showWings = o.has("w");
            if (o.has("w")) d.wingsScale = o.get("w").getAsFloat();
            d.auraType = o.has("a") ? o.get("a").getAsString() : "";
            if (o.has("sz")) {
                float sz = o.get("sz").getAsFloat();
                d.sizeX = Math.abs(sz);
                d.sizeZ = Math.abs(sz);
                d.sizeY = sz;
            } else {
                d.sizeX = 1.0f;
                d.sizeY = 1.0f;
                d.sizeZ = 1.0f;
            }
            d.clampSafe();
            saveAndSyncSelf();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

}
