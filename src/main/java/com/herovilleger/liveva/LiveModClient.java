package com.herovilleger.liveva;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.ChatFormatting;
import com.herovilleger.liveva.api.LiveVaAddon;
import com.herovilleger.liveva.cosmetics.CosmeticData;
import com.herovilleger.liveva.cosmetics.CosmeticManager;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.components.StringWidget;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

public class LiveModClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("LiveVA");
    private static final ScheduledExecutorService SCHEDULER = Executors.newScheduledThreadPool(10, r -> {
        Thread t = new Thread(r, "LiveVA-Scheduler");
        t.setDaemon(true);
        return t;
    });

    // Emergency fallback cache TTL for local profile lookups
    private static final long FALLBACK_CACHE_TTL_MS = 60_000L;
    private static final Pattern SCOREBOARD_PURSE_PATTERN = Pattern.compile("(?i)(?:purse|piggy)\\s*:\\s*([0-9,]+(?:\\.[0-9]+)?)([KMB])?");
    private static final Pattern TAB_BANK_PATTERN = Pattern.compile("(?i)\\bBank:\\s*([0-9,.]+)\\s*([KMB])?(?:\\s*/\\s*([0-9,.]+)\\s*([KMB])?)?");
    private static final Pattern CHAT_BANK_UPDATE_PATTERN = Pattern.compile("(?i)You have (?:deposited|withdrawn) .+!\\s*You now have ([0-9,.]+)\\s*([KMB])? coins in your account!?");
    private static volatile double liveSelfCoopBank = -1.0;
    private static volatile double liveSelfPersonalBank = -1.0;
    private static volatile boolean liveSelfIsCoop = false;
    private static volatile long liveSelfBankUpdatedAtMs = 0L;
    private static final Map<String, CachedPowerEntry> FAST_POWER_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, CachedCurrencyEntry> FAST_CURRENCY_CACHE = new ConcurrentHashMap<>();

    private record CachedPowerEntry(String formattedResponse, long cachedAtMs) {}
    private record CachedCurrencyEntry(CurrencyResult result, long cachedAtMs) {}

    // --- Master Config Variables ---
    public static boolean isAfk = false, autoAccept = true, mathBot = true, mathPublic = false, guildP = true,
            privateP = true,
            publicP = true, autoWelcome = true, deathBot = true;
    public static boolean chestAll = false, chestParty = false, chestGuild = false;
    public static boolean showChestProfit = true;
    public static boolean chatAll = false, chatParty = true, chatGuild = false;
    public static boolean showAds = false;

    public static boolean whoCommand = true;
    public static boolean maxorCommand = false;
    public static boolean maxclassCommand = true;
    public static boolean powerCommand = true, powerGuild = true, powerParty = true, powerPublic = true;
    public static boolean coinsCommand = true, coinsGuild = true, coinsParty = true, coinsPublic = true;
    public static boolean bankCommand = true, bankGuild = true, bankParty = true, bankPublic = true;

    // --- GUI Appearance Config ---
    public static float guiScale = 1.0f;
    public static float textScale = 1.0f;
    public static int guiTheme = 0; // 0=Magenta, 1=Ocean, 2=Emerald, 3=Gold, 4=Mauve
    public static int cardGuiTheme = 5; // 0=LiveVA Aqua, 1=Neon Mint, 2=Amethyst, 3=Sunset Amber, 4=Rose Quartz, 5=Arctic Blue, 6=Obsidian, 7=Solar Lime
    public static float cardGuiOpacity = 0.88f;
    public static float cardAnimSpeed = 0.70f;
    public static boolean cardOutlineShadow = true;
    public static int cardGuiFont = 4; // 0=Inter, 1=Montserrat, 2=Rajdhani, 3=Minecraft, 4=Uniform
    public static boolean cardGuiBold = true;

    public static String pythonUsername = "";
    public static String welcomeTemplate = "Welcome {player} ( ﾟ◡ﾟ)/";
    public static String boomTemplate = "BOOM {player}";
    public static String whoTemplate = "Main {player} hu!";
    public static String afkTemplate = "afk hu";

    public static String appendAd(String message) {
        if (showAds) {
            return "[LiveVA] " + message;
        }
        return message;
    }

    public static String coflnetApiKey = "";
    private static boolean hasNotifiedKeyExpiry = false;

    // --- API Server Variables ---
    private static final int API_PORT = 25566;
    private static final List<String> chatHistory = new ArrayList<>();
    private static final int MAX_MESSAGES = 50;

    // --- Sound History ---
    public static final List<String> recentSounds = new ArrayList<>();
    private static final int MAX_SOUNDS = 10;

    private static KeyMapping openMenuKey;
    private static boolean openGuiNextTick = false;
    private static boolean openHudEditorNextTick = false;
    private static final List<LiveVaAddon> loadedAddons = new ArrayList<>();

    public static List<LiveVaAddon> getLoadedAddons() {
        return Collections.unmodifiableList(loadedAddons);
    }

    // --- DUNGEON PHASE & TRACKING VARIABLES ---
    public static int currentPhase = 0;
    public static int currentStage = 0;
    private static int positionScanTick = 0;
    private static int retrySaveTick = 0;
    private static final Map<String, Boolean> lastLocationTracked = new HashMap<>();

    private static final Path DUNGEON_CLASSES_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("liveva_dungeon_classes.txt");
    public static final Map<String, String> dungeonClassesMap = new ConcurrentHashMap<>();

    private static final Map<String, Long> lastAfkMsg = new HashMap<>();
    private static final Map<String, Long> lastWelcomed = new HashMap<>();
    private static final long AFK_COOLDOWN_MS = 60000;
    private static final long WELCOME_COOLDOWN_MS = 20000;

    private static int tickDelay = -1;
    private static ContainerScreen currentChestScreen = null;
    private static boolean alreadyScanned = false;
    private static String lastScannedLoot = "";
    private static long lastScanTime = 0;

    public static final Map<String, Long> livePrices = new ConcurrentHashMap<>();
    private static net.minecraft.client.multiplayer.ClientLevel lastWorld = null;

    private static final Map<String, String> API_ITEM_IDS = new HashMap<String, String>() {
        {
            put("Necron's Handle", "NECRON_HANDLE");
            put("Implosion", "IMPLOSION_SCROLL");
            put("Wither Shield", "WITHER_SHIELD_SCROLL");
            put("Shadow Warp", "SHADOW_WARP_SCROLL");
            put("Giant's Sword", "GIANTS_SWORD");
            put("Dark Claymore", "DARK_CLAYMORE");
            put("First Master Star", "FIRST_MASTER_STAR");
            put("Second Master Star", "SECOND_MASTER_STAR");
            put("Third Master Star", "THIRD_MASTER_STAR");
            put("Fourth Master Star", "FOURTH_MASTER_STAR");
            put("Fifth Master Star", "FIFTH_MASTER_STAR");
            put("Recombobulator 3000", "RECOMBOBULATOR_3000");
            put("Spirit Wing", "SPIRIT_WING");
            put("Spirit Bone", "SPIRIT_BONE");
            put("Spirit Mask", "SPIRIT_MASK");
            put("Potato", "POTATO_ITEM");
            put("Enchanted Potato", "ENCHANTED_POTATO");
            put("Enchanted Baked Potato", "ENCHANTED_BAKED_POTATO");
            put("Carrot", "CARROT_ITEM");
            put("Enchanted Carrot", "ENCHANTED_CARROT");
            put("Enchanted Golden Carrot", "ENCHANTED_GOLDEN_CARROT");
            put("Sugar Cane", "SUGAR_CANE");
            put("Enchanted Sugar Cane", "ENCHANTED_SUGAR_CANE");
            put("Wither Essence", "ESSENCE_WITHER");
            put("Undead Essence", "ESSENCE_UNDEAD");
            put("Dragon Essence", "ESSENCE_DRAGON");
            put("Ice Essence", "ESSENCE_ICE");
            put("Spider Essence", "ESSENCE_SPIDER");
            put("Diamond Essence", "ESSENCE_DIAMOND");
            put("Gold Essence", "ESSENCE_GOLD");
            put("Crimson Essence", "ESSENCE_CRIMSON");
            put("Kismet Feather", "KISMET_FEATHER");
            put("Shadow Fury", "SHADOW_FURY");
            put("Wither Cloak Sword", "WITHER_CLOAK");
            put("Precursor Eye", "PRECURSOR_EYE");
            put("Auto Recombobulator", "AUTO_RECOMBOBULATOR");
            put("Soul Eater I", "ENCHANTMENT_ULTIMATE_SOUL_EATER_1");
            put("Overload I", "ENCHANTMENT_OVERLOAD_1");
            put("Rejuvenate I", "ENCHANTMENT_REJUVENATE_1");
            put("Ultimate Wise I", "ENCHANTMENT_ULTIMATE_WISE_1");
            put("Legion I", "ENCHANTMENT_ULTIMATE_LEGION_1");
            put("Wisdom I", "ENCHANTMENT_ULTIMATE_WISDOM_1");
            put("Last Stand I", "ENCHANTMENT_ULTIMATE_LAST_STAND_1");
            put("Bonzo's Staff", "BONZO_STAFF");
            put("Bonzo's Mask", "BONZO_MASK");
            put("Adaptive Blade", "ADAPTIVE_BLADE");
            put("Adaptive Chestplate", "ADAPTIVE_CHESTPLATE");
            put("Treasure Talisman", "TREASURE_TALISMAN");
            put("Treasure Ring", "TREASURE_RING");
            put("Treasure Artifact", "TREASURE_ARTIFACT");
            put("Fel Skull", "FEL_SKULL");
            put("Dungeon Chest Key", "DUNGEON_CHEST_KEY");
        }
    };

    public static final List<String> RNG_DROPS = Arrays.asList(
            "Dark Claymore", "Necron's Handle", "Implosion", "Wither Shield", "Shadow Warp",
            "Fifth Master Star", "Fourth Master Star", "Third Master Star", "Second Master Star", "First Master Star",
            "Necron Dye", "Giant's Sword", "Shadow Fury", "Precursor Eye", "Master Skull - Tier 5",
            "Recombobulator 3000", "Spirit Mask", "Livid Dagger");

    public static boolean isRngDrop(String cleanName, String sbId) {
        if (cleanName == null)
            cleanName = "";
        if (sbId == null)
            sbId = "";
        String lowerName = cleanName.toLowerCase();
        String upperId = sbId.toUpperCase();

        for (String rng : RNG_DROPS) {
            if (cleanName.equalsIgnoreCase(rng) || lowerName.contains(rng.toLowerCase())) {
                return true;
            }
        }

        if (upperId.contains("NECRON_HANDLE")
                || upperId.contains("SHADOW_WARP")
                || upperId.contains("IMPLOSION")
                || upperId.contains("WITHER_SHIELD")
                || upperId.contains("DARK_CLAYMORE")
                || upperId.contains("GIANTS_SWORD")
                || upperId.contains("SHADOW_FURY")
                || upperId.contains("PRECURSOR_EYE")
                || upperId.contains("RECOMBOBULATOR_3000") || upperId.equals("RECOMBOBULATOR")
                || upperId.contains("SPIRIT_MASK")
                || upperId.contains("LIVID_DAGGER")
                || upperId.contains("DYE_NECRON") || upperId.contains("NECRON_DYE")
                || (upperId.contains("MASTER_SKULL") && (upperId.contains("TIER_5") || upperId.contains("TIER_V") || upperId.contains("5")))
                || (upperId.contains("MASTER_STAR") && (upperId.contains("FIRST") || upperId.contains("SECOND") || upperId.contains("THIRD") || upperId.contains("FOURTH") || upperId.contains("FIFTH")))) {
            return true;
        }

        if (lowerName.contains("handle")
                || lowerName.contains("implosion")
                || lowerName.contains("wither shield")
                || lowerName.contains("shadow warp")
                || lowerName.contains("claymore")
                || lowerName.contains("giant's sword") || lowerName.contains("giants sword")
                || lowerName.contains("shadow fury")
                || lowerName.contains("precursor eye")
                || lowerName.contains("necron dye")
                || lowerName.contains("recombobulator")
                || lowerName.contains("spirit mask")
                || lowerName.contains("livid dagger")
                || (lowerName.contains("master skull") && (lowerName.contains("tier 5") || lowerName.contains("tier v") || lowerName.contains("skull 5")))
                || (lowerName.contains("master star") && (lowerName.contains("first") || lowerName.contains("second") || lowerName.contains("third") || lowerName.contains("fourth") || lowerName.contains("fifth") || lowerName.contains("1st") || lowerName.contains("2nd") || lowerName.contains("3rd") || lowerName.contains("4th") || lowerName.contains("5th")))) {
            return true;
        }

        return false;
    }

    private static final List<String> CHEST_NAMES = Arrays.asList(
            "wood", "gold", "diamond", "emerald", "obsidian", "bedrock"
    );

    public static final Set<String> whitelist = new HashSet<>();
    public static final Map<String, String> customSounds = new HashMap<>();
    public static final List<SoundRule> customSoundRules = new java.util.concurrent.CopyOnWriteArrayList<>();
    public static float customSoundMasterVolume = 1.0f;

    public enum SoundMatchMode {
        CONTAINS("Contains (Any)", "ANY"),
        EXACT("Exact Match", "EXACT"),
        PREFIX_TEXT("Prefix + Text", "PRE+TXT"),
        TEXT_SUFFIX("Text + Suffix", "TXT+SUF"),
        PREFIX_TEXT_SUFFIX("Prefix + Text + Suffix", "PRE+TXT+SUF");

        public final String label;
        public final String shortTag;

        SoundMatchMode(String label, String shortTag) {
            this.label = label;
            this.shortTag = shortTag;
        }

        public static SoundMatchMode fromString(String raw) {
            if (raw == null) return CONTAINS;
            for (SoundMatchMode m : values()) {
                if (m.name().equalsIgnoreCase(raw.trim())) return m;
            }
            return CONTAINS;
        }
    }

    public static class SoundRule {
        public String trigger = "";
        public String prefix = "";
        public String suffix = "";
        public SoundMatchMode mode = SoundMatchMode.CONTAINS;
        public String fileName = "";
        public float volume = 1.0f;

        public SoundRule() {}

        public SoundRule(String trigger, String prefix, String suffix, SoundMatchMode mode, String fileName, float volume) {
            this.trigger = stripColorCodes(trigger).trim();
            this.prefix = stripColorCodes(prefix).trim();
            this.suffix = stripColorCodes(suffix).trim();
            this.mode = mode != null ? mode : SoundMatchMode.CONTAINS;
            this.fileName = fileName != null ? fileName.trim() : "";
            this.volume = Math.max(0.05f, Math.min(1.50f, volume));
        }

        public static String stripColorCodes(String raw) {
            if (raw == null) return "";
            return raw.replaceAll("[§&][0-9a-fA-Fk-oK-OrR]", "");
        }

        public boolean matches(String cleanChatLine) {
            if (cleanChatLine == null || trigger == null || trigger.isEmpty() || fileName == null || fileName.isEmpty()) {
                return false;
            }
            String msg = stripColorCodes(cleanChatLine).trim().toLowerCase(Locale.ROOT);
            String trig = trigger.toLowerCase(Locale.ROOT);
            String pre = prefix != null ? prefix.toLowerCase(Locale.ROOT).trim() : "";
            String suf = suffix != null ? suffix.toLowerCase(Locale.ROOT).trim() : "";
            SoundMatchMode m = mode != null ? mode : SoundMatchMode.CONTAINS;

            if (m == SoundMatchMode.EXACT) {
                return msg.equals(trig);
            }
            if (m == SoundMatchMode.CONTAINS) {
                return msg.contains(trig);
            }
            int idx = msg.indexOf(trig);
            if (idx < 0) return false;
            if (m == SoundMatchMode.PREFIX_TEXT) {
                return pre.isEmpty() ? msg.endsWith(trig) : msg.substring(0, idx).contains(pre);
            }
            if (m == SoundMatchMode.TEXT_SUFFIX) {
                return suf.isEmpty() ? msg.startsWith(trig) : msg.substring(idx + trig.length()).contains(suf);
            }
            boolean preOk = pre.isEmpty() || msg.substring(0, idx).contains(pre);
            boolean sufOk = suf.isEmpty() || msg.substring(idx + trig.length()).contains(suf);
            return preOk && sufOk;
        }

        public String describePattern() {
            SoundMatchMode m = mode != null ? mode : SoundMatchMode.CONTAINS;
            StringBuilder sb = new StringBuilder();
            if ((m == SoundMatchMode.PREFIX_TEXT || m == SoundMatchMode.PREFIX_TEXT_SUFFIX) && prefix != null && !prefix.isEmpty()) {
                sb.append("[").append(prefix).append("] + ");
            }
            sb.append("\"").append(trigger).append("\"");
            if ((m == SoundMatchMode.TEXT_SUFFIX || m == SoundMatchMode.PREFIX_TEXT_SUFFIX) && suffix != null && !suffix.isEmpty()) {
                sb.append(" + [").append(suffix).append("]");
            }
            return sb.toString();
        }
    }

    // --- Ignored Rare Drops ---
    public static final Set<String> ignoredRareDrops = new LinkedHashSet<>();
    // --- Seen Rare Drops (for tab-complete suggestions) ---
    public static final Set<String> seenRareDrops = new LinkedHashSet<>();

    private static final Path WHITELIST_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("liveva_whitelist.txt");
    private static final Path CONFIG_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_config.txt");
    private static final Path SOUNDS_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_sounds.txt");
    private static final Path SOUNDS_RULES_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_sounds_rules.json");
    private static final Path PRICES_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_prices.txt");
    private static final Path IGNORED_DROPS_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("liveva_ignored_drops.txt");
    private static final Path SEEN_DROPS_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("liveva_seen_drops.txt");
    private static final File SOUND_FOLDER = new File(FabricLoader.getInstance().getConfigDir().toFile(),
            "liveva_sounds");

    private static final Pattern P_PATTERN = Pattern.compile(
            "^(Guild > |Party > |From )?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!p\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WHO_PATTERN = Pattern.compile(
            "^(Guild > |Party > |From )?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!who\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MATH_PATTERN = Pattern.compile(
            "^(Guild > |Party > |From )?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!math\\s+(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern POWER_PATTERN = Pattern.compile(
            "^(Guild > |Party > |From )?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!]power(?:\\s+([a-zA-Z0-9_]+))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COINS_PATTERN = Pattern.compile(
            "^(Guild > |Party > |From )?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!](?:coins|purse|paisa|piasa)(?:\\s+([a-zA-Z0-9_]+))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BANK_PATTERN = Pattern.compile(
            "^(Guild > |Party > |From )?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!]bank([cp]|coop|personal)?(?:\\s+([a-zA-Z0-9_]+))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INVITE_PATTERN = Pattern.compile(
            "(?:\\[[^\\]]+\\]\\s*)*([a-zA-Z0-9_]+)(?:\\s*\\[[^\\]]+\\])*\\s+has invited you to join their party!",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern JOIN_PATTERN = Pattern.compile(
            "(?:Party Finder >\\s*)?(?:\\[[^\\]]+\\]\\s*)*([a-zA-Z0-9_]+)(?:\\s*\\[[^\\]]+\\])*\\s+joined the (?:party|dungeon group)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DEATH_PATTERN = Pattern.compile(
            "(?:(?:☠|\\s+|^)\\s*(?:\\[[^\\]]+\\]\\s*)*)([a-zA-Z0-9_]+)(?:\\s*\\[[^\\]]+\\])*\\s+(?:was\\s|fell\\s|burned\\s|suffocated|drowned|disconnected|became\\sa\\sghost|died|struck|blew).*?(?:became a ghost)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern RARE_PATTERN = Pattern
            .compile("^\\s*RARE DROP!\\s*\\(?([a-zA-Z0-9_ -]+?)\\)?(?:\\s*\\(\\+?([\\d.,]+)%.*?\\))?$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern VERY_RARE_PATTERN = Pattern
            .compile("^\\s*VERY RARE DROP!\\s*\\(?([a-zA-Z0-9_ -]+?)\\)?(?:\\s*\\(\\+?([\\d.,]+)%.*?\\))?$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern CRAZY_PATTERN = Pattern
            .compile("^\\s*CRAZY RARE DROP!\\s*\\(?([a-zA-Z0-9_ -]+?)\\)?(?:\\s*\\(\\+?([\\d.,]+)%.*?\\))?$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern INSANE_PATTERN = Pattern
            .compile("^\\s*INSANE DROP!\\s*\\(?([a-zA-Z0-9_ -]+?)\\)?(?:\\s*\\(\\+?([\\d.,]+)%.*?\\))?$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern CLASS_PATTERN = Pattern.compile(
            "^(Guild > |Party > |From )?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!class\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MAXCLASS_PATTERN = Pattern.compile(
            "^(Guild > |Party > |From )?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!(?:maxclass|rtca)(?:\\s+([a-zA-Z0-9_]+))?",
            Pattern.CASE_INSENSITIVE);

    private static boolean isWaitingForPartyListForClass = false;
    private static boolean sendClassToPartyChat = false;
    private static final List<String> partyMembersForClass = new ArrayList<>();
    private static long partyListClassRequestTime = 0;

    public static final List<String> SKYBLOCK_ITEMS = new ArrayList<>();

    @Override
    public void onInitializeClient() {
        LOGGER.info("=======================================");
        LOGGER.info("LIVE BHAI KA PREMIUM MOD READY HAI! (1.21.1)");
        LOGGER.info("=======================================");

        try (java.io.InputStream stream = LiveModClient.class.getResourceAsStream("/skyblock_items.txt")) {
            if (stream != null) {
                java.io.BufferedReader reader = new java.io.BufferedReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null) {
                    SKYBLOCK_ITEMS.add(line);
                }
                LOGGER.info("Loaded " + SKYBLOCK_ITEMS.size() + " skyblock items for auto-completion.");
            } else {
                LOGGER.error("Failed to find skyblock_items.txt in resources.");
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load skyblock_items.txt", e);
        }

        Set<String> detectedAddonModIds = new HashSet<>();
        List<EntrypointContainer<LiveVaAddon>> addons = FabricLoader.getInstance().getEntrypointContainers("liveva",
                LiveVaAddon.class);
        for (EntrypointContainer<LiveVaAddon> container : addons) {
            try {
                String modId = container.getProvider().getMetadata().getId();
                LOGGER.info("[LiveVA] Loading Addon: " + container.getProvider().getMetadata().getName());
                LiveVaAddon addon = container.getEntrypoint();
                addon.onInitializeLiveVa();
                loadedAddons.add(addon);
                detectedAddonModIds.add(modId.toLowerCase(Locale.ROOT));
            } catch (Throwable t) {
                LOGGER.error("[LiveVA] Failed to load entrypoint addon: " + container.getProvider().getMetadata().getId(), t);
            }
        }

        // Auto-detect installed LiveVA addons even if they do not declare a "liveva" entrypoint
        for (net.fabricmc.loader.api.ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            net.fabricmc.loader.api.metadata.ModMetadata meta = mod.getMetadata();
            String modId = meta.getId().toLowerCase(Locale.ROOT);
            if (modId.equals("livesb") || modId.equals("liveva") || modId.equals("minecraft")
                    || modId.equals("java") || modId.equals("fabricloader") || modId.startsWith("fabric-")
                    || detectedAddonModIds.contains(modId)) {
                continue;
            }
            boolean isLiveVaAddon = modId.contains("liveva") || modId.contains("livesb")
                    || meta.getName().toLowerCase(Locale.ROOT).contains("liveva");
            if (!isLiveVaAddon) {
                for (net.fabricmc.loader.api.metadata.ModDependency dep : meta.getDependencies()) {
                    String depId = dep.getModId().toLowerCase(Locale.ROOT);
                    if (depId.equals("liveva") || depId.equals("livesb")) {
                        isLiveVaAddon = true;
                        break;
                    }
                }
            }
            if (isLiveVaAddon) {
                detectedAddonModIds.add(modId);
                final String addonDisplayName = meta.getName() + " v" + meta.getVersion().getFriendlyString();
                LOGGER.info("[LiveVA] Auto-detected installed Addon: " + addonDisplayName + " (" + modId + ")");
                loadedAddons.add(new LiveVaAddon() {
                    private boolean localEnabled = true;

                    @Override
                    public void onInitializeLiveVa() {
                    }

                    @Override
                    public String getAddonName() {
                        return addonDisplayName;
                    }

                    @Override
                    public boolean isEnabled() {
                        return localEnabled;
                    }

                    @Override
                    public boolean toggle() {
                        localEnabled = !localEnabled;
                        return localEnabled;
                    }
                });
            }
        }

        // Clear Hypixel profile cache every 5 minutes to prevent stale data and memory
        // leaks
        SCHEDULER.scheduleAtFixedRate(() -> {
            HYPIXEL_CACHE.clear();
        }, 5, 5, TimeUnit.MINUTES);

        // Local API server disabled in public source export.

        if (!SOUND_FOLDER.exists())
            SOUND_FOLDER.mkdirs();

        loadConfig();
        loadWhitelist();
        loadCustomSounds();
        loadIgnoredDrops();
        loadSeenDrops();
        loadDungeonClassesFromFile();
        loadPricesFromDisk();

        startPriceUpdateTask();
        startCloudSyncTask();
        CosmeticManager.init(SCHEDULER);
        LiveHudManager.init();

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            BotCoordinator.onClientJoin();
            CosmeticManager.rebuildTextReplacer();
            CosmeticManager.fetchAllAsync(false);
            ModrinthUpdateChecker.checkOnJoinAsync();
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            currentPhase = 0;
            currentStage = 0;
            lastLocationTracked.clear();
            retrySaveTick = 0;
            BotCoordinator.onClientJoin();
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("va")
                    .executes(context -> {
                        openGuiNextTick = true;
                        return 1;
                    })
                    .then(ClientCommands.literal("card")
                            .executes(context -> {
                                openGuiNextTick = true;
                                return 1;
                            }))
                    .then(ClientCommands.literal("hud")
                            .executes(context -> {
                                openHudEditorNextTick = true;
                                return 1;
                            }))
                    .then(ClientCommands.literal("update")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (mc.player != null) {
                                    mc.player.sendSystemMessage(Component.literal("§b[LiveVA] §7Checking Modrinth for updates..."));
                                }
                                ModrinthUpdateChecker.checkManualAsync();
                                return 1;
                            }))
                    .then(ClientCommands.literal("dt")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                String selfName = mc.player != null ? mc.player.getGameProfile().name() : "Player";
                                DowntimeManager.addRequest(mc, selfName, "");
                                return 1;
                            })
                            .then(ClientCommands.literal("clear")
                                    .executes(context -> {
                                        DowntimeManager.clearRequests(Minecraft.getInstance(), true);
                                        return 1;
                                    }))
                            .then(ClientCommands.argument("reason", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        String selfName = mc.player != null ? mc.player.getGameProfile().name() : "Player";
                                        String reason = StringArgumentType.getString(context, "reason");
                                        DowntimeManager.addRequest(mc, selfName, reason);
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("glow")
                            .executes(context -> {
                                boolean found = false;
                                for (LiveVaAddon addon : loadedAddons) {
                                    if (addon.getAddonName().toLowerCase().contains("glow")) {
                                        addon.toggle();
                                        found = true;
                                        break;
                                    }
                                }
                                if (!found) {
                                    Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                            "§c[LiveVA] Glow Addon is not installed! Glow feature is managed via Addon."));
                                }
                                return 1;
                            }))
                    .then(ClientCommands.literal("dungeon")
                            .executes(context -> {
                                boolean found = false;
                                for (LiveVaAddon addon : loadedAddons) {
                                    if (addon.getAddonName().toLowerCase().contains("dungeon")) {
                                        boolean newState = addon.toggle();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Dungeon Addon is now: " + (newState ? "§aON" : "§cOFF")));
                                        found = true;
                                        break;
                                    }
                                }
                                if (!found) {
                                    Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                            "§c[LiveVA] Dungeon Addon is not installed!"));
                                }
                                return 1;
                            }))
                    .then(ClientCommands.literal("setapikey")
                            .then(ClientCommands.argument("key", StringArgumentType.string())
                                    .executes(context -> {
                                        coflnetApiKey = StringArgumentType.getString(context, "key");
                                        hasNotifiedKeyExpiry = false;
                                        saveConfig();
                                        Minecraft.getInstance().player.sendSystemMessage(Component
                                                .literal("§a[LiveVA] Coflnet API Key saved! Updating prices..."));
                                        SCHEDULER.execute(LiveModClient::fetchPricesFromApis);
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("who")
                            .executes(context -> {
                                whoCommand = !whoCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !who command is now: " + (whoCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("power")
                            .executes(context -> {
                                powerCommand = !powerCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] ?power command is now: " + (powerCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("coins")
                            .executes(context -> {
                                coinsCommand = !coinsCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !coins/!purse/!paisa command is now: "
                                                + (coinsCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("purse")
                            .executes(context -> {
                                coinsCommand = !coinsCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !coins/!purse/!paisa command is now: "
                                                + (coinsCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("paisa")
                            .executes(context -> {
                                coinsCommand = !coinsCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !coins/!purse/!paisa command is now: "
                                                + (coinsCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("bank")
                            .executes(context -> {
                                bankCommand = !bankCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !bank/!bankc/!bankp command is now: "
                                                + (bankCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("bankc")
                            .executes(context -> {
                                bankCommand = !bankCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !bank/!bankc/!bankp command is now: "
                                                + (bankCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("bankp")
                            .executes(context -> {
                                bankCommand = !bankCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !bank/!bankc/!bankp command is now: "
                                                + (bankCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("class")
                            .executes(context -> {
                                triggerPartyClassScan(Minecraft.getInstance(), false);
                                return 1;
                            }))
                    .then(ClientCommands.literal("rtca")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                String user = mc.getUser() != null ? mc.getUser().getName() : "";
                                if (!user.isEmpty()) {
                                    handleMaxclassCommand(mc, null, user, null);
                                }
                                return 1;
                            })
                            .then(ClientCommands.argument("player", StringArgumentType.word())
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        String target = StringArgumentType.getString(context, "player");
                                        handleMaxclassCommand(mc, null, target, null);
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("maxclass")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                String user = mc.getUser() != null ? mc.getUser().getName() : "";
                                if (!user.isEmpty()) {
                                    handleMaxclassCommand(mc, null, user, null);
                                }
                                return 1;
                            })
                            .then(ClientCommands.argument("player", StringArgumentType.word())
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        String target = StringArgumentType.getString(context, "player");
                                        handleMaxclassCommand(mc, null, target, null);
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("maxor")
                            .executes(context -> {
                                maxorCommand = !maxorCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] Maxor !class scan is now: " + (maxorCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("setphase")
                            .then(ClientCommands.argument("phase", IntegerArgumentType.integer(0, 5))
                                    .executes(context -> {
                                        currentPhase = IntegerArgumentType.getInteger(context, "phase");
                                        lastLocationTracked.clear();
                                        dungeonClassesMap.clear();
                                        context.getSource().sendFeedback(
                                                Component.literal("§a[LiveVA] Phase force-set to: " + currentPhase));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("cosmetics")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (mc.player != null) {
                                    mc.player.sendSystemMessage(Component.literal("§d[LiveVA Cosmetics] §f"
                                            + CosmeticManager.selfCosmetics.describeSummary()
                                            + " §8| §7Use §e/va §7➔ Cosmetics tab, or §e/va cosmetics help"));
                                }
                                return 1;
                            })
                            .then(ClientCommands.literal("help")
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc.player != null) {
                                            mc.player.sendSystemMessage(Component.literal("§d§lLiveVA Cosmetics Help:\n" +
                                                    "§e/va cosmetics text <&bName|off> §7- Self-only alias (only you see it)\n" +
                                                    "§e/va nick <player> <&bAlias|off> §7- Client-only alias for ANY player\n" +
                                                    "§e/va nick list §7| §eremove <player> §7| §eclear\n" +
                                                    "§e/va cosmetics namecolor <preset|anim:#HEX1:#HEX2|#HEX|off>\n" +
                                                    "§e/va cosmetics anim [on|off] §7- Toggle flowing gradient animation\n" +
                                                    "§e/va cosmetics bold [on|off] §7| §eitalic [on|off]\n" +
                                                    "§e/va cosmetics hiderank [on|off] §7- Hide own Hypixel rank\n" +
                                                    "§e/va cosmetics hideallranks [on|off] §7- Hide all Hypixel ranks\n" +
                                                    "§e/va cosmetics badge <&6VIP|off> §7| §ehalo <color|off> §7| §ewings <scale|off>\n" +
                                                    "§e/va cosmetics size <0.3-2.2|flip|reset> §7| §ereload §7| §elogs"));
                                        }
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("reload")
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        CosmeticManager.fetchAllAsync(true).thenAccept(cnt -> mc.execute(() -> {
                                            if (mc.player != null) {
                                                mc.player.sendSystemMessage(Component.literal(cnt >= 0
                                                        ? "§a[LiveVA] Synced " + cnt + " player cosmetics from server!"
                                                        : "§c[LiveVA] Failed to sync cosmetics from server."));
                                            }
                                        }));
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("logs")
                                    .executes(context -> {
                                        CosmeticManager.fetchRecentChangesAsync(Minecraft.getInstance());
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("halo")
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim().toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("off".equals(val)) {
                                                    d.showHalo = false;
                                                } else if ("on".equals(val)) {
                                                    d.showHalo = true;
                                                } else {
                                                    int col = CosmeticManager.parseColorInput(val);
                                                    if (col == -1) {
                                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                                "§c[LiveVA] Unknown color. Try: on, off, cyan, gold, red, emerald, purple, pink, white, or #RRGGBB"));
                                                        return 1;
                                                    }
                                                    d.haloColor = col;
                                                    d.showHalo = true;
                                                }
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Halo updated & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("wings")
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim().toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("off".equals(val)) {
                                                    d.showWings = false;
                                                } else if ("on".equals(val)) {
                                                    d.showWings = true;
                                                } else {
                                                    try {
                                                        d.wingsScale = Float.parseFloat(val);
                                                        d.showWings = true;
                                                    } catch (NumberFormatException e) {
                                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                                "§c[LiveVA] Invalid wings value. Use on, off, or a number (0.4 - 2.0)"));
                                                        return 1;
                                                    }
                                                }
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Wings updated & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("size")
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim().toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("flip".equals(val)) {
                                                    d.sizeY = -d.sizeY;
                                                } else if ("reset".equals(val)) {
                                                    d.sizeX = 1.0f; d.sizeY = 1.0f; d.sizeZ = 1.0f;
                                                } else {
                                                    try {
                                                        float s = Float.parseFloat(val);
                                                        d.sizeX = Math.abs(s);
                                                        d.sizeZ = Math.abs(s);
                                                        d.sizeY = s;
                                                    } catch (NumberFormatException e) {
                                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                                "§c[LiveVA] Use: flip, reset, or number (0.25 - 2.2)"));
                                                        return 1;
                                                    }
                                                }
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Size updated & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("badge")
                                    .then(ClientCommands.argument("text", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String txt = StringArgumentType.getString(context, "text").trim();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.badgeText = "clear".equalsIgnoreCase(txt) || "off".equalsIgnoreCase(txt) ? "" : txt;
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Badge updated & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("namecolor")
                                    .then(ClientCommands.argument("color", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String raw = StringArgumentType.getString(context, "color").trim().replaceAll("\\s+", "");
                                                String lower = raw.toLowerCase();
                                                boolean wantAnim = com.herovilleger.liveva.cosmetics.TextReplacer.isAnimatedColor(raw);
                                                String baseRaw = com.herovilleger.liveva.cosmetics.TextReplacer.stripAnimPrefix(raw);
                                                String baseLower = baseRaw.toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("anim".equals(lower) || "animate".equals(lower) || "animated".equals(lower)) {
                                                    d.nameColor = com.herovilleger.liveva.cosmetics.TextReplacer.toggleAnimatedColor(d.nameColor);
                                                } else if ("off".equals(baseLower) || "none".equals(baseLower) || "clear".equals(baseLower)) {
                                                    d.nameColor = "";
                                                } else if ("ocean".equals(baseLower) || "fire".equals(baseLower) || "neon".equals(baseLower)
                                                        || "gold".equals(baseLower) || "mint".equals(baseLower) || "rainbow".equals(baseLower)) {
                                                    int idx = -1;
                                                    for (int i = 0; i < CosmeticManager.NAME_COLOR_NAMES.length; i++) {
                                                        if (CosmeticManager.NAME_COLOR_NAMES[i].equalsIgnoreCase(baseLower)) {
                                                            idx = i;
                                                            break;
                                                        }
                                                    }
                                                    String resolved = idx >= 0 ? CosmeticManager.NAME_COLOR_VALUES[idx] : baseLower;
                                                    d.nameColor = com.herovilleger.liveva.cosmetics.TextReplacer.setAnimatedColor(resolved, wantAnim);
                                                } else if (com.herovilleger.liveva.cosmetics.TextReplacer.parseColorStops(raw) != null) {
                                                    d.nameColor = raw;
                                                } else {
                                                    Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                            "§c[LiveVA] Invalid color. Try: off, ocean, fire, neon, gold, mint, rainbow, #HEX1:#HEX2, anim:#00FFFF:#FFAA00:#00FFFF"));
                                                    return 1;
                                                }
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Name color updated & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("anim")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.nameColor = com.herovilleger.liveva.cosmetics.TextReplacer.toggleAnimatedColor(d.nameColor);
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Name Gradient Animation "
                                                        + (com.herovilleger.liveva.cosmetics.TextReplacer.isAnimatedColor(d.nameColor) ? "ON" : "OFF")
                                                        + " & syncing: §f" + d.describeSummary()));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim().toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                boolean on = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                d.nameColor = com.herovilleger.liveva.cosmetics.TextReplacer.setAnimatedColor(d.nameColor, on);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Name Gradient Animation " + (on ? "ON" : "OFF") + " & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("text")
                                    .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String txt = StringArgumentType.getString(context, "name").trim();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.customName = ("off".equalsIgnoreCase(txt) || "clear".equalsIgnoreCase(txt) || "reset".equalsIgnoreCase(txt))
                                                        ? "" : txt;
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Self-only text updated (only visible to you): ").append(CosmeticManager.buildStyledNamePreview(d))
                                                        .append(Component.literal(" §8| §7Others see your real IGN + colors")));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("bold")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.nameBold = !d.nameBold;
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Name Bold " + (d.nameBold ? "ON" : "OFF") + " & syncing: §f" + d.describeSummary()));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim().toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.nameBold = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Name Bold " + (d.nameBold ? "ON" : "OFF") + " & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("italic")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.nameItalic = !d.nameItalic;
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Name Italic " + (d.nameItalic ? "ON" : "OFF") + " & syncing: §f" + d.describeSummary()));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim().toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.nameItalic = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Name Italic " + (d.nameItalic ? "ON" : "OFF") + " & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("hiderank")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.hideRank = !d.hideRank;
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Hide Hypixel Rank " + (d.hideRank ? "ON" : "OFF") + " & syncing: §f" + d.describeSummary()));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim().toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.hideRank = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Hide Hypixel Rank " + (d.hideRank ? "ON" : "OFF") + " & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("hideallranks")
                                    .executes(context -> {
                                        CosmeticManager.hideAllHypixelRanks = !CosmeticManager.hideAllHypixelRanks;
                                        saveConfig();
                                        CosmeticManager.rebuildTextReplacer();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Hide All Hypixel Ranks: §f" + (CosmeticManager.hideAllHypixelRanks ? "ON" : "OFF")));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim().toLowerCase();
                                                CosmeticManager.hideAllHypixelRanks = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                saveConfig();
                                                CosmeticManager.rebuildTextReplacer();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Hide All Hypixel Ranks: §f" + (CosmeticManager.hideAllHypixelRanks ? "ON" : "OFF")));
                                                return 1;
                                            }))))
                    .then(ClientCommands.literal("nick")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (mc.player != null) {
                                    mc.player.sendSystemMessage(Component.literal("§d§lLiveVA Local Player Nicknames §8(Only visible to you)\n" +
                                            "§e/va nick <player> <&bCustomName|off> §7- Rename any player locally\n" +
                                            "§e/va nick remove <player> §7- Reset one player's name\n" +
                                            "§e/va nick list §7- View active local nicks (§b" + CosmeticManager.getLocalNickCount() + "§7)\n" +
                                            "§e/va nick clear §7- Clear all local player nicks"));
                                }
                                return 1;
                            })
                            .then(ClientCommands.literal("list")
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc.player != null) {
                                            Map<String, String> nicks = CosmeticManager.getLocalNicksSnapshot();
                                            if (nicks.isEmpty()) {
                                                mc.player.sendSystemMessage(Component.literal("§7[LiveVA] No local player nicknames set. Use §e/va nick <player> <&bAlias>"));
                                            } else {
                                                mc.player.sendSystemMessage(Component.literal("§d§lLiveVA Local Nicknames (" + nicks.size() + ") §8(Only you see these):"));
                                                for (Map.Entry<String, String> e : nicks.entrySet()) {
                                                    mc.player.sendSystemMessage(Component.literal("§8• §f" + e.getKey() + " §7➔ ")
                                                            .append(CosmeticManager.buildLocalNickPreview(e.getValue())));
                                                }
                                            }
                                        }
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("clear")
                                    .executes(context -> {
                                        int cleared = CosmeticManager.clearLocalNicks();
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc.player != null) {
                                            mc.player.sendSystemMessage(Component.literal("§a[LiveVA] Cleared §e" + cleared + " §alocal player nickname(s)."));
                                        }
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("remove")
                                    .then(ClientCommands.argument("player", StringArgumentType.word())
                                            .suggests((context, builder) -> {
                                                String rem = builder.getRemaining().toLowerCase(Locale.ROOT);
                                                for (String ign : CosmeticManager.getLocalNicksSnapshot().keySet()) {
                                                    if (ign.toLowerCase(Locale.ROOT).startsWith(rem)) {
                                                        builder.suggest(ign);
                                                    }
                                                }
                                                return builder.buildFuture();
                                            })
                                            .executes(context -> {
                                                String target = StringArgumentType.getString(context, "player").trim();
                                                boolean removed = CosmeticManager.removeLocalNick(target);
                                                Minecraft mc = Minecraft.getInstance();
                                                if (mc.player != null) {
                                                    mc.player.sendSystemMessage(Component.literal(removed
                                                            ? "§a[LiveVA] Removed local nickname for §e" + target + "§a."
                                                            : "§7[LiveVA] No local nickname found for §e" + target + "§7."));
                                                }
                                                return 1;
                                            })))
                            .then(ClientCommands.argument("player", StringArgumentType.word())
                                    .suggests((context, builder) -> {
                                        String rem = builder.getRemaining().toLowerCase(Locale.ROOT);
                                        Set<String> candidates = new LinkedHashSet<>();
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc != null && mc.getConnection() != null) {
                                            for (net.minecraft.client.multiplayer.PlayerInfo pi : mc.getConnection().getOnlinePlayers()) {
                                                if (pi != null && pi.getProfile() != null && pi.getProfile().name() != null) {
                                                    candidates.add(pi.getProfile().name());
                                                }
                                            }
                                        }
                                        candidates.addAll(CosmeticManager.getLocalNicksSnapshot().keySet());
                                        candidates.addAll(getSuggestedFriends());
                                        for (String name : candidates) {
                                            if (name != null && !name.isEmpty() && name.toLowerCase(Locale.ROOT).startsWith(rem)) {
                                                builder.suggest(name);
                                            }
                                        }
                                        return builder.buildFuture();
                                    })
                                    .then(ClientCommands.argument("alias", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String target = StringArgumentType.getString(context, "player").trim();
                                                String alias = StringArgumentType.getString(context, "alias").trim();
                                                boolean applied = CosmeticManager.setLocalNick(target, alias);
                                                Minecraft mc = Minecraft.getInstance();
                                                if (mc.player != null) {
                                                    if (applied) {
                                                        mc.player.sendSystemMessage(Component.literal("§a[LiveVA] Local nick set (only visible to you): §f" + target + " §7➔ ")
                                                                .append(CosmeticManager.buildLocalNickPreview(alias)));
                                                    } else {
                                                        mc.player.sendSystemMessage(Component.literal("§a[LiveVA] Removed local nickname for §e" + target + "§a."));
                                                    }
                                                }
                                                return 1;
                                            }))))
                    .then(ClientCommands.literal("help")
                            .executes(context -> {
                                Minecraft client = Minecraft.getInstance();
                                if (client.player != null) {
                                    client.player.sendSystemMessage(Component.literal("§b§lLiveVA Commands:\n" +
                                            "§e/va add <player> §7- Add to whitelist\n" +
                                            "§e/va list §7- View whitelist\n" +
                                            "§e/va addsound \"<text>\" <file.wav|ogg> §7- Bind sound\n" +
                                            "§e/va listsounds §7- View active sounds\n" +
                                            "§e/va setwelcome <msg> §7- Set welcome msg\n" +
                                            "§e/va setboom <msg> §7- Set boom msg\n" +
                                            "§e/va setwho <msg> §7- Set !who auto-reply\n" +
                                            "§e/va setafk <msg> §7- Set AFK message\n" +
                                            "§e/va who §7- Toggle !who auto-reply\n" +
                                            "§e/va §7- Open LiveVA Config GUI (8 Themes & 5 Fonts)\n" +
                                            "§e/va cosmetics §7- Free Halo, Wings, Size, NameColor & Text\n" +
                                            "§e/va cosmetics help §7- Full cosmetics commands list\n" +
                                            "§e/va cosmetics text <&bName|off> §7(self-only) | §enamecolor <anim:#HEX|off>\n" +
                                            "§e/va nick <player> <&bAlias|off> §7- Local-only nick for any player\n" +
                                            "§e/va nick list|remove|clear §7- Manage local player nicks\n" +
                                            "§e/va cosmetics anim|bold|italic|hiderank|hideallranks [on|off]\n" +
                                            "§e/va cosmetics badge|halo|wings|size|reload|logs\n" +
                                            "§e/va info §7- View custom msgs"));
                                }
                                return 1;
                            }))
                    .then(ClientCommands.literal("add")
                            .then(ClientCommands.argument("player", StringArgumentType.word())
                                    .suggests((context, builder) -> {
                                        String remaining = builder.getRemaining().toLowerCase();
                                        for (String friend : getSuggestedFriends()) {
                                            if (friend.toLowerCase().startsWith(remaining)) {
                                                builder.suggest(friend);
                                            }
                                        }
                                        return builder.buildFuture();
                                    })
                                    .executes(context -> {
                                        String player = StringArgumentType.getString(context, "player").toLowerCase();
                                        whitelist.add(player);
                                        saveWhitelist();
                                        Minecraft.getInstance().player.sendSystemMessage(
                                                Component.literal("§a[LiveVA] Added §e" + player + " §ato whitelist!"));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("remove")
                            .then(ClientCommands.argument("player", StringArgumentType.word())
                                    .suggests((context, builder) -> {
                                        String remaining = builder.getRemaining().toLowerCase();
                                        for (String w : whitelist) {
                                            if (w.toLowerCase().startsWith(remaining)) {
                                                builder.suggest(w);
                                            }
                                        }
                                        return builder.buildFuture();
                                    })
                                    .executes(context -> {
                                        String player = StringArgumentType.getString(context, "player").toLowerCase();
                                        whitelist.remove(player);
                                        saveWhitelist();
                                        Minecraft.getInstance().player.sendSystemMessage(Component
                                                .literal("§c[LiveVA] Removed §e" + player + " §cfrom whitelist!"));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("list")
                            .executes(context -> {
                                Minecraft client = Minecraft.getInstance();
                                if (whitelist.isEmpty()) {
                                    client.player
                                            .sendSystemMessage(Component.literal("§c[LiveVA] Whitelist is empty!"));
                                } else {
                                    client.player.sendSystemMessage(Component.literal("§b§lWhitelist Players:"));
                                    for (String p : whitelist) {
                                        MutableComponent entry = Component.literal("§7- §a" + p + " ")
                                                .append(Component.literal("§c[✖]").withStyle(style -> style
                                                        .withClickEvent(new ClickEvent.RunCommand("/va remove " + p))
                                                        .withHoverEvent(new HoverEvent.ShowText(
                                                                Component.literal("§cRemove " + p)))));
                                        client.player.sendSystemMessage(entry);
                                    }
                                }
                                return 1;
                            }))
                    .then(ClientCommands.literal("setwelcome")
                            .then(ClientCommands.argument("msg", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        welcomeTemplate = StringArgumentType.getString(context, "msg");
                                        saveConfig();
                                        Minecraft.getInstance().player.sendSystemMessage(Component
                                                .literal("§a[LiveVA] Welcome message set to: §f" + welcomeTemplate));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("setboom")
                            .then(ClientCommands.argument("msg", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        boomTemplate = StringArgumentType.getString(context, "msg");
                                        saveConfig();
                                        Minecraft.getInstance().player.sendSystemMessage(
                                                Component.literal("§a[LiveVA] Boom message set to: §f" + boomTemplate));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("setwho")
                            .then(ClientCommands.argument("msg", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        whoTemplate = StringArgumentType.getString(context, "msg");
                                        saveConfig();
                                        Minecraft.getInstance().player.sendSystemMessage(
                                                Component.literal("§a[LiveVA] Who message set to: §f" + whoTemplate));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("setafk")
                            .then(ClientCommands.argument("msg", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        afkTemplate = StringArgumentType.getString(context, "msg");
                                        saveConfig();
                                        Minecraft.getInstance().player.sendSystemMessage(
                                                Component.literal("§a[LiveVA] AFK message set to: §f" + afkTemplate));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("info")
                            .executes(context -> {
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§b§lCustom Messages:\n" +
                                                "§dWelcome: §f" + welcomeTemplate + "\n" +
                                                "§cBoom: §f" + boomTemplate + "\n" +
                                                "§aWho: §f" + whoTemplate + "\n" +
                                                "§eAFK: §f" + afkTemplate));
                                return 1;
                            }))
                    .then(ClientCommands.literal("addsound")
                            .then(ClientCommands.argument("trigger", StringArgumentType.string())
                                    .then(ClientCommands.argument("file", StringArgumentType.word())
                                            .executes(context -> {
                                                String trigger = StringArgumentType.getString(context, "trigger")
                                                        .toLowerCase();
                                                String file = StringArgumentType.getString(context, "file");
                                                addCustomSoundRule(trigger, "", "", SoundMatchMode.CONTAINS, file, 1.0f);
                                                Minecraft.getInstance().player
                                                        .sendSystemMessage(
                                                                Component.literal("§a[LiveVA] Bound sound §e" + file
                                                                        + " §ato trigger: §f\"" + trigger + "\""));
                                                return 1;
                                            }))))
                    .then(ClientCommands.literal("removesound")
                            .then(ClientCommands.argument("trigger", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        String trigger = StringArgumentType.getString(context, "trigger").toLowerCase();
                                        customSounds.remove(trigger);
                                        customSoundRules.removeIf(r -> r.trigger != null && r.trigger.equalsIgnoreCase(trigger));
                                        saveCustomSounds();
                                        Minecraft.getInstance().player.sendSystemMessage(Component
                                                .literal("§c[LiveVA] Removed sound trigger: §f\"" + trigger + "\""));
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("listsounds")
                            .executes(context -> {
                                Minecraft client = Minecraft.getInstance();
                                if (customSoundRules.isEmpty()) {
                                    client.player
                                            .sendSystemMessage(Component.literal("§c[LiveVA] No custom sounds bound!"));
                                } else {
                                    client.player.sendSystemMessage(Component.literal("§b§lCustom Sound Triggers:"));
                                    for (SoundRule rule : customSoundRules) {
                                        String triggerText = rule.trigger;
                                        MutableComponent chatEntry = Component
                                                .literal("§7- §b[" + rule.mode.shortTag + "] §e" + rule.describePattern()
                                                        + " §7-> §a" + rule.fileName + " §8(" + Math.round(rule.volume * 100) + "%) ")
                                                .append(Component.literal("§c[✖]").withStyle(style -> style
                                                        .withClickEvent(new ClickEvent.RunCommand(
                                                                "/va removesound " + triggerText))
                                                        .withHoverEvent(new HoverEvent.ShowText(
                                                                Component.literal("§cRemove Sound")))));
                                        client.player.sendSystemMessage(chatEntry);
                                    }
                                }
                                return 1;
                            }))
                    // --- Ignore Rare Drop Commands ---
                    .then(ClientCommands.literal("ignoredrop")
                            .then(ClientCommands.argument("item", StringArgumentType.greedyString())
                                    .suggests((context, builder) -> {
                                        String remaining = builder.getRemaining().toLowerCase();
                                        // Suggest from seen drops (not yet ignored first, then already ignored)
                                        for (String seen : seenRareDrops) {
                                            if (!ignoredRareDrops.contains(seen.toLowerCase())) {
                                                if (seen.toLowerCase().startsWith(remaining)
                                                        || seen.toLowerCase().contains(remaining)) {
                                                    builder.suggest(seen);
                                                }
                                            }
                                        }
                                        return builder.buildFuture();
                                    })
                                    .executes(context -> {
                                        String item = StringArgumentType.getString(context, "item").trim();
                                        Minecraft mc = Minecraft.getInstance();
                                        if (ignoredRareDrops.contains(item.toLowerCase())) {
                                            // Toggle off - remove from ignore list
                                            ignoredRareDrops.remove(item.toLowerCase());
                                            saveIgnoredDrops();
                                            mc.player.sendSystemMessage(Component.literal(
                                                    "§a[LiveVA] §eRare Drop notifications §aRE-ENABLED §efor: §f"
                                                            + item));
                                        } else {
                                            // Add to ignore list
                                            ignoredRareDrops.add(item.toLowerCase());
                                            saveIgnoredDrops();
                                            mc.player.sendSystemMessage(Component.literal(
                                                    "§a[LiveVA] §cRare Drop notifications §cSILENCED §efor: §f" + item
                                                            + "\n§7(Run §e/va ignoredrop " + item
                                                            + "§7 again to re-enable)"));
                                        }
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("listignore")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (ignoredRareDrops.isEmpty()) {
                                    mc.player.sendSystemMessage(Component.literal(
                                            "§b[LiveVA] §7Ignored Rare Drops list is §aempty§7!"));
                                } else {
                                    mc.player.sendSystemMessage(Component.literal(
                                            "§b§lIgnored Rare Drops: §7(" + ignoredRareDrops.size() + " items)"));
                                    for (String ignored : ignoredRareDrops) {
                                        MutableComponent entry = Component
                                                .literal("§7- §e" + ignored + " ")
                                                .append(Component.literal("§c[✖ Remove]").withStyle(style -> style
                                                        .withClickEvent(
                                                                new ClickEvent.RunCommand("/va ignoredrop " + ignored))
                                                        .withHoverEvent(new HoverEvent.ShowText(
                                                                Component.literal(
                                                                        "§cClick to stop ignoring " + ignored)))));
                                        mc.player.sendSystemMessage(entry);
                                    }
                                }
                                return 1;
                            }))
                    .then(ClientCommands.literal("clearignore")
                            .executes(context -> {
                                int count = ignoredRareDrops.size();
                                ignoredRareDrops.clear();
                                saveIgnoredDrops();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] Cleared §e" + count + " §aitem(s) from ignored drops list!"));
                                return 1;
                            })));

            dispatcher.register(ClientCommands.literal("lads")
                    .executes(context -> {
                        showAds = !showAds;
                        saveConfig();
                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                "§a[LiveVA] Ads are now " + (showAds ? "§aON" : "§cOFF")));
                        return 1;
                    }));

            dispatcher.register(ClientCommands.literal("rtca")
                    .executes(context -> {
                        Minecraft mc = Minecraft.getInstance();
                        String user = mc.getUser() != null ? mc.getUser().getName() : "";
                        if (!user.isEmpty()) {
                            handleMaxclassCommand(mc, null, user, null);
                        }
                        return 1;
                    })
                    .then(ClientCommands.argument("player", StringArgumentType.word())
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                String target = StringArgumentType.getString(context, "player");
                                handleMaxclassCommand(mc, null, target, null);
                                return 1;
                            })));

            // --- Dynamic addon toggle: /va dance ---
            for (LiveVaAddon addon : loadedAddons) {
                if (addon.getAddonName().equalsIgnoreCase("DancingSquared")) {
                    final LiveVaAddon dancingAddon = addon;
                    dispatcher.register(ClientCommands.literal("va")
                            .then(ClientCommands.literal("dance")
                                    .executes(context -> {
                                        boolean newState = dancingAddon.toggle();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] DancingSquared is now: " + (newState ? "§aON" : "§cOFF")));
                                        return 1;
                                    })));
                    break;
                }
            }
        });

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay)
                return;
            Minecraft client = Minecraft.getInstance();
            if (client.player == null)
                return;

            String text = ChatFormatting.stripFormatting(message.getString()).trim();
            addMessageToHistory(text);
            BotCoordinator.onChatReceived(client, text, boomTemplate, welcomeTemplate);
            trackLiveBankFromChat(client, text);
            DowntimeManager.onChatMessage(client, text);

            if (isWaitingForPartyListForClass && System.currentTimeMillis() - partyListClassRequestTime < 3500) {
                if (text.contains("--------------------------------------------------")) {
                    if (!partyMembersForClass.isEmpty()) {
                        isWaitingForPartyListForClass = false;
                        client.player.sendSystemMessage(Component.literal("§a[LiveVA] Processing party classes..."));
                        processPartyClasses(new ArrayList<>(partyMembersForClass));
                        partyMembersForClass.clear();
                    }
                } else {
                    boolean isHeader = text.contains("Party Leader:") || text.contains("Party Moderators:")
                            || text.contains("Party Members:");
                    boolean isContinuation = (text.contains("●") || text.contains("⚬")) && !text.contains(":");

                    if (isHeader || isContinuation) {
                        String data = text;
                        if (isHeader) {
                            String[] parts = text.split(":", 2);
                            data = parts.length > 1 ? parts[1] : "";
                        }

                        if (!data.isEmpty()) {
                            String[] names = data.split("[●⚬•]");
                            for (String n : names) {
                                String clean = n.replaceAll("\\[.*?\\]", "").trim();
                                clean = clean.replaceAll("[,]", "").trim();
                                String[] words = clean.split("\\s+");
                                if (words.length > 0) {
                                    String name = words[words.length - 1];
                                    if (name.matches("^[a-zA-Z0-9_]{1,16}$")) {
                                        if (!name.toLowerCase().contains("party")
                                                && !partyMembersForClass.contains(name)) {
                                            partyMembersForClass.add(name);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Matcher classMatcher = CLASS_PATTERN.matcher(text);
            if (classMatcher.find()) {
                String channelPrefix = classMatcher.group(1);
                String sender = classMatcher.group(2);
                boolean isPartyChat = (channelPrefix != null && channelPrefix.trim().equalsIgnoreCase("Party >"))
                        || text.startsWith("Party >");
                boolean isSelf = (client.player != null && sender != null
                        && sender.equalsIgnoreCase(client.player.getName().getString()));

                if (isPartyChat) {
                    triggerPartyClassScan(client, true);
                }
            }

            String lowerTextForSound = text.toLowerCase();

            boolean isModSystemMsg = lowerTextForSound.contains("->") ||
                    lowerTextForSound.contains("[liveva]") ||
                    lowerTextForSound.contains("custom sound triggers:") ||
                    lowerTextForSound.contains("liveva commands:");

            if (!isModSystemMsg) {
                for (SoundRule rule : customSoundRules) {
                    if (rule != null && rule.matches(text)) {
                        playSound(rule.fileName, rule.volume);
                    }
                }
            }

            if (text.contains("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!")) {
                currentPhase = 1;
                lastLocationTracked.clear();
                dungeonClassesMap.clear();
                if (maxorCommand)
                    triggerPartyClassScan(client, false);
            }
            // Class detection fallback for local player
            if (text.contains("You are playing as ")) {
                String detectedClass = "";
                if (text.contains("MAGE"))
                    detectedClass = "Mage";
                else if (text.contains("HEALER"))
                    detectedClass = "Healer";
                else if (text.contains("ARCHER"))
                    detectedClass = "Archer";
                else if (text.contains("BERSERK"))
                    detectedClass = "Berserk";
                else if (text.contains("TANK"))
                    detectedClass = "Tank";

                if (!detectedClass.isEmpty() && client.player != null) {
                    dungeonClassesMap.put(client.player.getName().getString(), detectedClass);
                }
            } else if (text.contains("[BOSS] Maxor") && currentPhase == 0) {
                currentPhase = 1;
                lastLocationTracked.clear();
                dungeonClassesMap.clear();
                if (maxorCommand)
                    triggerPartyClassScan(client, false);
            } else if (text.contains("[BOSS] Storm"))
                currentPhase = 2;
            else if (text.contains("[BOSS] Goldor"))
                currentPhase = 3;
            else if (text.contains("[BOSS] Necron"))
                currentPhase = 4;
            else if (text.contains("[BOSS] Wither King"))
                currentPhase = 5;

            if (text.contains("[BOSS] Storm: I should have known that I stood no chance."))
                currentStage = 1;
            if ((text.contains("(7/7)") || text.contains("(8/8)")) && !text.contains(":"))
                currentStage += 1;

            Matcher rareMatcher = RARE_PATTERN.matcher(text);
            if (rareMatcher.find()) {
                String dropName = rareMatcher.group(1);
                recordSeenDrop(dropName);
                if (!isDropIgnored(dropName)) {
                    sendClickableMessage("RARE DROP", dropName, rareMatcher.group(2), ChatFormatting.YELLOW);
                    autoFlexDrop(client, dropName, "RARE DROP", rareMatcher.group(2));
                }
            }

            Matcher veryRareMatcher = VERY_RARE_PATTERN.matcher(text);
            if (veryRareMatcher.find()) {
                String dropName = veryRareMatcher.group(1);
                recordSeenDrop(dropName);
                if (!isDropIgnored(dropName)) {
                    sendClickableMessage("VERY RARE DROP", dropName, veryRareMatcher.group(2), ChatFormatting.GOLD);
                    autoFlexDrop(client, dropName, "VERY RARE DROP", veryRareMatcher.group(2));
                }
            }

            Matcher crazyMatcher = CRAZY_PATTERN.matcher(text);
            if (crazyMatcher.find()) {
                String dropName = crazyMatcher.group(1);
                recordSeenDrop(dropName);
                if (!isDropIgnored(dropName)) {
                    sendClickableMessage("CRAZY RARE DROP", dropName, crazyMatcher.group(2),
                            ChatFormatting.LIGHT_PURPLE);
                    autoFlexDrop(client, dropName, "CRAZY RARE DROP", crazyMatcher.group(2));
                }
            }

            Matcher insaneMatcher = INSANE_PATTERN.matcher(text);
            if (insaneMatcher.find()) {
                String dropName = insaneMatcher.group(1);
                recordSeenDrop(dropName);
                if (!isDropIgnored(dropName)) {
                    sendClickableMessage("INSANE DROP", dropName, insaneMatcher.group(2), ChatFormatting.RED);
                    autoFlexDrop(client, dropName, "INSANE DROP", insaneMatcher.group(2));
                }
            }

            if (powerCommand) {
                Matcher powerMatcher = POWER_PATTERN.matcher(text);
                if (powerMatcher.find()) {
                    String group1 = powerMatcher.group(1);
                    String sender = powerMatcher.group(2);
                    String target = powerMatcher.group(3) != null ? powerMatcher.group(3) : sender;

                    String prefixStr = (group1 == null) ? "" : group1.toLowerCase();
                    if (prefixStr.contains("guild") && !powerGuild)
                        return;
                    if (prefixStr.contains("party") && !powerParty)
                        return;
                    if (!prefixStr.contains("guild") && !prefixStr.contains("party") && !prefixStr.contains("from")
                            && !powerPublic)
                        return;

                    String channelPref = "pc ";
                    if (group1 != null) {
                        if (group1.startsWith("Guild"))
                            channelPref = "gc ";
                        else if (group1.startsWith("From"))
                            channelPref = "msg " + sender + " ";
                    } else if (!text.startsWith("Party") && !text.startsWith("Guild") && !text.startsWith("From")) {
                        channelPref = "ac ";
                    }
                    final String channelPrefix = channelPref;
                    String channelType = BotCoordinator.normalizeChannel(group1, text);

                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, sender, "power", target,
                            (task, cmdKey) -> fetchPowerFallback(client, target, channelPrefix, task, cmdKey));
                }
            }

            if (coinsCommand) {
                Matcher coinsMatcher = COINS_PATTERN.matcher(text);
                if (coinsMatcher.find()) {
                    String group1 = coinsMatcher.group(1);
                    String sender = coinsMatcher.group(2);
                    String target = coinsMatcher.group(3) != null ? coinsMatcher.group(3) : sender;

                    String prefixStr = (group1 == null) ? "" : group1.toLowerCase();
                    if (prefixStr.contains("guild") && !coinsGuild)
                        return;
                    if (prefixStr.contains("party") && !coinsParty)
                        return;
                    if (!prefixStr.contains("guild") && !prefixStr.contains("party") && !prefixStr.contains("from")
                            && !coinsPublic)
                        return;

                    String channelPref = "pc ";
                    if (group1 != null) {
                        if (group1.startsWith("Guild"))
                            channelPref = "gc ";
                        else if (group1.startsWith("From"))
                            channelPref = "msg " + sender + " ";
                    } else if (!text.startsWith("Party") && !text.startsWith("Guild") && !text.startsWith("From")) {
                        channelPref = "ac ";
                    }
                    final String channelPrefix = channelPref;
                    String channelType = BotCoordinator.normalizeChannel(group1, text);

                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, sender, "purse", target,
                            (task, cmdKey) -> handleCoinsCommand(client, target, channelPrefix, task, cmdKey));
                }
            }

            if (bankCommand) {
                Matcher bankMatcher = BANK_PATTERN.matcher(text);
                if (bankMatcher.find()) {
                    String group1 = bankMatcher.group(1);
                    String sender = bankMatcher.group(2);
                    String bankType = bankMatcher.group(3);
                    String target = bankMatcher.group(4) != null ? bankMatcher.group(4) : sender;

                    String prefixStr = (group1 == null) ? "" : group1.toLowerCase();
                    if (prefixStr.contains("guild") && !bankGuild)
                        return;
                    if (prefixStr.contains("party") && !bankParty)
                        return;
                    if (!prefixStr.contains("guild") && !prefixStr.contains("party") && !prefixStr.contains("from")
                            && !bankPublic)
                        return;

                    String channelPref = "pc ";
                    if (group1 != null) {
                        if (group1.startsWith("Guild"))
                            channelPref = "gc ";
                        else if (group1.startsWith("From"))
                            channelPref = "msg " + sender + " ";
                    } else if (!text.startsWith("Party") && !text.startsWith("Guild") && !text.startsWith("From")) {
                        channelPref = "ac ";
                    }
                    final String channelPrefix = channelPref;
                    String channelType = BotCoordinator.normalizeChannel(group1, text);

                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, sender, "bank", target,
                            (task, cmdKey) -> handleBankCommand(client, target, channelPrefix, bankType, task, cmdKey));
                }
            }

            if (maxclassCommand) {
                Matcher maxclassMatcher = MAXCLASS_PATTERN.matcher(text);
                if (maxclassMatcher.find()) {
                    String channel = maxclassMatcher.group(1);
                    String sender = maxclassMatcher.group(2);
                    String targetUser = maxclassMatcher.group(3);
                    if (targetUser == null || targetUser.trim().isEmpty()) {
                        targetUser = sender;
                    }
                    String channelPref = "pc ";
                    if (channel != null) {
                        if (channel.startsWith("Guild"))
                            channelPref = "gc ";
                        else if (channel.startsWith("From"))
                            channelPref = "msg " + sender + " ";
                    } else if (!text.startsWith("Party") && !text.startsWith("Guild") && !text.startsWith("From")) {
                        channelPref = "ac ";
                    }
                    final String channelPrefix = channelPref;
                    final String finalTargetUser = targetUser;
                    String channelType = BotCoordinator.normalizeChannel(channel, text);

                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, sender, "rtca", finalTargetUser,
                            (task, cmdKey) -> executeMaxclassLookup(client, channelPrefix, finalTargetUser, task, cmdKey));
                }
            }

            if (autoAccept) {
                Matcher invMatcher = INVITE_PATTERN.matcher(text);
                if (invMatcher.find()) {
                    String inviter = invMatcher.group(1).toLowerCase();
                    if (whitelist.contains(inviter)) {
                        client.execute(() -> client.player
                                .sendSystemMessage(
                                        Component.literal("§a[LiveVA] Auto-Accepting invite from " + inviter)));
                        SCHEDULER.schedule(() -> {
                            client.execute(() -> {
                                if (client.getConnection() != null) {
                                    client.getConnection().sendCommand("party accept " + inviter);
                                }
                            });
                        }, 800, TimeUnit.MILLISECONDS);
                    }
                }
            }

            if (autoWelcome) {
                Matcher joinMatcher = JOIN_PATTERN.matcher(text);
                if (joinMatcher.find()) {
                    String newPlayer = joinMatcher.group(1);
                    if (!newPlayer.equalsIgnoreCase(client.getUser().getName())) {
                        long now = System.currentTimeMillis();
                        if (now - lastWelcomed.getOrDefault(newPlayer, 0L) > WELCOME_COOLDOWN_MS) {
                            lastWelcomed.put(newPlayer, now);
                            BotCoordinator.scheduleCoordinated(SCHEDULER, client, "party", "system", "welcome", newPlayer,
                                    (task, cmdKey) -> {
                                        String msgToSend = welcomeTemplate.replace("{player}", newPlayer);
                                        BotCoordinator.sendIfUnclaimed(client, task, cmdKey, "pc " + appendAd(msgToSend));
                                    });
                        }
                    }
                }
            }

            Matcher pMatcher = P_PATTERN.matcher(text);
            if (pMatcher.find()) {
                String channel = pMatcher.group(1);
                String requester = pMatcher.group(2);
                boolean allowInvite = false;

                if (channel == null || channel.trim().isEmpty()) {
                    if (publicP)
                        allowInvite = true;
                } else {
                    String ch = channel.trim().toLowerCase();
                    if (ch.equals("guild >") && guildP)
                        allowInvite = true;
                    else if (ch.equals("from") && privateP)
                        allowInvite = true;
                }

                if (allowInvite) {
                    if (isAfk) {
                        long now = System.currentTimeMillis();
                        if (now - lastAfkMsg.getOrDefault(requester, 0L) > AFK_COOLDOWN_MS) {
                            lastAfkMsg.put(requester, now);
                            SCHEDULER.schedule(() -> {
                                client.execute(() -> client.getConnection()
                                        .sendCommand("msg " + requester + " " + appendAd(afkTemplate)));
                            }, 500, TimeUnit.MILLISECONDS);
                        }
                    } else {
                        client.getConnection().sendCommand("p " + requester);
                    }
                }
            }

            if (whoCommand) {
                Matcher whoMatcher = WHO_PATTERN.matcher(text);
                if (whoMatcher.find()) {
                    String channel = whoMatcher.group(1);
                    String sender = whoMatcher.group(2);
                    String myName = client.getUser().getName();

                    if (!sender.equalsIgnoreCase(myName)) {
                        SCHEDULER.schedule(() -> {
                            client.execute(() -> {
                                String msgToSend = whoTemplate.replace("{player}", myName);

                                if (channel == null || channel.trim().isEmpty()) {
                                    client.getConnection().sendCommand("pc " + appendAd(msgToSend));
                                } else {
                                    String ch = channel.trim().toLowerCase();
                                    if (ch.equals("guild >"))
                                        client.getConnection().sendCommand("gc " + appendAd(msgToSend));
                                    else if (ch.equals("party >"))
                                        client.getConnection().sendCommand("pc " + appendAd(msgToSend));
                                    else if (ch.equals("from"))
                                        client.getConnection()
                                                .sendCommand("msg " + sender + " " + appendAd(msgToSend));
                                }
                            });
                        }, 800, TimeUnit.MILLISECONDS);
                    }
                }
            }

            if (mathBot) {
                Matcher mathMatcher = MATH_PATTERN.matcher(text);
                if (mathMatcher.find()) {
                    String channel = mathMatcher.group(1);
                    String user = mathMatcher.group(2);
                    String expr = mathMatcher.group(3);

                    String prefixStr = (channel == null) ? "" : channel.toLowerCase();
                    if (!prefixStr.contains("guild") && !prefixStr.contains("party") && !prefixStr.contains("from")
                            && !mathPublic)
                        return;

                    String ans = safeCalcJava(expr);
                    if (ans != null) {
                        String channelType = BotCoordinator.normalizeChannel(channel, text);
                        String mathTarget = user + "_" + expr.replaceAll("\\s+", "");
                        BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, user, "math", mathTarget,
                                (task, cmdKey) -> {
                                    String prefix = (channel == null) ? "" : channel.toLowerCase();
                                    String displayExpr = (expr.length() > 35) ? "Result" : expr;
                                    String cmd;
                                    if (prefix.contains("guild"))
                                        cmd = "gc " + appendAd(user + ", " + displayExpr + " = " + ans);
                                    else if (prefix.contains("party"))
                                        cmd = "pc " + appendAd(user + ", " + displayExpr + " = " + ans);
                                    else if (prefix.contains("from"))
                                        cmd = "msg " + user + " " + appendAd(displayExpr + " = " + ans);
                                    else if (mathPublic)
                                        cmd = "ac " + appendAd(user + ", " + displayExpr + " = " + ans);
                                    else
                                        return;
                                    BotCoordinator.sendIfUnclaimed(client, task, cmdKey, cmd);
                                });
                    }
                }
            }

            if (deathBot) {
                // Ensure it's not a chat message pasted by a player (chat messages have ':')
                if (!text.contains(":")) {
                    Matcher deathMatcher = DEATH_PATTERN.matcher(text);
                    if (deathMatcher.find() && !text.toLowerCase().contains("disconnected")) {
                        String deadPlayer = deathMatcher.group(1);
                        String lowerName = deadPlayer.toLowerCase();
                        boolean isIgnoredName = lowerName.equals("you") || lowerName.equals("party")
                                || lowerName.equals("guild") || lowerName.equals("from") || lowerName.equals("to")
                                || lowerName.equals(client.getUser().getName().toLowerCase());

                        if (!isIgnoredName) {
                            BotCoordinator.scheduleCoordinated(SCHEDULER, client, "party", "system", "death", deadPlayer,
                                    (task, cmdKey) -> {
                                        String boomMsgToSend = boomTemplate.replace("{player}", deadPlayer);
                                        BotCoordinator.sendIfUnclaimed(client, task, cmdKey, "pc " + appendAd(boomMsgToSend));
                                    });
                        }
                    }
                }
            }
        });

        KeyMapping.Category categoryName = KeyMapping.Category
                .register(Identifier.fromNamespaceAndPath("liveva", "category"));
        openMenuKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("Open VA Menu", InputConstants.KEY_RSHIFT, categoryName));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != null && client.level != lastWorld) {
                lastWorld = client.level;
                currentPhase = 0;
                currentStage = 0;
                lastLocationTracked.clear();
            }

            while (openMenuKey.consumeClick())
                client.gui.setScreen(new CardVaGuiScreen());

            if (openGuiNextTick) {
                client.gui.setScreen(new CardVaGuiScreen());
                openGuiNextTick = false;
            }
            if (openHudEditorNextTick) {
                client.gui.setScreen(new HudEditorScreen(null));
                openHudEditorNextTick = false;
            }

            if (tickDelay > 0) {
                tickDelay--;
            } else if (tickDelay == 0) {
                if (currentChestScreen != null && !alreadyScanned) {
                    if (scanChestForLoot(client)) {
                        alreadyScanned = true;
                        tickDelay = -1;
                    } else {
                        tickDelay = 5;
                    }
                } else {
                    tickDelay = -1;
                }
            }

            if (client.gui.screen() instanceof ContainerScreen containerScreen) {
                if (currentChestScreen != containerScreen) {
                    currentChestScreen = containerScreen;
                    alreadyScanned = false;
                    String title = containerScreen.getTitle().getString().trim();
                    if (isDungeonChest(title)) {
                        tickDelay = 3;
                    } else {
                        tickDelay = -1;
                    }
                }
            } else {
                currentChestScreen = null;
                tickDelay = -1;
            }

            if (currentPhase > 0) {
                if (dungeonClassesMap.isEmpty() && client.level != null) {
                    retrySaveTick++;
                    if (retrySaveTick >= 20) {
                        retrySaveTick = 0;
                        saveDungeonClassesToFile(client);
                    }
                }
            }

        });
    }

    // --- NAYA FUNCTION: Cloud Data Sync (Har 5 Second Mein Asynchronously Bhejna)
    // ---
    private static void startCloudSyncTask() {
        SCHEDULER.scheduleAtFixedRate(() -> {
            if (pythonUsername == null || pythonUsername.trim().isEmpty()
                    || pythonUsername.equals("YOUR_PYTHON_USERNAME_HERE")) {
                return; // Guard: No overhead on Minecraft main thread if not configured
            }
            Minecraft client = Minecraft.getInstance();
            if (client != null && client.player != null && client.level != null) {

                // Main Thread par data safely extract karna taaki game crash na ho
                client.execute(() -> {
                    try {
                        String playerName = client.getUser().getName();
                        JsonObject root = new JsonObject();

                        // ==========================================
                        // 1. FULL COORDS DATA (Target blocks, Hotbar, etc.)
                        // ==========================================
                        JsonObject coords = new JsonObject();
                        coords.addProperty("x", client.player.getX());
                        coords.addProperty("y", client.player.getY());
                        coords.addProperty("z", client.player.getZ());
                        coords.addProperty("yaw", client.player.getYRot());
                        coords.addProperty("pitch", client.player.getXRot());
                        coords.addProperty("world", client.level.dimension().identifier().toString());
                        coords.addProperty("biome", client.level.getBiome(client.player.blockPosition())
                                .unwrapKey().map(key -> key.identifier().toString()).orElse("unknown"));
                        coords.addProperty("uuid", client.player.getStringUUID());
                        coords.addProperty("username", playerName);

                        String targetBlockName = "none";
                        String targetBlockId = "none";
                        String targetBlockStates = "none";
                        int targetX = 0, targetY = 0, targetZ = 0;

                        if (client.hitResult != null
                                && client.hitResult.getType() == HitResult.Type.BLOCK) {
                            BlockHitResult blockHit = (BlockHitResult) client.hitResult;
                            BlockPos blockPos = blockHit.getBlockPos();
                            BlockState state = client.level.getBlockState(blockPos);

                            targetX = blockPos.getX();
                            targetY = blockPos.getY();
                            targetZ = blockPos.getZ();
                            targetBlockName = state.getBlock().getName().getString();
                            targetBlockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();

                            StringBuilder props = new StringBuilder();
                            for (Property<?> prop : state.getProperties()) {
                                props.append(prop.getName()).append("=").append(state.getValue(prop).toString())
                                        .append(",");
                            }
                            if (props.length() > 0)
                                targetBlockStates = props.substring(0, props.length() - 1);
                        }

                        coords.addProperty("target_block_name", targetBlockName);
                        coords.addProperty("target_block_id", targetBlockId);
                        coords.addProperty("target_block_states", targetBlockStates);
                        coords.addProperty("target_x", targetX);
                        coords.addProperty("target_y", targetY);
                        coords.addProperty("target_z", targetZ);

                        String heldItemId = "minecraft:air";
                        String heldItemName = "Air";
                        int heldItemCount = 0;
                        ItemStack heldItem = client.player.getMainHandItem();
                        if (heldItem != null && !heldItem.isEmpty()) {
                            heldItemId = BuiltInRegistries.ITEM.getKey(heldItem.getItem()).toString();
                            heldItemName = heldItem.getHoverName().getString();
                            heldItemCount = heldItem.getCount();
                        }

                        coords.addProperty("held_item_id", heldItemId);
                        coords.addProperty("held_item_name", heldItemName);
                        coords.addProperty("held_item_count", heldItemCount);

                        JsonArray hotbarArr = new JsonArray();
                        for (int i = 0; i < 9; i++) {
                            ItemStack stack = client.player.getInventory().getItem(i);
                            JsonObject slotObj = new JsonObject();
                            slotObj.addProperty("slot", i);
                            if (stack != null && !stack.isEmpty()) {
                                slotObj.addProperty("id",
                                        BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                                slotObj.addProperty("name", stack.getHoverName().getString());
                                slotObj.addProperty("count", stack.getCount());
                            } else {
                                slotObj.addProperty("id", "minecraft:air");
                                slotObj.addProperty("name", "Air");
                                slotObj.addProperty("count", 0);
                            }
                            hotbarArr.add(slotObj);
                        }
                        coords.add("hotbar", hotbarArr);
                        root.add("coords", coords);

                        // ==========================================
                        // 2. CHAT DATA
                        // ==========================================
                        JsonArray chatArr = new JsonArray();
                        synchronized (chatHistory) {
                            for (String msg : chatHistory)
                                chatArr.add(msg);
                        }
                        root.add("chat", chatArr);

                        // ==========================================
                        // 3. FULL EXTRA DATA (Players, Entities, Sounds)
                        // ==========================================
                        JsonObject extra = new JsonObject();
                        JsonArray playersArr = new JsonArray();
                        for (Player p : client.level.players()) {
                            if (p == client.player)
                                continue;
                            double dist = client.player.distanceTo(p);
                            if (dist > 64)
                                continue;
                            JsonObject pObj = new JsonObject();
                            String pName = p.getName().getString();
                            pObj.addProperty("name", pName);
                            pObj.addProperty("class", dungeonClassesMap.getOrDefault(pName, "Unknown"));
                            pObj.addProperty("dist", dist);
                            pObj.addProperty("x", p.getX());
                            pObj.addProperty("y", p.getY());
                            pObj.addProperty("z", p.getZ());
                            playersArr.add(pObj);
                        }
                        extra.add("nearby_players", playersArr);

                        JsonArray entitiesArr = new JsonArray();
                        for (Entity e : client.level.entitiesForRendering()) {
                            if (e instanceof Player || e == client.player)
                                continue;
                            double dist = client.player.distanceTo(e);
                            if (dist > 32)
                                continue;
                            JsonObject eObj = new JsonObject();
                            eObj.addProperty("type", e.getType().getDescription().getString());
                            eObj.addProperty("name", e.hasCustomName() ? e.getCustomName().getString() : "none");
                            eObj.addProperty("id", e.getId());
                            eObj.addProperty("dist", dist);
                            entitiesArr.add(eObj);
                        }
                        extra.add("nearby_entities", entitiesArr);

                        JsonArray soundsArr = new JsonArray();
                        synchronized (recentSounds) {
                            for (String s : recentSounds)
                                soundsArr.add(s);
                        }
                        extra.add("recent_sounds", soundsArr);

                        JsonObject classesObj = new JsonObject();
                        dungeonClassesMap.forEach(classesObj::addProperty);
                        extra.add("dungeon_classes", classesObj);

                        root.add("extra", extra);

                        // ==========================================
                        // 4. FULL TAB & SCOREBOARD DATA
                        // ==========================================
                        JsonObject tabData = new JsonObject();
                        JsonArray tablistArr = new JsonArray();
                        if (client.getConnection() != null) {
                            for (net.minecraft.client.multiplayer.PlayerInfo entry : client.getConnection()
                                    .getOnlinePlayers()) {
                                if (entry.getProfile() != null) {
                                    String name = entry.getProfile().name();
                                    if (name != null && !name.isEmpty())
                                        tablistArr.add(ChatFormatting.stripFormatting(name).trim());
                                }
                            }
                        }
                        tabData.add("tablist", tablistArr);

                        JsonObject scoreboardData = new JsonObject();
                        scoreboardData.addProperty("title", "Unknown");
                        JsonArray linesArr = new JsonArray();
                        try {
                            net.minecraft.world.scores.Scoreboard scoreboard = client.level.getScoreboard();
                            if (scoreboard != null && !scoreboard.getObjectives().isEmpty()) {
                                net.minecraft.world.scores.Objective objective = scoreboard.getObjectives()
                                        .iterator().next();
                                scoreboardData.addProperty("title",
                                        ChatFormatting.stripFormatting(objective.getDisplayName().getString()));
                                for (net.minecraft.world.scores.PlayerTeam team : scoreboard.getPlayerTeams()) {
                                    String prefix = team.getPlayerPrefix().getString();
                                    String suffix = team.getPlayerSuffix().getString();
                                    StringBuilder pStr = new StringBuilder();
                                    for (String p : team.getPlayers())
                                        pStr.append(p);
                                    String line = ChatFormatting.stripFormatting(prefix + pStr.toString() + suffix)
                                            .trim();
                                    if (!line.isEmpty() && !line.startsWith("?") && line.length() > 1) {
                                        linesArr.add(line);
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                        scoreboardData.add("lines", linesArr);
                        tabData.add("scoreboard", scoreboardData);
                        root.add("tab", tabData);

                        // Remote cloud upload disabled in public source export.
                    } catch (Exception e) {
                        LOGGER.error("Error building Cloud Sync JSON", e);
                    }
                });
            }
        }, 0, 5, TimeUnit.SECONDS);
    }

    private static void saveDungeonClassesToFile(Minecraft client) {
        boolean foundAny = false;
        List<String> lines = new ArrayList<>();

        if (client.getConnection() != null) {
            for (net.minecraft.client.multiplayer.PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
                if (entry.getProfile() != null) {
                    String profileName = entry.getProfile().name() != null ? entry.getProfile().name() : "Unknown";

                    String display = "";
                    if (entry.getTabListDisplayName() != null) {
                        display += entry.getTabListDisplayName().getString().replaceAll("§.", "");
                    }
                    if (client.level != null && !profileName.equals("Unknown")) {
                        net.minecraft.world.scores.PlayerTeam team = client.level.getScoreboard()
                                .getPlayersTeam(profileName);
                        if (team != null) {
                            display += " " + team.getPlayerPrefix().getString().replaceAll("§.", "") + " "
                                    + team.getPlayerSuffix().getString().replaceAll("§.", "");
                        }
                    }

                    String pClass = parseClassFromText(display);

                    if (!pClass.isEmpty() && !profileName.equals("Unknown")) {
                        dungeonClassesMap.put(profileName, pClass);
                        lines.add(profileName + "=" + pClass);
                        foundAny = true;
                    }
                }
            }
        }

        if (foundAny) {
            final List<String> linesToSave = new ArrayList<>(lines);
            SCHEDULER.execute(() -> {
                try {
                    Files.write(DUNGEON_CLASSES_FILE, linesToSave);
                    client.execute(() -> {
                        if (client.player != null) {
                            client.player.sendSystemMessage(
                                    Component.literal("§a[LiveVA] Dungeon Class Data Saved to File!"));
                        }
                    });
                } catch (Exception e) {
                    LOGGER.error("Failed to save dungeon classes to TXT file", e);
                }
            });
        }
    }

    private static void loadDungeonClassesFromFile() {
        dungeonClassesMap.clear();
        try {
            if (Files.exists(DUNGEON_CLASSES_FILE)) {
                for (String line : Files.readAllLines(DUNGEON_CLASSES_FILE)) {
                    if (line.contains("=")) {
                        String[] parts = line.split("=");
                        if (parts.length == 2) {
                            dungeonClassesMap.put(parts[0].trim(), parts[1].trim());
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load dungeon classes from TXT file", e);
        }
    }

    // ==========================================
    // UTILITY METHODS
    // ==========================================

    private static void addMessageToHistory(String msg) {
        synchronized (chatHistory) {
            String timeStr = java.time.LocalTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"));
            String safeMsg = ("[" + timeStr + "] " + msg).replace("\\", "\\\\").replace("\"", "\\\"");
            chatHistory.add(safeMsg);
            if (chatHistory.size() > MAX_MESSAGES) {
                chatHistory.remove(0);
            }
        }
    }

    public static void addSoundToHistory(String soundId) {
        synchronized (recentSounds) {
            recentSounds.add(soundId);
            if (recentSounds.size() > MAX_SOUNDS) {
                recentSounds.remove(0);
            }
        }
    }

    private static void fetchCoflnetKeyIfNeeded() {
        // External API key fetch omitted in public source export.
    }

    private static volatile long lastPriceFetchTime = 0;
    private static final java.util.concurrent.atomic.AtomicBoolean isFetchingPrices = new java.util.concurrent.atomic.AtomicBoolean(
            false);

    private static void loadPricesFromDisk() {
        try {
            if (Files.exists(PRICES_FILE)) {
                try (java.io.BufferedReader reader = Files.newBufferedReader(PRICES_FILE, StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.startsWith("#") || !line.contains("="))
                            continue;
                        int eq = line.indexOf('=');
                        if (eq > 0) {
                            try {
                                livePrices.put(line.substring(0, eq).trim(),
                                        Long.parseLong(line.substring(eq + 1).trim()));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
                lastPriceFetchTime = Files.getLastModifiedTime(PRICES_FILE).toMillis();
                LOGGER.info("[LiveVA] Loaded " + livePrices.size() + " cached prices from disk.");
            }
        } catch (Exception e) {
            LOGGER.error("[LiveVA] Failed to load prices from disk", e);
        }
    }

    public static void ensureLivePrices() {
        long now = System.currentTimeMillis();
        // 10-second TTL cache: agar 10s ke andar call aati hai, do not re-fetch
        if (lastPriceFetchTime > 0 && (now - lastPriceFetchTime < 10_000L) && !livePrices.isEmpty()) {
            return;
        }
        // Atomic guard: duplicate overlapping async fetches prevent karna
        if (isFetchingPrices.compareAndSet(false, true)) {
            SCHEDULER.execute(() -> {
                try {
                    fetchPricesFromApis();
                } finally {
                    isFetchingPrices.set(false);
                }
            });
        }
    }

    private static void startPriceUpdateTask() {
        // Initial price fetch on startup ONLY if local cache is empty
        if (livePrices.isEmpty()) {
            ensureLivePrices();
        }
    }

    public static synchronized void fetchPricesFromApis() {
        long now = System.currentTimeMillis();
        if (lastPriceFetchTime > 0 && (now - lastPriceFetchTime < 10_000L) && !livePrices.isEmpty()) {
            return;
        }

        LOGGER.info("[LiveVA] Fetching Live Prices (Bazaar sellPrice + HySky LowestBINs)...");
        Map<String, Long> freshPrices = new HashMap<>();

        // External price API calls omitted in public source export (uses local cached prices).

        // 3. Map display names from API_ITEM_IDS
        for (Map.Entry<String, String> entry : API_ITEM_IDS.entrySet()) {
            String displayName = entry.getKey();
            String internalId = entry.getValue();
            if (freshPrices.containsKey(internalId)) {
                freshPrices.put(displayName, freshPrices.get(internalId));
            }
        }

        if (!freshPrices.isEmpty()) {
            livePrices.putAll(freshPrices);
            lastPriceFetchTime = System.currentTimeMillis();

            // Stream write to liveva_prices.txt without intermediate ArrayList memory
            // allocations
            try (java.io.BufferedWriter writer = Files.newBufferedWriter(PRICES_FILE, StandardCharsets.UTF_8)) {
                writer.write("# LiveVA Price Cache - Updated at " + new java.util.Date().toString()
                        + " (Bazaar sellPrice + HySky LowestBINs)");
                writer.newLine();
                for (Map.Entry<String, Long> entry : freshPrices.entrySet()) {
                    writer.write(entry.getKey());
                    writer.write('=');
                    writer.write(Long.toString(entry.getValue()));
                    writer.newLine();
                }
                LOGGER.info("[LiveVA] Successfully saved " + freshPrices.size() + " items to " + PRICES_FILE);
            } catch (Exception e) {
                LOGGER.error("[LiveVA] Failed to save prices file", e);
            }
        }
    }

    private static String formatPriceNum(long amount) {
        if (amount >= 1_000_000) {
            double inM = amount / 1_000_000.0;
            return (inM == (long) inM) ? String.format("%dM", (long) inM) : String.format("%.1fM", inM);
        } else if (amount >= 1_000) {
            double inK = amount / 1_000.0;
            return (inK == (long) inK) ? String.format("%dK", (long) inK) : String.format("%.1fK", inK);
        }
        return amount + " coins";
    }

    private String formatProfit(long amount) {
        if (amount >= 1_000_000) {
            double inM = amount / 1_000_000.0;
            return (inM == (long) inM) ? String.format("+%dM", (long) inM) : String.format("+%.1fM", inM);
        } else if (amount >= 1_000) {
            double inK = amount / 1_000.0;
            return (inK == (long) inK) ? String.format("+%dK", (long) inK) : String.format("+%.1fK", inK);
        }
        return "+" + amount;
    }

    private static long getChestCost(String itemName) {
        switch (itemName) {
            case "Dark Claymore":
                return 150_000_000L;
            case "Necron's Handle":
                return 100_000_000L;
            case "Implosion":
            case "Wither Shield":
            case "Shadow Warp":
                return 50_000_000L;
            case "Giant's Sword":
                return 25_000_000L;
            case "Fifth Master Star":
                return 9_000_000L;
            case "Fourth Master Star":
                return 8_000_000L;
            case "Third Master Star":
                return 7_000_000L;
            case "Second Master Star":
                return 6_000_000L;
            case "First Master Star":
                return 5_000_000L;
            case "Recombobulator 3000":
                return 6_000_000L;
            case "Spirit Wing":
                return 2_000_000L;
            case "Spirit Bone":
                return 1_500_000L;
            case "Spirit Mask":
                return 1_000_000L;
            default:
                return 0L;
        }
    }

    private static long getEstimatedMarketValue(String itemName) {
        if (livePrices.containsKey(itemName)) {
            return livePrices.get(itemName);
        }
        switch (itemName) {
            case "Necron's Handle":
                return 750_000_000L;
            case "Implosion":
            case "Wither Shield":
            case "Shadow Warp":
                return 120_000_000L;
            case "Giant's Sword":
                return 130_000_000L;
            case "Dark Claymore":
                return 110_000_000L;
            case "Fifth Master Star":
                return 40_000_000L;
            case "Fourth Master Star":
                return 25_000_000L;
            case "Third Master Star":
                return 15_000_000L;
            case "Recombobulator 3000":
                return 11_000_000L;
            default:
                return 10_000_000L;
        }
    }

    private void autoFlexDrop(Minecraft client, String itemName, String dropType, String magicFind) {
        SCHEDULER.schedule(() -> {
            client.execute(() -> {
                if (client.getConnection() != null) {
                    String mfStr = (magicFind != null && !magicFind.isEmpty())
                            ? (" (+" + magicFind + "% Magic Find)")
                            : "";
                    String flexMsg = dropType + " (" + itemName + ")" + mfStr;
                    if (chatAll)
                        client.getConnection().sendChat(appendAd(flexMsg));
                    if (chatParty)
                        client.getConnection().sendCommand("pc " + appendAd(flexMsg));
                    if (chatGuild)
                        client.getConnection().sendCommand("gc " + appendAd(flexMsg));
                    client.gui.hud.setSubtitle(Component.literal("§6Found " + itemName + "!"));
                    client.gui.hud.setTitle(Component.literal("§d§l" + dropType));
                    LiveHudManager.triggerRngHud(
                            "§d§l" + dropType,
                            "§6Found " + itemName + "!",
                            mfStr.isEmpty() ? "" : "§b" + mfStr.trim());
                }
            });
        }, 500, TimeUnit.MILLISECONDS);
    }

    private boolean isDungeonChest(String title) {
        if (title == null || title.isEmpty())
            return false;
        String lowerTitle = ChatFormatting.stripFormatting(title).toLowerCase().trim();
        if (lowerTitle.contains("auction") || lowerTitle.contains("bid") || lowerTitle.contains("browser")
                || lowerTitle.contains("manage") || lowerTitle.contains("view") || lowerTitle.contains("bank")
                || lowerTitle.contains("profile") || lowerTitle.contains("trade") || lowerTitle.contains("storage")
                || lowerTitle.contains("wardrobe") || lowerTitle.contains("recipe") || lowerTitle.contains("collection")) {
            return false;
        }
        for (String chestName : CHEST_NAMES) {
            if (lowerTitle.contains(chestName))
                return true;
        }
        return lowerTitle.contains("catacombs") || lowerTitle.contains("croesus");
    }

    private static boolean isValidChestButton(ItemStack button) {
        if (button == null || button.isEmpty())
            return false;
        String buttonName = ChatFormatting.stripFormatting(button.getHoverName().getString()).toLowerCase().trim();
        if (buttonName.contains("open") || buttonName.contains("chest") || buttonName.contains("reward") || buttonName.contains("click")) {
            return true;
        }
        List<String> lore = getItemLore(button);
        for (String line : lore) {
            String stripped = ChatFormatting.stripFormatting(line).toLowerCase();
            if (stripped.contains("click to open") || stripped.contains("already opened") || stripped.contains("cost:")
                    || stripped.contains("free") || (stripped.contains("cost") && stripped.contains("coin"))) {
                return true;
            }
        }
        return false;
    }

    private static final Pattern ESSENCE_PATTERN = Pattern.compile("(?i)^([A-Za-z]+)\\s+Essence(?:\\s+x(\\d+))?");
    private static final Set<String> WORTHLESS_ITEMS = Set.of(
            "DUNGEON_DISC_1", "DUNGEON_DISC_2", "DUNGEON_DISC_3", "DUNGEON_DISC_4", "DUNGEON_DISC_5",
            "MAXOR_THE_FISH", "STORM_THE_FISH", "GOLDOR_THE_FISH",
            "ENCHANTMENT_ULTIMATE_NO_PAIN_NO_GAIN_1", "ENCHANTMENT_ULTIMATE_NO_PAIN_NO_GAIN_2",
            "ENCHANTMENT_ULTIMATE_NO_PAIN_NO_GAIN_3", "ENCHANTMENT_ULTIMATE_NO_PAIN_NO_GAIN_4",
            "ENCHANTMENT_ULTIMATE_NO_PAIN_NO_GAIN_5", "ENCHANTMENT_ULTIMATE_COMBO_1",
            "ENCHANTMENT_ULTIMATE_COMBO_2", "ENCHANTMENT_ULTIMATE_COMBO_3",
            "ENCHANTMENT_ULTIMATE_COMBO_4", "ENCHANTMENT_ULTIMATE_COMBO_5",
            "ENCHANTMENT_ULTIMATE_BANK_1", "ENCHANTMENT_ULTIMATE_BANK_2",
            "ENCHANTMENT_ULTIMATE_BANK_3", "ENCHANTMENT_ULTIMATE_BANK_4",
            "ENCHANTMENT_ULTIMATE_BANK_5", "ENCHANTMENT_ULTIMATE_JERRY_1",
            "ENCHANTMENT_ULTIMATE_JERRY_2", "ENCHANTMENT_ULTIMATE_JERRY_3",
            "ENCHANTMENT_ULTIMATE_JERRY_4", "ENCHANTMENT_ULTIMATE_JERRY_5",
            "ENCHANTMENT_FEATHER_FALLING_6", "ENCHANTMENT_FEATHER_FALLING_7",
            "ENCHANTMENT_FEATHER_FALLING_8", "ENCHANTMENT_FEATHER_FALLING_9",
            "ENCHANTMENT_FEATHER_FALLING_10", "ENCHANTMENT_INFINITE_QUIVER_6",
            "ENCHANTMENT_INFINITE_QUIVER_7", "ENCHANTMENT_INFINITE_QUIVER_8",
            "ENCHANTMENT_INFINITE_QUIVER_9", "ENCHANTMENT_INFINITE_QUIVER_10");

    public static List<String> getItemLore(ItemStack stack) {
        List<String> list = new ArrayList<>();
        if (stack == null || stack.isEmpty())
            return list;
        try {
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore != null) {
                for (Component line : lore.styledLines()) {
                    list.add(line.getString());
                }
            }
        } catch (Throwable ignored) {
        }
        return list;
    }

    public static String getSkyblockItemId(ItemStack stack) {
        if (stack == null || stack.isEmpty())
            return "";
        try {
            CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
            if (customData != null) {
                CompoundTag tag = customData.copyTag();
                if (tag.contains("ExtraAttributes")) {
                    Optional<CompoundTag> extraOpt = tag.getCompound("ExtraAttributes");
                    if (extraOpt.isPresent()) {
                        CompoundTag extra = extraOpt.get();
                        String id = extra.getString("id").orElse("");
                        if ("ENCHANTED_BOOK".equals(id) && extra.contains("enchantments")) {
                            Optional<CompoundTag> enchantsOpt = extra.getCompound("enchantments");
                            if (enchantsOpt.isPresent()) {
                                CompoundTag enchants = enchantsOpt.get();
                                Optional<String> firstEnchant = enchants.keySet().stream().findFirst();
                                if (firstEnchant.isPresent()) {
                                    String enc = firstEnchant.get();
                                    int lvl = enchants.getInt(enc).orElse(1);
                                    return "ENCHANTMENT_" + enc.toUpperCase(Locale.ENGLISH) + "_" + lvl;
                                }
                            }
                        }
                        if (!id.isEmpty())
                            return id;
                    }
                }
                if (tag.contains("id")) {
                    return tag.getString("id").orElse("");
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    public static final Pattern SHARD_PATTERN = Pattern.compile("(?i)^([A-Za-z ]+?)\\s+Shards?(?:\\s+x(\\d+))?$");

    private static int romanToInt(String s) {
        if (s == null)
            return 0;
        switch (s.trim().toUpperCase(Locale.ENGLISH)) {
            case "I":
                return 1;
            case "II":
                return 2;
            case "III":
                return 3;
            case "IV":
                return 4;
            case "V":
                return 5;
            case "VI":
                return 6;
            case "VII":
                return 7;
            case "VIII":
                return 8;
            case "IX":
                return 9;
            case "X":
                return 10;
            default:
                try {
                    return Integer.parseInt(s.trim());
                } catch (Exception e) {
                    return 0;
                }
        }
    }

    public static String bookLoreToApiId(String enchantLine) {
        if (enchantLine == null || enchantLine.isEmpty())
            return "";
        String clean = ChatFormatting.stripFormatting(enchantLine).trim();
        String[] parts = clean.split("\\s+");
        if (parts.length >= 2) {
            String roman = parts[parts.length - 1];
            int level = romanToInt(roman);
            if (level > 0) {
                StringBuilder name = new StringBuilder("ENCHANTMENT_");
                for (int p = 0; p < parts.length - 1; p++) {
                    if (p > 0)
                        name.append("_");
                    name.append(parts[p].toUpperCase(Locale.ENGLISH));
                }
                name.append("_").append(level);
                String id = name.toString();
                if (!livePrices.containsKey(id)) {
                    String alt = id.replace("ENCHANTMENT_", "ENCHANTMENT_ULTIMATE_");
                    if (livePrices.containsKey(alt))
                        return alt;
                }
                return id;
            }
        }
        return "";
    }

    private static long getShardPrice(String shardBase, String sbId) {
        if (sbId != null && !sbId.isEmpty() && livePrices.containsKey(sbId)) {
            return livePrices.get(sbId);
        }
        if (shardBase != null && !shardBase.isEmpty()) {
            String cleanBase = shardBase.toUpperCase(Locale.ENGLISH).replace(" ", "_");
            if (livePrices.containsKey("SHARD_" + cleanBase)) {
                return livePrices.get("SHARD_" + cleanBase);
            }
            if (livePrices.containsKey(cleanBase + "_SHARD")) {
                return livePrices.get(cleanBase + "_SHARD");
            }
            if (livePrices.containsKey(cleanBase + "_SHARDS")) {
                return livePrices.get(cleanBase + "_SHARDS");
            }
            if (livePrices.containsKey(cleanBase)) {
                return livePrices.get(cleanBase);
            }
        }
        if (livePrices.containsKey(shardBase + " Shard")) {
            return livePrices.get(shardBase + " Shard");
        }
        return 0L;
    }

    public static long parseChestCost(ItemStack stack) {
        if (stack == null || stack.isEmpty())
            return 0L;
        List<String> lore = getItemLore(stack);
        for (String rawLine : lore) {
            String line = ChatFormatting.stripFormatting(rawLine).trim();
            if (line.equalsIgnoreCase("FREE") || line.contains("Free")) {
                return 0L;
            }
            Matcher m = Pattern.compile("(?i)(?:Cost:?\\s*)?([0-9,]+)\\s+Coins").matcher(line);
            if (m.find()) {
                try {
                    String numStr = m.group(1).replace(",", "").trim();
                    return Long.parseLong(numStr);
                } catch (Exception ignored) {
                }
            }
        }
        return 0L;
    }

    public static boolean isKismetRerolled(ItemStack stack) {
        if (stack == null || stack.isEmpty())
            return false;
        List<String> lore = getItemLore(stack);
        for (String rawLine : lore) {
            String line = ChatFormatting.stripFormatting(rawLine).toLowerCase();
            if (line.contains("already rerolled") || line.contains("rerolled!")) {
                return true;
            }
        }
        return false;
    }

    private static long getEssencePrice(String essenceType) {
        if (essenceType == null)
            return 1_000L;
        String typeLower = essenceType.toLowerCase();
        if (livePrices.containsKey("ESSENCE_" + essenceType.toUpperCase(Locale.ENGLISH))) {
            return livePrices.get("ESSENCE_" + essenceType.toUpperCase(Locale.ENGLISH));
        }
        if (livePrices.containsKey(essenceType + " Essence")) {
            return livePrices.get(essenceType + " Essence");
        }
        if (typeLower.contains("wither"))
            return 4_000L;
        if (typeLower.contains("crimson"))
            return 5_000L;
        if (typeLower.contains("dragon"))
            return 3_000L;
        if (typeLower.contains("ice"))
            return 3_000L;
        if (typeLower.contains("undead"))
            return 1_000L;
        if (typeLower.contains("spider"))
            return 1_000L;
        return 2_000L;
    }

    private static String extractEnchantName(List<String> lore) {
        for (String rawLine : lore) {
            String line = ChatFormatting.stripFormatting(rawLine).trim();
            if (line.isEmpty() || line.startsWith("Requires") || line.startsWith("Right-click")
                    || line.startsWith("Common") || line.startsWith("Rare") || line.startsWith("Epic"))
                continue;
            return line;
        }
        return "Enchanted Book";
    }

    private static long getBookPrice(String enchantName) {
        if (enchantName == null)
            return 0L;
        if (livePrices.containsKey(enchantName))
            return livePrices.get(enchantName);
        String lower = enchantName.toLowerCase();
        if (lower.contains("legion"))
            return 4_000_000L;
        if (lower.contains("soul eater"))
            return 800_000L;
        if (lower.contains("overload"))
            return 500_000L;
        if (lower.contains("ultimate wise"))
            return 400_000L;
        if (lower.contains("wisdom"))
            return 300_000L;
        if (lower.contains("last stand"))
            return 200_000L;
        if (lower.contains("rejuvenate"))
            return 50_000L;
        return 0L;
    }

    private static boolean isWorthlessItem(String cleanName) {
        if (cleanName == null)
            return true;
        String lower = cleanName.toLowerCase();
        return lower.contains("dungeon journal")
                || lower.contains("healing potion")
                || lower.contains("healing viii")
                || lower.contains("healing vii")
                || lower.contains("bottle of o'")
                || lower.contains("experience bottle");
    }

    private static long getItemMarketValue(String cleanName, String sbId) {
        if (sbId != null && !sbId.isEmpty() && WORTHLESS_ITEMS.contains(sbId)) {
            return 0L;
        }
        if (sbId != null && !sbId.isEmpty() && livePrices.containsKey(sbId)) {
            return livePrices.get(sbId);
        }
        if (cleanName != null && livePrices.containsKey(cleanName)) {
            return livePrices.get(cleanName);
        }
        long est = getEstimatedMarketValue(cleanName);
        if (est > 0 && est != 10_000_000L) {
            return est;
        }
        if (cleanName == null)
            return 0L;
        String lower = cleanName.toLowerCase();
        if (lower.contains("shadow fury"))
            return 45_000_000L;
        if (lower.contains("wither cloak"))
            return 12_000_000L;
        if (lower.contains("precursor eye"))
            return 20_000_000L;
        if (lower.contains("auto recombobulator"))
            return 8_000_000L;
        if (lower.contains("bonzo's staff"))
            return 1_500_000L;
        if (lower.contains("bonzo's mask"))
            return 500_000L;
        if (lower.contains("adaptive blade"))
            return 800_000L;
        if (lower.contains("adaptive chestplate"))
            return 1_000_000L;
        if (lower.contains("treasure talisman"))
            return 2_000_000L;
        if (lower.contains("treasure ring"))
            return 10_000_000L;
        if (lower.contains("fel skull"))
            return 50_000L;
        if (lower.contains("spirit mask"))
            return 1_000_000L;
        if (lower.contains("spirit bone"))
            return 1_500_000L;
        if (lower.contains("spirit wing"))
            return 2_000_000L;
        return (est > 0 && est != 10_000_000L) ? est : 0L;
    }

    public static boolean isChestAlreadyOpened(ItemStack openButton) {
        if (openButton == null || openButton.isEmpty())
            return false;
        String cleanName = ChatFormatting.stripFormatting(openButton.getHoverName().getString()).toLowerCase();
        if (cleanName.contains("already opened") || cleanName.contains("already claimed")) {
            return true;
        }
        List<String> lore = getItemLore(openButton);
        for (String rawLine : lore) {
            String line = ChatFormatting.stripFormatting(rawLine).toLowerCase();
            if (line.contains("already opened") || line.contains("already claimed")
                    || line.contains("you already opened")) {
                return true;
            }
        }
        return false;
    }

    private static void updateScreenProfitWidget(Minecraft client, ContainerScreen screen, long profit, long totalVal,
            long chestCost) {
        // Disabled: User requested no on-screen display widget
    }

    private boolean scanChestForLoot(Minecraft client) {
        if (currentChestScreen == null || client.player == null)
            return false;
        AbstractContainerMenu handler = currentChestScreen.getMenu();
        if (handler == null || handler.slots.size() < 32)
            return false;

        // In Hypixel Dungeon Reward Chests, Slot 31 is the "Open Reward Chest" button.
        ItemStack openButton = handler.getSlot(31).getItem();
        if (openButton.isEmpty()) {
            // Wait for chest items packet to arrive from server
            return false;
        }

        // Verify slot 31 is actually an Open Reward Chest button
        if (!isValidChestButton(openButton)) {
            return false;
        }

        // If chest is already opened/claimed, DO NOT send any message!
        if (isChestAlreadyOpened(openButton)) {
            return true;
        }

        // Ensure live prices are fresh on-demand (10s TTL cache from Bazaar sellPrice +
        // HySky LowestBINs)
        ensureLivePrices();

        String chestTitle = currentChestScreen.getTitle().getString().trim();

        // 1. DYNAMIC CHEST COST from Slot 31 lore (Wood = Free/0, Bedrock/Obsidian/etc.
        // = parsed coins)
        long chestCost = parseChestCost(openButton);

        // 2. CHECK KISMET REROLL from Slot 50
        boolean usedKismet = false;
        if (handler.slots.size() > 50) {
            ItemStack rerollStack = handler.getSlot(50).getItem();
            if (!rerollStack.isEmpty()) {
                usedKismet = isKismetRerolled(rerollStack);
            }
        }
        long kismetCost = usedKismet
                ? livePrices.getOrDefault("Kismet Feather", livePrices.getOrDefault("KISMET_FEATHER", 1_300_000L))
                : 0L;

        // 3. SCAN ALL REWARD ITEMS (Slots 0 to 53)
        long totalItemValue = 0L;
        List<String> foundItemsList = new ArrayList<>();
        List<String> foundRngItems = new ArrayList<>();
        String topDropName = null;
        long topDropVal = 0L;

        int slotsToScan = Math.min(54, handler.slots.size());
        for (int i = 0; i < slotsToScan; i++) {
            if (i == 31 || i == 49 || i == 50)
                continue; // Skip Open, Close, Reroll buttons

            ItemStack stack = handler.getSlot(i).getItem();
            if (stack.isEmpty())
                continue;

            String regPath = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            if (regPath.contains("glass_pane"))
                continue; // Skip glass filler

            String rawName = stack.getHoverName().getString();
            String cleanName = ChatFormatting.stripFormatting(rawName);
            if (cleanName == null)
                cleanName = rawName;
            cleanName = cleanName.trim();

            if (cleanName.isEmpty() || cleanName.equalsIgnoreCase("Close")
                    || cleanName.contains("Open Reward Chest") || cleanName.contains("Reroll Chest")) {
                continue;
            }

            String sbId = getSkyblockItemId(stack);

            // Skyblocker Worthless Items & Books check (0 value)
            if (WORTHLESS_ITEMS.contains(sbId) || isWorthlessItem(cleanName)) {
                continue;
            }

            // A) Essence (Bazaar sellPrice)
            Matcher essenceMatcher = ESSENCE_PATTERN.matcher(cleanName);
            if (essenceMatcher.matches()) {
                String essenceType = essenceMatcher.group(1);
                int count = essenceMatcher.group(2) != null ? Integer.parseInt(essenceMatcher.group(2)) : 1;
                long essencePrice = getEssencePrice(essenceType) * count;
                totalItemValue += essencePrice;
                foundItemsList.add(cleanName + " (" + formatPriceNum(essencePrice) + ")");
                continue;
            }

            // B) Shards
            Matcher shardMatcher = SHARD_PATTERN.matcher(cleanName);
            if (shardMatcher.matches() || cleanName.contains("Shard") || sbId.contains("SHARD")) {
                int count = 1;
                String shardBase = cleanName;
                if (shardMatcher.matches()) {
                    shardBase = shardMatcher.group(1).trim();
                    if (shardMatcher.group(2) != null) {
                        try {
                            count = Integer.parseInt(shardMatcher.group(2));
                        } catch (Exception ignored) {
                        }
                    }
                }
                long shardPrice = getShardPrice(shardBase, sbId);
                if (shardPrice > 0) {
                    long shardTotal = shardPrice * count;
                    totalItemValue += shardTotal;
                    String shardDisplay = cleanName + (count > 1 ? " x" + count : "") + " ("
                            + formatPriceNum(shardTotal) + ")";
                    foundItemsList.add(shardDisplay);
                    if (isRngDrop(cleanName, sbId)) {
                        foundRngItems.add(shardDisplay);
                    }
                    if (shardTotal > topDropVal) {
                        topDropVal = shardTotal;
                        topDropName = cleanName;
                    }
                    continue;
                }
            }

            // C) Enchanted Books (Bazaar sellPrice or Lowest BIN)
            if (cleanName.equals("Enchanted Book") || sbId.startsWith("ENCHANTMENT_")
                    || "ENCHANTED_BOOK".equals(sbId)) {
                List<String> bookLore = getItemLore(stack);
                String bookApiId = sbId.startsWith("ENCHANTMENT_") ? sbId
                        : bookLoreToApiId(extractEnchantName(bookLore));
                if (WORTHLESS_ITEMS.contains(bookApiId)) {
                    continue; // 0 value book from Skyblocker list
                }
                long bookPrice = 0L;
                if (livePrices.containsKey(bookApiId)) {
                    bookPrice = livePrices.get(bookApiId);
                } else {
                    String enchantName = extractEnchantName(bookLore);
                    if (livePrices.containsKey(enchantName)) {
                        bookPrice = livePrices.get(enchantName);
                    } else {
                        bookPrice = getBookPrice(enchantName);
                    }
                }
                if (bookPrice > 0) {
                    long bookTotal = bookPrice * stack.getCount();
                    totalItemValue += bookTotal;
                    String displayName = !bookApiId.isEmpty() ? bookApiId.replace("ENCHANTMENT_", "").replace("_", " ")
                            : extractEnchantName(bookLore);
                    String bookDisplay = displayName + (stack.getCount() > 1 ? " x" + stack.getCount() : "") + " ("
                            + formatPriceNum(bookTotal) + ")";
                    foundItemsList.add(bookDisplay);
                    if (isRngDrop(displayName, bookApiId)) {
                        foundRngItems.add(bookDisplay);
                    }
                    if (bookTotal > topDropVal) {
                        topDropVal = bookTotal;
                        topDropName = displayName;
                    }
                }
                continue;
            }

            // D) Regular Item / RNG Item (Bazaar sellPrice or Lowest BIN)
            long unitPrice = getItemMarketValue(cleanName, sbId);
            long itemTotal = unitPrice * stack.getCount();
            if (itemTotal > 0) {
                totalItemValue += itemTotal;
                String itemDisplay = cleanName + (stack.getCount() > 1 ? " x" + stack.getCount() : "") + " ("
                        + formatPriceNum(itemTotal) + ")";
                foundItemsList.add(itemDisplay);
                if (isRngDrop(cleanName, sbId)) {
                    foundRngItems.add(itemDisplay);
                }
                if (itemTotal > topDropVal) {
                    topDropVal = itemTotal;
                    topDropName = cleanName;
                }
            }
        }

        // 4. NET PROFIT CALCULATION: Total Item Value - Chest Cost - Kismet Cost
        long netProfit = totalItemValue - chestCost - kismetCost;

        // De-duplication check: avoid repeating if chest stays open
        String lootKey = chestTitle + "_" + chestCost + "_" + totalItemValue + "_" + usedKismet;
        long currentTime = System.currentTimeMillis();
        if (lootKey.equals(lastScannedLoot) && (currentTime - lastScanTime < 60000)) {
            return true;
        }
        lastScannedLoot = lootKey;
        lastScanTime = currentTime;

        // 5. FORMATTING
        String profitColor = netProfit > 0 ? "§a+" : (netProfit < 0 ? "§c" : "§7");
        String profitStr = profitColor + formatPriceNum(netProfit).replace(" coins", "") + " coins";
        String valStr = "§6" + formatPriceNum(totalItemValue);
        String costStr = "§c" + formatPriceNum(chestCost);
        String kismetInfo = usedKismet ? " §8(§7-Kismet: §6" + formatPriceNum(kismetCost) + "§8)" : "";

        // 6. LOCAL CHAT NOTIFICATION & SCREEN RNG ALERT
        if (showChestProfit) {
            if (!foundRngItems.isEmpty()) {
                // RNG Drop: Chat notification + Screen title + levelup chime
                client.player.sendSystemMessage(Component.literal("§8[§bLiveVA§8] §6§l★ RNG DROP! §e[" + chestTitle
                        + " Chest] "
                        + "§b" + String.join("§7, §b", foundRngItems) + " §8| §7Profit: " + profitStr + kismetInfo));
                try {
                    client.gui.hud.setTitle(Component.literal("§6§l★ RNG DROP! ★"));
                    client.gui.hud.setSubtitle(Component
                            .literal("§b" + String.join("§7, §b", foundRngItems) + " §8(§a" + profitStr + "§8)"));
                    client.gui.hud.setTimes(10, 50, 20);
                    client.player.playSound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.0f, 1.2f);
                    LiveHudManager.triggerRngHud(
                            "§6§l★ RNG DROP! ★ §7[" + chestTitle + " Chest]",
                            "§b" + String.join("§7, §b", foundRngItems),
                            "§7Profit: " + profitStr);
                } catch (Throwable ignored) {
                }
            } else {
                // Regular Chest: Only show in local/personal chat (NO screen title or overlay!)
                client.player.sendSystemMessage(Component.literal("§8[§bLiveVA§8] §e[" + chestTitle + " Chest] "
                        + "§7Cost: " + costStr + " §8| §7Value: " + valStr + " §8| §7Profit: " + profitStr
                        + kismetInfo));
            }
        }

        // 7. OPTIONAL PARTY / GUILD DROP FLEX (Only if user explicitly enabled it in
        // config)
        if (client.getConnection() != null && netProfit > 0 && topDropName != null) {
            if (isRngDrop(topDropName, "")) {
                String flexMsg = "Found " + topDropName + "! (Profit: +" + formatPriceNum(netProfit) + ")";
                if (chestAll)
                    client.getConnection().sendChat(appendAd(flexMsg));
                if (chestParty)
                    client.getConnection().sendCommand("pc " + appendAd(flexMsg));
                if (chestGuild)
                    client.getConnection().sendCommand("gc " + appendAd(flexMsg));
            }
        }

        return true;
    }

    private void sendClickableMessage(String dropType, String itemName, String magicFind, ChatFormatting itemColor) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null)
            return;

        String mfText = (magicFind != null && !magicFind.isEmpty()) ? (" §7with §b" + magicFind + "% Magic Find §7to ")
                : (" §7to ");
        String mfChat = (magicFind != null && !magicFind.isEmpty()) ? (" (+" + magicFind + "% Magic Find)") : "";

        MutableComponent baseMsg = Component.literal("§bLiveVA§f§8 »§7 Do you Wanna Send your ")
                .append(Component.literal(itemName).withStyle(itemColor))
                .append(Component.literal(mfText));

        String chatText = appendAd(dropType + " (" + itemName + ")" + mfChat);

        MutableComponent allButton = Component.literal("§7[ALL]")
                .withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand(chatText))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("§bShare to All Chat"))));
        MutableComponent partyButton = Component.literal("§9[PARTY]")
                .withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/pc " + chatText))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("§bShare to Party Chat"))));
        MutableComponent guildButton = Component.literal("§a[GUILD]")
                .withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/gc " + chatText))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("§bShare to Guild Chat"))));

        MutableComponent finalMessage = baseMsg.append(allButton).append(Component.literal(" ")).append(partyButton)
                .append(Component.literal(" ")).append(guildButton);
        client.player.sendSystemMessage(finalMessage);
    }

    public static void openSoundsFolder() {
        try {
            if (!SOUND_FOLDER.exists()) {
                SOUND_FOLDER.mkdirs();
            }
            VersionCompat.openFolder(SOUND_FOLDER);
        } catch (Throwable t) {
            LOGGER.error("[LiveVA] Failed to open sounds folder", t);
        }
    }

    public static List<String> listAvailableSoundFiles() {
        List<String> files = new ArrayList<>();
        try {
            if (!SOUND_FOLDER.exists()) {
                SOUND_FOLDER.mkdirs();
            }
            File[] listed = SOUND_FOLDER.listFiles((dir, name) -> CustomAudioPlayer.isSupportedAudioFile(name));
            if (listed != null) {
                for (File f : listed) {
                    if (f.isFile()) {
                        files.add(f.getName());
                    }
                }
                files.sort(String.CASE_INSENSITIVE_ORDER);
            }
        } catch (Throwable ignored) {}
        return files;
    }

    public static SoundRule addCustomSoundRule(String trigger, String prefix, String suffix,
            SoundMatchMode mode, String fileName, float volume) {
        SoundRule rule = new SoundRule(trigger, prefix, suffix, mode, fileName, volume);
        if (rule.trigger.isEmpty() || rule.fileName.isEmpty()) return null;
        customSoundRules.add(rule);
        customSounds.put(rule.trigger.toLowerCase(Locale.ROOT), rule.fileName);
        saveCustomSounds();
        return rule;
    }

    public static void removeCustomSoundRule(int index) {
        if (index < 0 || index >= customSoundRules.size()) return;
        SoundRule removed = customSoundRules.remove(index);
        if (removed != null) {
            customSounds.remove(removed.trigger.toLowerCase(Locale.ROOT));
            for (SoundRule r : customSoundRules) {
                if (r.trigger.equalsIgnoreCase(removed.trigger)) {
                    customSounds.put(r.trigger.toLowerCase(Locale.ROOT), r.fileName);
                    break;
                }
            }
            saveCustomSounds();
        }
    }

    public static void updateCustomSoundRuleVolume(int index, float newVolume) {
        if (index < 0 || index >= customSoundRules.size()) return;
        SoundRule r = customSoundRules.get(index);
        if (r != null) {
            r.volume = Math.max(0.05f, Math.min(1.50f, Math.round(newVolume * 20.0f) / 20.0f));
            saveCustomSounds();
        }
    }

    public static void playSound(String fileName) {
        playSound(fileName, 1.0f);
    }

    public static void playSound(String fileName, float ruleVolume) {
        if (fileName == null || fileName.trim().isEmpty()) return;
        SCHEDULER.execute(() -> {
            File soundFile = new File(SOUND_FOLDER, fileName);
            CustomAudioPlayer.play(soundFile, ruleVolume * customSoundMasterVolume);
        });
    }

    private static void loadCustomSounds() {
        customSounds.clear();
        customSoundRules.clear();
        boolean loadedRulesJson = false;
        try {
            if (Files.exists(SOUNDS_RULES_FILE)) {
                String json = Files.readString(SOUNDS_RULES_FILE, StandardCharsets.UTF_8);
                JsonElement el = JsonParser.parseString(json);
                if (el != null && el.isJsonArray()) {
                    for (JsonElement item : el.getAsJsonArray()) {
                        if (!item.isJsonObject()) continue;
                        JsonObject obj = item.getAsJsonObject();
                        String trig = obj.has("trigger") ? obj.get("trigger").getAsString() : "";
                        String pre = obj.has("prefix") ? obj.get("prefix").getAsString() : "";
                        String suf = obj.has("suffix") ? obj.get("suffix").getAsString() : "";
                        SoundMatchMode mode = SoundMatchMode.fromString(obj.has("mode") ? obj.get("mode").getAsString() : "CONTAINS");
                        String file = obj.has("fileName") ? obj.get("fileName").getAsString() : "";
                        float vol = obj.has("volume") ? obj.get("volume").getAsFloat() : 1.0f;
                        SoundRule rule = new SoundRule(trig, pre, suf, mode, file, vol);
                        if (!rule.trigger.isEmpty() && !rule.fileName.isEmpty()) {
                            customSoundRules.add(rule);
                            customSounds.put(rule.trigger.toLowerCase(Locale.ROOT), rule.fileName);
                        }
                    }
                    loadedRulesJson = true;
                }
            }
        } catch (Throwable ignored) {}

        // Migrate legacy liveva_sounds.txt if rules JSON does not exist yet
        if (!loadedRulesJson) {
            try {
                if (Files.exists(SOUNDS_FILE)) {
                    for (String line : Files.readAllLines(SOUNDS_FILE)) {
                        if (line.contains("=")) {
                            String[] parts = line.split("=", 2);
                            String trig = parts[0].trim();
                            String file = parts[1].trim();
                            if (!trig.isEmpty() && !file.isEmpty()) {
                                SoundRule rule = new SoundRule(trig, "", "", SoundMatchMode.CONTAINS, file, 1.0f);
                                customSoundRules.add(rule);
                                customSounds.put(rule.trigger.toLowerCase(Locale.ROOT), file);
                            }
                        }
                    }
                    if (!customSoundRules.isEmpty()) {
                        saveCustomSounds();
                    }
                }
            } catch (Exception ignored) {}
        }
    }

    public static void saveCustomSounds() {
        try {
            JsonArray arr = new JsonArray();
            List<String> legacyLines = new java.util.ArrayList<>();
            for (SoundRule r : customSoundRules) {
                if (r == null || r.trigger.isEmpty() || r.fileName.isEmpty()) continue;
                JsonObject obj = new JsonObject();
                obj.addProperty("trigger", r.trigger);
                obj.addProperty("prefix", r.prefix != null ? r.prefix : "");
                obj.addProperty("suffix", r.suffix != null ? r.suffix : "");
                obj.addProperty("mode", (r.mode != null ? r.mode : SoundMatchMode.CONTAINS).name());
                obj.addProperty("fileName", r.fileName);
                obj.addProperty("volume", r.volume);
                arr.add(obj);
                legacyLines.add(r.trigger.toLowerCase(Locale.ROOT) + "=" + r.fileName);
            }
            Files.writeString(SOUNDS_RULES_FILE, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(arr), StandardCharsets.UTF_8);
            Files.write(SOUNDS_FILE, legacyLines);
        } catch (Exception ignored) {
        }
    }

    public static void loadConfig() {
        try {
            if (Files.exists(CONFIG_FILE)) {
                for (String line : Files.readAllLines(CONFIG_FILE)) {
                    if (line.contains("=")) {
                        String[] parts = line.split("=", 2);
                        String key = parts[0].trim();
                        String value = parts[1].trim();
                        switch (key) {
                            case "isAfk":
                                isAfk = Boolean.parseBoolean(value);
                                break;
                            case "autoAccept":
                                autoAccept = Boolean.parseBoolean(value);
                                break;
                            case "mathBot":
                                mathBot = Boolean.parseBoolean(value);
                                break;
                            case "mathPublic":
                                mathPublic = Boolean.parseBoolean(value);
                                break;
                            case "guildP":
                                guildP = Boolean.parseBoolean(value);
                                break;
                            case "privateP":
                                privateP = Boolean.parseBoolean(value);
                                break;
                            case "publicP":
                                publicP = Boolean.parseBoolean(value);
                                break;
                            case "autoWelcome":
                                autoWelcome = Boolean.parseBoolean(value);
                                break;
                            case "deathBot":
                                deathBot = Boolean.parseBoolean(value);
                                break;
                            case "chestAll":
                                chestAll = Boolean.parseBoolean(value);
                                break;
                            case "chestParty":
                                chestParty = Boolean.parseBoolean(value);
                                break;
                            case "chestGuild":
                                chestGuild = Boolean.parseBoolean(value);
                                break;
                            case "showChestProfit":
                                showChestProfit = Boolean.parseBoolean(value);
                                break;
                            case "chatAll":
                                chatAll = Boolean.parseBoolean(value);
                                break;
                            case "chatParty":
                                chatParty = Boolean.parseBoolean(value);
                                break;
                            case "chatGuild":
                                chatGuild = Boolean.parseBoolean(value);
                                break;
                            case "showAds":
                                showAds = Boolean.parseBoolean(value);
                                break;
                            case "welcomeTemplate":
                                welcomeTemplate = value;
                                break;
                            case "boomTemplate":
                                boomTemplate = value;
                                break;
                            case "whoTemplate":
                                whoTemplate = value;
                                break;
                            case "afkTemplate":
                                afkTemplate = value;
                                break;
                            case "whoCommand":
                                whoCommand = Boolean.parseBoolean(value);
                                break;
                            case "maxorCommand":
                                maxorCommand = Boolean.parseBoolean(value);
                                break;
                            case "powerCommand":
                                powerCommand = Boolean.parseBoolean(value);
                                break;
                            case "powerGuild":
                                powerGuild = Boolean.parseBoolean(value);
                                break;
                            case "powerParty":
                                powerParty = Boolean.parseBoolean(value);
                                break;
                            case "powerPublic":
                                powerPublic = Boolean.parseBoolean(value);
                                break;
                            case "coinsCommand":
                                coinsCommand = Boolean.parseBoolean(value);
                                break;
                            case "coinsGuild":
                                coinsGuild = Boolean.parseBoolean(value);
                                break;
                            case "coinsParty":
                                coinsParty = Boolean.parseBoolean(value);
                                break;
                            case "coinsPublic":
                                coinsPublic = Boolean.parseBoolean(value);
                                break;
                            case "bankCommand":
                                bankCommand = Boolean.parseBoolean(value);
                                break;
                            case "bankGuild":
                                bankGuild = Boolean.parseBoolean(value);
                                break;
                            case "bankParty":
                                bankParty = Boolean.parseBoolean(value);
                                break;
                            case "bankPublic":
                                bankPublic = Boolean.parseBoolean(value);
                                break;
                            case "coflnetApiKey":
                                coflnetApiKey = value;
                                break;
                            case "guiScale":
                                guiScale = Math.max(0.6f, Math.min(2.0f, Float.parseFloat(value)));
                                break;
                            case "textScale":
                                textScale = Math.max(0.6f, Math.min(2.0f, Float.parseFloat(value)));
                                break;
                            case "guiTheme":
                                guiTheme = Math.max(0, Math.min(4, Integer.parseInt(value)));
                                break;
                            case "cardGuiTheme":
                                cardGuiTheme = Math.max(0, Math.min(7, Integer.parseInt(value)));
                                break;
                            case "cardGuiOpacity":
                                cardGuiOpacity = Math.max(0.45f, Math.min(1.0f, Float.parseFloat(value)));
                                break;
                            case "cardAnimSpeed":
                                cardAnimSpeed = Math.max(0.20f, Math.min(1.50f, Float.parseFloat(value)));
                                break;
                            case "cardOutlineShadow":
                                cardOutlineShadow = Boolean.parseBoolean(value);
                                break;
                            case "cardGuiFont":
                                cardGuiFont = Math.max(0, Math.min(4, Integer.parseInt(value)));
                                break;
                            case "cardGuiBold":
                                cardGuiBold = Boolean.parseBoolean(value);
                                break;
                            case "cosmeticsEnabled":
                                CosmeticManager.cosmeticsEnabled = Boolean.parseBoolean(value);
                                break;
                            case "renderSizes":
                                CosmeticManager.renderSizes = Boolean.parseBoolean(value);
                                break;
                            case "renderHalos":
                                CosmeticManager.renderHalos = Boolean.parseBoolean(value);
                                break;
                            case "renderWings":
                                CosmeticManager.renderWings = Boolean.parseBoolean(value);
                                break;
                            case "renderBadges":
                                CosmeticManager.renderBadges = Boolean.parseBoolean(value);
                                break;
                            case "renderCustomNames":
                                CosmeticManager.renderCustomNames = Boolean.parseBoolean(value);
                                break;
                            case "showOwnNameTag":
                                CosmeticManager.showOwnNameTag = Boolean.parseBoolean(value);
                                break;
                            case "hideAllHypixelRanks":
                                CosmeticManager.hideAllHypixelRanks = Boolean.parseBoolean(value);
                                break;
                            case "dtAlertEnabled":
                                DowntimeManager.dtAlertEnabled = Boolean.parseBoolean(value);
                                break;
                            case "dtPartyRemind":
                                DowntimeManager.dtPartyRemind = Boolean.parseBoolean(value);
                                break;
                            case "dtPlaySound":
                                DowntimeManager.dtPlaySound = Boolean.parseBoolean(value);
                                break;
                            case "checkUpdatesEnabled":
                                ModrinthUpdateChecker.checkUpdatesEnabled = Boolean.parseBoolean(value);
                                break;
                            case "customSoundMasterVolume":
                                try {
                                    customSoundMasterVolume = Math.max(0.0f, Math.min(1.5f, Float.parseFloat(value)));
                                } catch (Exception ignored) {}
                                break;

                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load config", e);
        }
        CosmeticManager.rebuildTextReplacer();
    }

    public static void saveConfig() {
        try {
            List<String> lines = java.util.Arrays.asList(
                    "isAfk=" + isAfk, "autoAccept=" + autoAccept, "mathBot=" + mathBot, "mathPublic=" + mathPublic,
                    "guildP=" + guildP,
                    "privateP=" + privateP, "publicP=" + publicP, "autoWelcome=" + autoWelcome, "deathBot=" + deathBot,
                    "chestAll=" + chestAll, "chestParty=" + chestParty, "chestGuild=" + chestGuild,
                    "showChestProfit=" + showChestProfit,
                    "chatAll=" + chatAll, "chatParty=" + chatParty, "chatGuild=" + chatGuild,
                    "showAds=" + showAds,
                    "welcomeTemplate=" + welcomeTemplate, "boomTemplate=" + boomTemplate, "whoTemplate=" + whoTemplate,
                    "afkTemplate=" + afkTemplate, "whoCommand=" + whoCommand,
                    "maxorCommand=" + maxorCommand,
                    "powerCommand=" + powerCommand, "powerGuild=" + powerGuild, "powerParty=" + powerParty,
                    "powerPublic=" + powerPublic,
                    "coinsCommand=" + coinsCommand, "coinsGuild=" + coinsGuild, "coinsParty=" + coinsParty,
                    "coinsPublic=" + coinsPublic,
                    "bankCommand=" + bankCommand, "bankGuild=" + bankGuild, "bankParty=" + bankParty,
                    "bankPublic=" + bankPublic,
                    "coflnetApiKey=" + coflnetApiKey,
                    "guiScale=" + guiScale,
                    "textScale=" + textScale,
                    "guiTheme=" + guiTheme,
                    "cardGuiTheme=" + cardGuiTheme,
                    "cardGuiOpacity=" + cardGuiOpacity,
                    "cardAnimSpeed=" + cardAnimSpeed,
                    "cardOutlineShadow=" + cardOutlineShadow,
                    "cardGuiFont=" + cardGuiFont,
                    "customSoundMasterVolume=" + customSoundMasterVolume,
                    "cardGuiBold=" + cardGuiBold,
                    "cosmeticsEnabled=" + CosmeticManager.cosmeticsEnabled,
                    "renderSizes=" + CosmeticManager.renderSizes,
                    "renderHalos=" + CosmeticManager.renderHalos,
                    "renderWings=" + CosmeticManager.renderWings,
                    "renderBadges=" + CosmeticManager.renderBadges,
                    "renderCustomNames=" + CosmeticManager.renderCustomNames,
                    "showOwnNameTag=" + CosmeticManager.showOwnNameTag,
                    "hideAllHypixelRanks=" + CosmeticManager.hideAllHypixelRanks,
                    "dtAlertEnabled=" + DowntimeManager.dtAlertEnabled,
                    "dtPartyRemind=" + DowntimeManager.dtPartyRemind,
                    "dtPlaySound=" + DowntimeManager.dtPlaySound,
                    "checkUpdatesEnabled=" + ModrinthUpdateChecker.checkUpdatesEnabled);
            Files.write(CONFIG_FILE, lines);
        } catch (Exception e) {
            LOGGER.error("Failed to save config", e);
        }
    }

    private static void loadWhitelist() {
        try {
            if (Files.exists(WHITELIST_FILE)) {
                for (String line : Files.readAllLines(WHITELIST_FILE)) {
                    if (!line.trim().isEmpty())
                        whitelist.add(line.trim().toLowerCase());
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveWhitelist() {
        try {
            Files.write(WHITELIST_FILE, whitelist);
        } catch (Exception ignored) {
        }
    }

    // --- Ignored Rare Drops Persistence ---
    private static void loadIgnoredDrops() {
        ignoredRareDrops.clear();
        try {
            if (Files.exists(IGNORED_DROPS_FILE)) {
                for (String line : Files.readAllLines(IGNORED_DROPS_FILE)) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty() && !trimmed.startsWith("#"))
                        ignoredRareDrops.add(trimmed.toLowerCase());
                }
                LOGGER.info("[LiveVA] Loaded " + ignoredRareDrops.size() + " ignored rare drop(s).");
            }
        } catch (Exception e) {
            LOGGER.error("[LiveVA] Failed to load ignored drops file", e);
        }
    }

    public static void saveIgnoredDrops() {
        try {
            List<String> lines = new java.util.ArrayList<>();
            lines.add("# LiveVA Ignored Rare Drops - one item name per line (case-insensitive)");
            lines.addAll(ignoredRareDrops);
            Files.write(IGNORED_DROPS_FILE, lines);
        } catch (Exception e) {
            LOGGER.error("[LiveVA] Failed to save ignored drops file", e);
        }
    }

    /**
     * Check if a rare drop name matches any entry in the ignore list.
     * Comparison is case-insensitive and supports partial matching.
     */
    private static boolean isDropIgnored(String dropName) {
        if (dropName == null || ignoredRareDrops.isEmpty())
            return false;
        String lower = dropName.trim().toLowerCase();
        for (String ignored : ignoredRareDrops) {
            if (lower.equals(ignored) || lower.contains(ignored) || ignored.contains(lower))
                return true;
        }
        return false;
    }

    // --- Seen Rare Drops Persistence ---
    private static void loadSeenDrops() {
        seenRareDrops.clear();
        try {
            if (Files.exists(SEEN_DROPS_FILE)) {
                for (String line : Files.readAllLines(SEEN_DROPS_FILE)) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty() && !trimmed.startsWith("#"))
                        seenRareDrops.add(trimmed);
                }
            }
        } catch (Exception e) {
            LOGGER.error("[LiveVA] Failed to load seen drops file", e);
        }
    }

    private static void saveSeenDrops() {
        try {
            List<String> lines = new java.util.ArrayList<>();
            lines.add("# LiveVA Seen Rare Drops (for tab completion)");
            lines.addAll(seenRareDrops);
            Files.write(SEEN_DROPS_FILE, lines);
        } catch (Exception e) {
            LOGGER.error("[LiveVA] Failed to save seen drops file", e);
        }
    }

    private static void recordSeenDrop(String dropName) {
        if (dropName != null && !dropName.trim().isEmpty()) {
            if (seenRareDrops.add(dropName.trim())) {
                saveSeenDrops(); // Only save if a new drop was actually added
            }
        }
    }

    private static Set<String> getSuggestedFriends() {
        Set<String> friends = new LinkedHashSet<>();
        try {
            Path friendsFile = FabricLoader.getInstance().getConfigDir().resolve("skyblockapi/friends.json");
            if (!Files.exists(friendsFile)) {
                return friends;
            }
            String content = Files.readString(friendsFile);
            JsonObject json = JsonParser.parseString(content).getAsJsonObject();
            if (json.has("@skyblockapi:data")) {
                JsonObject dataObj = json.getAsJsonObject("@skyblockapi:data");
                Minecraft client = Minecraft.getInstance();
                String myUuid = (client != null && client.player != null)
                        ? client.player.getUUID().toString().toLowerCase()
                        : "";
                String myUuidClean = myUuid.replace("-", "");

                JsonObject playerObj = null;
                for (String key : dataObj.keySet()) {
                    String cleanKey = key.toLowerCase().replace("-", "");
                    if (!myUuid.isEmpty() && (key.equalsIgnoreCase(myUuid) || cleanKey.equals(myUuidClean))) {
                        playerObj = dataObj.getAsJsonObject(key);
                        break;
                    }
                }

                if (playerObj == null && dataObj.keySet().size() == 1) {
                    String singleKey = dataObj.keySet().iterator().next();
                    playerObj = dataObj.getAsJsonObject(singleKey);
                }

                if (playerObj != null && playerObj.has("friends")) {
                    JsonArray friendsArray = playerObj.getAsJsonArray("friends");
                    for (JsonElement el : friendsArray) {
                        if (el.isJsonObject() && el.getAsJsonObject().has("name")) {
                            String name = el.getAsJsonObject().get("name").getAsString().trim();
                            if (!name.isEmpty()) {
                                friends.add(name);
                            }
                        }
                    }
                } else if (playerObj == null && dataObj.keySet().size() > 1) {
                    for (String key : dataObj.keySet()) {
                        JsonObject pObj = dataObj.getAsJsonObject(key);
                        if (pObj.has("friends")) {
                            JsonArray fArray = pObj.getAsJsonArray("friends");
                            for (JsonElement el : fArray) {
                                if (el.isJsonObject() && el.getAsJsonObject().has("name")) {
                                    String name = el.getAsJsonObject().get("name").getAsString().trim();
                                    if (!name.isEmpty()) {
                                        friends.add(name);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return friends;
    }

    private static String expandMathSuffixes(String expr) {
        // Supports SkyBlock suffixes: k (1e3), m (1e6), b (1e9), t (1e12), s (64 stack)
        Matcher m = Pattern.compile("(?i)(?<![a-zA-Z])([0-9]+(?:\\.[0-9]+)?)([kmbts])(?![a-zA-Z])").matcher(expr);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String num = m.group(1);
            String mult = switch (m.group(2).toLowerCase(Locale.ROOT)) {
                case "k" -> "1000";
                case "m" -> "1000000";
                case "b" -> "1000000000";
                case "t" -> "1000000000000";
                case "s" -> "64";
                default -> "1";
            };
            m.appendReplacement(sb, "(" + num + "*" + mult + ")");
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String preprocessMathExpr(String raw) {
        String s = raw.replace("**", "^")
                .replace("\u00D7", "*")
                .replace("\u00F7", "/")
                .replace('[', '(').replace(']', ')')
                .replace('{', '(').replace('}', ')')
                .replace(",", "")
                .trim();

        // 1. Expand SkyBlock suffixes (k, m, b, t, s)
        s = expandMathSuffixes(s);

        // 2. Percentage helpers:
        //    "15% of 200" -> "((15)*0.01*(200))"
        s = s.replaceAll("(?i)([0-9]+(?:\\.[0-9]+)?)\\s*%\\s*of\\s*(\\([^)]+\\)|[0-9]+(?:\\.[0-9]+)?)", "(($1)*0.01*($2))");
        //    "500 + 10%" -> "500*(1+(10)*0.01)", "500 - 20%" -> "500*(1-(20)*0.01)"
        s = s.replaceAll("(\\([^)]+\\)|[0-9]+(?:\\.[0-9]+)?)\\s*([+-])\\s*([0-9]+(?:\\.[0-9]+)?)%(?!\\s*[0-9(a-zA-Z])", "($1*(1$2($3)*0.01))");
        //    Standalone trailing percentage e.g. "25%" -> "(25*0.01)" while preserving modulo "10 % 3"
        s = s.replaceAll("([0-9]+(?:\\.[0-9]+)?)%(?=\\s*(?:$|[)+\\-*/^]))", "($1*0.01)");

        // 3. Chat-style multiplication 'x' between values (e.g. "64 x 25", "50x64")
        s = s.replaceAll("(?<=[0-9)])\\s*[xX]\\s*(?=[0-9(+\\-a-zA-Z])", "*");

        // 4. Implicit multiplication: "2(3+4)" -> "2*(3+4)", "(2)(3)" -> "(2)*(3)", "5pi" -> "5*pi", "2sqrt(9)" -> "2*sqrt(9)"
        s = s.replaceAll("(?<=[0-9)!])\\s*(?=\\()", "*");
        s = s.replaceAll("(?<=[0-9)])\\s*(?=(?i)(?:pi|e|sqrt|cbrt|sin|cos|tan|sec|cosec|csc|cot|log10|log|ln|abs|floor|ceil|round)\\b)", "*");
        return s;
    }

    private static String formatMathResult(double result) {
        if (Math.abs(result) < 1e-12) return "0";
        double abs = Math.abs(result);
        // Large (>= 1e15) or tiny (< 1e-4) numbers: clean Hypixel-safe scientific format e.g. "1.79 x 10^308"
        if (abs >= 1e15 || abs < 1e-4) {
            int exp = (int) Math.floor(Math.log10(abs));
            double mantissa = result / Math.pow(10.0, exp);
            double roundedMantissa = Math.round(mantissa * 100.0) / 100.0;
            if (Math.abs(roundedMantissa) >= 10.0) {
                roundedMantissa /= 10.0;
                exp++;
            }
            String mStr = (roundedMantissa == (long) roundedMantissa)
                    ? String.valueOf((long) roundedMantissa)
                    : String.format(Locale.US, "%.2f", roundedMantissa).replaceAll("0+$", "").replaceAll("\\.$", "");
            return mStr + " x 10^" + exp;
        }
        if (result == (long) result) {
            return String.format(Locale.US, "%,d", (long) result);
        }
        double rounded = Math.round(result * 10000.0) / 10000.0;
        if (rounded == (long) rounded) {
            return String.format(Locale.US, "%,d", (long) rounded);
        }
        java.text.DecimalFormat df = new java.text.DecimalFormat("#,##0.####", java.text.DecimalFormatSymbols.getInstance(Locale.US));
        df.setGroupingUsed(true);
        return df.format(rounded);
    }

    private String safeCalcJava(String expr) {
        try {
            String processed = preprocessMathExpr(expr);
            if (!processed.matches("^[0-9a-zA-Z+\\-*/%^!().\\s]+$"))
                return null;
            double result = evaluateMath(processed);
            if (Double.isNaN(result))
                return "Undefined";
            if (Double.isInfinite(result))
                return (result > 0 ? "> 1.79 x 10^308" : "< -1.79 x 10^308");
            return formatMathResult(result);
        } catch (Exception e) {
            return null;
        }
    }

    private static double computeFactorial(double val) {
        if (val < 0 || val != Math.floor(val)) {
            throw new RuntimeException("Invalid factorial");
        }
        int n = (int) val;
        if (n > 170) return Double.POSITIVE_INFINITY;
        double acc = 1.0;
        for (int i = 2; i <= n; i++) {
            acc *= i;
        }
        return acc;
    }

    private static double evalMathFunc(String ident, double arg) {
        if ("sqrt".equals(ident)) return Math.sqrt(arg);
        if ("cbrt".equals(ident)) return Math.cbrt(arg);
        if ("abs".equals(ident)) return Math.abs(arg);
        if ("log".equals(ident) || "log10".equals(ident)) return Math.log10(arg);
        if ("ln".equals(ident)) return Math.log(arg);
        if ("floor".equals(ident)) return Math.floor(arg);
        if ("ceil".equals(ident)) return Math.ceil(arg);
        if ("round".equals(ident)) return Math.round(arg);
        double m = ((arg % 180.0) + 180.0) % 180.0;
        if ("sin".equals(ident)) {
            return (Math.abs(m) < 1e-9 || Math.abs(m - 180.0) < 1e-9) ? 0.0 : Math.sin(Math.toRadians(arg));
        }
        if ("cos".equals(ident)) {
            return (Math.abs(m - 90.0) < 1e-9) ? 0.0 : Math.cos(Math.toRadians(arg));
        }
        if ("tan".equals(ident)) {
            if (Math.abs(m - 90.0) < 1e-9) return Double.NaN;
            return (Math.abs(m) < 1e-9 || Math.abs(m - 180.0) < 1e-9) ? 0.0 : Math.tan(Math.toRadians(arg));
        }
        if ("sec".equals(ident)) {
            if (Math.abs(m - 90.0) < 1e-9) return Double.NaN; // sec(90), sec(270) = Undefined
            return 1.0 / Math.cos(Math.toRadians(arg));
        }
        if ("cosec".equals(ident) || "csc".equals(ident)) {
            if (Math.abs(m) < 1e-9 || Math.abs(m - 180.0) < 1e-9) return Double.NaN; // cosec(0), cosec(180) = Undefined
            return 1.0 / Math.sin(Math.toRadians(arg));
        }
        if ("cot".equals(ident)) {
            if (Math.abs(m) < 1e-9 || Math.abs(m - 180.0) < 1e-9) return Double.NaN; // cot(0), cot(180) = Undefined
            if (Math.abs(m - 90.0) < 1e-9) return 0.0;
            return 1.0 / Math.tan(Math.toRadians(arg));
        }
        throw new RuntimeException("Unknown function: " + ident);
    }

    private double evaluateMath(final String str) {
        return new Object() {
            int pos = -1, ch;

            void nextChar() {
                ch = (++pos < str.length()) ? str.charAt(pos) : -1;
            }

            boolean eat(int charToEat) {
                while (ch == ' ')
                    nextChar();
                if (ch == charToEat) {
                    nextChar();
                    return true;
                }
                return false;
            }

            double parse() {
                nextChar();
                double x = parseExpression();
                while (ch == ' ') nextChar();
                if (pos < str.length())
                    throw new RuntimeException("Unexpected: " + (char) ch);
                return x;
            }

            double parseExpression() {
                double x = parseTerm();
                for (;;) {
                    if (eat('+'))
                        x += parseTerm();
                    else if (eat('-'))
                        x -= parseTerm();
                    else
                        return x;
                }
            }

            double parseTerm() {
                double x = parseFactor();
                for (;;) {
                    if (eat('*'))
                        x *= parseFactor();
                    else if (eat('/'))
                        x /= parseFactor();
                    else if (eat('%'))
                        x %= parseFactor();
                    else
                        return x;
                }
            }

            double parseFactor() {
                if (eat('+'))
                    return parseFactor();
                if (eat('-'))
                    return -parseFactor();
                double x;
                int startPos = this.pos;
                if (eat('(')) {
                    x = parseExpression();
                    if (!eat(')'))
                        throw new RuntimeException("Missing ')'");
                } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                    while ((ch >= '0' && ch <= '9') || ch == '.')
                        nextChar();
                    x = Double.parseDouble(str.substring(startPos, this.pos));
                } else if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) {
                    while ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z'))
                        nextChar();
                    String ident = str.substring(startPos, this.pos).toLowerCase(Locale.ROOT);
                    // Support "log10(...)" specifically without breaking "sin30" / "sqrt144"
                    if ("log".equals(ident) && str.startsWith("10(", this.pos)) {
                        nextChar();
                        nextChar();
                        ident = "log10";
                    }
                    if ("pi".equals(ident)) {
                        x = Math.PI;
                    } else if ("e".equals(ident)) {
                        x = Math.E;
                    } else {
                        double arg = parseFactor();
                        x = evalMathFunc(ident, arg);
                    }
                } else {
                    throw new RuntimeException("Unexpected: " + (char) ch);
                }

                // Postfix factorial: e.g. 5!, (3+2)!
                while (eat('!')) {
                    x = computeFactorial(x);
                }
                if (eat('^'))
                    x = Math.pow(x, parseFactor());
                return x;
            }
        }.parse();
    }

    // Local HTTP server handlers omitted in public source export.

    public static final Map<String, String> UUID_CACHE = new ConcurrentHashMap<>();

    /**
     * 0ms local-only UUID resolver (UUID_CACHE + client player + online Tab List).
     * Never performs network calls so Flask lookups start immediately.
     */
    public static String resolveUuidFast(String username) {
        if (username == null || username.trim().isEmpty())
            return "";
        String cleanName = username.trim().toLowerCase(Locale.ROOT);
        String cached = UUID_CACHE.get(cleanName);
        if (cached != null)
            return cached;

        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            if (client.player != null && client.player.getName().getString().equalsIgnoreCase(cleanName)) {
                String uuidStr = client.player.getUUID().toString().replace("-", "");
                UUID_CACHE.put(cleanName, uuidStr);
                return uuidStr;
            }
            if (client.getConnection() != null) {
                for (net.minecraft.client.multiplayer.PlayerInfo info : client.getConnection().getOnlinePlayers()) {
                    com.mojang.authlib.GameProfile gp = info.getProfile();
                    if (gp != null && gp.name() != null && gp.name().equalsIgnoreCase(cleanName)) {
                        UUID uuid = gp.id();
                        if (uuid != null) {
                            String uuidStr = uuid.toString().replace("-", "");
                            UUID_CACHE.put(cleanName, uuidStr);
                            return uuidStr;
                        }
                    }
                }
            }
        }
        return "";
    }

    public static String resolveUuid(String username) {
        if (username == null || username.trim().isEmpty())
            return "";
        String cleanName = username.trim().toLowerCase();
        String cached = UUID_CACHE.get(cleanName);
        if (cached != null)
            return cached;

        // 1. Check local Minecraft client player / online players (Instant, 0ms — no
        // reflection)
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            if (client.player != null && client.player.getName().getString().equalsIgnoreCase(cleanName)) {
                String uuidStr = client.player.getUUID().toString().replace("-", "");
                UUID_CACHE.put(cleanName, uuidStr);
                return uuidStr;
            }
            if (client.getConnection() != null) {
                for (net.minecraft.client.multiplayer.PlayerInfo info : client.getConnection().getOnlinePlayers()) {
                    com.mojang.authlib.GameProfile gp = info.getProfile();
                    if (gp != null && gp.name() != null && gp.name().equalsIgnoreCase(cleanName)) {
                        UUID uuid = gp.id();
                        if (uuid != null) {
                            String uuidStr = uuid.toString().replace("-", "");
                            UUID_CACHE.put(cleanName, uuidStr);
                            return uuidStr;
                        }
                    }
                }
            }
        }

        // External UUID APIs omitted in public source export (local online players only).
        return cleanName;
    }

    private static final Map<String, JsonObject> HYPIXEL_CACHE = new ConcurrentHashMap<>();

    private static JsonObject fetchHypixelProfile(String uuid) {
        if (uuid == null || uuid.isEmpty())
            return null;
        return HYPIXEL_CACHE.get(uuid.replace("-", ""));
    }

    private static final Map<String, JsonObject> ELITE_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Long> ELITE_CACHE_TIME = new ConcurrentHashMap<>();
    private static final Path PROFILE_CACHE_DIR = FabricLoader.getInstance().getConfigDir().resolve("liveva/profiles");

    private static void cleanExpiredCacheFiles() {
        try {
            if (Files.exists(PROFILE_CACHE_DIR)) {
                long now = System.currentTimeMillis();
                try (var stream = Files.list(PROFILE_CACHE_DIR)) {
                    stream.filter(Files::isRegularFile).forEach(p -> {
                        try {
                            long age = now - Files.getLastModifiedTime(p).toMillis();
                            if (age >= 10_000) { // older than 10 seconds -> delete for clean storage
                                Files.deleteIfExists(p);
                            }
                        } catch (Exception ignored) {
                        }
                    });
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveProfileToCacheFile(String identifier, String cleanUuid, JsonObject root) {
        try {
            if (root == null)
                return;
            if (!Files.exists(PROFILE_CACHE_DIR)) {
                Files.createDirectories(PROFILE_CACHE_DIR);
            }
            cleanExpiredCacheFiles(); // Keep storage clean by deleting expired files
            String content = root.toString();
            long now = System.currentTimeMillis();
            if (identifier != null && !identifier.isEmpty()) {
                ELITE_CACHE.put(identifier.toLowerCase(), root);
                ELITE_CACHE_TIME.put(identifier.toLowerCase(), now);
                Files.writeString(PROFILE_CACHE_DIR.resolve(identifier.toLowerCase() + ".json"), content);
            }
            if (cleanUuid != null && !cleanUuid.isEmpty() && !cleanUuid.equalsIgnoreCase(identifier)) {
                ELITE_CACHE.put(cleanUuid.toLowerCase(), root);
                ELITE_CACHE_TIME.put(cleanUuid.toLowerCase(), now);
                Files.writeString(PROFILE_CACHE_DIR.resolve(cleanUuid.toLowerCase() + ".json"), content);
            }
            uploadProfileToFlaskAsync(identifier, cleanUuid, root);
        } catch (Exception ignored) {
        }
    }

    private static void uploadProfileToFlaskAsync(String identifier, String cleanUuid, JsonObject root) {
        // Remote upload omitted in public source export.
    }

    private static JsonObject loadProfileFromCacheFile(String identifier) {
        if (identifier == null || identifier.isEmpty())
            return null;
        try {
            Path file = PROFILE_CACHE_DIR.resolve(identifier.toLowerCase() + ".json");
            if (Files.exists(file)) {
                long ageMs = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis();
                if (ageMs < 10_000) { // 10 seconds cache
                    String content = Files.readString(file);
                    JsonObject obj = JsonParser.parseString(content).getAsJsonObject();
                    if (obj != null) {
                        long now = System.currentTimeMillis();
                        ELITE_CACHE.put(identifier.toLowerCase(), obj);
                        ELITE_CACHE_TIME.put(identifier.toLowerCase(), now);
                        return obj;
                    }
                } else {
                    // Older than 10s -> delete old text file to keep storage clean
                    Files.deleteIfExists(file);
                    ELITE_CACHE.remove(identifier.toLowerCase());
                    ELITE_CACHE_TIME.remove(identifier.toLowerCase());
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static JsonObject fetchCachedProfileDirect(String cleanUuid) {
        return fetchCachedProfileDirect(cleanUuid, 12_000);
    }

    private static JsonObject fetchCachedProfileDirect(String cleanUuid, int readTimeoutMs) {
        return loadProfileFromCacheFile(cleanUuid);
    }

    private static JsonObject fetchCachedProfile(String identifier) {
        if (identifier == null || identifier.trim().isEmpty())
            return null;
        String cleanId = identifier.trim().replace("-", "").toLowerCase();

        // 1. In-memory cache (< 10 seconds)
        Long cacheTime = ELITE_CACHE_TIME.get(cleanId);
        if (cacheTime != null && (System.currentTimeMillis() - cacheTime) < 10_000) {
            JsonObject cached = ELITE_CACHE.get(cleanId);
            if (cached != null)
                return cached;
        } else {
            ELITE_CACHE.remove(cleanId);
            ELITE_CACHE_TIME.remove(cleanId);
        }

        // 2. Local text file cache (< 10 seconds old)
        JsonObject fromFile = loadProfileFromCacheFile(cleanId);
        if (fromFile != null)
            return fromFile;

        String cleanUuid = cleanId;
        String cleanName = cleanId;
        if (cleanId.length() != 32 || !cleanId.matches("^[0-9a-fA-F]{32}$")) {
            String resolved = resolveUuid(cleanId);
            if (resolved != null && !resolved.isEmpty()) {
                cleanUuid = resolved.replace("-", "").toLowerCase();
                JsonObject fromUuidFile = loadProfileFromCacheFile(cleanUuid);
                if (fromUuidFile != null) {
                    saveProfileToCacheFile(cleanName, cleanUuid, fromUuidFile);
                    return fromUuidFile;
                }
            }
        }

        // 5. Offline fallback: only if file exists and age < 30s, else delete it to
        // keep storage clean
        try {
            Path file = PROFILE_CACHE_DIR.resolve(cleanId + ".json");
            if (!Files.exists(file) && !cleanUuid.isEmpty()) {
                file = PROFILE_CACHE_DIR.resolve(cleanUuid + ".json");
            }
            if (Files.exists(file)) {
                long ageMs = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis();
                if (ageMs < 30_000) {
                    String content = Files.readString(file);
                    JsonObject obj = JsonParser.parseString(content).getAsJsonObject();
                    if (obj != null) {
                        return obj;
                    }
                } else {
                    Files.deleteIfExists(file);
                }
            }
        } catch (Exception ignored) {
        }

        return null;
    }

    private static String extractDungeonClassFromElite(JsonObject root) {
        if (root == null)
            return null;
        // Priority 1: unparsed.dungeons.selected_dungeon_class
        if (root.has("unparsed") && root.get("unparsed").isJsonObject()) {
            JsonObject unp = root.getAsJsonObject("unparsed");
            if (unp.has("dungeons") && unp.get("dungeons").isJsonObject()) {
                JsonObject dun = unp.getAsJsonObject("dungeons");
                if (dun.has("selected_dungeon_class") && !dun.get("selected_dungeon_class").isJsonNull()) {
                    return dun.get("selected_dungeon_class").getAsString();
                }
                // Priority 2: highest experience in player_classes
                if (dun.has("player_classes") && dun.get("player_classes").isJsonObject()) {
                    JsonObject pc = dun.getAsJsonObject("player_classes");
                    String best = null;
                    double maxExp = -1;
                    for (String cName : new String[] { "mage", "archer", "berserk", "healer", "tank" }) {
                        if (pc.has(cName) && pc.get(cName).isJsonObject()) {
                            JsonObject cObj = pc.getAsJsonObject(cName);
                            if (cObj.has("experience")) {
                                double exp = cObj.get("experience").getAsDouble();
                                if (exp > maxExp) {
                                    maxExp = exp;
                                    best = cName;
                                }
                            }
                        }
                    }
                    if (best != null && maxExp > 0)
                        return best;
                }
            }
        }
        // Priority 3: stats.dungeons.selectedClass
        if (root.has("stats") && root.get("stats").isJsonObject()) {
            JsonObject stats = root.getAsJsonObject("stats");
            if (stats.has("dungeons") && stats.get("dungeons").isJsonObject()) {
                JsonObject dun = stats.getAsJsonObject("dungeons");
                if (dun.has("selectedClass") && !dun.get("selectedClass").isJsonNull()) {
                    return dun.get("selectedClass").getAsString();
                }
            }
        }
        // Priority 4: root.selected_dungeon_class
        if (root.has("selected_dungeon_class") && !root.get("selected_dungeon_class").isJsonNull()) {
            return root.get("selected_dungeon_class").getAsString();
        }
        return null;
    }

    private static String extractPowerFromElite(JsonObject root) {
        if (root == null)
            return null;
        String power = null;
        int mp = 0;
        String tuningStr = "";

        if (root.has("unparsed") && root.get("unparsed").isJsonObject()) {
            JsonObject unp = root.getAsJsonObject("unparsed");
            if (unp.has("accessoryBagSettings") && unp.get("accessoryBagSettings").isJsonObject()) {
                JsonObject acc = unp.getAsJsonObject("accessoryBagSettings");
                if (acc.has("selected_power") && !acc.get("selected_power").isJsonNull()) {
                    power = acc.get("selected_power").getAsString();
                }
                if (acc.has("highest_magical_power") && !acc.get("highest_magical_power").isJsonNull()) {
                    mp = acc.get("highest_magical_power").getAsInt();
                }
                if (acc.has("tuning") && acc.get("tuning").isJsonObject()) {
                    JsonObject tun = acc.getAsJsonObject("tuning");
                    if (tun.has("slot_0") && tun.get("slot_0").isJsonObject()) {
                        JsonObject s0 = tun.getAsJsonObject("slot_0");
                        for (Map.Entry<String, JsonElement> tEntry : s0.entrySet()) {
                            int val = tEntry.getValue().getAsInt();
                            if (val > 0) {
                                String stat = tEntry.getKey().toLowerCase();
                                String sym = " " + stat;
                                if (stat.contains("health"))
                                    sym = "❤";
                                else if (stat.contains("walk_speed") || stat.contains("speed"))
                                    sym = "✦";
                                else if (stat.contains("crit_chance") || stat.contains("critical_chance"))
                                    sym = "☣";
                                else if (stat.contains("crit_damage") || stat.contains("critical_damage"))
                                    sym = "☠";
                                else if (stat.contains("intelligence"))
                                    sym = "✎";
                                else if (stat.contains("strength"))
                                    sym = "❁";
                                else if (stat.contains("defense"))
                                    sym = "❈";
                                else if (stat.contains("attack_speed"))
                                    sym = "⚔";
                                tuningStr += val + sym + " ";
                            }
                        }
                    }
                }
            }
        }
        if (power == null && root.has("stats") && root.get("stats").isJsonObject()) {
            JsonObject stats = root.getAsJsonObject("stats");
            if (stats.has("accessories") && stats.get("accessories").isJsonObject()) {
                JsonObject acc = stats.getAsJsonObject("accessories");
                if (acc.has("selectedPower") && !acc.get("selectedPower").isJsonNull()) {
                    power = acc.get("selectedPower").getAsString();
                }
                if (mp == 0 && acc.has("highestMagicalPower") && !acc.get("highestMagicalPower").isJsonNull()) {
                    mp = acc.get("highestMagicalPower").getAsInt();
                }
            }
        }
        if (power == null && root.has("selected_power") && !root.get("selected_power").isJsonNull()) {
            power = root.get("selected_power").getAsString();
        }
        if (power != null && !power.isEmpty()) {
            String finalPower = power.substring(0, 1).toUpperCase() + power.substring(1).toLowerCase();
            if (tuningStr.isEmpty())
                tuningStr = "None";
            String res = "Stone: " + finalPower + " | Tuning: " + tuningStr.trim();
            if (mp > 0) {
                res += " | MP: " + String.format("%,d", mp);
            }
            return res;
        }
        return null;
    }

    private static String parseClassFromText(String text) {
        if (text == null || text.trim().isEmpty())
            return "";
        String lower = text.toLowerCase();
        if (lower.contains("(mage") || lower.contains("[mage") || lower.contains("[m]") || lower.contains("(m)")
                || lower.contains(" mage"))
            return "Mage";
        if (lower.contains("(archer") || lower.contains("[archer") || lower.contains("[a]") || lower.contains("(a)")
                || lower.contains(" archer"))
            return "Archer";
        if (lower.contains("(berserk") || lower.contains("(bers") || lower.contains("[bers") || lower.contains("[b]")
                || lower.contains("(b)") || lower.contains(" berserk"))
            return "Berserk";
        if (lower.contains("(healer") || lower.contains("(heal") || lower.contains("[heal") || lower.contains("[h]")
                || lower.contains("(h)") || lower.contains(" healer"))
            return "Healer";
        if (lower.contains("(tank") || lower.contains("[tank") || lower.contains("[t]") || lower.contains("(t)")
                || lower.contains(" tank"))
            return "Tank";
        return "";
    }

    private static String getClassAbbreviation(String className) {
        if (className == null || className.trim().isEmpty())
            return "?";
        String lower = className.trim().toLowerCase();
        if (lower.equals("m") || lower.contains("mage"))
            return "M";
        if (lower.equals("h") || lower.contains("healer") || lower.contains("heal"))
            return "H";
        if (lower.equals("a") || lower.contains("archer") || lower.contains("arch"))
            return "A";
        if (lower.equals("b") || lower.contains("berserk") || lower.contains("bers"))
            return "B";
        if (lower.equals("t") || lower.contains("tank"))
            return "T";
        return "?";
    }

    private static String getFullClassName(String abbr) {
        switch (abbr) {
            case "M":
                return "Mage";
            case "H":
                return "Healer";
            case "A":
                return "Archer";
            case "B":
                return "Berserk";
            case "T":
                return "Tank";
            default:
                return "";
        }
    }

    public static String getCachedClass(String member) {
        if (member == null || member.trim().isEmpty())
            return null;
        String clean = member.trim();
        String c = dungeonClassesMap.get(clean);
        if (c != null && !c.isEmpty())
            return c;
        c = dungeonClassesMap.get(clean.toLowerCase());
        if (c != null && !c.isEmpty())
            return c;
        for (Map.Entry<String, String> entry : dungeonClassesMap.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(clean)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static void updateDungeonClass(String member, String fullOrAbbr) {
        String full = fullOrAbbr;
        if (fullOrAbbr.length() == 1) {
            full = getFullClassName(fullOrAbbr);
        }
        if (!full.isEmpty()) {
            dungeonClassesMap.put(member, full);
            dungeonClassesMap.put(member.toLowerCase(), full);
            Minecraft client = Minecraft.getInstance();
            if (client != null) {
                saveDungeonClassesToFile(client);
            }
        }
    }

    private static void scanTabListForClasses(Minecraft client) {
        if (client == null || client.getConnection() == null)
            return;

        List<String> allTabEntries = new ArrayList<>();
        Map<String, String> playerDisplays = new HashMap<>();

        for (net.minecraft.client.multiplayer.PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
            com.mojang.authlib.GameProfile gp = entry.getProfile();
            String profileName = (gp != null && gp.name() != null) ? gp.name() : "";

            String display = "";
            if (entry.getTabListDisplayName() != null) {
                display += ChatFormatting.stripFormatting(entry.getTabListDisplayName().getString());
            }
            if (client.level != null && !profileName.isEmpty()) {
                net.minecraft.world.scores.PlayerTeam team = client.level.getScoreboard().getPlayersTeam(profileName);
                if (team != null) {
                    display += " " + ChatFormatting.stripFormatting(team.getPlayerPrefix().getString()) + " "
                            + ChatFormatting.stripFormatting(team.getPlayerSuffix().getString());
                }
            }

            if (!display.isEmpty()) {
                allTabEntries.add(display);
                if (!profileName.isEmpty()) {
                    playerDisplays.put(profileName, display);
                    playerDisplays.put(profileName.toLowerCase(), display);
                }
            }
        }

        // 1. Direct profile matches
        for (Map.Entry<String, String> entry : playerDisplays.entrySet()) {
            String pClass = parseClassFromText(entry.getValue());
            if (!pClass.isEmpty()) {
                dungeonClassesMap.put(entry.getKey(), pClass);
                dungeonClassesMap.put(entry.getKey().toLowerCase(), pClass);
            }
        }

        // 2. Scan across all tab lines if party member name appears with class
        for (String member : partyMembersForClass) {
            String lowerMember = member.toLowerCase();
            for (String line : allTabEntries) {
                if (line.toLowerCase().contains(lowerMember)) {
                    String pClass = parseClassFromText(line);
                    if (!pClass.isEmpty()) {
                        dungeonClassesMap.put(member, pClass);
                        dungeonClassesMap.put(lowerMember, pClass);
                        break;
                    }
                }
            }
        }
    }

    // ===================== !class LOCAL LOOKUP =====================
    private static final java.util.concurrent.ExecutorService CLASS_LOOKUP_POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "LiveVA-ClassLookup");
        t.setDaemon(true);
        return t;
    });
    private static final long CLASS_LOOKUP_TOTAL_TIMEOUT_MS = 10_000L;

    private static String classLookupHost() {
        return "";
    }

    /** Races every class source in parallel; completes with the first valid abbreviation, or "?" when all fail. */
    private static CompletableFuture<String> fetchClassRaced(String member) {
        CompletableFuture<String> result = new CompletableFuture<>();
        if (member == null || member.trim().isEmpty()) {
            result.complete("?");
            return result;
        }
        final String cleanMember = member.trim();

        String cached = getCachedClass(cleanMember);
        if (cached != null && !cached.isEmpty()) {
            String abbr = getClassAbbreviation(cached);
            if (!abbr.equals("?")) {
                result.complete(abbr);
                return result;
            }
        }

        CompletableFuture.runAsync(() -> {
            String uuid = null;
            try {
                uuid = resolveUuid(cleanMember);
            } catch (Exception ignored) {
            }
            final String cleanUuid = (uuid == null) ? "" : uuid.replace("-", "").toLowerCase();

            List<java.util.function.Supplier<String>> sources = List.of(
                    () -> classFromFlask(cleanMember, cleanUuid),
                    () -> classFromEliteDirect(cleanMember, cleanUuid),
                    () -> classFromLiveVaMe(cleanMember),
                    () -> classFromOdin(cleanUuid));
            java.util.concurrent.atomic.AtomicInteger remaining = new java.util.concurrent.atomic.AtomicInteger(sources.size());

            for (java.util.function.Supplier<String> src : sources) {
                CompletableFuture.runAsync(() -> {
                    String full = null;
                    try {
                        if (!result.isDone())
                            full = src.get();
                    } catch (Exception ignored) {
                    }
                    if (full != null && !full.isEmpty()) {
                        String abbr = getClassAbbreviation(full);
                        if (!abbr.equals("?") && result.complete(abbr)) {
                            updateDungeonClass(cleanMember, full);
                        }
                    }
                    if (remaining.decrementAndGet() == 0) {
                        result.complete("?");
                    }
                }, CLASS_LOOKUP_POOL);
            }
        }, CLASS_LOOKUP_POOL);
        return result;
    }

    /** Source A: External backend omitted in public source export. */
    private static String classFromFlask(String cleanMember, String cleanUuid) {
        return null;
    }

    /** Source B: local profile cache file only. */
    private static String classFromEliteDirect(String cleanMember, String cleanUuid) {
        if (cleanUuid == null || cleanUuid.isEmpty())
            return null;
        try {
            JsonObject root = loadProfileFromCacheFile(cleanUuid);
            return root != null ? extractDungeonClassFromElite(root) : null;
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Source C: External dungeons API omitted in public source export. */
    private static String classFromLiveVaMe(String cleanMember) {
        return null;
    }

    /** Source D: Cached profile lookup only. */
    private static String classFromOdin(String cleanUuid) {
        if (cleanUuid == null || cleanUuid.isEmpty())
            return null;
        try {
            JsonObject root = fetchHypixelProfile(cleanUuid);
            if (root == null || !root.has("profiles") || !root.get("profiles").isJsonArray())
                return null;
            for (com.google.gson.JsonElement pElem : root.getAsJsonArray("profiles")) {
                JsonObject prof = pElem.getAsJsonObject();
                if (!prof.has("members") || !prof.get("members").isJsonObject())
                    continue;
                JsonObject mems = prof.getAsJsonObject("members");
                for (String k : mems.keySet()) {
                    if (!k.replace("-", "").equalsIgnoreCase(cleanUuid))
                        continue;
                    JsonObject mObj = mems.getAsJsonObject(k);
                    if (!mObj.has("dungeons") || !mObj.get("dungeons").isJsonObject())
                        continue;
                    JsonObject dObj = mObj.getAsJsonObject("dungeons");
                    if (dObj.has("selected_dungeon_class") && !dObj.get("selected_dungeon_class").isJsonNull()) {
                        String sc = dObj.get("selected_dungeon_class").getAsString();
                        if (!getClassAbbreviation(sc).equals("?"))
                            return sc;
                    }
                    if (dObj.has("player_classes") && dObj.get("player_classes").isJsonObject()) {
                        JsonObject pc = dObj.getAsJsonObject("player_classes");
                        String bestClass = "";
                        double maxExp = -1;
                        for (String cName : new String[] { "mage", "archer", "berserk", "healer", "tank" }) {
                            if (pc.has(cName) && pc.get(cName).isJsonObject()) {
                                JsonObject cObj = pc.getAsJsonObject(cName);
                                if (cObj.has("experience")) {
                                    double exp = cObj.get("experience").getAsDouble();
                                    if (exp > maxExp) {
                                        maxExp = exp;
                                        bestClass = cName;
                                    }
                                }
                            }
                        }
                        if (!bestClass.isEmpty())
                            return bestClass;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void triggerPartyClassScan(Minecraft client, boolean sendToParty) {
        if (client == null || client.player == null)
            return;
        sendClassToPartyChat = sendToParty;
        isWaitingForPartyListForClass = true;
        partyMembersForClass.clear();
        partyListClassRequestTime = System.currentTimeMillis();
        client.execute(() -> {
            if (client.getConnection() != null)
                client.getConnection().sendCommand("pl");
            client.player.sendSystemMessage(Component.literal("§e[LiveVA] Fetching party list for class tracking..."));
        });

        SCHEDULER.schedule(() -> {
            if (isWaitingForPartyListForClass) {
                isWaitingForPartyListForClass = false;
                client.execute(() -> {
                    if (client.player != null)
                        client.player
                                .sendSystemMessage(Component.literal("§c[LiveVA] Party list request timed out."));
                });
            }
        }, 3000, TimeUnit.MILLISECONDS);
    }

    private static void processPartyClasses(List<String> members) {
        SCHEDULER.execute(() -> {
            Minecraft client = Minecraft.getInstance();
            if (client == null)
                return;

            // 1. Instant Tab List scan (0ms)
            scanTabListForClasses(client);

            Map<String, String> resolved = new ConcurrentHashMap<>();
            List<CompletableFuture<Void>> futures = new ArrayList<>();

            for (String member : members) {
                String cached = getCachedClass(member);
                if (cached != null && !cached.isEmpty()) {
                    resolved.put(member, getClassAbbreviation(cached));
                    continue;
                }

                // Race all class sources in parallel for un-cached members
                CompletableFuture<Void> future = fetchClassRaced(member).thenAccept(classChar ->
                        resolved.put(member, (classChar == null || classChar.isEmpty()) ? "?" : classChar));
                futures.add(future);
            }

            CompletableFuture<?> allOf = futures.isEmpty()
                    ? CompletableFuture.completedFuture(null)
                    : CompletableFuture.allOf(futures.toArray(new CompletableFuture<?>[0]));

            // Wait (up to 10s) until every member's raced lookup finishes so first-time
            // !class doesn't send '?' before the profile is fetched & saved
            allOf.orTimeout(CLASS_LOOKUP_TOTAL_TIMEOUT_MS, TimeUnit.MILLISECONDS).whenCompleteAsync((ignored, ex) -> {
                StringBuilder resultMsg = new StringBuilder();
                for (String member : members) {
                    String classChar = resolved.get(member);
                    if (classChar == null || classChar.equals("?")) {
                        String cached = getCachedClass(member);
                        if (cached != null && !cached.isEmpty()) {
                            classChar = getClassAbbreviation(cached);
                        }
                    }
                    if (classChar == null || classChar.isEmpty()) {
                        classChar = "?";
                    }
                    if (resultMsg.length() > 0)
                        resultMsg.append(" ");
                    resultMsg.append(member).append(" [").append(classChar).append("]");
                }

                if (resultMsg.length() > 0) {
                    final String msg = resultMsg.toString();
                    client.execute(() -> {
                        if (client.getConnection() != null) {
                            if (client.player != null)
                                client.player.sendSystemMessage(
                                        Component.literal("§a[LiveVA] Detected Party Classes: §f" + msg));
                            if (sendClassToPartyChat) {
                                client.getConnection().sendCommand("pc " + appendAd(msg));
                            }
                        }
                    });
                } else {
                    client.execute(() -> {
                        if (client.player != null)
                            client.player
                                    .sendSystemMessage(Component.literal("§c[LiveVA] Could not detect party classes."));
                    });
                }
            }, SCHEDULER);
        });
    }

    private static void handleMaxclassCommand(Minecraft client, String channelPrefix, String targetUser,
            String channel) {
        SCHEDULER.execute(() -> executeMaxclassLookup(client, channelPrefix, targetUser, null, null));
    }

    private static void executeMaxclassLookup(Minecraft client, String channelPrefix, String targetUser,
            BotCoordinator.PendingTask task, String cmdKey) {
        try {
            if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
                return;
            }
                String targetUuid = resolveUuid(targetUser);
                if (targetUuid == null || targetUuid.isEmpty()) {
                    client.execute(() -> {
                        if (client.player != null)
                            client.player.sendSystemMessage(
                                    Component.literal("§c[LiveVA] Could not resolve UUID for: " + targetUser));
                    });
                    return;
                }

                String cleanUuid = targetUuid.replace("-", "");
                JsonObject root = null;
                JsonObject eliteRoot = fetchCachedProfile(cleanUuid);
                if (eliteRoot != null && eliteRoot.has("unparsed") && eliteRoot.get("unparsed").isJsonObject()) {
                    JsonObject memberObj = eliteRoot.getAsJsonObject("unparsed");
                    if (eliteRoot.has("memberData") && eliteRoot.get("memberData").isJsonObject()) {
                        JsonObject md = eliteRoot.getAsJsonObject("memberData");
                        if (md.has("attributes"))
                            memberObj.add("attributes", md.get("attributes"));
                    }
                    JsonObject syntheticProfile = new JsonObject();
                    JsonObject members = new JsonObject();
                    members.add(cleanUuid, memberObj);
                    syntheticProfile.add("members", members);
                    syntheticProfile.addProperty("selected", true);
                    JsonArray profiles = new JsonArray();
                    profiles.add(syntheticProfile);
                    root = new JsonObject();
                    root.add("profiles", profiles);
                } else {
                    root = fetchHypixelProfile(targetUuid);
                }

                if (root != null && root.has("profiles") && root.get("profiles").isJsonArray()) {
                    com.google.gson.JsonArray profiles = root.getAsJsonArray("profiles");
                    com.google.gson.JsonObject selectedProfile = null;

                    for (com.google.gson.JsonElement pElem : profiles) {
                        com.google.gson.JsonObject prof = pElem.getAsJsonObject();
                        if (prof.has("selected") && prof.get("selected").getAsBoolean()) {
                            selectedProfile = prof;
                            break;
                        }
                    }

                    if (selectedProfile == null && profiles.size() > 0) {
                        for (com.google.gson.JsonElement pElem : profiles) {
                            com.google.gson.JsonObject prof = pElem.getAsJsonObject();
                            if (prof.has("members") && prof.get("members").isJsonObject()) {
                                com.google.gson.JsonObject mems = prof.getAsJsonObject("members");
                                for (String mk : mems.keySet()) {
                                    if (mk.replace("-", "").equalsIgnoreCase(cleanUuid)) {
                                        if (mems.getAsJsonObject(mk).has("dungeons")) {
                                            selectedProfile = prof;
                                            break;
                                        }
                                    }
                                }
                            }
                            if (selectedProfile != null)
                                break;
                        }
                        if (selectedProfile == null) {
                            selectedProfile = profiles.get(0).getAsJsonObject();
                        }
                    }

                    if (selectedProfile != null && selectedProfile.has("members")
                            && selectedProfile.get("members").isJsonObject()) {
                        com.google.gson.JsonObject members = selectedProfile.getAsJsonObject("members");
                        String matchedUuidKey = null;
                        for (String memberKey : members.keySet()) {
                            if (memberKey.replace("-", "").equalsIgnoreCase(cleanUuid)) {
                                matchedUuidKey = memberKey;
                                break;
                            }
                        }

                        if (matchedUuidKey != null) {
                            com.google.gson.JsonObject member = members.getAsJsonObject(matchedUuidKey);
                            if (member.has("dungeons")) {
                                com.google.gson.JsonObject dungeons = member.getAsJsonObject("dungeons");
                                com.google.gson.JsonObject classes = dungeons.has("player_classes")
                                        ? dungeons.getAsJsonObject("player_classes")
                                        : new com.google.gson.JsonObject();

                                double archXp = classes.has("archer")
                                        && classes.getAsJsonObject("archer").has("experience")
                                                ? classes.getAsJsonObject("archer").get("experience")
                                                        .getAsDouble()
                                                : 0;
                                double bersXp = classes.has("berserk")
                                        && classes.getAsJsonObject("berserk").has("experience")
                                                ? classes.getAsJsonObject("berserk").get("experience")
                                                        .getAsDouble()
                                                : 0;
                                double healXp = classes.has("healer")
                                        && classes.getAsJsonObject("healer").has("experience")
                                                ? classes.getAsJsonObject("healer").get("experience")
                                                        .getAsDouble()
                                                : 0;
                                double mageXp = classes.has("mage")
                                        && classes.getAsJsonObject("mage").has("experience")
                                                ? classes.getAsJsonObject("mage").get("experience")
                                                        .getAsDouble()
                                                : 0;
                                double tankXp = classes.has("tank")
                                        && classes.getAsJsonObject("tank").has("experience")
                                                ? classes.getAsJsonObject("tank").get("experience")
                                                        .getAsDouble()
                                                : 0;

                                double archBoost = 0, bersBoost = 0, healBoost = 0, mageBoost = 0,
                                        tankBoost = 0;
                                com.google.gson.JsonObject perks = null;
                                if (member.has("player_data")
                                        && member.getAsJsonObject("player_data").has("perks")
                                        && member.getAsJsonObject("player_data").get("perks").isJsonObject()) {
                                    perks = member.getAsJsonObject("player_data").getAsJsonObject("perks");
                                } else if (member.has("perks") && member.get("perks").isJsonObject()) {
                                    perks = member.getAsJsonObject("perks");
                                }

                                double catacombsGraduateBoost = 0;
                                if (member.has("attributes") && member.get("attributes").isJsonObject()) {
                                    com.google.gson.JsonObject attrs = member.getAsJsonObject("attributes");
                                    if (attrs.has("stacks") && attrs.get("stacks").isJsonObject()
                                            && attrs.getAsJsonObject("stacks").has("catacombs_graduate")) {
                                        catacombsGraduateBoost = (attrs.getAsJsonObject("stacks")
                                                .get("catacombs_graduate").getAsInt() * 20.0 / 24.0) / 100.0;
                                    } else if (attrs.has("catacombs_graduate")) {
                                        catacombsGraduateBoost = (attrs.get("catacombs_graduate").getAsInt()
                                                * 20.0 / 24.0) / 100.0;
                                    }
                                }
                                if (catacombsGraduateBoost == 0 && perks != null && perks.has("catacombs_graduate")) {
                                    catacombsGraduateBoost = (perks.get("catacombs_graduate").getAsInt()
                                            * 20.0 / 24.0) / 100.0;
                                }

                                if (perks != null) {
                                    if (perks.has("toxophilite"))
                                        archBoost = perks.get("toxophilite").getAsInt() * 0.02;
                                    if (perks.has("unbridled_rage"))
                                        bersBoost = perks.get("unbridled_rage").getAsInt() * 0.02;
                                    if (perks.has("heart_of_gold"))
                                        healBoost = perks.get("heart_of_gold").getAsInt() * 0.02;
                                    if (perks.has("cold_efficiency"))
                                        mageBoost = perks.get("cold_efficiency").getAsInt() * 0.02;
                                    if (perks.has("diamond_in_the_rough"))
                                        tankBoost = perks.get("diamond_in_the_rough").getAsInt() * 0.02;
                                }

                                archBoost += catacombsGraduateBoost;
                                bersBoost += catacombsGraduateBoost;
                                healBoost += catacombsGraduateBoost;
                                mageBoost += catacombsGraduateBoost;
                                tankBoost += catacombsGraduateBoost;

                                double[] classXpsLeft = new double[] {
                                        Math.max(569809640 - archXp, 0),
                                        Math.max(569809640 - bersXp, 0),
                                        Math.max(569809640 - healXp, 0),
                                        Math.max(569809640 - mageXp, 0),
                                        Math.max(569809640 - tankXp, 0)
                                };

                                double[] classPerRun = new double[] {
                                        313400 * (1.04 + archBoost),
                                        313400 * (1.04 + bersBoost),
                                        313400 * (1.04 + healBoost),
                                        313400 * (1.04 + mageBoost),
                                        313400 * (1.04 + tankBoost)
                                };

                                int[] runsToCa50 = new int[] { 0, 0, 0, 0, 0 };

                                // Greedy simulation: pick the class with most XP left,
                                // process in bulk chunks to avoid 1-run-at-a-time slowness
                                while (true) {
                                    // Find class with most XP remaining
                                    double maxVal = -1;
                                    int maxIndex = -1;
                                    for (int i = 0; i < 5; i++) {
                                        if (classXpsLeft[i] > maxVal) {
                                            maxVal = classXpsLeft[i];
                                            maxIndex = i;
                                        }
                                    }
                                    if (maxVal <= 0)
                                        break;

                                    double activeXpPerRun = classPerRun[maxIndex];
                                    double passiveXpPerRun = activeXpPerRun / 4.0;

                                    // Runs until this class reaches 0
                                    int chunk = (int) Math.ceil(maxVal / activeXpPerRun);

                                    // Runs until any other class overtakes the leader
                                    for (int i = 0; i < 5; i++) {
                                        if (i == maxIndex || classXpsLeft[i] <= 0)
                                            continue;
                                        double gap = maxVal - classXpsLeft[i];
                                        double netGainRate = activeXpPerRun - passiveXpPerRun;
                                        if (netGainRate > 0 && gap > 0) {
                                            // After N runs: leader shrinks by N*active,
                                            // other shrinks by N*passive. Crossover at:
                                            int crossover = (int) Math.floor(gap / netGainRate);
                                            if (crossover < 1)
                                                crossover = 1;
                                            if (crossover < chunk)
                                                chunk = crossover;
                                        } else if (gap <= 0) {
                                            // Tied: process only 1 run before re-evaluating
                                            chunk = 1;
                                            break;
                                        }
                                    }

                                    if (chunk <= 0)
                                        chunk = 1;

                                    // Apply chunk runs
                                    runsToCa50[maxIndex] += chunk;
                                    classXpsLeft[maxIndex] -= chunk * activeXpPerRun;
                                    for (int i = 0; i < 5; i++) {
                                        if (i != maxIndex) {
                                            classXpsLeft[i] -= chunk * passiveXpPerRun;
                                        }
                                    }
                                }

                                int totalRuns = 0;
                                for (int i = 0; i < 5; i++)
                                    totalRuns += runsToCa50[i];

                                java.util.List<String> parts = new java.util.ArrayList<>();
                                if (runsToCa50[0] > 0)
                                    parts.add(runsToCa50[0] + "A");
                                if (runsToCa50[1] > 0)
                                    parts.add(runsToCa50[1] + "B");
                                if (runsToCa50[2] > 0)
                                    parts.add(runsToCa50[2] + "H");
                                if (runsToCa50[3] > 0)
                                    parts.add(runsToCa50[3] + "M");
                                if (runsToCa50[4] > 0)
                                    parts.add(runsToCa50[4] + "T");

                                String formattedClasses = parts.isEmpty() ? "Maxed!"
                                        : String.join(" | ", parts);
                                final int finalTotalRuns = totalRuns;
                                final String msgToSend = targetUser + " \u27A4 " + finalTotalRuns
                                        + " M7s for CA50 (" + formattedClasses + ")";
                                final String localMsg = "§a[LiveVA] §e" + targetUser + " §7\u27A4 §b" + finalTotalRuns
                                        + " §7M7s for CA50 §f(" + formattedClasses + ")";

                                if (channelPrefix != null && !channelPrefix.isEmpty()) {
                                    BotCoordinator.sendIfUnclaimed(client, task, cmdKey,
                                            channelPrefix + appendAd(msgToSend));
                                } else {
                                    client.execute(() -> {
                                        if (client.player != null) {
                                            client.player.sendSystemMessage(Component.literal(localMsg));
                                        }
                                    });
                                }
                                return;
                            }
                        }
                    }
                }

                if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
                    return;
                }
                client.execute(() -> {
                    if (client.player != null) {
                        client.player.sendSystemMessage(
                                Component.literal("§c[LiveVA] No active dungeon profile found for: " + targetUser));
                    }
                });
            } catch (Exception e) {
                LOGGER.error("[LiveVA] Error processing maxclass for " + targetUser, e);
                if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
                    return;
                }
                client.execute(() -> {
                    if (client.player != null) {
                        client.player.sendSystemMessage(
                                Component.literal("§c[LiveVA] Error looking up maxclass for: " + targetUser));
                    }
                });
            }
    }

    private static void fetchPowerFallback(Minecraft client, String target, String channelPrefix) {
        fetchPowerFallback(client, target, channelPrefix, null, null);
    }

    private static void fetchPowerFallback(Minecraft client, String target, String channelPrefix,
            BotCoordinator.PendingTask task, String cmdKey) {
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        String cacheKey = target != null ? target.trim().toLowerCase(Locale.ROOT) : "";

        // External API lookups omitted in public source export (uses local cache only).
        String targetUuid = resolveUuidFast(target).replace("-", "").toLowerCase(Locale.ROOT);
        try {
            if (!targetUuid.isEmpty()) {
                JsonObject eliteRoot = fetchCachedProfileDirect(targetUuid, 12_000);
                if (eliteRoot != null) {
                    String powerStr = extractPowerFromElite(eliteRoot);
                    if (powerStr != null && !powerStr.isEmpty()) {
                        String response = target + " --> " + powerStr;
                        FAST_POWER_CACHE.put(cacheKey, new CachedPowerEntry(response, System.currentTimeMillis()));
                        final String finalMsg = channelPrefix + appendAd(response);
                        BotCoordinator.sendIfUnclaimed(client, task, cmdKey, finalMsg);
                        return;
                    }
                }
            }
        } catch (Exception ignored) {
        }

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        // Emergency fallback if both live endpoints temporarily failed
        CachedPowerEntry fallbackPower = FAST_POWER_CACHE.get(cacheKey);
        if (fallbackPower != null && (System.currentTimeMillis() - fallbackPower.cachedAtMs()) < FALLBACK_CACHE_TTL_MS) {
            final String finalMsg = channelPrefix + appendAd(fallbackPower.formattedResponse());
            BotCoordinator.sendIfUnclaimed(client, task, cmdKey, finalMsg);
            return;
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(Component
                        .literal("§c[LiveVA] Power fetch failed for " + target + "!"));
            }
        });
    }

    public static class CurrencyResult {
        public double purse = 0;
        public double coopBank = 0;
        public double personalBank = 0;
        public String profileName = "";
        public boolean isCoop = true;
        public boolean found = false;
        public boolean claimedByOther = false;
    }

    public static String formatCoins(double coins) {
        long amount = Math.round(coins);
        if (amount >= 1_000_000_000L) {
            double inB = amount / 1_000_000_000.0;
            return (inB == (long) inB) ? String.format(Locale.US, "%dB", (long) inB)
                    : String.format(Locale.US, "%.2fB", inB);
        } else if (amount >= 1_000_000L) {
            double inM = amount / 1_000_000.0;
            return (inM == (long) inM) ? String.format(Locale.US, "%dM", (long) inM)
                    : String.format(Locale.US, "%.2fM", inM);
        } else if (amount >= 1_000L) {
            double inK = amount / 1_000.0;
            return (inK == (long) inK) ? String.format(Locale.US, "%dK", (long) inK)
                    : String.format(Locale.US, "%.1fK", inK);
        }
        return String.format(Locale.US, "%,d", amount);
    }

    public static String formatCoinsDetail(double coins) {
        long amount = Math.round(coins);
        if (amount >= 1_000_000L) {
            return formatCoins(coins) + " (" + String.format(Locale.US, "%,d", amount) + ")";
        }
        return String.format(Locale.US, "%,d", amount);
    }

    public static String formatBankDetail(double coopBank, double personalBank) {
        double total = coopBank + personalBank;
        return formatCoins(total) + " (Co-op: " + formatCoins(coopBank) + " | Personal: " + formatCoins(personalBank)
                + ")";
    }

    private static void handleCoinsCommand(Minecraft client, String target, String channelPrefix) {
        handleCoinsCommand(client, target, channelPrefix, null, null);
    }

    private static double parsePurseFromLine(String rawLine) {
        if (rawLine == null || rawLine.isEmpty()) return -1.0;
        String clean = ChatFormatting.stripFormatting(rawLine);
        if (clean == null || clean.isEmpty()) return -1.0;
        // Strip Hypixel's invisible/emoji dummy holder characters (e.g. 🎂, 👽) so split numbers stay intact
        clean = clean.replaceAll("[^\\x20-\\x7E]", "").trim();
        Matcher m = SCOREBOARD_PURSE_PATTERN.matcher(clean);
        if (m.find()) {
            String numStr = m.group(1).replace(",", "");
            double val = Double.parseDouble(numStr);
            String unit = m.group(2);
            if (unit != null) {
                switch (unit.toUpperCase(Locale.ROOT)) {
                    case "K" -> val *= 1_000.0;
                    case "M" -> val *= 1_000_000.0;
                    case "B" -> val *= 1_000_000_000.0;
                }
            }
            return val;
        }
        return -1.0;
    }

    public static double readLiveScoreboardPursePublic(Minecraft client) {
        return readLiveScoreboardPurse(client);
    }

    private static double readLiveScoreboardPurse(Minecraft client) {
        try {
            if (client == null || client.level == null) return -1.0;
            net.minecraft.world.scores.Scoreboard scoreboard = client.level.getScoreboard();
            if (scoreboard == null) return -1.0;

            // 1. Primary: Read active SIDEBAR objective entries cleanly (prefix + suffix without dummy holder)
            net.minecraft.world.scores.Objective sidebar = scoreboard.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
            if (sidebar != null) {
                for (net.minecraft.world.scores.PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
                    if (entry.display() != null) {
                        double val = parsePurseFromLine(entry.display().getString());
                        if (val >= 0.0) return val;
                    }
                    net.minecraft.world.scores.PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
                    if (team != null) {
                        // Concatenate prefix + suffix directly (skip dummy entry.owner() which can split numbers)
                        String joined = team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString();
                        double val = parsePurseFromLine(joined);
                        if (val >= 0.0) return val;
                    }
                }
            }

            // 2. Fallback: Scan all PlayerTeams using prefix + suffix only (never inserting fake player holder)
            for (net.minecraft.world.scores.PlayerTeam team : scoreboard.getPlayerTeams()) {
                String joined = team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString();
                double val = parsePurseFromLine(joined);
                if (val >= 0.0) return val;
            }
        } catch (Exception ignored) {
        }
        return -1.0;
    }

    private static void handleCoinsCommand(Minecraft client, String target, String channelPrefix,
            BotCoordinator.PendingTask task, String cmdKey) {
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        // True 0ms real-time purse from live SkyBlock scoreboard when querying yourself
        if (client != null && client.player != null && target != null
                && target.equalsIgnoreCase(client.player.getGameProfile().name())) {
            double livePurse = readLiveScoreboardPurse(client);
            if (livePurse >= 0.0) {
                String response = target + " --> Purse: " + formatCoinsDetail(livePurse);
                final String finalMsg = channelPrefix + appendAd(response);
                BotCoordinator.sendIfUnclaimed(client, task, cmdKey, finalMsg);
                return;
            }
        }
        CurrencyResult res = fetchCurrencyData(client, target, cmdKey);
        if (res != null && res.claimedByOther) {
            return; // Another LiveVA user already claimed & replied
        }
        if (res != null && res.found) {
            String response = target + " --> Purse: " + formatCoinsDetail(res.purse);
            final String finalMsg = channelPrefix + appendAd(response);
            BotCoordinator.sendIfUnclaimed(client, task, cmdKey, finalMsg);
            return;
        }

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(Component.literal("§c[LiveVA] Coins fetch failed for " + target + "!"));
            }
        });
    }

    private static void handleBankCommand(Minecraft client, String target, String channelPrefix) {
        handleBankCommand(client, target, channelPrefix, null, null, null);
    }

    private static double parseScaledCoins(String numStr, String unit) {
        if (numStr == null || numStr.isEmpty()) return -1.0;
        double val = Double.parseDouble(numStr.replace(",", ""));
        if (unit != null) {
            switch (unit.toUpperCase(Locale.ROOT)) {
                case "K" -> val *= 1_000.0;
                case "M" -> val *= 1_000_000.0;
                case "B" -> val *= 1_000_000_000.0;
            }
        }
        return val;
    }

    private static void trackLiveBankFromChat(Minecraft client, String cleanText) {
        if (cleanText == null || cleanText.isEmpty()) return;
        Matcher m = CHAT_BANK_UPDATE_PATTERN.matcher(cleanText);
        if (!m.find()) return;
        try {
            double newBalance = parseScaledCoins(m.group(1), m.group(2));
            if (newBalance < 0.0) return;

            String screenTitle = "";
            if (client != null && client.gui != null && client.gui.screen() != null
                    && client.gui.screen().getTitle() != null) {
                screenTitle = client.gui.screen().getTitle().getString().toLowerCase(Locale.ROOT);
            }

            if (screenTitle.contains("personal")) {
                liveSelfPersonalBank = newBalance;
                if (liveSelfCoopBank < 0.0) liveSelfCoopBank = 0.0;
            } else if (screenTitle.contains("co-op") || screenTitle.contains("coop")) {
                liveSelfCoopBank = newBalance;
                liveSelfIsCoop = true;
                if (liveSelfPersonalBank < 0.0) liveSelfPersonalBank = 0.0;
            } else {
                // If bank screen already closed or title is generic, check Tab List or default to personal/solo bank
                CurrencyResult tabRes = readLiveTabBank(client);
                if (tabRes != null && tabRes.found) {
                    liveSelfCoopBank = tabRes.coopBank;
                    liveSelfPersonalBank = tabRes.personalBank;
                    liveSelfIsCoop = tabRes.isCoop;
                } else {
                    liveSelfPersonalBank = newBalance;
                    if (liveSelfCoopBank < 0.0) liveSelfCoopBank = 0.0;
                }
            }
            liveSelfBankUpdatedAtMs = System.currentTimeMillis();
        } catch (Exception ignored) {
        }
    }

    private static CurrencyResult readLiveTabBank(Minecraft client) {
        try {
            if (client == null || client.getConnection() == null) return null;
            for (net.minecraft.client.multiplayer.PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
                if (entry == null || entry.getTabListDisplayName() == null) continue;
                String clean = ChatFormatting.stripFormatting(entry.getTabListDisplayName().getString());
                if (clean == null || clean.isEmpty()) continue;
                clean = clean.replaceAll("[^\\x20-\\x7E]", "").trim();
                Matcher m = TAB_BANK_PATTERN.matcher(clean);
                if (m.find()) {
                    double first = parseScaledCoins(m.group(1), m.group(2));
                    if (first < 0.0) continue;
                    CurrencyResult res = new CurrencyResult();
                    if (m.group(3) != null) {
                        // Co-op profile format: "Bank: <Co-op> / <Personal>"
                        double second = parseScaledCoins(m.group(3), m.group(4));
                        res.isCoop = true;
                        res.coopBank = first;
                        res.personalBank = Math.max(0.0, second);
                    } else {
                        // Solo profile format (no Co-op bank, personal only): "Bank: <Amount>"
                        res.isCoop = false;
                        res.coopBank = 0.0;
                        res.personalBank = first;
                    }
                    res.found = true;
                    return res;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void handleBankCommand(Minecraft client, String target, String channelPrefix, String bankType,
            BotCoordinator.PendingTask task, String cmdKey) {
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        CurrencyResult res = null;
        // True 0ms real-time bank for yourself via SkyBlock Tab List ("Bank: X / Y") or recent deposit/withdraw chat
        if (client != null && client.player != null && target != null
                && target.equalsIgnoreCase(client.player.getGameProfile().name())) {
            res = readLiveTabBank(client);
            if ((res == null || !res.found) && liveSelfBankUpdatedAtMs > 0L
                    && (System.currentTimeMillis() - liveSelfBankUpdatedAtMs) < 15L * 60L * 1000L) {
                res = new CurrencyResult();
                res.isCoop = liveSelfIsCoop;
                res.coopBank = Math.max(0.0, liveSelfCoopBank);
                res.personalBank = Math.max(0.0, liveSelfPersonalBank);
                res.found = true;
            }
        }
        if (res == null || !res.found) {
            res = fetchCurrencyData(client, target, cmdKey);
        }
        if (res != null && res.claimedByOther) {
            return; // Another LiveVA user already claimed & replied
        }
        if (res != null && res.found) {
            String response;
            if (bankType != null && bankType.toLowerCase().startsWith("c")) {
                if (!res.isCoop) {
                    response = target + " --> Co-op Bank: None (Solo Profile)";
                } else {
                    response = target + " --> Co-op Bank: " + formatCoinsDetail(res.coopBank);
                }
            } else if (bankType != null && bankType.toLowerCase().startsWith("p")) {
                double pVal = (!res.isCoop && res.personalBank <= 0 && res.coopBank > 0) ? res.coopBank : res.personalBank;
                response = target + " --> Personal Bank: " + formatCoinsDetail(pVal);
            } else {
                if (!res.isCoop) {
                    response = target + " --> Bank: " + formatCoinsDetail(res.personalBank) + " (Personal)";
                } else {
                    response = target + " --> Bank: " + formatBankDetail(res.coopBank, res.personalBank);
                }
            }
            final String finalMsg = channelPrefix + appendAd(response);
            BotCoordinator.sendIfUnclaimed(client, task, cmdKey, finalMsg);
            return;
        }

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(Component.literal("§c[LiveVA] Bank fetch failed for " + target + "!"));
            }
        });
    }

    private static CurrencyResult fetchCurrencyData(Minecraft client, String target) {
        return fetchCurrencyData(client, target, null);
    }

    private static CurrencyResult fetchCurrencyData(Minecraft client, String target, String claimKey) {
        String cacheKey = target != null ? target.trim().toLowerCase(Locale.ROOT) : "";

        // External currency API calls omitted in public source export (local cache only).
        String targetUuid = resolveUuidFast(target);
        if (targetUuid != null && !targetUuid.isEmpty()) {
            String cleanTargetUuid = targetUuid.replace("-", "").toLowerCase();
            try {
                JsonObject eliteRoot = fetchCachedProfileDirect(cleanTargetUuid, 12_000);
                if (eliteRoot != null) {
                    CurrencyResult res = new CurrencyResult();
                    if (eliteRoot.has("purse") && !eliteRoot.get("purse").isJsonNull()) {
                        res.purse = eliteRoot.get("purse").getAsDouble();
                        res.found = true;
                    } else if (eliteRoot.has("unparsed") && eliteRoot.get("unparsed").isJsonObject()) {
                        JsonObject unp = eliteRoot.getAsJsonObject("unparsed");
                        if (unp.has("currencies") && unp.get("currencies").isJsonObject()) {
                            JsonObject curr = unp.getAsJsonObject("currencies");
                            if (curr.has("coin_purse") && !curr.get("coin_purse").isJsonNull()) {
                                res.purse = curr.get("coin_purse").getAsDouble();
                                res.found = true;
                            }
                        }
                    }

                    if (eliteRoot.has("bankBalance") && !eliteRoot.get("bankBalance").isJsonNull()) {
                        res.coopBank = eliteRoot.get("bankBalance").getAsDouble();
                        res.found = true;
                    } else if (eliteRoot.has("banking") && eliteRoot.get("banking").isJsonObject()) {
                        JsonObject b = eliteRoot.getAsJsonObject("banking");
                        if (b.has("balance") && !b.get("balance").isJsonNull()) {
                            res.coopBank = b.get("balance").getAsDouble();
                            res.found = true;
                        }
                    } else if (eliteRoot.has("unparsed") && eliteRoot.get("unparsed").isJsonObject()) {
                        JsonObject unp = eliteRoot.getAsJsonObject("unparsed");
                        if (unp.has("banking") && unp.get("banking").isJsonObject()) {
                            JsonObject b = unp.getAsJsonObject("banking");
                            if (b.has("balance") && !b.get("balance").isJsonNull()) {
                                res.coopBank = b.get("balance").getAsDouble();
                                res.found = true;
                            }
                        }
                    }

                    if (eliteRoot.has("personalBank") && !eliteRoot.get("personalBank").isJsonNull()) {
                        res.personalBank = eliteRoot.get("personalBank").getAsDouble();
                    }

                    if (eliteRoot.has("profileName") && !eliteRoot.get("profileName").isJsonNull()) {
                        res.profileName = eliteRoot.get("profileName").getAsString();
                    } else if (eliteRoot.has("cute_name") && !eliteRoot.get("cute_name").isJsonNull()) {
                        res.profileName = eliteRoot.get("cute_name").getAsString();
                    }
                    if (res.found) {
                        FAST_CURRENCY_CACHE.put(cacheKey, new CachedCurrencyEntry(res, System.currentTimeMillis()));
                        return res;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // Priority 3 (Last): Emergency fallback to recent memory cache or local skyblockapi/currency.json
        CachedCurrencyEntry fallbackCurr = FAST_CURRENCY_CACHE.get(cacheKey);
        if (fallbackCurr != null && (System.currentTimeMillis() - fallbackCurr.cachedAtMs()) < FALLBACK_CACHE_TTL_MS) {
            return fallbackCurr.result();
        }
        if (targetUuid != null && !targetUuid.isEmpty()) {
            String cleanTargetUuid = targetUuid.replace("-", "").toLowerCase();
            CurrencyResult localRes = readCurrencyFromJson(cleanTargetUuid);
            if (localRes != null && localRes.found) {
                return localRes;
            }
        }
        return null;
    }

    private static CurrencyResult readCurrencyFromJson(String cleanTargetUuid) {
        try {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("skyblockapi/currency.json");
            if (!Files.exists(file)) {
                file = Path.of("config/skyblockapi/currency.json");
            }
            if (!Files.exists(file)) {
                return null;
            }
            String content = Files.readString(file);
            JsonObject root = JsonParser.parseString(content).getAsJsonObject();
            if (!root.has("@skyblockapi:data")) {
                return null;
            }
            JsonObject dataObj = root.getAsJsonObject("@skyblockapi:data");
            JsonObject playerProfiles = null;
            for (String key : dataObj.keySet()) {
                String cleanKey = key.replace("-", "").toLowerCase();
                if (cleanKey.equals(cleanTargetUuid)) {
                    JsonElement el = dataObj.get(key);
                    if (el != null && el.isJsonObject()) {
                        playerProfiles = el.getAsJsonObject();
                    }
                    break;
                }
            }
            if (playerProfiles == null) {
                return null;
            }

            String activeProfileName = getActiveProfileName(cleanTargetUuid);
            JsonObject targetProf = null;
            String chosenName = "";

            if (activeProfileName != null && playerProfiles.has(activeProfileName)
                    && playerProfiles.get(activeProfileName).isJsonObject()) {
                targetProf = playerProfiles.getAsJsonObject(activeProfileName);
                chosenName = activeProfileName;
            } else {
                double bestWealth = -1;
                for (String profName : playerProfiles.keySet()) {
                    JsonElement el = playerProfiles.get(profName);
                    if (el != null && el.isJsonObject()) {
                        JsonObject pObj = el.getAsJsonObject();
                        double p = (pObj.has("purse") && !pObj.get("purse").isJsonNull())
                                ? pObj.get("purse").getAsDouble()
                                : 0.0;
                        double cb = (pObj.has("coopBank") && !pObj.get("coopBank").isJsonNull())
                                ? pObj.get("coopBank").getAsDouble()
                                : 0.0;
                        double pb = (pObj.has("personalBank") && !pObj.get("personalBank").isJsonNull())
                                ? pObj.get("personalBank").getAsDouble()
                                : 0.0;
                        double wealth = p + Math.max(cb, pb);
                        if (wealth > bestWealth) {
                            bestWealth = wealth;
                            targetProf = pObj;
                            chosenName = profName;
                        }
                    }
                }
            }

            if (targetProf != null) {
                CurrencyResult res = new CurrencyResult();
                res.purse = (targetProf.has("purse") && !targetProf.get("purse").isJsonNull())
                        ? targetProf.get("purse").getAsDouble()
                        : 0.0;
                res.coopBank = (targetProf.has("coopBank") && !targetProf.get("coopBank").isJsonNull())
                        ? targetProf.get("coopBank").getAsDouble()
                        : 0.0;
                res.personalBank = (targetProf.has("personalBank") && !targetProf.get("personalBank").isJsonNull())
                        ? targetProf.get("personalBank").getAsDouble()
                        : 0.0;
                res.profileName = chosenName;
                res.found = true;
                return res;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String getActiveProfileName(String cleanTargetUuid) {
        try {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("skyblockapi/profiles.json");
            if (!Files.exists(file)) {
                file = Path.of("config/skyblockapi/profiles.json");
            }
            if (Files.exists(file)) {
                String content = Files.readString(file);
                JsonObject root = JsonParser.parseString(content).getAsJsonObject();
                if (root.has("@skyblockapi:data")) {
                    JsonObject dataObj = root.getAsJsonObject("@skyblockapi:data");
                    for (String key : dataObj.keySet()) {
                        String cleanKey = key.replace("-", "").toLowerCase();
                        if (cleanKey.equals(cleanTargetUuid)) {
                            JsonElement el = dataObj.get(key);
                            if (el != null && el.isJsonObject()) {
                                JsonObject pData = el.getAsJsonObject();
                                if (pData.has("activeProfile") && !pData.get("activeProfile").isJsonNull()) {
                                    return pData.get("activeProfile").getAsString();
                                }
                                if (pData.has("selectedProfile") && !pData.get("selectedProfile").isJsonNull()) {
                                    return pData.get("selectedProfile").getAsString();
                                }
                                double bestLevel = -1;
                                String bestProf = null;
                                for (String profName : pData.keySet()) {
                                    JsonElement pEl = pData.get(profName);
                                    if (pEl != null && pEl.isJsonObject()) {
                                        JsonObject profObj = pEl.getAsJsonObject();
                                        if (profObj.has("selected") && !profObj.get("selected").isJsonNull()
                                                && profObj.get("selected").getAsBoolean()) {
                                            return profName;
                                        }
                                        if (profObj.has("sbLevel") && !profObj.get("sbLevel").isJsonNull()) {
                                            double lvl = profObj.get("sbLevel").getAsDouble();
                                            if (lvl > bestLevel) {
                                                bestLevel = lvl;
                                                bestProf = profName;
                                            }
                                        }
                                    }
                                }
                                if (bestProf != null)
                                    return bestProf;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}