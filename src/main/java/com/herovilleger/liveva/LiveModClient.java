package com.herovilleger.liveva;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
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
import java.io.OutputStream;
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

    // Emergency fallback cache TTL only used when live Flask + EliteSkyblock APIs
    // both fail
    private static final long FALLBACK_CACHE_TTL_MS = 60_000L;
    private static final Pattern SCOREBOARD_PURSE_PATTERN = Pattern
            .compile("(?i)(?:purse|piggy)\\s*:\\s*([0-9,]+(?:\\.[0-9]+)?)([KMB])?");
    private static final Pattern TAB_BANK_PATTERN = Pattern
            .compile("(?i)\\bBank:\\s*([0-9,.]+)\\s*([KMB])?(?:\\s*/\\s*([0-9,.]+)\\s*([KMB])?)?");
    private static final Pattern CHAT_BANK_UPDATE_PATTERN = Pattern.compile(
            "(?i)You have (?:deposited|withdrawn) .+!\\s*You now have ([0-9,.]+)\\s*([KMB])? coins in your account!?");
    private static volatile double liveSelfCoopBank = -1.0;
    private static volatile double liveSelfPersonalBank = -1.0;
    private static volatile boolean liveSelfIsCoop = false;
    private static volatile long liveSelfBankUpdatedAtMs = 0L;
    private static final Map<String, CachedPowerEntry> FAST_POWER_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, CachedCurrencyEntry> FAST_CURRENCY_CACHE = new ConcurrentHashMap<>();

    private record CachedPowerEntry(String formattedResponse, long cachedAtMs) {
    }

    private record CachedCurrencyEntry(CurrencyResult result, long cachedAtMs) {
    }

    // --- Master Config Variables (All chat commands default to Party ON,
    // Guild/Public OFF) ---
    public static boolean isAfk = false, autoAccept = true, autoWelcome = true, deathBot = true;
    public static boolean mathBot = true, mathGuild = false, mathParty = true, mathPublic = false;
    public static boolean guildP = false, privateP = true, publicP = false;
    public static boolean chestAll = false, chestParty = false, chestGuild = false;
    public static boolean showChestProfit = true;
    public static boolean chatAll = false, chatParty = true, chatGuild = false;
    public static boolean showAds = false;

    public static boolean whoCommand = true, whoGuild = false, whoParty = true, whoPublic = false;
    public static boolean maxorCommand = false;
    public static boolean maxclassCommand = true, rtcaGuild = false, rtcaParty = true, rtcaPublic = false;
    public static boolean powerCommand = true, powerGuild = false, powerParty = true, powerPublic = false;
    public static boolean coinsCommand = true, coinsGuild = false, coinsParty = true, coinsPublic = false;
    public static boolean bankCommand = true, bankGuild = false, bankParty = true, bankPublic = false;
    public static boolean cataCommand = true, cataGuild = false, cataParty = true, cataPublic = false;
    public static boolean pbCommand = true, pbGuild = false, pbParty = true, pbPublic = false;
    public static boolean pfSmartCard = true;
    public static boolean trustedPartyCmds = true;
    private static volatile long lastTrustedPartyCmdMs = 0L;
    public static boolean nwCommand = true, nwGuild = false, nwParty = true, nwPublic = false;
    public static boolean priceCommand = true, priceGuild = false, priceParty = true, pricePublic = false;
    public static boolean helpCommand = true, helpGuild = false, helpParty = true, helpPublic = false;
    public static boolean mathDm = true, powerDm = true, coinsDm = true, bankDm = true, cataDm = true,
            nwDm = true, priceDm = true, helpDm = true, whoDm = true, pbDm = true, rtcaDm = true;

    public static boolean isAllCmdsDmOn() {
        return mathDm && powerDm && coinsDm && bankDm && cataDm
                && nwDm && priceDm && helpDm && whoDm && pbDm && rtcaDm;
    }

    public static void setAllCmdsDm(boolean on) {
        mathDm = powerDm = coinsDm = bankDm = cataDm = nwDm
                = priceDm = helpDm = whoDm = pbDm = rtcaDm = on;
    }

    public static boolean isAllCmdsPartyOn() {
        return mathParty && powerParty && coinsParty && bankParty && cataParty
                && nwParty && priceParty && helpParty && whoParty && pbParty && rtcaParty;
    }

    public static void setAllCmdsParty(boolean on) {
        mathParty = powerParty = coinsParty = bankParty = cataParty = nwParty
                = priceParty = helpParty = whoParty = pbParty = rtcaParty = on;
    }

    public static boolean isAllCmdsGuildOn() {
        return mathGuild && powerGuild && coinsGuild && bankGuild && cataGuild
                && nwGuild && priceGuild && helpGuild && whoGuild && pbGuild && rtcaGuild;
    }

    public static void setAllCmdsGuild(boolean on) {
        mathGuild = powerGuild = coinsGuild = bankGuild = cataGuild = nwGuild
                = priceGuild = helpGuild = whoGuild = pbGuild = rtcaGuild = on;
    }

    public static boolean isAllCmdsPublicOn() {
        return mathPublic && powerPublic && coinsPublic && bankPublic && cataPublic
                && nwPublic && pricePublic && helpPublic && whoPublic && pbPublic && rtcaPublic;
    }

    public static void setAllCmdsPublic(boolean on) {
        mathPublic = powerPublic = coinsPublic = bankPublic = cataPublic = nwPublic
                = pricePublic = helpPublic = whoPublic = pbPublic = rtcaPublic = on;
    }

    // --- GUI Appearance Config ---
    public static float guiScale = 1.0f;
    public static float textScale = 1.0f;
    public static int guiTheme = 0; // 0=Magenta, 1=Ocean, 2=Emerald, 3=Gold, 4=Mauve
    public static int cardGuiTheme = 5; // 0=LiveVA Aqua, 1=Neon Mint, 2=Amethyst, 3=Sunset Amber, 4=Rose Quartz,
                                        // 5=Arctic Blue, 6=Obsidian, 7=Solar Lime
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
    private static boolean openNewGuiNextTick = false;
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
    // Live session class selections detected from party/dungeon chat (authoritative
    // until party leave/change)
    private static final Map<String, String> LIVE_SESSION_CLASSES = new ConcurrentHashMap<>();
    private static final Map<String, Long> LIVE_SESSION_CLASS_TIMES = new ConcurrentHashMap<>();
    private static final long LIVE_SESSION_CLASS_TTL_MS = 20L * 60L * 1000L; // 20 mins
    private static final Pattern CHAT_PF_JOIN_CLASS_PATTERN = Pattern.compile(
            "Party Finder >\\s*(?:\\[[^\\]]+\\]\\s*)*([a-zA-Z0-9_]{1,16})\\s+joined the dungeon group!\\s*\\((Mage|Archer|Berserk|Healer|Tank)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHAT_PLAYER_SELECTED_CLASS_PATTERN = Pattern.compile(
            "^(?:\\[[^\\]]+\\]\\s*)*([a-zA-Z0-9_]{1,16})\\s+(?:has\\s+)?selected\\s+the\\s+(Mage|Archer|Berserk|Healer|Tank)\\s+(?:Dungeon\\s+)?Class!?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHAT_SELF_SELECTED_CLASS_PATTERN = Pattern.compile(
            "^You\\s+(?:have\\s+selected\\s+the|are\\s+(?:currently\\s+)?playing\\s+as(?:\\s+an?)?)\\s+(Mage|Archer|Berserk|Healer|Tank)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHAT_READY_CLASS_TAG_PATTERN = Pattern.compile(
            "^\\[(Mage|Archer|Berserk|Healer|Tank)\\]\\s*(?:\\[[^\\]]+\\]\\s*)*([a-zA-Z0-9_]{1,16})\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHAT_PARTY_LEAVE_MEMBER_PATTERN = Pattern.compile(
            "^(?:\\[[^\\]]+\\]\\s*)*([a-zA-Z0-9_]{1,16})\\s+(?:has\\s+left\\s+the\\s+party|has\\s+been\\s+removed\\s+from\\s+the\\s+party)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DUNGEON_TAB_CLASS_PATTERN = Pattern.compile(
            "\\((Mage|Archer|Berserk|Healer|Tank)(?:\\s+(?:[IVXLCDM]+|\\d+|EMPTY|DEAD))?\\)",
            Pattern.CASE_INSENSITIVE);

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
    public static final Map<String, Long> livePricesLower = new ConcurrentHashMap<>();
    public static final Map<String, String> livePriceDisplayNames = new ConcurrentHashMap<>();
    private static final long MIN_RNG_DISPLAY_AND_SEND_PRICE = 5_000_000L;
    private static net.minecraft.client.multiplayer.ClientLevel lastWorld = null;

    private static final Map<String, String> API_ITEM_IDS=new HashMap<String,String>(){{put("Necron's Handle","NECRON_HANDLE");put("Implosion","IMPLOSION_SCROLL");put("Wither Shield","WITHER_SHIELD_SCROLL");put("Shadow Warp","SHADOW_WARP_SCROLL");put("Giant's Sword","GIANTS_SWORD");put("Dark Claymore","DARK_CLAYMORE");put("First Master Star","FIRST_MASTER_STAR");put("Second Master Star","SECOND_MASTER_STAR");put("Third Master Star","THIRD_MASTER_STAR");put("Fourth Master Star","FOURTH_MASTER_STAR");put("Fifth Master Star","FIFTH_MASTER_STAR");put("Recombobulator 3000","RECOMBOBULATOR_3000");put("Spirit Wing","SPIRIT_WING");put("Spirit Bone","SPIRIT_BONE");put("Spirit Mask","SPIRIT_MASK");put("Potato","POTATO_ITEM");put("Enchanted Potato","ENCHANTED_POTATO");put("Enchanted Baked Potato","ENCHANTED_BAKED_POTATO");put("Carrot","CARROT_ITEM");put("Enchanted Carrot","ENCHANTED_CARROT");put("Enchanted Golden Carrot","ENCHANTED_GOLDEN_CARROT");put("Sugar Cane","SUGAR_CANE");put("Enchanted Sugar Cane","ENCHANTED_SUGAR_CANE");put("Wither Essence","ESSENCE_WITHER");put("Undead Essence","ESSENCE_UNDEAD");put("Dragon Essence","ESSENCE_DRAGON");put("Ice Essence","ESSENCE_ICE");put("Spider Essence","ESSENCE_SPIDER");put("Diamond Essence","ESSENCE_DIAMOND");put("Gold Essence","ESSENCE_GOLD");put("Crimson Essence","ESSENCE_CRIMSON");put("Kismet Feather","KISMET_FEATHER");put("Shadow Fury","SHADOW_FURY");put("Wither Cloak Sword","WITHER_CLOAK");put("Precursor Eye","PRECURSOR_EYE");put("Auto Recombobulator","AUTO_RECOMBOBULATOR");put("Soul Eater I","ENCHANTMENT_ULTIMATE_SOUL_EATER_1");put("Overload I","ENCHANTMENT_OVERLOAD_1");put("Rejuvenate I","ENCHANTMENT_REJUVENATE_1");put("Ultimate Wise I","ENCHANTMENT_ULTIMATE_WISE_1");put("Legion I","ENCHANTMENT_ULTIMATE_LEGION_1");put("Wisdom I","ENCHANTMENT_ULTIMATE_WISDOM_1");put("Last Stand I","ENCHANTMENT_ULTIMATE_LAST_STAND_1");put("Bonzo's Staff","BONZO_STAFF");put("Bonzo's Mask","BONZO_MASK");put("Adaptive Blade","ADAPTIVE_BLADE");put("Adaptive Chestplate","ADAPTIVE_CHESTPLATE");put("Treasure Talisman","TREASURE_TALISMAN");put("Treasure Ring","TREASURE_RING");put("Treasure Artifact","TREASURE_ARTIFACT");put("Fel Skull","FEL_SKULL");put("Dungeon Chest Key","DUNGEON_CHEST_KEY");
    // Slayer 5M+ & RNG Display-Name -> API-ID mappings
    put("Warden Heart","WARDEN_HEART");put("Severed Hand","SEVERED_HAND");put("Scythe Blade","SCYTHE_BLADE");put("Shard of the Shredded","SHARD_OF_THE_SHREDDED");put("Shredded Sinew","SHARD_OF_THE_SHREDDED");put("Festering Maggot","FESTERING_MAGGOT");put("Revenant Fragment","REVENANT_FRAGMENT");put("Matcha Dye","DYE_MATCHA");put("Brick Red Dye","DYE_BRICK_RED");put("Primordial Eye","PRIMORDIAL_EYE");put("Shriveled Wasp","SHRIVELED_WASP");put("Digested Mosquito","DIGESTED_MOSQUITO");put("Ensnared Snail","ENSNARED_SNAIL");put("Tarantula Fragment","TARANTULA_FRAGMENT");put("Vial of Venom","VIAL_OF_VENOM");put("Celeste Dye","DYE_CELESTE");put("Soul of the Omega","SOUL_OF_THE_OMEGA");put("Plasma Nucleus","PLASMA_NUCLEUS");put("Pointy Eye","POINTY_EYE");put("Nature Spirit","NATURE_SPIRIT");put("Slayent Ring","SLAYENT_RING");put("Bowl of Fresh Air","BOWL_OF_FRESH_AIR");put("Ever-Regenerating Heart","EVER_REGENERATING_HEART");put("Overflux Capacitor","OVERFLUX_CAPACITOR");put("Byzantium Dye","DYE_BYZANTIUM");put("Judgement Core","JUDGEMENT_CORE");put("End Stone Idol","ENDSTONE_IDOL");put("Endstone Idol","ENDSTONE_IDOL");put("Big Brain III","ENCHANTMENT_BIG_BRAIN_3");put("Voidgloom Fragment","VOIDGLOOM_FRAGMENT");put("Enchant Rune I","ENCHANT_RUNE;1");put("Exceedingly Rare Ender Artifact Upgrader","EXCEEDINGLY_RARE_ENDER_ARTIFACT_UPGRADER");put("Exceedingly Rare Ender Artifact Upgrade","EXCEEDINGLY_RARE_ENDER_ARTIFACT_UPGRADER");put("Summoning Eye","SUMMONING_EYE");put("Flame Dye","DYE_FLAME");put("Cyclamen Dye","DYE_CYCLAMEN");put("Sharpness VII","ENCHANTMENT_SHARPNESS_7");put("High Class Archfiend Dice","HIGH_CLASS_ARCHFIEND_DICE");put("Smoldering VI","ENCHANTMENT_SMOLDERING_6");put("Subzero Inverter","SUBZERO_INVERTER");put("Archfiend Dice","ARCHFIEND_DICE");put("Inferno Fragment","INFERNO_FRAGMENT");put("Fire Aspect III","ENCHANTMENT_FIRE_ASPECT_3");put("Wilson's Engineering Plans","WILSON_ENGINEERING_PLANS");put("Sangria Dye","DYE_SANGRIA");put("The One IV","ENCHANTMENT_ULTIMATE_THE_ONE_4");put("Enchanted Book Bundle (The One)","ENCHANTMENT_ULTIMATE_THE_ONE_4");put("Guardian Lucky Block","GUARDIAN_LUCKY_BLOCK");put("Quantum III","ENCHANTMENT_QUANTUM_3");put("Unfanged Vampire Part","VAMPIRE_DENTIST_RELIC");}};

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
                || (upperId.contains("MASTER_SKULL")
                        && (upperId.contains("TIER_5") || upperId.contains("TIER_V") || upperId.contains("5")))
                || (upperId.contains("MASTER_STAR") && (upperId.contains("FIRST") || upperId.contains("SECOND")
                        || upperId.contains("THIRD") || upperId.contains("FOURTH") || upperId.contains("FIFTH")))) {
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
                || (lowerName.contains("master skull") && (lowerName.contains("tier 5") || lowerName.contains("tier v")
                        || lowerName.contains("skull 5")))
                || (lowerName.contains("master star") && (lowerName.contains("first") || lowerName.contains("second")
                        || lowerName.contains("third") || lowerName.contains("fourth") || lowerName.contains("fifth")
                        || lowerName.contains("1st") || lowerName.contains("2nd") || lowerName.contains("3rd")
                        || lowerName.contains("4th") || lowerName.contains("5th")))) {
            return true;
        }

        return false;
    }

    private static final List<String> CHEST_NAMES = Arrays.asList(
            "wood", "gold", "diamond", "emerald", "obsidian", "bedrock");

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
            if (raw == null)
                return CONTAINS;
            for (SoundMatchMode m : values()) {
                if (m.name().equalsIgnoreCase(raw.trim()))
                    return m;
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

        public SoundRule() {
        }

        public SoundRule(String trigger, String prefix, String suffix, SoundMatchMode mode, String fileName,
                float volume) {
            this.trigger = stripColorCodes(trigger).trim();
            this.prefix = stripColorCodes(prefix).trim();
            this.suffix = stripColorCodes(suffix).trim();
            this.mode = mode != null ? mode : SoundMatchMode.CONTAINS;
            this.fileName = fileName != null ? fileName.trim() : "";
            this.volume = Math.max(0.05f, Math.min(1.50f, volume));
        }

        public static String stripColorCodes(String raw) {
            if (raw == null)
                return "";
            return raw.replaceAll("[§&][0-9a-fA-Fk-oK-OrR]", "");
        }

        public boolean matches(String cleanChatLine) {
            if (cleanChatLine == null || trigger == null || trigger.isEmpty() || fileName == null
                    || fileName.isEmpty()) {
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
            if (idx < 0)
                return false;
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
            if ((m == SoundMatchMode.PREFIX_TEXT || m == SoundMatchMode.PREFIX_TEXT_SUFFIX) && prefix != null
                    && !prefix.isEmpty()) {
                sb.append("[").append(prefix).append("] + ");
            }
            sb.append("\"").append(trigger).append("\"");
            if ((m == SoundMatchMode.TEXT_SUFFIX || m == SoundMatchMode.PREFIX_TEXT_SUFFIX) && suffix != null
                    && !suffix.isEmpty()) {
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
    private static final Path SOUNDS_RULES_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("liveva_sounds_rules.json");
    private static final Path PRICES_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_prices.txt");
    private static final Path IGNORED_DROPS_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("liveva_ignored_drops.txt");
    private static final Path SEEN_DROPS_FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("liveva_seen_drops.txt");
    private static final File SOUND_FOLDER = new File(FabricLoader.getInstance().getConfigDir().toFile(),
            "liveva_sounds");

    private static final String CHANNEL_PREFIX_REGEX = "^((?:Guild|G)\\s*>+\\s*|\\[G\\]\\s*|(?:Officer|O)\\s*>+\\s*|\\[O\\]\\s*|(?:Co-op|Coop|CC)\\s*>+\\s*|\\[CC\\]\\s*|(?:Party|P)\\s*>+\\s*|\\[P\\]\\s*|(?:From|To)\\s*(?:>+\\s*)?)?";
    private static final Pattern P_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!p\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WHO_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!who\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MATH_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!math\\s+(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern POWER_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!]power(?:\\s+([a-zA-Z0-9_]+))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COINS_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!](?:coins|purse|paisa|piasa)(?:\\s+([a-zA-Z0-9_]+))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BANK_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!]bank([cp]|coop|personal)?(?:\\s+([a-zA-Z0-9_]+))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INVITE_PATTERN = Pattern.compile(
            "^\\s*(?:\\[[A-Za-z0-9+_ ]+\\]\\s*)?([a-zA-Z0-9_]{1,16})\\s+has invited you to join their party!",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern JOIN_PATTERN = Pattern.compile(
            "^\\s*(?:Party Finder >\\s*)?(?:\\[[A-Za-z0-9+_ ]+\\]\\s*)?([a-zA-Z0-9_]{1,16})\\s+joined the (?:party|dungeon group)(?:\\.|!|$)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PARTY_LEAVE_OR_KICK_PATTERN = Pattern.compile(
            "^\\s*(?:Kicked\\s+)?(?:\\[[A-Za-z0-9+_ ]+\\]\\s*)?([a-zA-Z0-9_]{1,16})\\s+(?:has left the party|left the party|has been removed from the party|was removed from (?:your|the) party|was kicked from (?:your|the) party|because they were offline)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DEATH_PATTERN = Pattern.compile(
            "(?:(?:☠|\\s+|^)\\s*(?:\\[[^\\]]+\\]\\s*)*)([a-zA-Z0-9_]+)(?:\\s*\\[[^\\]]+\\])*\\s+(?:was\\s|fell\\s|burned\\s|suffocated|drowned|disconnected|became\\sa\\sghost|died|struck|blew).*?(?:became a ghost)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHAT_DROP_PATTERN = Pattern.compile(
            "^\\s*(PRAY RNGESUS DROP|INSANE DROP|CRAZY RARE DROP|VERY RARE DROP|RARE DROP|PET DROP)!\\s*(.+?)(?:\\s*\\(\\+?([\\d.,]+)%[^)]*\\))?\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DYE_DROP_PATTERN = Pattern.compile(
            "^\\s*(?:WOW!\\s+([a-zA-Z0-9_]+)|DYE!\\s+You)\\s+found\\s+an?\\s+([A-Za-z -]+?\\s+Dye)!.*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CLASS_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!class\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MAXCLASS_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!(?:maxclass|rtca)(?:\\s+([a-zA-Z0-9_]+))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CATA_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!]cata(?:\\s+([a-zA-Z0-9_]{1,16}))?\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PB_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!]pb(?:\\s+([a-zA-Z0-9_]{1,16}))?\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PF_JOIN_CARD_PATTERN = Pattern.compile(
            "^\\s*Party Finder >\\s*(?:\\[[A-Za-z0-9+_ ]+\\]\\s*)?([a-zA-Z0-9_]{1,16})\\s+joined the dungeon group!\\s*(?:\\(([A-Za-z]+)\\s+Level\\s+(\\d+)\\))?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TRUSTED_PARTY_CMD_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*!(warp|pt|transfer|allinv|f[1-7]|m[1-7])\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NW_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!](?:nw|networth)(?:\\s+([a-zA-Z0-9_]{1,16}))?\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PRICE_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!](?:price|lbin|bz)\\s+(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HELP_PATTERN = Pattern.compile(
            CHANNEL_PREFIX_REGEX
                    + "[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!](?:help|cmds|commands)(?:\\s+([a-zA-Z0-9_!?]{1,16}))?\\s*$",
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
                    String trimmedItem = line.trim();
                    if (!trimmedItem.isEmpty()) {
                        SKYBLOCK_ITEMS.add(trimmedItem);
                        livePriceDisplayNames.put(trimmedItem.toLowerCase(Locale.ROOT), trimmedItem);
                    }
                }
                LOGGER.info("Loaded " + SKYBLOCK_ITEMS.size() + " skyblock items for auto-completion.");
            } else {
                LOGGER.error("Failed to find skyblock_items.txt in resources.");
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load skyblock_items.txt", e);
        }
        for (Map.Entry<String, String> idEntry : API_ITEM_IDS.entrySet()) {
            livePriceDisplayNames.put(idEntry.getKey().toLowerCase(Locale.ROOT), idEntry.getKey());
            livePriceDisplayNames.put(idEntry.getValue().toLowerCase(Locale.ROOT), idEntry.getKey());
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
                LOGGER.error(
                        "[LiveVA] Failed to load entrypoint addon: " + container.getProvider().getMetadata().getId(),
                        t);
            }
        }

        // Auto-detect installed LiveVA addons even if they do not declare a "liveva"
        // entrypoint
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

        // Local HTTP server disabled in public open-source build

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
        PriceWatchManager.init();
        SCHEDULER.scheduleAtFixedRate(() -> {
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.player != null && !livePrices.isEmpty()) {
                    PriceWatchManager.checkWatches(mc, q -> {
                        PriceMatch pm = resolveItemPriceQuery(q);
                        return pm != null ? new PriceWatchManager.ResolvedPrice(pm.displayName, pm.unitPrice) : null;
                    });
                }
            } catch (Throwable ignored) {}
        }, 18, 20, TimeUnit.SECONDS);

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
                        openNewGuiNextTick = true;
                        return 1;
                    })
                    .then(ClientCommands.literal("card")
                            .executes(context -> {
                                openGuiNextTick = true;
                                return 1;
                            }))
                    .then(ClientCommands.literal("old")
                            .executes(context -> {
                                openGuiNextTick = true;
                                return 1;
                            }))
                    .then(ClientCommands.literal("new")
                            .executes(context -> {
                                openNewGuiNextTick = true;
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
                                    mc.player.sendSystemMessage(
                                            Component.literal("§b[LiveVA] §7Checking Modrinth for updates..."));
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
                                        String selfName = mc.player != null ? mc.player.getGameProfile().name()
                                                : "Player";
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
                    .then(ClientCommands.literal("cata")
                            .executes(context -> {
                                cataCommand = !cataCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !cata command is now: "
                                                + (cataCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("nw")
                            .executes(context -> {
                                nwCommand = !nwCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !nw / !networth command is now: "
                                                + (nwCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("networth")
                            .executes(context -> {
                                nwCommand = !nwCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !nw / !networth command is now: "
                                                + (nwCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("price")
                            .executes(context -> {
                                priceCommand = !priceCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !price / !lbin / !bz command is now: "
                                                + (priceCommand ? "§aON" : "§cOFF")));
                                return 1;
                            }))
                    .then(ClientCommands.literal("help")
                            .executes(context -> {
                                helpCommand = !helpCommand;
                                saveConfig();
                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                        "§a[LiveVA] !help / !cmds command is now: "
                                                + (helpCommand ? "§aON" : "§cOFF")));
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
                                            mc.player.sendSystemMessage(Component.literal("§d§lLiveVA Cosmetics Help:\n"
                                                    +
                                                    "§e/va cosmetics text <&bName|off> §7- Self-only alias (only you see it)\n"
                                                    +
                                                    "§e/va nick <player> <&bAlias|off> §7- Client-only alias for ANY player\n"
                                                    +
                                                    "§e/va nick list §7| §eremove <player> §7| §eclear\n" +
                                                    "§e/va cosmetics namecolor <preset|anim:#HEX1:#HEX2|#HEX|off>\n" +
                                                    "§e/va cosmetics shadow <auto|none|black|cyan|pink|cyber|anim:#HEX1:#HEX2>\n"
                                                    +
                                                    "§e/va cosmetics anim [on|off] §7| §eshadowanim [on|off]\n"
                                                    +
                                                    "§e/va cosmetics bold [on|off] §7| §eitalic [on|off]\n" +
                                                    "§e/va cosmetics hiderank [on|off] §7- Hide own Hypixel rank\n" +
                                                    "§e/va cosmetics hideallranks [on|off] §7- Hide all Hypixel ranks\n"
                                                    +
                                                    "§e/va cosmetics badge <&6VIP|off> §7| §ehalo <color|off> §7| §ewings <scale|off>\n"
                                                    +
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
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("off".equals(val)) {
                                                    d.showHalo = false;
                                                } else if ("on".equals(val)) {
                                                    d.showHalo = true;
                                                } else {
                                                    int col = CosmeticManager.parseColorInput(val);
                                                    if (col == -1) {
                                                        Minecraft.getInstance().player
                                                                .sendSystemMessage(Component.literal(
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
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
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
                                                        Minecraft.getInstance().player
                                                                .sendSystemMessage(Component.literal(
                                                                        "§c[LiveVA] Invalid wings value. Use on, off, or a number (0.4 - 2.0)"));
                                                        return 1;
                                                    }
                                                }
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Wings updated & syncing: §f"
                                                                + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("aura")
                                    .then(ClientCommands.argument("type", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "type").trim()
                                                        .toLowerCase(Locale.ROOT);
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("off".equals(val) || "none".equals(val) || "clear".equals(val)) {
                                                    d.auraType = "";
                                                } else {
                                                    String matched = null;
                                                    for (String a : CosmeticManager.AURA_VALUES) {
                                                        if (!a.isEmpty() && a.equalsIgnoreCase(val)) {
                                                            matched = a;
                                                            break;
                                                        }
                                                    }
                                                    if (matched == null) {
                                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                                "§c[LiveVA] Unknown aura. Try: off, orbit, flame, enchant, hearts, portal, cherry, snow"));
                                                        return 1;
                                                    }
                                                    d.auraType = matched;
                                                }
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] 3D Particle Aura updated & syncing: §f"
                                                                + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("share")
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        String code = CosmeticManager.exportShareCode(CosmeticManager.selfCosmetics);
                                        if (mc.keyboardHandler != null) {
                                            mc.keyboardHandler.setClipboard(code);
                                        }
                                        if (mc.player != null) {
                                            mc.player.sendSystemMessage(Component.literal(
                                                    "§a[LiveVA] Cosmetic Share Code copied to clipboard! Share it with friends:\n§b" + code
                                                            + "\n§7Friends can apply it via: §e/va cosmetics import " + code));
                                        }
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("import")
                                    .then(ClientCommands.argument("code", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String code = StringArgumentType.getString(context, "code").trim();
                                                Minecraft mc = Minecraft.getInstance();
                                                if (CosmeticManager.importShareCode(code)) {
                                                    if (mc.player != null) {
                                                        mc.player.sendSystemMessage(Component.literal(
                                                                "§a[LiveVA] Imported & synced cosmetic preset! ")
                                                                .append(CosmeticManager.buildStyledNamePreview(CosmeticManager.selfCosmetics)));
                                                    }
                                                } else if (mc.player != null) {
                                                    mc.player.sendSystemMessage(Component.literal(
                                                            "§c[LiveVA] Invalid share code. Expected a code starting with §eLV1-"));
                                                }
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("size")
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("flip".equals(val)) {
                                                    d.sizeY = -d.sizeY;
                                                } else if ("reset".equals(val)) {
                                                    d.sizeX = 1.0f;
                                                    d.sizeY = 1.0f;
                                                    d.sizeZ = 1.0f;
                                                } else {
                                                    try {
                                                        float s = Float.parseFloat(val);
                                                        d.sizeX = Math.abs(s);
                                                        d.sizeZ = Math.abs(s);
                                                        d.sizeY = s;
                                                    } catch (NumberFormatException e) {
                                                        Minecraft.getInstance().player
                                                                .sendSystemMessage(Component.literal(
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
                                                d.badgeText = "clear".equalsIgnoreCase(txt)
                                                        || "off".equalsIgnoreCase(txt) ? "" : txt;
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Badge updated & syncing: §f"
                                                                + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("namecolor")
                                    .then(ClientCommands.argument("color", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String raw = StringArgumentType.getString(context, "color").trim()
                                                        .replaceAll("\\s+", "");
                                                String lower = raw.toLowerCase();
                                                boolean wantAnim = com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .isAnimatedColor(raw);
                                                String baseRaw = com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .stripAnimPrefix(raw);
                                                String baseLower = baseRaw.toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("anim".equals(lower) || "animate".equals(lower)
                                                        || "animated".equals(lower)) {
                                                    d.nameColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                            .toggleAnimatedColor(d.nameColor);
                                                } else if ("off".equals(baseLower) || "none".equals(baseLower)
                                                        || "clear".equals(baseLower)) {
                                                    d.nameColor = "";
                                                } else if ("ocean".equals(baseLower) || "fire".equals(baseLower)
                                                        || "neon".equals(baseLower)
                                                        || "gold".equals(baseLower) || "mint".equals(baseLower)
                                                        || "rainbow".equals(baseLower)) {
                                                    int idx = -1;
                                                    for (int i = 0; i < CosmeticManager.NAME_COLOR_NAMES.length; i++) {
                                                        if (CosmeticManager.NAME_COLOR_NAMES[i]
                                                                .equalsIgnoreCase(baseLower)) {
                                                            idx = i;
                                                            break;
                                                        }
                                                    }
                                                    String resolved = idx >= 0 ? CosmeticManager.NAME_COLOR_VALUES[idx]
                                                            : baseLower;
                                                    d.nameColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                            .setAnimatedColor(resolved, wantAnim);
                                                } else if (com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .parseColorStops(raw) != null) {
                                                    d.nameColor = raw;
                                                } else {
                                                    Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                            "§c[LiveVA] Invalid color. Try: off, ocean, fire, neon, gold, mint, rainbow, #HEX1:#HEX2, anim:#00FFFF:#FFAA00:#00FFFF"));
                                                    return 1;
                                                }
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Name color updated & syncing: §f"
                                                                + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("anim")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.nameColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                .toggleAnimatedColor(d.nameColor);
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Name Gradient Animation "
                                                        + (com.herovilleger.liveva.cosmetics.TextReplacer
                                                                .isAnimatedColor(d.nameColor) ? "ON" : "OFF")
                                                        + " & syncing: §f" + d.describeSummary()));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                boolean on = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                d.nameColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .setAnimatedColor(d.nameColor, on);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Name Gradient Animation " + (on ? "ON" : "OFF")
                                                                + " & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("shadow")
                                    .then(ClientCommands.argument("color", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String raw = StringArgumentType.getString(context, "color").trim()
                                                        .replaceAll("\\s+", "");
                                                String lower = raw.toLowerCase();
                                                boolean wantAnim = com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .isAnimatedColor(raw);
                                                String baseRaw = com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .stripAnimPrefix(raw);
                                                String baseLower = baseRaw.toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                if ("anim".equals(lower) || "animate".equals(lower)
                                                        || "animated".equals(lower)) {
                                                    d.shadowColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                            .toggleAnimatedShadow(d.shadowColor);
                                                } else if (com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .isAutoShadow(baseLower)) {
                                                    d.shadowColor = "";
                                                } else if (com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .isNoShadow(baseLower)) {
                                                    d.shadowColor = "none";
                                                } else if ("ocean".equals(baseLower) || "fire".equals(baseLower)
                                                        || "neon".equals(baseLower) || "cyber".equals(baseLower)
                                                        || "gold".equals(baseLower) || "mint".equals(baseLower)
                                                        || "rainbow".equals(baseLower)) {
                                                    String resolved = "cyber".equals(baseLower) ? "#00E5FF:#FF007F"
                                                            : baseLower;
                                                    for (int i = 0; i < CosmeticManager.NAME_COLOR_NAMES.length; i++) {
                                                        if (CosmeticManager.NAME_COLOR_NAMES[i]
                                                                .equalsIgnoreCase(baseLower)) {
                                                            resolved = CosmeticManager.NAME_COLOR_VALUES[i];
                                                            break;
                                                        }
                                                    }
                                                    d.shadowColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                            .setAnimatedShadow(resolved, wantAnim);
                                                } else if (com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .parseColorStops(raw) != null) {
                                                    int single = CosmeticManager.parseColorInput(baseRaw);
                                                    String normalized = (single != -1 && !baseRaw.contains(":"))
                                                            ? String.format(Locale.ROOT, "#%06X", single & 0xFFFFFF)
                                                            : baseRaw;
                                                    d.shadowColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                            .setAnimatedShadow(normalized, wantAnim);
                                                } else {
                                                    Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                            "§c[LiveVA] Invalid shadow color. Try: auto, none, black, cyan, pink, purple, red, ocean, cyber, fire, rainbow, #HEX1:#HEX2, or anim:#00E5FF:#FF007F"));
                                                    return 1;
                                                }
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Shadow color updated & syncing: ")
                                                        .append(CosmeticManager.buildStyledNamePreview(d))
                                                        .append(Component.literal(" §8| §f" + d.describeSummary())));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("shadowanim")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.shadowColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                .toggleAnimatedShadow(d.shadowColor);
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Shadow Animation "
                                                        + (com.herovilleger.liveva.cosmetics.TextReplacer
                                                                .isAnimatedColor(d.shadowColor) ? "ON" : "OFF")
                                                        + " & syncing: ")
                                                .append(CosmeticManager.buildStyledNamePreview(d)));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                boolean on = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                d.shadowColor = com.herovilleger.liveva.cosmetics.TextReplacer
                                                        .setAnimatedShadow(d.shadowColor, on);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Shadow Animation " + (on ? "ON" : "OFF")
                                                                + " & syncing: ")
                                                        .append(CosmeticManager.buildStyledNamePreview(d)));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("text")
                                    .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String txt = StringArgumentType.getString(context, "name").trim();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.customName = ("off".equalsIgnoreCase(txt)
                                                        || "clear".equalsIgnoreCase(txt)
                                                        || "reset".equalsIgnoreCase(txt))
                                                                ? ""
                                                                : txt;
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Self-only text updated (only visible to you): ")
                                                        .append(CosmeticManager.buildStyledNamePreview(d))
                                                        .append(Component
                                                                .literal(" §8| §7Others see your real IGN + colors")));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("bold")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.nameBold = !d.nameBold;
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Name Bold " + (d.nameBold ? "ON" : "OFF") + " & syncing: §f"
                                                        + d.describeSummary()));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.nameBold = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Name Bold " + (d.nameBold ? "ON" : "OFF")
                                                                + " & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("italic")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.nameItalic = !d.nameItalic;
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Name Italic " + (d.nameItalic ? "ON" : "OFF")
                                                        + " & syncing: §f" + d.describeSummary()));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.nameItalic = "on".equals(val) || "true".equals(val)
                                                        || "1".equals(val);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Name Italic " + (d.nameItalic ? "ON" : "OFF")
                                                                + " & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("hiderank")
                                    .executes(context -> {
                                        CosmeticData d = CosmeticManager.selfCosmetics;
                                        d.hideRank = !d.hideRank;
                                        d.clampSafe();
                                        CosmeticManager.saveAndSyncSelf();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Hide Hypixel Rank " + (d.hideRank ? "ON" : "OFF")
                                                        + " & syncing: §f" + d.describeSummary()));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
                                                CosmeticData d = CosmeticManager.selfCosmetics;
                                                d.hideRank = "on".equals(val) || "true".equals(val) || "1".equals(val);
                                                d.clampSafe();
                                                CosmeticManager.saveAndSyncSelf();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Hide Hypixel Rank " + (d.hideRank ? "ON" : "OFF")
                                                                + " & syncing: §f" + d.describeSummary()));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("hideallranks")
                                    .executes(context -> {
                                        CosmeticManager.hideAllHypixelRanks = !CosmeticManager.hideAllHypixelRanks;
                                        saveConfig();
                                        CosmeticManager.rebuildTextReplacer();
                                        Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                "§a[LiveVA] Hide All Hypixel Ranks: §f"
                                                        + (CosmeticManager.hideAllHypixelRanks ? "ON" : "OFF")));
                                        return 1;
                                    })
                                    .then(ClientCommands.argument("value", StringArgumentType.word())
                                            .executes(context -> {
                                                String val = StringArgumentType.getString(context, "value").trim()
                                                        .toLowerCase();
                                                CosmeticManager.hideAllHypixelRanks = "on".equals(val)
                                                        || "true".equals(val) || "1".equals(val);
                                                saveConfig();
                                                CosmeticManager.rebuildTextReplacer();
                                                Minecraft.getInstance().player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Hide All Hypixel Ranks: §f"
                                                                + (CosmeticManager.hideAllHypixelRanks ? "ON"
                                                                        : "OFF")));
                                                return 1;
                                            })))
                            .then(ClientCommands.literal("preview")
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc.player != null) {
                                            mc.player.sendSystemMessage(Component.literal("§7[LiveVA] Web preview is disabled in the public offline build."));
                                        }
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("web")
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc.player != null) {
                                            mc.player.sendSystemMessage(Component.literal("§7[LiveVA] Web preview is disabled in the public offline build."));
                                        }
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("website")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (mc.player != null) {
                                    mc.player.sendSystemMessage(Component.literal("§7[LiveVA] External website link is disabled in the public offline build."));
                                }
                                return 1;
                            }))
                    .then(ClientCommands.literal("web")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (mc.player != null) {
                                    mc.player.sendSystemMessage(Component.literal("§7[LiveVA] External website link is disabled in the public offline build."));
                                }
                                return 1;
                            }))
                    .then(ClientCommands.literal("watch")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                PriceWatchManager.printListToChat(mc, q -> {
                                    PriceMatch pm = resolveItemPriceQuery(q);
                                    return pm != null ? new PriceWatchManager.ResolvedPrice(pm.displayName, pm.unitPrice) : null;
                                });
                                return 1;
                            })
                            .then(ClientCommands.literal("list")
                                    .executes(context -> {
                                        Minecraft mc = Minecraft.getInstance();
                                        PriceWatchManager.printListToChat(mc, q -> {
                                            PriceMatch pm = resolveItemPriceQuery(q);
                                            return pm != null ? new PriceWatchManager.ResolvedPrice(pm.displayName, pm.unitPrice) : null;
                                        });
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("clear")
                                    .executes(context -> {
                                        int n = PriceWatchManager.clearAll();
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc.player != null) {
                                            mc.player.sendSystemMessage(Component.literal("§a[LiveVA] Cleared §e" + n + " §aprice watch(es)."));
                                        }
                                        return 1;
                                    }))
                            .then(ClientCommands.literal("remove")
                                    .then(ClientCommands.argument("target", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                String tgt = StringArgumentType.getString(context, "target").trim();
                                                PriceWatchManager.WatchRule rem = PriceWatchManager.removeByIndexOrName(tgt);
                                                Minecraft mc = Minecraft.getInstance();
                                                if (mc.player != null) {
                                                    mc.player.sendSystemMessage(Component.literal(rem != null
                                                            ? "§a[LiveVA] Removed price watch: §b" + rem.displayName
                                                            : "§c[LiveVA] No watch matched: " + tgt));
                                                }
                                                return 1;
                                            })))
                            .then(ClientCommands.argument("spec", StringArgumentType.greedyString())
                                    .executes(context -> {
                                        String spec = StringArgumentType.getString(context, "spec").trim();
                                        Minecraft mc = Minecraft.getInstance();
                                        Matcher wm = Pattern.compile("^(.+?)\\s*(<=|<|>=|>|below|above)\\s*([0-9.,]+[kmb]?)$",
                                                Pattern.CASE_INSENSITIVE).matcher(spec);
                                        if (!wm.matches()) {
                                            if (mc.player != null) {
                                                mc.player.sendSystemMessage(Component.literal(
                                                        "§c[LiveVA] Usage: §e/va watch <item> < <price> §7or §e> <price>\n§7Examples: §e/va watch recomb < 8.2m §7| §e/va watch cookie > 14.5m"));
                                            }
                                            return 1;
                                        }
                                        String itemQuery = wm.group(1).trim();
                                        String op = wm.group(2).toLowerCase(Locale.ROOT);
                                        boolean below = op.startsWith("<") || "below".equals(op);
                                        long targetPrice = PriceWatchManager.parseCoins(wm.group(3));
                                        if (targetPrice <= 0) {
                                            if (mc.player != null) {
                                                mc.player.sendSystemMessage(Component.literal("§c[LiveVA] Invalid price: " + wm.group(3)));
                                            }
                                            return 1;
                                        }
                                        PriceMatch pm = resolveItemPriceQuery(itemQuery);
                                        String display = pm != null ? pm.displayName : itemQuery;
                                        PriceWatchManager.WatchRule added = PriceWatchManager.addWatch(itemQuery, display, below, targetPrice);
                                        if (mc.player != null) {
                                            if (added == null) {
                                                mc.player.sendSystemMessage(Component.literal("§c[LiveVA] Max 25 price watches reached."));
                                            } else {
                                                String curTxt = pm != null ? (" §8(Now: §e" + PriceWatchManager.formatShort(pm.unitPrice) + "§8)") : "";
                                                mc.player.sendSystemMessage(Component.literal(
                                                        "§a[LiveVA] Price Watch added: §b" + display + " §f" + (below ? "<=" : ">=")
                                                                + " §a" + PriceWatchManager.formatShort(targetPrice) + curTxt));
                                            }
                                        }
                                        return 1;
                                    })))
                    .then(ClientCommands.literal("nick")
                            .executes(context -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (mc.player != null) {
                                    mc.player.sendSystemMessage(Component
                                            .literal("§d§lLiveVA Local Player Nicknames §8(Only visible to you)\n" +
                                                    "§e/va nick <player> <&bCustomName|off> §7- Rename any player locally\n"
                                                    +
                                                    "§e/va nick remove <player> §7- Reset one player's name\n" +
                                                    "§e/va nick list §7- View active local nicks (§b"
                                                    + CosmeticManager.getLocalNickCount() + "§7)\n" +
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
                                                mc.player.sendSystemMessage(Component.literal(
                                                        "§7[LiveVA] No local player nicknames set. Use §e/va nick <player> <&bAlias>"));
                                            } else {
                                                mc.player.sendSystemMessage(
                                                        Component.literal("§d§lLiveVA Local Nicknames (" + nicks.size()
                                                                + ") §8(Only you see these):"));
                                                for (Map.Entry<String, String> e : nicks.entrySet()) {
                                                    mc.player.sendSystemMessage(
                                                            Component.literal("§8• §f" + e.getKey() + " §7➔ ")
                                                                    .append(CosmeticManager
                                                                            .buildLocalNickPreview(e.getValue())));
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
                                            mc.player.sendSystemMessage(Component.literal("§a[LiveVA] Cleared §e"
                                                    + cleared + " §alocal player nickname(s)."));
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
                                                            ? "§a[LiveVA] Removed local nickname for §e" + target
                                                                    + "§a."
                                                            : "§7[LiveVA] No local nickname found for §e" + target
                                                                    + "§7."));
                                                }
                                                return 1;
                                            })))
                            .then(ClientCommands.argument("player", StringArgumentType.word())
                                    .suggests((context, builder) -> {
                                        String rem = builder.getRemaining().toLowerCase(Locale.ROOT);
                                        Set<String> candidates = new LinkedHashSet<>();
                                        Minecraft mc = Minecraft.getInstance();
                                        if (mc != null && mc.getConnection() != null) {
                                            for (net.minecraft.client.multiplayer.PlayerInfo pi : mc.getConnection()
                                                    .getOnlinePlayers()) {
                                                if (pi != null && pi.getProfile() != null
                                                        && pi.getProfile().name() != null) {
                                                    candidates.add(pi.getProfile().name());
                                                }
                                            }
                                        }
                                        candidates.addAll(CosmeticManager.getLocalNicksSnapshot().keySet());
                                        candidates.addAll(getSuggestedFriends());
                                        for (String name : candidates) {
                                            if (name != null && !name.isEmpty()
                                                    && name.toLowerCase(Locale.ROOT).startsWith(rem)) {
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
                                                        mc.player.sendSystemMessage(Component.literal(
                                                                "§a[LiveVA] Local nick set (only visible to you): §f"
                                                                        + target + " §7➔ ")
                                                                .append(CosmeticManager.buildLocalNickPreview(alias)));
                                                    } else {
                                                        mc.player.sendSystemMessage(Component
                                                                .literal("§a[LiveVA] Removed local nickname for §e"
                                                                        + target + "§a."));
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
                                            "§e/va §7- Open LiveVA Studio GUI (Bento, Ctrl+K & 3D Dock)\n" +
                                            "§e/va old §7- Open Classic Card GUI\n" +
                                            "§e/va cosmetics §7- Free Halo, Wings, Size, NameColor & Text\n" +
                                            "§e/va cosmetics help §7- Full cosmetics commands list\n" +
                                            "§e/va cosmetics text <&bName|off> §7(self-only) | §enamecolor §7| §eshadow\n"
                                            +
                                            "§e/va nick <player> <&bAlias|off> §7- Local-only nick for any player\n" +
                                            "§e/va nick list|remove|clear §7- Manage local player nicks\n" +
                                            "§e/va cosmetics anim|shadowanim|bold|italic|hiderank|hideallranks [on|off]\n"
                                            +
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
                                                addCustomSoundRule(trigger, "", "", SoundMatchMode.CONTAINS, file,
                                                        1.0f);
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
                                        customSoundRules.removeIf(
                                                r -> r.trigger != null && r.trigger.equalsIgnoreCase(trigger));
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
                                                .literal(
                                                        "§7- §b[" + rule.mode.shortTag + "] §e" + rule.describePattern()
                                                                + " §7-> §a" + rule.fileName + " §8("
                                                                + Math.round(rule.volume * 100) + "%) ")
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
            trackLiveDungeonClassFromChat(client, text);
            DowntimeManager.onChatMessage(client, text);

            if (isWaitingForPartyListForClass && System.currentTimeMillis() - partyListClassRequestTime < 3500) {
                // Support BOTH standard Hypixel multi-line /pl AND single-message
                // "\n"-reformatted /pl from chat mods
                String[] plLines = text.split("\\r?\\n");
                for (String plLineRaw : plLines) {
                    String plLine = plLineRaw.trim();
                    if (plLine.isEmpty())
                        continue;

                    if (plLine.contains("-------------------------")) {
                        if (!partyMembersForClass.isEmpty()) {
                            isWaitingForPartyListForClass = false;
                            client.player
                                    .sendSystemMessage(Component.literal("§a[LiveVA] Processing party classes..."));
                            processPartyClasses(new ArrayList<>(partyMembersForClass));
                            partyMembersForClass.clear();
                            break;
                        }
                        continue;
                    }

                    boolean isHeader = plLine.contains("Party Leader:") || plLine.contains("Party Moderators:")
                            || plLine.contains("Party Members:");
                    boolean isBulletLine = (plLine.contains("●") || plLine.contains("⚬") || plLine.contains("•"))
                            && !plLine.contains(":");

                    if (isHeader || isBulletLine) {
                        String data = plLine;
                        if (isHeader) {
                            String[] parts = plLine.split(":", 2);
                            data = parts.length > 1 ? parts[1] : "";
                        }

                        if (!data.isEmpty()) {
                            String[] names = data.split("[●⚬•]");
                            for (String n : names) {
                                String clean = n.replaceAll("\\[[^\\]]*\\]", " ")
                                        .replaceAll("\\([^)]*\\)", " ")
                                        .replaceAll("[,]", " ")
                                        .trim();
                                String[] words = clean.split("\\s+");
                                for (int wi = words.length - 1; wi >= 0; wi--) {
                                    String cand = words[wi].trim();
                                    if (cand.matches("^[a-zA-Z0-9_]{1,16}$")
                                            && !cand.equalsIgnoreCase("party")
                                            && !cand.equalsIgnoreCase("leader")
                                            && !cand.equalsIgnoreCase("members")
                                            && !cand.equalsIgnoreCase("moderators")) {
                                        if (!partyMembersForClass.contains(cand)) {
                                            partyMembersForClass.add(cand);
                                        }
                                        break;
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
                boolean isPartyChat = "party".equals(BotCoordinator.normalizeChannel(channelPrefix, text));

                if (isPartyChat) {
                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, "party",
                            sender != null ? sender : "party", "class", "party",
                            (task, cmdKey) -> {
                                activeClassCoordTask = task;
                                activeClassCoordKey = cmdKey;
                                triggerPartyClassScan(client, true);
                            });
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
            if (text.contains("[BOSS] Maxor") && currentPhase == 0) {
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

            handlePotentialChatRareDrop(client, message, text);

            if (powerCommand) {
                Matcher powerMatcher = POWER_PATTERN.matcher(text);
                if (powerMatcher.find()) {
                    String group1 = powerMatcher.group(1);
                    String sender = powerMatcher.group(2);
                    boolean outgoingPm = BotCoordinator.isOutgoingPm(group1, text);
                    String defaultSelf = (outgoingPm && client.player != null)
                            ? client.player.getName().getString()
                            : sender;
                    String target = powerMatcher.group(3) != null ? powerMatcher.group(3) : defaultSelf;

                    String channelType = BotCoordinator.normalizeChannel(group1, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !powerGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !powerParty)
                        return;
                    if ("public".equals(channelType) && !powerPublic)
                        return;
                    if ("pm".equals(channelType) && !powerDm)
                        return;

                    final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                    final String author = outgoingPm ? defaultSelf : sender;
                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "power", target,
                            (task, cmdKey) -> fetchPowerFallback(client, target, channelPrefix, task, cmdKey));
                }
            }

            if (coinsCommand) {
                Matcher coinsMatcher = COINS_PATTERN.matcher(text);
                if (coinsMatcher.find()) {
                    String group1 = coinsMatcher.group(1);
                    String sender = coinsMatcher.group(2);
                    boolean outgoingPm = BotCoordinator.isOutgoingPm(group1, text);
                    String defaultSelf = (outgoingPm && client.player != null)
                            ? client.player.getName().getString()
                            : sender;
                    String target = coinsMatcher.group(3) != null ? coinsMatcher.group(3) : defaultSelf;

                    String channelType = BotCoordinator.normalizeChannel(group1, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !coinsGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !coinsParty)
                        return;
                    if ("public".equals(channelType) && !coinsPublic)
                        return;
                    if ("pm".equals(channelType) && !coinsDm)
                        return;

                    final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                    final String author = outgoingPm ? defaultSelf : sender;
                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "purse", target,
                            (task, cmdKey) -> handleCoinsCommand(client, target, channelPrefix, task, cmdKey));
                }
            }

            if (bankCommand) {
                Matcher bankMatcher = BANK_PATTERN.matcher(text);
                if (bankMatcher.find()) {
                    String group1 = bankMatcher.group(1);
                    String sender = bankMatcher.group(2);
                    String bankType = bankMatcher.group(3);
                    boolean outgoingPm = BotCoordinator.isOutgoingPm(group1, text);
                    String defaultSelf = (outgoingPm && client.player != null)
                            ? client.player.getName().getString()
                            : sender;
                    String target = bankMatcher.group(4) != null ? bankMatcher.group(4) : defaultSelf;

                    String channelType = BotCoordinator.normalizeChannel(group1, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !bankGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !bankParty)
                        return;
                    if ("public".equals(channelType) && !bankPublic)
                        return;
                    if ("pm".equals(channelType) && !bankDm)
                        return;

                    final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                    final String author = outgoingPm ? defaultSelf : sender;
                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "bank", target,
                            (task, cmdKey) -> handleBankCommand(client, target, channelPrefix, bankType, task, cmdKey));
                }
            }

            if (cataCommand) {
                Matcher cataMatcher = CATA_PATTERN.matcher(text);
                if (cataMatcher.find()) {
                    String group1 = cataMatcher.group(1);
                    String sender = cataMatcher.group(2);
                    boolean outgoingPm = BotCoordinator.isOutgoingPm(group1, text);
                    String defaultSelf = (outgoingPm && client.player != null)
                            ? client.player.getName().getString()
                            : sender;
                    String target = (cataMatcher.group(3) != null && !cataMatcher.group(3).trim().isEmpty())
                            ? cataMatcher.group(3).trim()
                            : defaultSelf;

                    String channelType = BotCoordinator.normalizeChannel(group1, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !cataGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !cataParty)
                        return;
                    if ("public".equals(channelType) && !cataPublic)
                        return;
                    if ("pm".equals(channelType) && !cataDm)
                        return;

                    final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                    final String author = outgoingPm ? defaultSelf : sender;
                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "cata", target,
                            (task, cmdKey) -> handleCataCommand(client, target, channelPrefix, task, cmdKey));
                }
            }

            if (pbCommand) {
                Matcher pbMatcher = PB_PATTERN.matcher(text);
                if (pbMatcher.find()) {
                    String group1 = pbMatcher.group(1);
                    String sender = pbMatcher.group(2);
                    boolean outgoingPm = BotCoordinator.isOutgoingPm(group1, text);
                    String defaultSelf = (outgoingPm && client.player != null)
                            ? client.player.getName().getString()
                            : sender;
                    String target = (pbMatcher.group(3) != null && !pbMatcher.group(3).trim().isEmpty())
                            ? pbMatcher.group(3).trim()
                            : defaultSelf;

                    String channelType = BotCoordinator.normalizeChannel(group1, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !pbGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !pbParty)
                        return;
                    if ("public".equals(channelType) && !pbPublic)
                        return;
                    if ("pm".equals(channelType) && !pbDm)
                        return;

                    final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                    final String author = outgoingPm ? defaultSelf : sender;
                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "pb", target,
                            (task, cmdKey) -> handlePbCommand(client, target, channelPrefix, task, cmdKey));
                }
            }

            if (trustedPartyCmds) {
                Matcher tpMatcher = TRUSTED_PARTY_CMD_PATTERN.matcher(text);
                if (tpMatcher.find()) {
                    String group1 = tpMatcher.group(1);
                    String sender = tpMatcher.group(2);
                    String cmd = tpMatcher.group(3).toLowerCase(Locale.ROOT);
                    String channelType = BotCoordinator.normalizeChannel(group1, text);
                    String myName = client.player != null ? client.player.getName().getString() : "";
                    if ("party".equals(channelType) && !sender.equalsIgnoreCase(myName)
                            && whitelist.contains(sender.toLowerCase(Locale.ROOT))) {
                        long now = System.currentTimeMillis();
                        if ((now - lastTrustedPartyCmdMs) >= 3_000L) {
                            String toExec = null;
                            if ("warp".equals(cmd)) {
                                toExec = "p warp";
                            } else if ("pt".equals(cmd) || "transfer".equals(cmd)) {
                                toExec = "p transfer " + sender;
                            } else if ("allinv".equals(cmd)) {
                                toExec = "p settings allinvite";
                            } else if (cmd.matches("^[fm][1-7]$")) {
                                boolean master = cmd.charAt(0) == 'm';
                                String word = resolveFloorWord(cmd.charAt(1));
                                toExec = "joininstance " + (master ? "master_catacombs_floor_" : "catacombs_floor_") + word;
                            }
                            if (toExec != null) {
                                lastTrustedPartyCmdMs = now;
                                final String finalExec = toExec;
                                SCHEDULER.schedule(() -> client.execute(() -> {
                                    if (client.getConnection() != null) {
                                        client.getConnection().sendCommand(finalExec);
                                    }
                                }), 350, TimeUnit.MILLISECONDS);
                            }
                        }
                    }
                }
            }

            if (nwCommand) {
                Matcher nwMatcher = NW_PATTERN.matcher(text);
                if (nwMatcher.find()) {
                    String group1 = nwMatcher.group(1);
                    String sender = nwMatcher.group(2);
                    boolean outgoingPm = BotCoordinator.isOutgoingPm(group1, text);
                    String defaultSelf = (outgoingPm && client.player != null)
                            ? client.player.getName().getString()
                            : sender;
                    String target = (nwMatcher.group(3) != null && !nwMatcher.group(3).trim().isEmpty())
                            ? nwMatcher.group(3).trim()
                            : defaultSelf;

                    String channelType = BotCoordinator.normalizeChannel(group1, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !nwGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !nwParty)
                        return;
                    if ("public".equals(channelType) && !nwPublic)
                        return;
                    if ("pm".equals(channelType) && !nwDm)
                        return;

                    final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                    final String author = outgoingPm ? defaultSelf : sender;
                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "nw", target,
                            (task, cmdKey) -> handleNwCommand(client, target, channelPrefix, task, cmdKey));
                }
            }

            if (priceCommand) {
                Matcher priceMatcher = PRICE_PATTERN.matcher(text);
                if (priceMatcher.find()) {
                    String group1 = priceMatcher.group(1);
                    String sender = priceMatcher.group(2);
                    String rawQuery = priceMatcher.group(3) != null ? priceMatcher.group(3).trim() : "";
                    if (!rawQuery.isEmpty() && !rawQuery.contains("-->")) {
                        String channelType = BotCoordinator.normalizeChannel(group1, text);
                        if (("guild".equals(channelType) || "officer".equals(channelType)) && !priceGuild)
                            return;
                        if (("party".equals(channelType) || "coop".equals(channelType)) && !priceParty)
                            return;
                        if ("public".equals(channelType) && !pricePublic)
                            return;
                        if ("pm".equals(channelType) && !priceDm)
                            return;

                        boolean outgoingPm = BotCoordinator.isOutgoingPm(group1, text);
                        String author = (outgoingPm && client.player != null)
                                ? client.player.getName().getString()
                                : sender;
                        final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                        final String coordTarget = BotCoordinator
                                .normalizePriceKey(previewCanonicalPriceLabel(rawQuery));
                        BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "price", coordTarget,
                                (task, cmdKey) -> handlePriceCommand(client, rawQuery, channelPrefix, task, cmdKey));
                    }
                }
            }

            if (helpCommand) {
                Matcher helpMatcher = HELP_PATTERN.matcher(text);
                if (helpMatcher.find()) {
                    String group1 = helpMatcher.group(1);
                    String sender = helpMatcher.group(2);
                    String rawTopic = helpMatcher.group(3) != null ? helpMatcher.group(3).trim() : "";

                    String channelType = BotCoordinator.normalizeChannel(group1, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !helpGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !helpParty)
                        return;
                    if ("public".equals(channelType) && !helpPublic)
                        return;
                    if ("pm".equals(channelType) && !helpDm)
                        return;

                    boolean outgoingPm = BotCoordinator.isOutgoingPm(group1, text);
                    String author = (outgoingPm && client.player != null)
                            ? client.player.getName().getString()
                            : sender;
                    final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                    final String topicKey = canonicalHelpTopic(rawTopic);
                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "help", topicKey,
                            (task, cmdKey) -> handleHelpCommand(client, topicKey, channelPrefix, task, cmdKey));
                }
            }

            if (maxclassCommand) {
                Matcher maxclassMatcher = MAXCLASS_PATTERN.matcher(text);
                if (maxclassMatcher.find()) {
                    String channel = maxclassMatcher.group(1);
                    String sender = maxclassMatcher.group(2);
                    boolean outgoingPm = BotCoordinator.isOutgoingPm(channel, text);
                    String defaultSelf = (outgoingPm && client.player != null)
                            ? client.player.getName().getString()
                            : sender;
                    String targetUser = maxclassMatcher.group(3);
                    if (targetUser == null || targetUser.trim().isEmpty()) {
                        targetUser = defaultSelf;
                    }
                    String channelType = BotCoordinator.normalizeChannel(channel, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !rtcaGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !rtcaParty)
                        return;
                    if ("public".equals(channelType) && !rtcaPublic)
                        return;
                    if ("pm".equals(channelType) && !rtcaDm)
                        return;

                    final String channelPrefix = BotCoordinator.resolveReplyCommandPrefix(channelType, sender);
                    final String finalTargetUser = targetUser;
                    final String author = outgoingPm ? defaultSelf : sender;

                    BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "rtca", finalTargetUser,
                            (task, cmdKey) -> executeMaxclassLookup(client, channelPrefix, finalTargetUser, task,
                                    cmdKey));
                }
            }

            String systemLine = text.replaceFirst("^\\[\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[APMapm]{2})?\\]\\s*", "").trim();
            boolean isHypixelSystemLine = !systemLine.contains(":");

            if (isHypixelSystemLine) {
                if (pfSmartCard) {
                    Matcher pfCardMatcher = PF_JOIN_CARD_PATTERN.matcher(systemLine);
                    if (pfCardMatcher.find()) {
                        String joinedIgn = pfCardMatcher.group(1);
                        String pfCls = pfCardMatcher.group(2) != null ? pfCardMatcher.group(2) : "";
                        String pfClsLvl = pfCardMatcher.group(3) != null ? pfCardMatcher.group(3) : "";
                        if (!joinedIgn.equalsIgnoreCase(client.getUser().getName())) {
                            CLASS_LOOKUP_POOL.execute(() -> sendSmartPfJoinCard(client, joinedIgn, pfCls, pfClsLvl));
                        }
                    }
                }

                Matcher leaveKickMatcher = PARTY_LEAVE_OR_KICK_PATTERN.matcher(systemLine);
                if (leaveKickMatcher.find()) {
                    String leftPlayer = leaveKickMatcher.group(1);
                    BotCoordinator.cancelPendingWelcome(leftPlayer);
                    lastWelcomed.keySet().removeIf(k -> k.equalsIgnoreCase(leftPlayer));
                } else {
                    String sysLower = systemLine.toLowerCase(Locale.ROOT);
                    if (sysLower.contains("you left the party")
                            || sysLower.contains("the party was disbanded")
                            || sysLower.contains("has disbanded the party")
                            || sysLower.contains("you have been kicked from the party")) {
                        BotCoordinator.cancelAllPendingWelcomes();
                    }
                }
            }

            if (autoAccept && isHypixelSystemLine) {
                Matcher invMatcher = INVITE_PATTERN.matcher(systemLine);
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

            if (autoWelcome && isHypixelSystemLine) {
                Matcher joinMatcher = JOIN_PATTERN.matcher(systemLine);
                if (joinMatcher.find()) {
                    String newPlayer = joinMatcher.group(1);
                    if (!newPlayer.equalsIgnoreCase(client.getUser().getName())) {
                        long now = System.currentTimeMillis();
                        if (now - lastWelcomed.getOrDefault(newPlayer, 0L) > WELCOME_COOLDOWN_MS) {
                            lastWelcomed.put(newPlayer, now);
                            BotCoordinator.scheduleCoordinated(SCHEDULER, client, "party", "system", "welcome",
                                    newPlayer,
                                    (task, cmdKey) -> {
                                        String msgToSend = welcomeTemplate.replace("{player}", newPlayer);
                                        BotCoordinator.sendIfUnclaimed(client, task, cmdKey,
                                                "pc " + appendAd(msgToSend));
                                    });
                        }
                    }
                }
            }

            Matcher pMatcher = P_PATTERN.matcher(text);
            if (pMatcher.find()) {
                String channel = pMatcher.group(1);
                String requester = pMatcher.group(2);
                if (!BotCoordinator.isOutgoingPm(channel, text)) {
                    String pChannelType = BotCoordinator.normalizeChannel(channel, text);
                    boolean allowInvite = ("public".equals(pChannelType) && publicP)
                            || (("guild".equals(pChannelType) || "officer".equals(pChannelType)) && guildP)
                            || ("pm".equals(pChannelType) && privateP);

                    if (allowInvite && BotCoordinator.tryConsumePlayerCooldown(client, pChannelType, requester)) {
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
            }

            if (whoCommand) {
                Matcher whoMatcher = WHO_PATTERN.matcher(text);
                if (whoMatcher.find()) {
                    String channel = whoMatcher.group(1);
                    String sender = whoMatcher.group(2);
                    String myName = client.getUser().getName();

                    if (!sender.equalsIgnoreCase(myName) && !BotCoordinator.isOutgoingPm(channel, text)) {
                        final String whoChannelType = BotCoordinator.normalizeChannel(channel, text);
                        if (("guild".equals(whoChannelType) || "officer".equals(whoChannelType)) && !whoGuild)
                            return;
                        if (("party".equals(whoChannelType) || "coop".equals(whoChannelType)) && !whoParty)
                            return;
                        if ("public".equals(whoChannelType) && !whoPublic)
                            return;
                        if ("pm".equals(whoChannelType) && !whoDm)
                            return;
                        if (!BotCoordinator.tryConsumePlayerCooldown(client, whoChannelType, sender))
                            return;

                        SCHEDULER.schedule(() -> {
                            client.execute(() -> {
                                if (client.getConnection() == null)
                                    return;
                                String msgToSend = whoTemplate.replace("{player}", myName);
                                String replyPref = BotCoordinator.resolveReplyCommandPrefix(whoChannelType, sender);
                                client.getConnection().sendCommand(replyPref + appendAd(msgToSend));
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

                    String channelType = BotCoordinator.normalizeChannel(channel, text);
                    if (("guild".equals(channelType) || "officer".equals(channelType)) && !mathGuild)
                        return;
                    if (("party".equals(channelType) || "coop".equals(channelType)) && !mathParty)
                        return;
                    if ("public".equals(channelType) && !mathPublic)
                        return;
                    if ("pm".equals(channelType) && !mathDm)
                        return;

                    String ans = safeCalcJava(expr);
                    if (ans != null) {
                        boolean outgoingPm = BotCoordinator.isOutgoingPm(channel, text);
                        String author = (outgoingPm && client.player != null)
                                ? client.player.getName().getString()
                                : user;
                        String mathTarget = user + "_" + expr.replaceAll("\\s+", "");
                        BotCoordinator.scheduleCoordinated(SCHEDULER, client, channelType, author, "math", mathTarget,
                                (task, cmdKey) -> {
                                    String displayExpr = (expr.length() > 35) ? "Result" : expr;
                                    String cmd;
                                    if ("guild".equals(channelType))
                                        cmd = "gc " + appendAd(user + ", " + displayExpr + " = " + ans);
                                    else if ("officer".equals(channelType))
                                        cmd = "oc " + appendAd(user + ", " + displayExpr + " = " + ans);
                                    else if ("coop".equals(channelType))
                                        cmd = "cc " + appendAd(user + ", " + displayExpr + " = " + ans);
                                    else if ("party".equals(channelType))
                                        cmd = "pc " + appendAd(user + ", " + displayExpr + " = " + ans);
                                    else if ("pm".equals(channelType))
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
                            BotCoordinator.scheduleCoordinated(SCHEDULER, client, "party", "system", "death",
                                    deadPlayer,
                                    (task, cmdKey) -> {
                                        String boomMsgToSend = boomTemplate.replace("{player}", deadPlayer);
                                        BotCoordinator.sendIfUnclaimed(client, task, cmdKey,
                                                "pc " + appendAd(boomMsgToSend));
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
                client.gui.setScreen(new NextGenVaGuiScreen());

            if (openGuiNextTick) {
                client.gui.setScreen(new CardVaGuiScreen());
                openGuiNextTick = false;
            }
            if (openNewGuiNextTick) {
                client.gui.setScreen(new NextGenVaGuiScreen());
                openNewGuiNextTick = false;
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

            CosmeticManager.tickParticleAuras(client);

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
                        if (client.player == null || client.level == null) return;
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

                        // ==========================================
                        // 5. ASYNC CLOUD UPLOAD VIA SCHEDULER (No OS thread thrashing)
                        // ==========================================
                        // Remote cloud upload stripped in public open-source build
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
        // API keys are strictly server-side only (never fetched by client mod)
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
                                String k = line.substring(0, eq).trim();
                                long v = Long.parseLong(line.substring(eq + 1).trim());
                                livePrices.put(k, v);
                                livePricesLower.put(k.toLowerCase(Locale.ROOT), v);
                                if (k.contains(" ") || !k.equals(k.toUpperCase(Locale.ROOT))) {
                                    livePriceDisplayNames.putIfAbsent(k.toLowerCase(Locale.ROOT), k);
                                }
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
        // Public offline build: external HTTP price APIs are stripped; reads local liveva_prices.txt cache only.
        lastPriceFetchTime = System.currentTimeMillis();
    }

    private static String formatPriceNum(long amount) {
        if (amount >= 1_000_000_000L) {
            double inB = amount / 1_000_000_000.0;
            return (inB == (long) inB) ? String.format(Locale.US, "%dB", (long) inB)
                    : String.format(Locale.US, "%.2fB", inB);
        } else if (amount >= 1_000_000L) {
            double inM = amount / 1_000_000.0;
            return (inM == (long) inM) ? String.format(Locale.US, "%dM", (long) inM)
                    : String.format(Locale.US, "%.1fM", inM);
        } else if (amount >= 1_000L) {
            double inK = amount / 1_000.0;
            return (inK == (long) inK) ? String.format(Locale.US, "%dK", (long) inK)
                    : String.format(Locale.US, "%.1fK", inK);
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

    private static long lookupPriceKey(String key) {
        if (key == null || key.isEmpty())
            return 0L;
        Long direct = livePrices.get(key);
        if (direct != null && direct > 0)
            return direct;
        Long lower = livePricesLower.get(key.toLowerCase(Locale.ROOT));
        return (lower != null && lower > 0) ? lower : 0L;
    }

    private static int romanToTierInt(String roman) {
        if ("I".equalsIgnoreCase(roman))
            return 1;
        if ("II".equalsIgnoreCase(roman))
            return 2;
        if ("III".equalsIgnoreCase(roman))
            return 3;
        if ("IV".equalsIgnoreCase(roman))
            return 4;
        if ("V".equalsIgnoreCase(roman))
            return 5;
        if ("VI".equalsIgnoreCase(roman))
            return 6;
        if ("VII".equalsIgnoreCase(roman))
            return 7;
        if ("VIII".equalsIgnoreCase(roman))
            return 8;
        if ("IX".equalsIgnoreCase(roman))
            return 9;
        if ("X".equalsIgnoreCase(roman))
            return 10;
        return -1;
    }

    private static int detectPetRarityTier(Component rawMessage, String petName) {
        if (rawMessage == null || petName == null || petName.isEmpty())
            return -1;
        final int[] foundTier = { -1 };
        final String targetLower = petName.toLowerCase(Locale.ROOT);
        rawMessage.visit((style, part) -> {
            if (part == null || part.isEmpty())
                return Optional.empty();
            String stripped = ChatFormatting.stripFormatting(part);
            if (stripped != null && stripped.toLowerCase(Locale.ROOT).contains(targetLower)) {
                if (part.contains("§6")) {
                    foundTier[0] = 4;
                    return Optional.of(Boolean.TRUE);
                }
                if (part.contains("§5")) {
                    foundTier[0] = 3;
                    return Optional.of(Boolean.TRUE);
                }
                if (part.contains("§9")) {
                    foundTier[0] = 2;
                    return Optional.of(Boolean.TRUE);
                }
                if (style != null && style.getColor() != null) {
                    int rgb = style.getColor().getValue() & 0xFFFFFF;
                    if (rgb == 0xFFAA00)
                        foundTier[0] = 4; // GOLD (Legendary)
                    else if (rgb == 0xAA00AA)
                        foundTier[0] = 3; // DARK_PURPLE (Epic)
                    else if (rgb == 0x5555FF)
                        foundTier[0] = 2; // BLUE (Rare)
                    if (foundTier[0] >= 0)
                        return Optional.of(Boolean.TRUE);
                }
            }
            return Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return foundTier[0];
    }

    private static long resolveChatDropMarketPrice(String cleanItemName, String dropType, Component rawMessage) {
        if (cleanItemName == null || cleanItemName.trim().isEmpty())
            return 0L;
        ensureLivePrices();
        String name = cleanItemName.trim();

        // 1. Pet drops ("PET DROP! Ghoul" / "PET DROP! [Lvl 1] Hound") — check rarity
        // color
        if ("PET DROP".equalsIgnoreCase(dropType)) {
            String petBase = name.replaceFirst("(?i)^\\[Lvl\\s*\\d+\\]\\s*", "").trim();
            String petId = petBase.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
            int tier = detectPetRarityTier(rawMessage, petBase);
            if (tier == 4) {
                long p = lookupPriceKey(petId + ";4");
                if (p <= 0)
                    p = lookupPriceKey("LVL_1_LEGENDARY_" + petId);
                if (p > 0)
                    return p;
                if ("GHOUL".equals(petId))
                    return 5_000_000L;
                if ("HOUND".equals(petId))
                    return 11_000_000L;
                if ("ENDERMAN".equals(petId))
                    return 12_000_000L;
                return 0L;
            } else if (tier == 3) {
                long p = lookupPriceKey(petId + ";3");
                if (p <= 0)
                    p = lookupPriceKey("LVL_1_EPIC_" + petId);
                return p;
            } else if (tier >= 0) {
                return lookupPriceKey(petId + ";" + tier);
            }
            return 0L;
        }

        // 2. Direct lookup by display name or API_ITEM_IDS mapping
        long direct = lookupPriceKey(name);
        if (direct > 0)
            return direct;
        String mappedId = API_ITEM_IDS.get(name);
        if (mappedId == null) {
            for (Map.Entry<String, String> e : API_ITEM_IDS.entrySet()) {
                if (e.getKey().equalsIgnoreCase(name)) {
                    mappedId = e.getValue();
                    break;
                }
            }
        }
        if (mappedId != null) {
            long mp = lookupPriceKey(mappedId);
            if (mp > 0)
                return mp;
        }

        // 3. Dye pattern: "<Color> Dye" -> "DYE_<COLOR>"
        if (name.toLowerCase(Locale.ROOT).endsWith(" dye")) {
            String colorPart = name.substring(0, name.length() - 4).trim()
                    .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
            long dp = lookupPriceKey("DYE_" + colorPart);
            if (dp > 0)
                return dp;
            return 50_000_000L; // All RNG Dyes are well above 5M
        }

        // 4. Rune pattern: "<Name> Rune I/II/III" -> "<NAME>_RUNE;1" / "<NAME>_RUNE_1"
        Matcher runeM = Pattern.compile("(?i)^(.+?)\\s+Rune(?:\\s+([IVX]+|\\d+))?$").matcher(name);
        if (runeM.matches()) {
            String rBase = runeM.group(1).trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
            int lvl = runeM.group(2) != null ? romanToTierInt(runeM.group(2)) : 1;
            if (lvl < 0) {
                try {
                    lvl = Integer.parseInt(runeM.group(2));
                } catch (Exception ignored) {
                    lvl = 1;
                }
            }
            long rp = lookupPriceKey(rBase + "_RUNE;" + lvl);
            if (rp <= 0)
                rp = lookupPriceKey(rBase + "_RUNE_" + lvl);
            if (rp > 0)
                return rp;
        }

        // 5. Enchanted Book / Roman numeral suffix: e.g. "Sharpness VII", "Smoldering
        // VI", "Big Brain III", "The One IV"
        Matcher enchM = Pattern.compile("(?i)^(.+?)\\s+([IVX]+|\\d+)$").matcher(name);
        if (enchM.matches()) {
            String eBase = enchM.group(1).trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
            int lvl = romanToTierInt(enchM.group(2));
            if (lvl < 0) {
                try {
                    lvl = Integer.parseInt(enchM.group(2));
                } catch (Exception ignored) {
                }
            }
            if (lvl > 0) {
                if ("DUPLEX".equals(eBase))
                    eBase = "ULTIMATE_REITERATE";
                long ep = lookupPriceKey("ENCHANTMENT_" + eBase + "_" + lvl);
                if (ep <= 0)
                    ep = lookupPriceKey("ENCHANTMENT_ULTIMATE_" + eBase + "_" + lvl);
                if (ep <= 0)
                    ep = lookupPriceKey(eBase + ";" + lvl);
                if (ep > 0)
                    return ep;
            }
        }

        // 6. Generic UPPER_SNAKE_CASE normalization (e.g. "Judgement Core" ->
        // "JUDGEMENT_CORE")
        String snake = name.replace("'s", "").replace("'", "")
                .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
        long sp = lookupPriceKey(snake);
        if (sp > 0)
            return sp;
        String snakeKeepS = name.replace("'", "")
                .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
        sp = lookupPriceKey(snakeKeepS);
        if (sp > 0)
            return sp;

        // 7. Offline emergency fallback ONLY for flagship 5M+ Slayer RNGs (when first
        // booting before price sync finishes)
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.equals("warden heart"))
            return 45_000_000L;
        if (lower.equals("judgement core"))
            return 91_000_000L;
        if (lower.equals("primordial eye"))
            return 139_000_000L;
        if (lower.equals("soul of the omega"))
            return 108_000_000L;
        if (lower.equals("plasma nucleus"))
            return 33_000_000L;
        if (lower.equals("high class archfiend dice"))
            return 27_000_000L;
        if (lower.equals("end stone idol") || lower.equals("endstone idol"))
            return 21_500_000L;
        if (lower.equals("pointy eye"))
            return 16_000_000L;
        if (lower.equals("shriveled wasp"))
            return 13_000_000L;
        if (lower.equals("severed hand"))
            return 9_300_000L;
        if (lower.equals("scythe blade"))
            return 5_800_000L;
        if (lower.equals("shard of the shredded") || lower.equals("shredded sinew"))
            return 5_200_000L;
        if (lower.equals("digested mosquito"))
            return 6_000_000L;
        if (lower.equals("nature spirit") || lower.equals("slayent ring"))
            return 5_000_000L;
        if (lower.equals("smoldering vi"))
            return 5_000_000L;
        if (lower.equals("big brain iii"))
            return 6_300_000L;
        if (lower.equals("sharpness vii"))
            return 71_000_000L;
        if (lower.contains("the one iv") || lower.equals("enchanted book bundle (the one)"))
            return 126_000_000L;
        if (lower.equals("unfanged vampire part"))
            return 25_000_000L;
        return 0L;
    }

    private void handlePotentialChatRareDrop(Minecraft client, Component rawMessage, String text) {
        if (text == null || text.isEmpty())
            return;

        // A) Check Dye Drop broadcast for local player ("WOW! <Self> found a <Color>
        // Dye!" or "DYE! You found a <Color> Dye!")
        Matcher dyeM = DYE_DROP_PATTERN.matcher(text);
        if (dyeM.matches()) {
            String finder = dyeM.group(1);
            String myName = (client != null && client.player != null) ? client.player.getName().getString() : "";
            if (finder == null || (!myName.isEmpty() && finder.equalsIgnoreCase(myName))) {
                String dyeName = dyeM.group(2).trim();
                recordSeenDrop(dyeName);
                long val = resolveChatDropMarketPrice(dyeName, "DYE DROP", rawMessage);
                if (val >= MIN_RNG_DISPLAY_AND_SEND_PRICE && !isDropIgnored(dyeName)) {
                    sendClickableMessage("INSANE DROP", dyeName, null, val, ChatFormatting.GOLD);
                    autoFlexDrop(client, dyeName, "INSANE DROP", null, val);
                }
            }
            return;
        }

        // B) Standard Slayer / Mob drops: RARE / VERY RARE / CRAZY RARE / INSANE / PRAY
        // RNGESUS / PET DROP!
        Matcher m = CHAT_DROP_PATTERN.matcher(text);
        if (!m.matches())
            return;

        String dropType = m.group(1).trim().toUpperCase(Locale.ROOT);
        String rawItem = m.group(2).trim();
        String magicFind = m.group(3);

        // Unwrap outer parentheses "(Warden Heart)" or "(Enchanted Book (Sharpness
        // VII))"
        if (rawItem.startsWith("(") && rawItem.endsWith(")") && rawItem.length() > 2) {
            rawItem = rawItem.substring(1, rawItem.length() - 1).trim();
        }
        // Unwrap "Enchanted Book (...)" / "Enchanted Book Bundle (...)"
        Matcher bookWrap = Pattern.compile("(?i)^Enchanted Book(?: Bundle)?\\s*\\((.+)\\)$").matcher(rawItem);
        if (bookWrap.matches()) {
            rawItem = bookWrap.group(1).trim();
        }
        // Strip rune diamond prefix "◆ "
        rawItem = rawItem.replace("◆", "").trim();

        // Extract optional stack quantity e.g. "2x Revenant Viscera" / "60x Toxic Arrow
        // Poison"
        int quantity = 1;
        Matcher qtyM = Pattern.compile("(?i)^(\\d+)x\\s+(.+)$").matcher(rawItem);
        if (qtyM.matches()) {
            try {
                quantity = Math.max(1, Integer.parseInt(qtyM.group(1)));
            } catch (Exception ignored) {
                quantity = 1;
            }
            rawItem = qtyM.group(2).trim();
        }

        if (rawItem.isEmpty())
            return;
        recordSeenDrop(rawItem);
        if (isDropIgnored(rawItem))
            return;

        long unitPrice = resolveChatDropMarketPrice(rawItem, dropType, rawMessage);
        long totalValue = unitPrice * quantity;

        // SkyHanni-style 5M+ threshold: ignore all drops worth < 5,000,000 coins!
        if (totalValue < MIN_RNG_DISPLAY_AND_SEND_PRICE) {
            return;
        }

        String displayItem = rawItem;
        if ("PET DROP".equalsIgnoreCase(dropType)) {
            int tier = detectPetRarityTier(rawMessage, rawItem.replaceFirst("(?i)^\\[Lvl\\s*\\d+\\]\\s*", "").trim());
            String basePet = rawItem.replaceFirst("(?i)^\\[Lvl\\s*\\d+\\]\\s*", "").trim();
            if (tier == 4)
                displayItem = "Legendary " + basePet;
            else if (tier == 3)
                displayItem = "Epic " + basePet;
        }
        if (quantity > 1) {
            displayItem = quantity + "x " + displayItem;
        }

        ChatFormatting color = ChatFormatting.GOLD;
        if (dropType.contains("INSANE") || dropType.contains("RNGESUS"))
            color = ChatFormatting.RED;
        else if (dropType.contains("CRAZY"))
            color = ChatFormatting.LIGHT_PURPLE;
        else if (dropType.contains("RARE") && !dropType.contains("VERY"))
            color = ChatFormatting.YELLOW;

        sendClickableMessage(dropType, displayItem, magicFind, totalValue, color);
        autoFlexDrop(client, displayItem, dropType, magicFind, totalValue);
    }

    private void autoFlexDrop(Minecraft client, String itemName, String dropType, String magicFind, long totalValue) {
        SCHEDULER.schedule(() -> {
            client.execute(() -> {
                if (client.getConnection() != null) {
                    String valTag = totalValue > 0 ? (" [" + formatPriceNum(totalValue) + "]") : "";
                    String mfStr = (magicFind != null && !magicFind.isEmpty())
                            ? (" (+" + magicFind + "% Magic Find)")
                            : "";
                    String flexMsg = dropType + " (" + itemName + valTag + ")" + mfStr;
                    if (chatAll)
                        client.getConnection().sendChat(appendAd(flexMsg));
                    if (chatParty)
                        client.getConnection().sendCommand("pc " + appendAd(flexMsg));
                    if (chatGuild)
                        client.getConnection().sendCommand("gc " + appendAd(flexMsg));
                    String valHud = totalValue > 0 ? (" §8(§a+" + formatPriceNum(totalValue) + "§8)") : "";
                    client.gui.hud.setSubtitle(Component.literal("§6" + itemName + valHud));
                    client.gui.hud.setTitle(Component.literal("§d§l" + dropType));
                    String line3 = totalValue > 0
                            ? ("§7Value: §a+" + formatPriceNum(totalValue) + " coins"
                                    + (mfStr.isEmpty() ? "" : " §8• §b+" + magicFind + "% MF"))
                            : (mfStr.isEmpty() ? "" : "§b" + mfStr.trim());
                    LiveHudManager.triggerRngHud(
                            "§d§l★ " + dropType + "! ★",
                            "§6" + itemName,
                            line3);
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
                || lowerTitle.contains("wardrobe") || lowerTitle.contains("recipe")
                || lowerTitle.contains("collection")) {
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
        if (buttonName.contains("open") || buttonName.contains("chest") || buttonName.contains("reward")
                || buttonName.contains("click")) {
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

        // Worthless items & books check (0 value)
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
                    if (isRngDrop(cleanName, sbId) && shardTotal >= MIN_RNG_DISPLAY_AND_SEND_PRICE) {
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
                    continue; // 0 value book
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
                    if (isRngDrop(displayName, bookApiId) && bookTotal >= MIN_RNG_DISPLAY_AND_SEND_PRICE) {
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
                if (isRngDrop(cleanName, sbId) && itemTotal >= MIN_RNG_DISPLAY_AND_SEND_PRICE) {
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
            if (isRngDrop(topDropName, "") && topDropVal >= MIN_RNG_DISPLAY_AND_SEND_PRICE) {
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

    private void sendClickableMessage(String dropType, String itemName, String magicFind, long totalValue,
            ChatFormatting itemColor) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null)
            return;

        String valDisplay = totalValue > 0 ? (" §8(§a" + formatPriceNum(totalValue) + "§8)") : "";
        String valChat = totalValue > 0 ? (" [" + formatPriceNum(totalValue) + "]") : "";
        String mfText = (magicFind != null && !magicFind.isEmpty()) ? (" §7with §b" + magicFind + "% Magic Find §7to ")
                : (" §7to ");
        String mfChat = (magicFind != null && !magicFind.isEmpty()) ? (" (+" + magicFind + "% Magic Find)") : "";

        MutableComponent baseMsg = Component.literal("§bLiveVA§f§8 »§7 Do you Wanna Send your ")
                .append(Component.literal(itemName).withStyle(itemColor))
                .append(Component.literal(valDisplay))
                .append(Component.literal(mfText));

        String chatText = appendAd(dropType + " (" + itemName + valChat + ")" + mfChat);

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
        } catch (Throwable ignored) {
        }
        return files;
    }

    public static SoundRule addCustomSoundRule(String trigger, String prefix, String suffix,
            SoundMatchMode mode, String fileName, float volume) {
        SoundRule rule = new SoundRule(trigger, prefix, suffix, mode, fileName, volume);
        if (rule.trigger.isEmpty() || rule.fileName.isEmpty())
            return null;
        customSoundRules.add(rule);
        customSounds.put(rule.trigger.toLowerCase(Locale.ROOT), rule.fileName);
        saveCustomSounds();
        return rule;
    }

    public static void removeCustomSoundRule(int index) {
        if (index < 0 || index >= customSoundRules.size())
            return;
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
        if (index < 0 || index >= customSoundRules.size())
            return;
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
        if (fileName == null || fileName.trim().isEmpty())
            return;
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
                        if (!item.isJsonObject())
                            continue;
                        JsonObject obj = item.getAsJsonObject();
                        String trig = obj.has("trigger") ? obj.get("trigger").getAsString() : "";
                        String pre = obj.has("prefix") ? obj.get("prefix").getAsString() : "";
                        String suf = obj.has("suffix") ? obj.get("suffix").getAsString() : "";
                        SoundMatchMode mode = SoundMatchMode
                                .fromString(obj.has("mode") ? obj.get("mode").getAsString() : "CONTAINS");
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
        } catch (Throwable ignored) {
        }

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
            } catch (Exception ignored) {
            }
        }
    }

    public static void saveCustomSounds() {
        try {
            JsonArray arr = new JsonArray();
            List<String> legacyLines = new java.util.ArrayList<>();
            for (SoundRule r : customSoundRules) {
                if (r == null || r.trigger.isEmpty() || r.fileName.isEmpty())
                    continue;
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
            Files.writeString(SOUNDS_RULES_FILE,
                    new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(arr), StandardCharsets.UTF_8);
            Files.write(SOUNDS_FILE, legacyLines);
        } catch (Exception ignored) {
        }
    }

    public static void loadConfig() {
        boolean sawPartyOnlyDefaultsV1 = false;
        boolean configExisted = false;
        try {
            if (Files.exists(CONFIG_FILE)) {
                configExisted = true;
                for (String line : Files.readAllLines(CONFIG_FILE)) {
                    if (line.contains("=")) {
                        String[] parts = line.split("=", 2);
                        String key = parts[0].trim();
                        String value = parts[1].trim();
                        switch (key) {
                            case "partyOnlyDefaultsV1":
                                sawPartyOnlyDefaultsV1 = Boolean.parseBoolean(value);
                                break;
                            case "isAfk":
                                isAfk = Boolean.parseBoolean(value);
                                break;
                            case "autoAccept":
                                autoAccept = Boolean.parseBoolean(value);
                                break;
                            case "mathBot":
                                mathBot = Boolean.parseBoolean(value);
                                break;
                            case "mathGuild":
                                mathGuild = Boolean.parseBoolean(value);
                                break;
                            case "mathParty":
                                mathParty = Boolean.parseBoolean(value);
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
                            case "whoGuild":
                                whoGuild = Boolean.parseBoolean(value);
                                break;
                            case "whoParty":
                                whoParty = Boolean.parseBoolean(value);
                                break;
                            case "whoPublic":
                                whoPublic = Boolean.parseBoolean(value);
                                break;
                            case "maxorCommand":
                                maxorCommand = Boolean.parseBoolean(value);
                                break;
                            case "maxclassCommand":
                                maxclassCommand = Boolean.parseBoolean(value);
                                break;
                            case "rtcaGuild":
                                rtcaGuild = Boolean.parseBoolean(value);
                                break;
                            case "rtcaParty":
                                rtcaParty = Boolean.parseBoolean(value);
                                break;
                            case "rtcaPublic":
                                rtcaPublic = Boolean.parseBoolean(value);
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
                            case "cataCommand":
                                cataCommand = Boolean.parseBoolean(value);
                                break;
                            case "cataGuild":
                                cataGuild = Boolean.parseBoolean(value);
                                break;
                            case "cataParty":
                                cataParty = Boolean.parseBoolean(value);
                                break;
                            case "cataPublic":
                                cataPublic = Boolean.parseBoolean(value);
                                break;
                            case "nwCommand":
                                nwCommand = Boolean.parseBoolean(value);
                                break;
                            case "nwGuild":
                                nwGuild = Boolean.parseBoolean(value);
                                break;
                            case "nwParty":
                                nwParty = Boolean.parseBoolean(value);
                                break;
                            case "nwPublic":
                                nwPublic = Boolean.parseBoolean(value);
                                break;
                            case "priceCommand":
                                priceCommand = Boolean.parseBoolean(value);
                                break;
                            case "priceGuild":
                                priceGuild = Boolean.parseBoolean(value);
                                break;
                            case "priceParty":
                                priceParty = Boolean.parseBoolean(value);
                                break;
                            case "pricePublic":
                                pricePublic = Boolean.parseBoolean(value);
                                break;
                            case "helpCommand":
                                helpCommand = Boolean.parseBoolean(value);
                                break;
                            case "helpGuild":
                                helpGuild = Boolean.parseBoolean(value);
                                break;
                            case "helpParty":
                                helpParty = Boolean.parseBoolean(value);
                                break;
                            case "helpPublic":
                                helpPublic = Boolean.parseBoolean(value);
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
                            case "renderAuras":
                                CosmeticManager.renderAuras = Boolean.parseBoolean(value);
                                break;
                            case "pbCommand":
                                pbCommand = Boolean.parseBoolean(value);
                                break;
                            case "pbGuild":
                                pbGuild = Boolean.parseBoolean(value);
                                break;
                            case "pbParty":
                                pbParty = Boolean.parseBoolean(value);
                                break;
                            case "pbPublic":
                                pbPublic = Boolean.parseBoolean(value);
                                break;
                            case "mathDm": mathDm = Boolean.parseBoolean(value); break;
                            case "powerDm": powerDm = Boolean.parseBoolean(value); break;
                            case "coinsDm": coinsDm = Boolean.parseBoolean(value); break;
                            case "bankDm": bankDm = Boolean.parseBoolean(value); break;
                            case "cataDm": cataDm = Boolean.parseBoolean(value); break;
                            case "nwDm": nwDm = Boolean.parseBoolean(value); break;
                            case "priceDm": priceDm = Boolean.parseBoolean(value); break;
                            case "helpDm": helpDm = Boolean.parseBoolean(value); break;
                            case "whoDm": whoDm = Boolean.parseBoolean(value); break;
                            case "pbDm": pbDm = Boolean.parseBoolean(value); break;
                            case "rtcaDm": rtcaDm = Boolean.parseBoolean(value); break;
                            case "pfSmartCard":
                                pfSmartCard = Boolean.parseBoolean(value);
                                break;
                            case "trustedPartyCmds":
                                trustedPartyCmds = Boolean.parseBoolean(value);
                                break;
                            case "priceWatchEnabled":
                                PriceWatchManager.enabled = Boolean.parseBoolean(value);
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
                                } catch (Exception ignored) {
                                }
                                break;

                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load config", e);
        }
        // One-time migration so upgrading users also get Party-only command defaults
        // immediately
        if (configExisted && !sawPartyOnlyDefaultsV1) {
            mathGuild = false;
            mathParty = true;
            mathPublic = false;
            whoGuild = false;
            whoParty = true;
            whoPublic = false;
            rtcaGuild = false;
            rtcaParty = true;
            rtcaPublic = false;
            powerGuild = false;
            powerParty = true;
            powerPublic = false;
            coinsGuild = false;
            coinsParty = true;
            coinsPublic = false;
            bankGuild = false;
            bankParty = true;
            bankPublic = false;
            cataGuild = false;
            cataParty = true;
            cataPublic = false;
            nwGuild = false;
            nwParty = true;
            nwPublic = false;
            priceGuild = false;
            priceParty = true;
            pricePublic = false;
            helpGuild = false;
            helpParty = true;
            helpPublic = false;
            guildP = false;
            publicP = false;
            saveConfig();
        }
        CosmeticManager.rebuildTextReplacer();
    }

    public static void saveConfig() {
        try {
            List<String> lines = java.util.Arrays.asList(
                    "partyOnlyDefaultsV1=true",
                    "isAfk=" + isAfk, "autoAccept=" + autoAccept,
                    "mathBot=" + mathBot, "mathGuild=" + mathGuild, "mathParty=" + mathParty,
                    "mathPublic=" + mathPublic,
                    "guildP=" + guildP,
                    "privateP=" + privateP, "publicP=" + publicP, "autoWelcome=" + autoWelcome, "deathBot=" + deathBot,
                    "chestAll=" + chestAll, "chestParty=" + chestParty, "chestGuild=" + chestGuild,
                    "showChestProfit=" + showChestProfit,
                    "chatAll=" + chatAll, "chatParty=" + chatParty, "chatGuild=" + chatGuild,
                    "showAds=" + showAds,
                    "welcomeTemplate=" + welcomeTemplate, "boomTemplate=" + boomTemplate, "whoTemplate=" + whoTemplate,
                    "afkTemplate=" + afkTemplate,
                    "whoCommand=" + whoCommand, "whoGuild=" + whoGuild, "whoParty=" + whoParty,
                    "whoPublic=" + whoPublic,
                    "maxorCommand=" + maxorCommand,
                    "maxclassCommand=" + maxclassCommand, "rtcaGuild=" + rtcaGuild, "rtcaParty=" + rtcaParty,
                    "rtcaPublic=" + rtcaPublic,
                    "powerCommand=" + powerCommand, "powerGuild=" + powerGuild, "powerParty=" + powerParty,
                    "powerPublic=" + powerPublic,
                    "coinsCommand=" + coinsCommand, "coinsGuild=" + coinsGuild, "coinsParty=" + coinsParty,
                    "coinsPublic=" + coinsPublic,
                    "bankCommand=" + bankCommand, "bankGuild=" + bankGuild, "bankParty=" + bankParty,
                    "bankPublic=" + bankPublic,
                    "cataCommand=" + cataCommand, "cataGuild=" + cataGuild, "cataParty=" + cataParty,
                    "cataPublic=" + cataPublic,
                    "nwCommand=" + nwCommand, "nwGuild=" + nwGuild, "nwParty=" + nwParty,
                    "nwPublic=" + nwPublic,
                    "priceCommand=" + priceCommand, "priceGuild=" + priceGuild, "priceParty=" + priceParty,
                    "pricePublic=" + pricePublic,
                    "helpCommand=" + helpCommand, "helpGuild=" + helpGuild, "helpParty=" + helpParty,
                    "helpPublic=" + helpPublic,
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
                    "renderAuras=" + CosmeticManager.renderAuras,
                    "pbCommand=" + pbCommand,
                    "pbGuild=" + pbGuild,
                    "pbParty=" + pbParty,
                    "pbPublic=" + pbPublic,
                    "mathDm=" + mathDm, "powerDm=" + powerDm, "coinsDm=" + coinsDm, "bankDm=" + bankDm,
                    "cataDm=" + cataDm, "nwDm=" + nwDm, "priceDm=" + priceDm, "helpDm=" + helpDm,
                    "whoDm=" + whoDm, "pbDm=" + pbDm, "rtcaDm=" + rtcaDm,
                    "pfSmartCard=" + pfSmartCard,
                    "trustedPartyCmds=" + trustedPartyCmds,
                    "priceWatchEnabled=" + PriceWatchManager.enabled,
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

    public static void saveWhitelist() {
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
        // "15% of 200" -> "((15)*0.01*(200))"
        s = s.replaceAll("(?i)([0-9]+(?:\\.[0-9]+)?)\\s*%\\s*of\\s*(\\([^)]+\\)|[0-9]+(?:\\.[0-9]+)?)",
                "(($1)*0.01*($2))");
        // "500 + 10%" -> "500*(1+(10)*0.01)", "500 - 20%" -> "500*(1-(20)*0.01)"
        s = s.replaceAll("(\\([^)]+\\)|[0-9]+(?:\\.[0-9]+)?)\\s*([+-])\\s*([0-9]+(?:\\.[0-9]+)?)%(?!\\s*[0-9(a-zA-Z])",
                "($1*(1$2($3)*0.01))");
        // Standalone trailing percentage e.g. "25%" -> "(25*0.01)" while preserving
        // modulo "10 % 3"
        s = s.replaceAll("([0-9]+(?:\\.[0-9]+)?)%(?=\\s*(?:$|[)+\\-*/^]))", "($1*0.01)");

        // 3. Chat-style multiplication 'x' between values (e.g. "64 x 25", "50x64")
        s = s.replaceAll("(?<=[0-9)])\\s*[xX]\\s*(?=[0-9(+\\-a-zA-Z])", "*");

        // 4. Implicit multiplication: "2(3+4)" -> "2*(3+4)", "(2)(3)" -> "(2)*(3)",
        // "5pi" -> "5*pi", "2sqrt(9)" -> "2*sqrt(9)"
        s = s.replaceAll("(?<=[0-9)!])\\s*(?=\\()", "*");
        s = s.replaceAll(
                "(?<=[0-9)])\\s*(?=(?i)(?:pi|e|sqrt|cbrt|sin|cos|tan|sec|cosec|csc|cot|log10|log|ln|abs|floor|ceil|round)\\b)",
                "*");
        return s;
    }

    private static String formatMathResult(double result) {
        if (Math.abs(result) < 1e-12)
            return "0";
        double abs = Math.abs(result);
        // Large (>= 1e15) or tiny (< 1e-4) numbers: clean Hypixel-safe scientific
        // format e.g. "1.79 x 10^308"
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
        java.text.DecimalFormat df = new java.text.DecimalFormat("#,##0.####",
                java.text.DecimalFormatSymbols.getInstance(Locale.US));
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
        if (n > 170)
            return Double.POSITIVE_INFINITY;
        double acc = 1.0;
        for (int i = 2; i <= n; i++) {
            acc *= i;
        }
        return acc;
    }

    private static double evalMathFunc(String ident, double arg) {
        if ("sqrt".equals(ident))
            return Math.sqrt(arg);
        if ("cbrt".equals(ident))
            return Math.cbrt(arg);
        if ("abs".equals(ident))
            return Math.abs(arg);
        if ("log".equals(ident) || "log10".equals(ident))
            return Math.log10(arg);
        if ("ln".equals(ident))
            return Math.log(arg);
        if ("floor".equals(ident))
            return Math.floor(arg);
        if ("ceil".equals(ident))
            return Math.ceil(arg);
        if ("round".equals(ident))
            return Math.round(arg);
        double m = ((arg % 180.0) + 180.0) % 180.0;
        if ("sin".equals(ident)) {
            return (Math.abs(m) < 1e-9 || Math.abs(m - 180.0) < 1e-9) ? 0.0 : Math.sin(Math.toRadians(arg));
        }
        if ("cos".equals(ident)) {
            return (Math.abs(m - 90.0) < 1e-9) ? 0.0 : Math.cos(Math.toRadians(arg));
        }
        if ("tan".equals(ident)) {
            if (Math.abs(m - 90.0) < 1e-9)
                return Double.NaN;
            return (Math.abs(m) < 1e-9 || Math.abs(m - 180.0) < 1e-9) ? 0.0 : Math.tan(Math.toRadians(arg));
        }
        if ("sec".equals(ident)) {
            if (Math.abs(m - 90.0) < 1e-9)
                return Double.NaN; // sec(90), sec(270) = Undefined
            return 1.0 / Math.cos(Math.toRadians(arg));
        }
        if ("cosec".equals(ident) || "csc".equals(ident)) {
            if (Math.abs(m) < 1e-9 || Math.abs(m - 180.0) < 1e-9)
                return Double.NaN; // cosec(0), cosec(180) = Undefined
            return 1.0 / Math.sin(Math.toRadians(arg));
        }
        if ("cot".equals(ident)) {
            if (Math.abs(m) < 1e-9 || Math.abs(m - 180.0) < 1e-9)
                return Double.NaN; // cot(0), cot(180) = Undefined
            if (Math.abs(m - 90.0) < 1e-9)
                return 0.0;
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
                while (ch == ' ')
                    nextChar();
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

    // ============================================
    // --- HTTP SERVER HANDLERS ---
    // ============================================

    static class CoordsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Content-Type", "application/json");

            String response = "{\"error\": \"Player not found or not in world\"}";
            int statusCode = 404;

            Minecraft client = Minecraft.getInstance();
            if (client != null && client.player != null && client.level != null) {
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
                coords.addProperty("username", client.player.getName().getString());

                String targetBlockName = "none";
                String targetBlockId = "none";
                String targetBlockStates = "none";
                int targetX = 0, targetY = 0, targetZ = 0;

                if (client.hitResult != null && client.hitResult.getType() == HitResult.Type.BLOCK) {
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
                        props.append(prop.getName()).append("=").append(state.getValue(prop).toString()).append(",");
                    }
                    if (props.length() > 0) {
                        targetBlockStates = props.substring(0, props.length() - 1);
                    }
                }

                String heldItemId = "minecraft:air";
                String heldItemName = "Air";
                int heldItemCount = 0;

                ItemStack heldItem = client.player.getMainHandItem();
                if (heldItem != null && !heldItem.isEmpty()) {
                    heldItemId = BuiltInRegistries.ITEM.getKey(heldItem.getItem()).toString();
                    heldItemName = heldItem.getHoverName().getString().replace("\\", "\\\\").replace("\"", "\\\"");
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
                        slotObj.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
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

                response = coords.toString();
                statusCode = 200;
            }

            byte[] responseBytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(statusCode, responseBytes.length);
            OutputStream os = exchange.getResponseBody();
            os.write(responseBytes);
            os.close();
        }
    }

    static class ChatHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");

            StringBuilder jsonBuilder = new StringBuilder();
            jsonBuilder.append("{\n  \"messages\": [\n");

            synchronized (chatHistory) {
                for (int i = 0; i < chatHistory.size(); i++) {
                    jsonBuilder.append("    \"").append(chatHistory.get(i)).append("\"");
                    if (i < chatHistory.size() - 1)
                        jsonBuilder.append(",");
                    jsonBuilder.append("\n");
                }
            }
            jsonBuilder.append("  ]\n}");

            byte[] responseBytes = jsonBuilder.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, responseBytes.length);
            OutputStream os = exchange.getResponseBody();
            os.write(responseBytes);
            os.close();
        }
    }

    static class ExtraHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Content-Type", "application/json");

            String response = "{\"error\": \"World not loaded\"}";
            int statusCode = 404;

            Minecraft client = Minecraft.getInstance();
            if (client != null && client.level != null && client.player != null) {

                StringBuilder playersJson = new StringBuilder("[");
                for (Player player : client.level.players()) {
                    if (player == client.player)
                        continue;

                    double dist = client.player.distanceTo(player);
                    if (dist > 64)
                        continue;

                    String name = player.getName().getString();
                    playersJson.append(String.format(Locale.US,
                            "{\"name\": \"%s\", \"dist\": %.1f, \"x\": %.1f, \"y\": %.1f, \"z\": %.1f},",
                            name, dist, player.getX(), player.getY(), player.getZ()));
                }
                if (playersJson.length() > 1)
                    playersJson.setLength(playersJson.length() - 1);
                playersJson.append("]");

                StringBuilder entitiesJson = new StringBuilder("[");
                for (Entity entity : client.level.entitiesForRendering()) {
                    if (entity instanceof Player || entity == client.player)
                        continue;

                    double dist = client.player.distanceTo(entity);
                    if (dist > 32)
                        continue;

                    String type = entity.getType().getDescription().getString();
                    String customName = entity.hasCustomName()
                            ? entity.getCustomName().getString().replace("\"", "\\\"")
                            : "none";
                    int id = entity.getId();

                    entitiesJson.append(String.format(Locale.US,
                            "{\"type\": \"%s\", \"name\": \"%s\", \"id\": %d, \"dist\": %.1f, \"x\": %.1f, \"y\": %.1f, \"z\": %.1f},",
                            type, customName, id, dist, entity.getX(), entity.getY(), entity.getZ()));
                }
                if (entitiesJson.length() > 1)
                    entitiesJson.setLength(entitiesJson.length() - 1);
                entitiesJson.append("]");

                StringBuilder soundsJson = new StringBuilder("[");
                synchronized (recentSounds) {
                    for (int i = 0; i < recentSounds.size(); i++) {
                        soundsJson.append("\"").append(recentSounds.get(i)).append("\"");
                        if (i < recentSounds.size() - 1)
                            soundsJson.append(",");
                    }
                }
                soundsJson.append("]");

                response = String.format("{\"nearby_players\": %s, \"nearby_entities\": %s, \"recent_sounds\": %s}",
                        playersJson.toString(), entitiesJson.toString(), soundsJson.toString());
                statusCode = 200;
            }

            byte[] responseBytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(statusCode, responseBytes.length);
            OutputStream os = exchange.getResponseBody();
            os.write(responseBytes);
            os.close();
        }
    }

    static class TabHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");

            StringBuilder jsonBuilder = new StringBuilder();
            jsonBuilder.append("{");

            Minecraft client = Minecraft.getInstance();

            // 1. Tablist Logic
            jsonBuilder.append("\"tablist\": [");
            if (client != null && client.getConnection() != null) {
                List<String> tabNames = new ArrayList<>();
                for (net.minecraft.client.multiplayer.PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
                    if (entry.getProfile() != null) {
                        String name = entry.getProfile().name();

                        if (name != null) {
                            name = name.replaceAll("§.", "").replace("\"", "\\\"").trim();
                            if (!name.isEmpty()) {
                                tabNames.add("\"" + name + "\"");
                            }
                        }
                    }
                }
                jsonBuilder.append(String.join(",", tabNames));
            }
            jsonBuilder.append("],");

            // 2. Scoreboard Logic
            jsonBuilder.append("\"scoreboard\": {\"title\": \"Unknown\", \"lines\": []}");

            try {
                if (client != null && client.level != null) {
                    net.minecraft.world.scores.Scoreboard scoreboard = client.level.getScoreboard();
                    if (scoreboard != null) {
                        Collection<net.minecraft.world.scores.Objective> objectives = scoreboard
                                .getObjectives();
                        if (!objectives.isEmpty()) {

                            net.minecraft.world.scores.Objective objective = objectives.iterator().next();
                            String title = objective.getDisplayName().getString().replaceAll("§.", "").replace("\"",
                                    "\\\"");

                            List<String> lines = new ArrayList<>();

                            for (net.minecraft.world.scores.PlayerTeam team : scoreboard.getPlayerTeams()) {
                                String prefix = team.getPlayerPrefix().getString();
                                String suffix = team.getPlayerSuffix().getString();

                                String players = "";
                                for (String p : team.getPlayers()) {
                                    players += p;
                                }

                                String line = (prefix + players + suffix).replaceAll("§.", "").replace("\"", "\\\"")
                                        .trim();

                                if (!line.isEmpty() && !line.startsWith("?") && line.length() > 1) {
                                    lines.add("\"" + line + "\"");
                                }
                            }

                            String sbJson = String.format("{\"title\": \"%s\", \"lines\": [%s]}", title,
                                    String.join(",", lines));
                            jsonBuilder.setLength(jsonBuilder.lastIndexOf("\"scoreboard\":") + 14);
                            jsonBuilder.append(sbJson);
                        }
                    }
                }
            } catch (Exception e) {
                // Ignore any internal MC mapping errors gracefully
            }

            jsonBuilder.append("}");

            byte[] responseBytes = jsonBuilder.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, responseBytes.length);
            OutputStream os = exchange.getResponseBody();
            os.write(responseBytes);
            os.close();
        }
    }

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

        // Public offline build: external UUID HTTP lookups stripped (uses local player/tab cache only)
        return cleanName;
    }

    private static final Map<String, JsonObject> HYPIXEL_CACHE = new ConcurrentHashMap<>();

    private static JsonObject fetchHypixelProfile(String uuid) {
        return fetchHypixelProfileInternal(uuid, false);
    }

    private static JsonObject fetchHypixelProfileFresh(String uuid) {
        return fetchHypixelProfileInternal(uuid, true);
    }

    private static JsonObject fetchHypixelProfileInternal(String uuid, boolean bypassCache) {
        if (uuid == null || uuid.isEmpty())
            return null;
        String cleanUuid = uuid.replace("-", "");
        if (!bypassCache) {
            JsonObject cachedProfile = HYPIXEL_CACHE.get(cleanUuid);
            if (cachedProfile != null)
                return cachedProfile;
        }
        // Remote profile lookup disabled in public offline build
        return null;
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
        // Disabled in public offline build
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

    private static JsonObject fetchEliteSkyblockProfileDirect(String cleanUuid) {
        return fetchEliteSkyblockProfileDirect(cleanUuid, 12_000);
    }

    private static JsonObject fetchEliteSkyblockProfileDirect(String cleanUuid, int readTimeoutMs) {
        // Disabled in public offline build
        return null;
    }

    private static JsonObject fetchEliteSkyblockProfile(String identifier) {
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

        // If identifier was username, resolve uuid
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

        // 3. Remote profile lookup disabled in public offline build

        // 4. Direct call to EliteSkyblock API
        if (!cleanUuid.isEmpty()) {
            JsonObject eliteRoot = fetchEliteSkyblockProfileDirect(cleanUuid);
            if (eliteRoot != null) {
                saveProfileToCacheFile(cleanName, cleanUuid, eliteRoot);
                return eliteRoot;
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

    private static volatile BotCoordinator.PendingTask activeClassCoordTask = null;
    private static volatile String activeClassCoordKey = null;

    private static String normalizeProperClassName(String raw) {
        String abbr = getClassAbbreviation(raw);
        return getFullClassName(abbr);
    }

    private static void recordLiveSessionClass(String player, String rawClass) {
        if (player == null || player.trim().isEmpty() || rawClass == null)
            return;
        String full = normalizeProperClassName(rawClass);
        if (full.isEmpty())
            return;
        String key = player.trim().toLowerCase(Locale.ROOT);
        LIVE_SESSION_CLASSES.put(key, full);
        LIVE_SESSION_CLASS_TIMES.put(key, System.currentTimeMillis());
        dungeonClassesMap.put(player.trim(), full);
        dungeonClassesMap.put(key, full);
    }

    private static String getLiveSessionClass(String player) {
        if (player == null || player.trim().isEmpty())
            return null;
        String key = player.trim().toLowerCase(Locale.ROOT);
        Long ts = LIVE_SESSION_CLASS_TIMES.get(key);
        if (ts == null)
            return null;
        Minecraft mc = Minecraft.getInstance();
        boolean isSelf = (mc != null && mc.player != null
                && mc.player.getName().getString().equalsIgnoreCase(player.trim()));
        // Self always gets "You have selected the <Class> Dungeon Class!" instantly on
        // every change (20 min TTL).
        // Other teammates only print chat on PF join / in-dungeon Mort switch, NOT
        // silent Hub switches (45s TTL).
        long maxAgeMs = isSelf ? LIVE_SESSION_CLASS_TTL_MS : 45_000L;
        if ((System.currentTimeMillis() - ts) > maxAgeMs) {
            if (!isSelf) {
                LIVE_SESSION_CLASSES.remove(key);
                LIVE_SESSION_CLASS_TIMES.remove(key);
            }
            return null;
        }
        return LIVE_SESSION_CLASSES.get(key);
    }

    private static void trackLiveDungeonClassFromChat(Minecraft client, String cleanText) {
        if (cleanText == null || cleanText.isEmpty())
            return;
        String lower = cleanText.toLowerCase(Locale.ROOT);

        // Clear session class memory on party leave / disband / kick
        if (lower.contains("you left the party")
                || lower.contains("has disbanded the party")
                || lower.contains("the party was disbanded")
                || lower.contains("you were kicked from the party")) {
            LIVE_SESSION_CLASSES.clear();
            LIVE_SESSION_CLASS_TIMES.clear();
            return;
        }

        // Ignore player chat messages containing ':' (except "Party Finder > ...")
        boolean isPartyFinderLine = lower.startsWith("party finder >");
        if (cleanText.contains(":") && !isPartyFinderLine) {
            return;
        }

        Matcher leaveM = CHAT_PARTY_LEAVE_MEMBER_PATTERN.matcher(cleanText);
        if (leaveM.find()) {
            String leftKey = leaveM.group(1).toLowerCase(Locale.ROOT);
            LIVE_SESSION_CLASSES.remove(leftKey);
            LIVE_SESSION_CLASS_TIMES.remove(leftKey);
            return;
        }

        Matcher pfM = CHAT_PF_JOIN_CLASS_PATTERN.matcher(cleanText);
        if (pfM.find()) {
            recordLiveSessionClass(pfM.group(1), pfM.group(2));
            return;
        }

        Matcher selM = CHAT_PLAYER_SELECTED_CLASS_PATTERN.matcher(cleanText);
        if (selM.find()) {
            recordLiveSessionClass(selM.group(1), selM.group(2));
            return;
        }

        Matcher selfM = CHAT_SELF_SELECTED_CLASS_PATTERN.matcher(cleanText);
        if (selfM.find() && client != null && client.player != null) {
            recordLiveSessionClass(client.player.getName().getString(), selfM.group(1));
            return;
        }

        Matcher readyM = CHAT_READY_CLASS_TAG_PATTERN.matcher(cleanText);
        if (readyM.find()) {
            recordLiveSessionClass(readyM.group(2), readyM.group(1));
        }
    }

    private static String parseClassFromText(String text) {
        if (text == null || text.trim().isEmpty())
            return "";
        // Strictly match genuine Hypixel Dungeon Tab format "(Mage XLII)" / "(Archer
        // 42)" / "(Tank)"
        // so Hub Guild Tags like "[MAGE]" or "[B]" never false-positive as a dungeon
        // class!
        Matcher m = DUNGEON_TAB_CLASS_PATTERN.matcher(text);
        if (m.find()) {
            return normalizeProperClassName(m.group(1));
        }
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

    /**
     * Scans live in-dungeon Tab List for exact "(Class Level)" tags for the given
     * party members.
     * Uses strict word-boundary matching so "Max" never collides with "MaxPower".
     */
    private static Map<String, String> scanTabListForClasses(Minecraft client, List<String> members) {
        Map<String, String> liveDetected = new HashMap<>();
        if (client == null || client.getConnection() == null)
            return liveDetected;

        List<String> allTabEntries = new ArrayList<>();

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
                if (!profileName.isEmpty() && !profileName.startsWith("!")) {
                    String pClass = parseClassFromText(display);
                    if (!pClass.isEmpty()) {
                        liveDetected.put(profileName.toLowerCase(Locale.ROOT), pClass);
                        recordLiveSessionClass(profileName, pClass);
                    }
                }
            }
        }

        if (members != null) {
            for (String member : members) {
                if (member == null || member.trim().isEmpty())
                    continue;
                String lowerMember = member.trim().toLowerCase(Locale.ROOT);
                if (liveDetected.containsKey(lowerMember))
                    continue;
                Pattern wordPat = Pattern.compile("(?i)\\b" + Pattern.quote(member.trim()) + "\\b");
                for (String line : allTabEntries) {
                    String pClass = parseClassFromText(line);
                    if (!pClass.isEmpty() && wordPat.matcher(line).find()) {
                        liveDetected.put(lowerMember, pClass);
                        recordLiveSessionClass(member.trim(), pClass);
                        break;
                    }
                }
            }
        }
        return liveDetected;
    }

    // ===================== !class FRESH SELECTED-PROFILE LOOKUP
    // =====================

    private static final java.util.concurrent.ExecutorService CLASS_LOOKUP_POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "LiveVA-ClassLookup");
        t.setDaemon(true);
        return t;
    });
    private static final long CLASS_LOOKUP_TOTAL_TIMEOUT_MS = 10_000L;

    private static String classLookupHost() {
        return "";
    }

    /**
     * Resolves a player's dungeon class from local cache in the public offline build.
     */
    private static CompletableFuture<String> fetchClassRaced(String member) {
        CompletableFuture<String> result = new CompletableFuture<>();
        if (member == null || member.trim().isEmpty()) {
            result.complete("?");
            return result;
        }
        final String cleanMember = member.trim();
        String lastKnown = getCachedClass(cleanMember);
        if (lastKnown != null && !getClassAbbreviation(lastKnown).equals("?")) {
            result.complete(getClassAbbreviation(lastKnown));
        } else {
            result.complete("?");
        }
        return result;
    }

    private static String classFromFlask(String cleanMember, String cleanUuid) {
        return null;
    }

    private static String classFromEliteDirect(String cleanMember, String cleanUuid) {
        return null;
    }

    private static String classFromLiveVaMe(String cleanMember) {
        return null;
    }

    private static String classFromFallback(String cleanUuid) {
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

            // 1. Authoritative In-Dungeon Tab List scan (0ms, passes members directly
            // before any clear!)
            Map<String, String> liveTabClasses = scanTabListForClasses(client, members);

            Map<String, String> resolved = new ConcurrentHashMap<>();
            List<CompletableFuture<Void>> futures = new ArrayList<>();

            for (String member : members) {
                String lowerKey = member.trim().toLowerCase(Locale.ROOT);

                // Priority 1: Currently inside a Dungeon with live "(Class Level)" visible in
                // Tab List
                String tabClass = liveTabClasses.get(lowerKey);
                if (tabClass != null && !tabClass.isEmpty()) {
                    resolved.put(member, getClassAbbreviation(tabClass));
                    continue;
                }

                // Priority 2: Explicit class selection seen in Party Finder / Dungeon chat
                // during this party session
                String sessionChatClass = getLiveSessionClass(member);
                if (sessionChatClass != null && !sessionChatClass.isEmpty()) {
                    resolved.put(member, getClassAbbreviation(sessionChatClass));
                    continue;
                }

                // Priority 3: Fresh live Selected-Profile API lookup (never stale disk/5-min
                // cache!)
                CompletableFuture<Void> future = fetchClassRaced(member).thenAccept(classChar -> resolved.put(member,
                        (classChar == null || classChar.isEmpty()) ? "?" : classChar));
                futures.add(future);
            }

            CompletableFuture<?> allOf = futures.isEmpty()
                    ? CompletableFuture.completedFuture(null)
                    : CompletableFuture.allOf(futures.toArray(new CompletableFuture<?>[0]));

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
                    final BotCoordinator.PendingTask coordTask = activeClassCoordTask;
                    final String coordKey = activeClassCoordKey;
                    activeClassCoordTask = null;
                    activeClassCoordKey = null;

                    client.execute(() -> {
                        if (client.getConnection() != null) {
                            if (client.player != null)
                                client.player.sendSystemMessage(
                                        Component.literal("§a[LiveVA] Detected Party Classes: §f" + msg));
                            if (sendClassToPartyChat) {
                                if (coordTask != null && coordKey != null) {
                                    BotCoordinator.sendIfUnclaimed(client, coordTask, coordKey, "pc " + appendAd(msg));
                                } else {
                                    client.getConnection().sendCommand("pc " + appendAd(msg));
                                }
                            }
                        }
                    });
                } else {
                    activeClassCoordTask = null;
                    activeClassCoordKey = null;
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
            if ((task != null && task.cancelled.get())
                    || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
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
            JsonObject eliteRoot = fetchEliteSkyblockProfile(cleanUuid);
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

            if ((task != null && task.cancelled.get())
                    || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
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
            if ((task != null && task.cancelled.get())
                    || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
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

        String targetUuid = resolveUuidFast(target).replace("-", "").toLowerCase(Locale.ROOT);
        // Public offline build: external HTTP power lookup disabled (falls through to local/offline cache)

        // Priority 2: Direct call to EliteSkyblock API (Mojang UUID -> EliteSkyblock
        // selected profile)
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        try {
            String cleanUuid = targetUuid;
            if (cleanUuid.isEmpty()) {
                String uuid = resolveUuid(target);
                if (uuid != null && !uuid.isEmpty()) {
                    cleanUuid = uuid.replace("-", "").toLowerCase();
                }
            }
            if (!cleanUuid.isEmpty()) {
                JsonObject eliteRoot = fetchEliteSkyblockProfileDirect(cleanUuid, 12_000);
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
        if (fallbackPower != null
                && (System.currentTimeMillis() - fallbackPower.cachedAtMs()) < FALLBACK_CACHE_TTL_MS) {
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
        if (rawLine == null || rawLine.isEmpty())
            return -1.0;
        String clean = ChatFormatting.stripFormatting(rawLine);
        if (clean == null || clean.isEmpty())
            return -1.0;
        // Strip Hypixel's invisible/emoji dummy holder characters (e.g. 🎂, 👽) so
        // split numbers stay intact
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
            if (client == null || client.level == null)
                return -1.0;
            net.minecraft.world.scores.Scoreboard scoreboard = client.level.getScoreboard();
            if (scoreboard == null)
                return -1.0;

            // 1. Primary: Read active SIDEBAR objective entries cleanly (prefix + suffix
            // without dummy holder)
            net.minecraft.world.scores.Objective sidebar = scoreboard
                    .getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
            if (sidebar != null) {
                for (net.minecraft.world.scores.PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
                    if (entry.display() != null) {
                        double val = parsePurseFromLine(entry.display().getString());
                        if (val >= 0.0)
                            return val;
                    }
                    net.minecraft.world.scores.PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
                    if (team != null) {
                        // Concatenate prefix + suffix directly (skip dummy entry.owner() which can
                        // split numbers)
                        String joined = team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString();
                        double val = parsePurseFromLine(joined);
                        if (val >= 0.0)
                            return val;
                    }
                }
            }

            // 2. Fallback: Scan all PlayerTeams using prefix + suffix only (never inserting
            // fake player holder)
            for (net.minecraft.world.scores.PlayerTeam team : scoreboard.getPlayerTeams()) {
                String joined = team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString();
                double val = parsePurseFromLine(joined);
                if (val >= 0.0)
                    return val;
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
        if (numStr == null || numStr.isEmpty())
            return -1.0;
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
        if (cleanText == null || cleanText.isEmpty())
            return;
        Matcher m = CHAT_BANK_UPDATE_PATTERN.matcher(cleanText);
        if (!m.find())
            return;
        try {
            double newBalance = parseScaledCoins(m.group(1), m.group(2));
            if (newBalance < 0.0)
                return;

            String screenTitle = "";
            if (client != null && client.gui != null && client.gui.screen() != null
                    && client.gui.screen().getTitle() != null) {
                screenTitle = client.gui.screen().getTitle().getString().toLowerCase(Locale.ROOT);
            }

            if (screenTitle.contains("personal")) {
                liveSelfPersonalBank = newBalance;
                if (liveSelfCoopBank < 0.0)
                    liveSelfCoopBank = 0.0;
            } else if (screenTitle.contains("co-op") || screenTitle.contains("coop")) {
                liveSelfCoopBank = newBalance;
                liveSelfIsCoop = true;
                if (liveSelfPersonalBank < 0.0)
                    liveSelfPersonalBank = 0.0;
            } else {
                // If bank screen already closed or title is generic, check Tab List or default
                // to personal/solo bank
                CurrencyResult tabRes = readLiveTabBank(client);
                if (tabRes != null && tabRes.found) {
                    liveSelfCoopBank = tabRes.coopBank;
                    liveSelfPersonalBank = tabRes.personalBank;
                    liveSelfIsCoop = tabRes.isCoop;
                } else {
                    liveSelfPersonalBank = newBalance;
                    if (liveSelfCoopBank < 0.0)
                        liveSelfCoopBank = 0.0;
                }
            }
            liveSelfBankUpdatedAtMs = System.currentTimeMillis();
        } catch (Exception ignored) {
        }
    }

    private static CurrencyResult readLiveTabBank(Minecraft client) {
        try {
            if (client == null || client.getConnection() == null)
                return null;
            for (net.minecraft.client.multiplayer.PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
                if (entry == null || entry.getTabListDisplayName() == null)
                    continue;
                String clean = ChatFormatting.stripFormatting(entry.getTabListDisplayName().getString());
                if (clean == null || clean.isEmpty())
                    continue;
                clean = clean.replaceAll("[^\\x20-\\x7E]", "").trim();
                Matcher m = TAB_BANK_PATTERN.matcher(clean);
                if (m.find()) {
                    double first = parseScaledCoins(m.group(1), m.group(2));
                    if (first < 0.0)
                        continue;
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
        // True 0ms real-time bank for yourself via SkyBlock Tab List ("Bank: X / Y") or
        // recent deposit/withdraw chat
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
                double pVal = (!res.isCoop && res.personalBank <= 0 && res.coopBank > 0) ? res.coopBank
                        : res.personalBank;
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

    // ===================== !cata, !nw, AND !price COMMAND HANDLERS
    // =====================

    private static final double[] CATA_CUMULATIVE_XP = new double[] {
            0, 50, 125, 235, 395, 625, 955, 1425, 2095, 3045,
            4385, 6275, 8940, 12700, 17960, 25340, 35640, 50040, 70040, 97640,
            135640, 188140, 259640, 356640, 488640, 668640, 911640, 1239640, 1684640, 2284640,
            3084640, 4149640, 5559640, 7459640, 9959640, 13259640, 17559640, 23159640, 30359640, 39559640,
            51559640, 66559640, 85559640, 109559640, 139559640, 177559640, 225559640, 285559640, 360559640, 453559640,
            569809640
    };

    private static double calculateCataLevelFromXp(double xp) {
        if (xp <= 0)
            return 0.0;
        double max50 = CATA_CUMULATIVE_XP[50];
        if (xp >= max50) {
            double overflow = (xp - max50) / 200_000_000.0;
            return Math.floor((50.0 + overflow) * 100.0) / 100.0;
        }
        for (int lvl = 0; lvl < 50; lvl++) {
            double cur = CATA_CUMULATIVE_XP[lvl];
            double next = CATA_CUMULATIVE_XP[lvl + 1];
            if (xp < next) {
                double frac = (xp - cur) / (next - cur);
                return Math.floor((lvl + frac) * 100.0) / 100.0;
            }
        }
        return 50.0;
    }

    private static String formatCataLevel(double lvl) {
        if (lvl <= 0)
            return "0";
        if (lvl >= 50.0) {
            // Cata 50+ players almost always refer to integer overflow level (e.g. Cata 55)
            // unless fractional <50
            long whole = (long) Math.floor(lvl);
            return String.valueOf(whole);
        }
        long roundedInt = Math.round(lvl);
        if (Math.abs(lvl - roundedInt) < 0.01) {
            return String.valueOf(roundedInt);
        }
        return String.format(Locale.US, "%.2f", lvl).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static final ConcurrentHashMap<String, CachedLongEntry> CATA_RUNS_CACHE = new ConcurrentHashMap<>();
    private static final long CATA_RUNS_CACHE_TTL_MS = 5L * 60L * 1000L;

    private record CachedLongEntry(long value, long cachedAtMs) {}

    private static long sumFloorCompletions(JsonObject tc) {
        if (tc == null) return 0L;
        long sum = 0L;
        for (Map.Entry<String, JsonElement> e : tc.entrySet()) {
            String k = e.getKey();
            if (k != null && k.matches("^[0-9]+$") && e.getValue() != null && !e.getValue().isJsonNull()) {
                try {
                    sum += Math.round(e.getValue().getAsDouble());
                } catch (Exception ignored) {}
            }
        }
        return sum;
    }

    private static long extractTotalRunsFromElite(JsonObject dun) {
        if (dun == null || !dun.has("dungeon_types") || !dun.get("dungeon_types").isJsonObject()) return 0L;
        JsonObject dt = dun.getAsJsonObject("dungeon_types");
        long total = 0L;
        if (dt.has("catacombs") && dt.get("catacombs").isJsonObject()) {
            JsonObject c = dt.getAsJsonObject("catacombs");
            if (c.has("tier_completions") && c.get("tier_completions").isJsonObject()) {
                total += sumFloorCompletions(c.getAsJsonObject("tier_completions"));
            }
        }
        if (dt.has("master_catacombs") && dt.get("master_catacombs").isJsonObject()) {
            JsonObject m = dt.getAsJsonObject("master_catacombs");
            if (m.has("tier_completions") && m.get("tier_completions").isJsonObject()) {
                total += sumFloorCompletions(m.getAsJsonObject("tier_completions"));
            }
        }
        return total;
    }

    private static String formatSecretsWithRatio(long secrets, long totalRuns, double explicitSpr) {
        String base = String.format(Locale.US, "%,d", secrets);
        if (explicitSpr > 0.0) {
            return base + String.format(Locale.US, " (%.1f/run)", explicitSpr);
        }
        if (totalRuns > 0L) {
            double spr = (double) secrets / (double) totalRuns;
            return base + String.format(Locale.US, " (%.1f/run)", spr);
        }
        return base;
    }

    private static void handleCataCommand(Minecraft client, String target, String channelPrefix,
            BotCoordinator.PendingTask task, String cmdKey) {
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        String cleanTarget = target != null ? target.trim() : "";
        if (cleanTarget.isEmpty())
            return;

        String cacheKey = cleanTarget.toLowerCase(Locale.ROOT);
        // Check live session/tab class override if player is in our current party/dungeon
        String liveCls = getLiveSessionClass(cleanTarget);

        // Kick off EliteSkyblock in parallel so totalRuns (for secrets/run) is fetched without blocking dungeons.js
        CachedLongEntry cachedRuns = CATA_RUNS_CACHE.get(cacheKey);
        long knownRuns = (cachedRuns != null && (System.currentTimeMillis() - cachedRuns.cachedAtMs()) < CATA_RUNS_CACHE_TTL_MS)
                ? cachedRuns.value()
                : 0L;

        CompletableFuture<JsonObject> eliteFuture = CompletableFuture.supplyAsync(() -> {
            try {
                String uuid = resolveUuidFast(cleanTarget);
                if (uuid == null || uuid.isEmpty()) {
                    uuid = resolveUuid(cleanTarget);
                }
                String cleanUuid = uuid == null ? "" : uuid.replace("-", "").toLowerCase(Locale.ROOT);
                if (cleanUuid.matches("^[0-9a-f]{32}$")) {
                    JsonObject profile = fetchEliteSkyblockProfileDirect(cleanUuid, 9_500);
                    if (profile != null && profile.has("unparsed") && profile.get("unparsed").isJsonObject()) {
                        JsonObject unp = profile.getAsJsonObject("unparsed");
                        if (unp.has("dungeons") && unp.get("dungeons").isJsonObject()) {
                            long runs = extractTotalRunsFromElite(unp.getAsJsonObject("dungeons"));
                            if (runs > 0L) {
                                CATA_RUNS_CACHE.put(cacheKey, new CachedLongEntry(runs, System.currentTimeMillis()));
                            }
                        }
                    }
                    return profile;
                }
            } catch (Exception ignored) {}
            return null;
        }, CLASS_LOOKUP_POOL);

        // Public offline build: external dungeons HTTP endpoint stripped

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }

        // Priority 2: Fallback to EliteSkyblock /profile/<uuid>/selected
        try {
            JsonObject eliteRoot = eliteFuture.get(10_000, TimeUnit.MILLISECONDS);
            if (eliteRoot != null && eliteRoot.has("unparsed") && eliteRoot.get("unparsed").isJsonObject()) {
                JsonObject unp = eliteRoot.getAsJsonObject("unparsed");
                if (unp.has("dungeons") && unp.get("dungeons").isJsonObject()) {
                    JsonObject dun = unp.getAsJsonObject("dungeons");
                    double cataXp = 0.0;
                    long f7 = 0L;
                    long m7 = 0L;
                    long totalRuns = extractTotalRunsFromElite(dun);
                    long secrets = (dun.has("secrets") && !dun.get("secrets").isJsonNull())
                            ? dun.get("secrets").getAsLong()
                            : 0L;
                    if (dun.has("dungeon_types") && dun.get("dungeon_types").isJsonObject()) {
                        JsonObject dt = dun.getAsJsonObject("dungeon_types");
                        if (dt.has("catacombs") && dt.get("catacombs").isJsonObject()) {
                            JsonObject cataObj = dt.getAsJsonObject("catacombs");
                            if (cataObj.has("experience") && !cataObj.get("experience").isJsonNull()) {
                                cataXp = cataObj.get("experience").getAsDouble();
                            }
                            if (cataObj.has("tier_completions") && cataObj.get("tier_completions").isJsonObject()) {
                                JsonObject tc = cataObj.getAsJsonObject("tier_completions");
                                if (tc.has("7") && !tc.get("7").isJsonNull()) {
                                    f7 = Math.round(tc.get("7").getAsDouble());
                                }
                            }
                        }
                        if (dt.has("master_catacombs") && dt.get("master_catacombs").isJsonObject()) {
                            JsonObject mObj = dt.getAsJsonObject("master_catacombs");
                            if (mObj.has("tier_completions") && mObj.get("tier_completions").isJsonObject()) {
                                JsonObject tc = mObj.getAsJsonObject("tier_completions");
                                if (tc.has("7") && !tc.get("7").isJsonNull()) {
                                    m7 = Math.round(tc.get("7").getAsDouble());
                                }
                            }
                        }
                    }
                    String rawCls = (liveCls != null && !liveCls.isEmpty())
                            ? liveCls
                            : extractDungeonClassFromElite(eliteRoot);
                    String clsAbbr = getClassAbbreviation(rawCls);
                    double cataLvl = calculateCataLevelFromXp(cataXp);
                    String response = cleanTarget + " --> Cata " + formatCataLevel(cataLvl)
                            + " [" + clsAbbr + "] | Secrets: " + formatSecretsWithRatio(secrets, totalRuns, -1.0)
                            + " | F7: " + String.format(Locale.US, "%,d", f7)
                            + " | M7: " + String.format(Locale.US, "%,d", m7);
                    BotCoordinator.sendIfUnclaimed(client, task, cmdKey, channelPrefix + appendAd(response));
                    return;
                }
            }
        } catch (Exception ignored) {
        }

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(
                        Component.literal("§c[LiveVA] Catacombs lookup failed for " + cleanTarget + "!"));
            }
        });
    }

    private static String resolveFloorWord(char digit) {
        return switch (digit) {
            case '1' -> "one";
            case '2' -> "two";
            case '3' -> "three";
            case '4' -> "four";
            case '5' -> "five";
            case '6' -> "six";
            default -> "seven";
        };
    }

    private static String formatDungeonMs(long ms) {
        if (ms <= 0L) return null;
        long totalSec = ms / 1000L;
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        return String.format(Locale.US, "%d:%02d", mins, secs);
    }

    private static long readFloorFastestSPlus(JsonObject dungeonTypeObj, String floorKey) {
        if (dungeonTypeObj == null || !dungeonTypeObj.has("fastest_time_s_plus")
                || !dungeonTypeObj.get("fastest_time_s_plus").isJsonObject()) {
            return 0L;
        }
        JsonObject ft = dungeonTypeObj.getAsJsonObject("fastest_time_s_plus");
        if (ft.has(floorKey) && !ft.get(floorKey).isJsonNull()) {
            try {
                return Math.round(ft.get(floorKey).getAsDouble());
            } catch (Exception ignored) {}
        }
        return 0L;
    }

    private static void handlePbCommand(Minecraft client, String target, String channelPrefix,
            BotCoordinator.PendingTask task, String cmdKey) {
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        String cleanTarget = target != null ? target.trim() : "";
        if (cleanTarget.isEmpty()) return;

        try {
            String uuid = resolveUuidFast(cleanTarget);
            if (uuid == null || uuid.isEmpty()) uuid = resolveUuid(cleanTarget);
            String cleanUuid = uuid == null ? "" : uuid.replace("-", "").toLowerCase(Locale.ROOT);
            if (cleanUuid.matches("^[0-9a-f]{32}$")) {
                JsonObject eliteRoot = fetchEliteSkyblockProfileDirect(cleanUuid, 10_000);
                if (eliteRoot != null && eliteRoot.has("unparsed") && eliteRoot.get("unparsed").isJsonObject()) {
                    JsonObject unp = eliteRoot.getAsJsonObject("unparsed");
                    if (unp.has("dungeons") && unp.get("dungeons").isJsonObject()) {
                        JsonObject dun = unp.getAsJsonObject("dungeons");
                        if (dun.has("dungeon_types") && dun.get("dungeon_types").isJsonObject()) {
                            JsonObject dt = dun.getAsJsonObject("dungeon_types");
                            JsonObject cataObj = dt.has("catacombs") && dt.get("catacombs").isJsonObject()
                                    ? dt.getAsJsonObject("catacombs") : null;
                            JsonObject mObj = dt.has("master_catacombs") && dt.get("master_catacombs").isJsonObject()
                                    ? dt.getAsJsonObject("master_catacombs") : null;

                            String m7 = formatDungeonMs(readFloorFastestSPlus(mObj, "7"));
                            String f7 = formatDungeonMs(readFloorFastestSPlus(cataObj, "7"));
                            String m6 = formatDungeonMs(readFloorFastestSPlus(mObj, "6"));
                            String m5 = formatDungeonMs(readFloorFastestSPlus(mObj, "5"));
                            String f6 = formatDungeonMs(readFloorFastestSPlus(cataObj, "6"));

                            List<String> parts = new ArrayList<>();
                            if (m7 != null) parts.add("M7 " + m7);
                            if (f7 != null) parts.add("F7 " + f7);
                            if (m6 != null) parts.add("M6 " + m6);
                            if (m5 != null && parts.size() < 4) parts.add("M5 " + m5);
                            if (f6 != null && parts.size() < 3) parts.add("F6 " + f6);

                            String pbSummary = parts.isEmpty() ? "No S+ PBs recorded" : String.join(" | ", parts);
                            String response = cleanTarget + " --> S+ PB: " + pbSummary;
                            BotCoordinator.sendIfUnclaimed(client, task, cmdKey, channelPrefix + appendAd(response));
                            return;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(Component.literal("§c[LiveVA] S+ PB lookup failed for " + cleanTarget + "!"));
            }
        });
    }

    private static void sendSmartPfJoinCard(Minecraft client, String playerIgn, String pfClass, String pfClassLvl) {
        try {
            String uuid = resolveUuidFast(playerIgn);
            if (uuid == null || uuid.isEmpty()) uuid = resolveUuid(playerIgn);
            String cleanUuid = uuid == null ? "" : uuid.replace("-", "").toLowerCase(Locale.ROOT);
            if (!cleanUuid.matches("^[0-9a-f]{32}$")) return;

            JsonObject eliteRoot = fetchEliteSkyblockProfileDirect(cleanUuid, 9_500);
            if (eliteRoot == null || !eliteRoot.has("unparsed") || !eliteRoot.get("unparsed").isJsonObject()) return;
            JsonObject unp = eliteRoot.getAsJsonObject("unparsed");

            double cataLvl = 0.0;
            long secrets = 0L;
            long totalRuns = 0L;
            String m7Pb = null;
            String f7Pb = null;
            if (unp.has("dungeons") && unp.get("dungeons").isJsonObject()) {
                JsonObject dun = unp.getAsJsonObject("dungeons");
                if (dun.has("secrets") && !dun.get("secrets").isJsonNull()) {
                    secrets = dun.get("secrets").getAsLong();
                }
                totalRuns = extractTotalRunsFromElite(dun);
                if (dun.has("dungeon_types") && dun.get("dungeon_types").isJsonObject()) {
                    JsonObject dt = dun.getAsJsonObject("dungeon_types");
                    if (dt.has("catacombs") && dt.get("catacombs").isJsonObject()) {
                        JsonObject cataObj = dt.getAsJsonObject("catacombs");
                        if (cataObj.has("experience") && !cataObj.get("experience").isJsonNull()) {
                            cataLvl = calculateCataLevelFromXp(cataObj.get("experience").getAsDouble());
                        }
                        f7Pb = formatDungeonMs(readFloorFastestSPlus(cataObj, "7"));
                    }
                    if (dt.has("master_catacombs") && dt.get("master_catacombs").isJsonObject()) {
                        m7Pb = formatDungeonMs(readFloorFastestSPlus(dt.getAsJsonObject("master_catacombs"), "7"));
                    }
                }
            }

            int mp = 0;
            if (unp.has("accessory_bag_storage") && unp.get("accessory_bag_storage").isJsonObject()) {
                JsonObject acc = unp.getAsJsonObject("accessory_bag_storage");
                if (acc.has("highest_magical_power") && !acc.get("highest_magical_power").isJsonNull()) {
                    mp = acc.get("highest_magical_power").getAsInt();
                }
            }

            String clsTag = (pfClass != null && !pfClass.isEmpty())
                    ? (" §b[" + getClassAbbreviation(pfClass) + (pfClassLvl.isEmpty() ? "" : " " + pfClassLvl) + "]")
                    : "";
            String sprStr = totalRuns > 0L
                    ? String.format(Locale.US, "%.1f/run", (double) secrets / (double) totalRuns)
                    : String.format(Locale.US, "%,d sec", secrets);
            String pbPart = m7Pb != null ? (" §8| §6M7 " + m7Pb) : (f7Pb != null ? (" §8| §6F7 " + f7Pb) : "");

            net.minecraft.network.chat.MutableComponent line = Component.literal(
                    "§8[§bPF§8] §f" + playerIgn + clsTag
                            + " §8| §eCata " + formatCataLevel(cataLvl)
                            + " §8| §a" + sprStr
                            + " §8| §d" + String.format(Locale.US, "%,d MP", mp)
                            + pbPart + "  ");

            Component pvBtn = Component.literal("§b§l[PV]")
                    .withStyle(s -> s
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/pv " + playerIgn))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(
                                    Component.literal("§bClick to open /pv " + playerIgn))));
            Component kickBtn = Component.literal(" §c§l[KICK]")
                    .withStyle(s -> s
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/p kick " + playerIgn))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(
                                    Component.literal("§cClick to run /p kick " + playerIgn))));
            Component msgBtn = Component.literal(" §e§l[MSG]")
                    .withStyle(s -> s
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/msg " + playerIgn + " "))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(
                                    Component.literal("§eClick to message " + playerIgn))));

            line.append(pvBtn).append(kickBtn).append(msgBtn);
            client.execute(() -> {
                if (client.player != null) {
                    client.player.sendSystemMessage(line);
                }
            });
        } catch (Throwable ignored) {}
    }

    private static void handleNwCommand(Minecraft client, String target, String channelPrefix,
            BotCoordinator.PendingTask task, String cmdKey) {
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        String cleanTarget = target != null ? target.trim() : "";
        if (cleanTarget.isEmpty())
            return;

        try {
            String uuid = resolveUuidFast(cleanTarget);
            if (uuid == null || uuid.isEmpty()) {
                uuid = resolveUuid(cleanTarget);
            }
            String cleanUuid = uuid == null ? "" : uuid.replace("-", "").toLowerCase(Locale.ROOT);
            if (cleanUuid.matches("^[0-9a-f]{32}$")) {
                JsonObject eliteRoot = fetchEliteSkyblockProfileDirect(cleanUuid, 12_000);
                if (eliteRoot != null) {
                    saveProfileToCacheFile(cleanTarget.toLowerCase(Locale.ROOT), cleanUuid, eliteRoot);
                    if (eliteRoot.has("networth") && eliteRoot.get("networth").isJsonObject()) {
                        JsonObject nwObj = eliteRoot.getAsJsonObject("networth");
                        double normal = (nwObj.has("normal") && !nwObj.get("normal").isJsonNull())
                                ? nwObj.get("normal").getAsDouble()
                                : 0.0;
                        double liquid = (nwObj.has("liquid") && !nwObj.get("liquid").isJsonNull())
                                ? nwObj.get("liquid").getAsDouble()
                                : 0.0;
                        boolean noInv = nwObj.has("noInventory") && !nwObj.get("noInventory").isJsonNull()
                                && nwObj.get("noInventory").getAsBoolean();
                        if (normal > 0.0 || liquid > 0.0 || eliteRoot.has("purse")) {
                            String response = cleanTarget + " --> Networth: " + formatCoins(normal)
                                    + " (Unsoulbound: " + formatCoins(liquid) + ")"
                                    + (noInv ? " [Inv API Off]" : "");
                            BotCoordinator.sendIfUnclaimed(client, task, cmdKey, channelPrefix + appendAd(response));
                            return;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(
                        Component.literal("§c[LiveVA] Networth fetch failed for " + cleanTarget + "!"));
            }
        });
    }

    private static final Map<String, String[]> PRICE_ALIASES=new HashMap<String,String[]>(){{put("handle",new String[]{"Necron's Handle","NECRON_HANDLE"});put("necron handle",new String[]{"Necron's Handle","NECRON_HANDLE"});put("necrons handle",new String[]{"Necron's Handle","NECRON_HANDLE"});put("hype",new String[]{"Hyperion","HYPERION"});put("hyp",new String[]{"Hyperion","HYPERION"});put("hyperion",new String[]{"Hyperion","HYPERION"});put("valk",new String[]{"Valkyrie","VALKYRIE"});put("valkyrie",new String[]{"Valkyrie","VALKYRIE"});put("astraea",new String[]{"Astraea","ASTRAEA"});put("scylla",new String[]{"Scylla","SCYLLA"});put("term",new String[]{"Terminator","TERMINATOR"});put("terminator",new String[]{"Terminator","TERMINATOR"});put("juju",new String[]{"Juju Shortbow","JUJU_SHORTBOW"});put("gs",new String[]{"Giant's Sword","GIANTS_SWORD"});put("giant sword",new String[]{"Giant's Sword","GIANTS_SWORD"});put("giants sword",new String[]{"Giant's Sword","GIANTS_SWORD"});put("claymore",new String[]{"Dark Claymore","DARK_CLAYMORE"});put("recomb",new String[]{"Recombobulator 3000","RECOMBOBULATOR_3000"});put("recom",new String[]{"Recombobulator 3000","RECOMBOBULATOR_3000"});put("kismet",new String[]{"Kismet Feather","KISMET_FEATHER"});put("core",new String[]{"Judgement Core","JUDGEMENT_CORE"});put("jcore",new String[]{"Judgement Core","JUDGEMENT_CORE"});put("judgement",new String[]{"Judgement Core","JUDGEMENT_CORE"});put("heart",new String[]{"Warden Heart","WARDEN_HEART"});put("warden",new String[]{"Warden Heart","WARDEN_HEART"});put("overflux",new String[]{"Overflux Capacitor","OVERFLUX_CAPACITOR"});put("capacitor",new String[]{"Overflux Capacitor","OVERFLUX_CAPACITOR"});put("implosion",new String[]{"Implosion","IMPLOSION_SCROLL"});put("wither shield",new String[]{"Wither Shield","WITHER_SHIELD_SCROLL"});put("shadow warp",new String[]{"Shadow Warp","SHADOW_WARP_SCROLL"});put("edrag",new String[]{"Legendary Ender Dragon","ENDER_DRAGON;4"});put("leg edrag",new String[]{"Legendary Ender Dragon","ENDER_DRAGON;4"});put("epic edrag",new String[]{"Epic Ender Dragon","ENDER_DRAGON;3"});put("gdrag",new String[]{"Legendary Golden Dragon","GOLDEN_DRAGON;4"});put("leg gdrag",new String[]{"Legendary Golden Dragon","GOLDEN_DRAGON;4"});put("cookie",new String[]{"Booster Cookie","BOOSTER_COOKIE"});put("booster cookie",new String[]{"Booster Cookie","BOOSTER_COOKIE"});put("stock",new String[]{"Stock of Stonks","STOCK_OF_STONKS"});put("stonks",new String[]{"Stock of Stonks","STOCK_OF_STONKS"});put("stock of stonks",new String[]{"Stock of Stonks","STOCK_OF_STONKS"});put("chim",new String[]{"Chimera I","ENCHANTMENT_ULTIMATE_CHIMERA_1"});put("chimera",new String[]{"Chimera I","ENCHANTMENT_ULTIMATE_CHIMERA_1"});put("chim 1",new String[]{"Chimera I","ENCHANTMENT_ULTIMATE_CHIMERA_1"});put("chim 5",new String[]{"Chimera V","ENCHANTMENT_ULTIMATE_CHIMERA_5"});put("duplex",new String[]{"Duplex I","ENCHANTMENT_ULTIMATE_REITERATE_1"});put("duplex 1",new String[]{"Duplex I","ENCHANTMENT_ULTIMATE_REITERATE_1"});put("duplex 5",new String[]{"Duplex V","ENCHANTMENT_ULTIMATE_REITERATE_5"});put("5th star",new String[]{"Fifth Master Star","FIFTH_MASTER_STAR"});put("4th star",new String[]{"Fourth Master Star","FOURTH_MASTER_STAR"});put("3rd star",new String[]{"Third Master Star","THIRD_MASTER_STAR"});put("2nd star",new String[]{"Second Master Star","SECOND_MASTER_STAR"});put("1st star",new String[]{"First Master Star","FIRST_MASTER_STAR"});put("eye",new String[]{"Summoning Eye","SUMMONING_EYE"});}};

    private static class ParsedPriceInput {
        final int quantity;
        final String itemQuery;

        ParsedPriceInput(int quantity, String itemQuery) {
            this.quantity = quantity;
            this.itemQuery = itemQuery;
        }
    }

    private static ParsedPriceInput parsePriceQuantity(String rawQuery) {
        String q = rawQuery == null ? "" : rawQuery.trim();
        int qty = 1;
        Matcher leadM = Pattern.compile("^(\\d{1,6})x?\\s+([a-zA-Z].+)$", Pattern.CASE_INSENSITIVE).matcher(q);
        if (leadM.matches()) {
            try {
                qty = Math.max(1, Math.min(100_000, Integer.parseInt(leadM.group(1))));
                q = leadM.group(2).trim();
            } catch (Exception ignored) {
                qty = 1;
            }
        } else {
            Matcher trailM = Pattern.compile("^(.+?)\\s+x(\\d{1,6})$", Pattern.CASE_INSENSITIVE).matcher(q);
            if (trailM.matches()) {
                try {
                    qty = Math.max(1, Math.min(100_000, Integer.parseInt(trailM.group(2))));
                    q = trailM.group(1).trim();
                } catch (Exception ignored) {
                    qty = 1;
                }
            }
        }
        return new ParsedPriceInput(qty, q);
    }

    /**
     * 0ms local canonical label preview used to build a deterministic
     * BotCoordinator cmdKey
     * matching the outgoing "<qty>x <DisplayName> --> Price: ..." reply!
     */
    private static String previewCanonicalPriceLabel(String rawQuery) {
        ParsedPriceInput parsed = parsePriceQuantity(rawQuery);
        String qLower = parsed.itemQuery.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        String[] alias = PRICE_ALIASES.get(qLower);
        String label = alias != null ? alias[0] : livePriceDisplayNames.getOrDefault(qLower, parsed.itemQuery);
        return parsed.quantity > 1 ? (parsed.quantity + "x " + label) : label;
    }

    private static String humanizeItemId(String rawKey) {
        if (rawKey == null || rawKey.isEmpty())
            return "";
        String known = livePriceDisplayNames.get(rawKey.toLowerCase(Locale.ROOT));
        if (known != null && !known.isEmpty())
            return known;
        if (rawKey.contains(";")) {
            String[] sp = rawKey.split(";", 2);
            String base = humanizeWords(sp[0]);
            if (sp[0].endsWith("_RUNE")) {
                return base + " " + toRomanNumeral(sp[1]);
            }
            if ("4".equals(sp[1]))
                return "Legendary " + base;
            if ("3".equals(sp[1]))
                return "Epic " + base;
            if ("2".equals(sp[1]))
                return "Rare " + base;
            if ("1".equals(sp[1]))
                return "Uncommon " + base;
            if ("0".equals(sp[1]))
                return "Common " + base;
            return base + " (" + sp[1] + ")";
        }
        if (rawKey.startsWith("ENCHANTMENT_")) {
            String rest = rawKey.substring("ENCHANTMENT_".length());
            if (rest.startsWith("ULTIMATE_")) {
                rest = rest.substring("ULTIMATE_".length());
            }
            int lastUs = rest.lastIndexOf('_');
            if (lastUs > 0) {
                String enchBase = rest.substring(0, lastUs);
                if ("REITERATE".equals(enchBase))
                    enchBase = "DUPLEX";
                String tierPart = rest.substring(lastUs + 1);
                return humanizeWords(enchBase) + " " + toRomanNumeral(tierPart);
            }
        }
        if (rawKey.startsWith("DYE_")) {
            return humanizeWords(rawKey.substring(4)) + " Dye";
        }
        if (rawKey.equals(rawKey.toUpperCase(Locale.ROOT)) && rawKey.contains("_")) {
            return humanizeWords(rawKey);
        }
        return rawKey;
    }

    private static String toRomanNumeral(String numStr) {
        try {
            int n = Integer.parseInt(numStr.trim());
            String[] romans = { "", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X" };
            if (n >= 1 && n <= 10)
                return romans[n];
        } catch (Exception ignored) {
        }
        return numStr;
    }

    private static String humanizeWords(String snake) {
        String[] parts = snake.toLowerCase(Locale.ROOT).split("_+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty())
                continue;
            if (sb.length() > 0)
                sb.append(' ');
            if ("of".equals(p) || "the".equals(p) || "in".equals(p)) {
                sb.append(p);
            } else {
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
        }
        return sb.toString();
    }

    private static class PriceMatch {
        final String displayName;
        final long unitPrice;

        PriceMatch(String displayName, long unitPrice) {
            this.displayName = displayName;
            this.unitPrice = unitPrice;
        }
    }

    private static PriceMatch resolveItemPriceQuery(String itemQuery) {
        if (itemQuery == null || itemQuery.trim().isEmpty())
            return null;
        String clean = itemQuery.trim().replaceAll("\\s+", " ");
        String lower = clean.toLowerCase(Locale.ROOT);

        // 1. Direct shorthand alias lookup
        String[] alias = PRICE_ALIASES.get(lower);
        if (alias != null) {
            long p = lookupPriceKey(alias[1]);
            if (p <= 0)
                p = lookupPriceKey(alias[0]);
            if (p <= 0)
                p = resolveChatDropMarketPrice(alias[0], "", null);
            if (p > 0)
                return new PriceMatch(alias[0], p);
        }

        // 2. Explicit Pet rarity query: "leg ghoul", "legendary ender dragon", "epic
        // tiger"
        Matcher petM = Pattern.compile("^(leg|legendary|epic|rare|uncommon|common)\\s+(.+)$", Pattern.CASE_INSENSITIVE)
                .matcher(clean);
        if (petM.matches()) {
            String rar = petM.group(1).toLowerCase(Locale.ROOT);
            String petRaw = petM.group(2).trim();
            if ("edrag".equalsIgnoreCase(petRaw))
                petRaw = "Ender Dragon";
            else if ("gdrag".equalsIgnoreCase(petRaw))
                petRaw = "Golden Dragon";
            int tier = 4;
            String rarTitle = "Legendary";
            if (rar.startsWith("epic")) {
                tier = 3;
                rarTitle = "Epic";
            } else if (rar.startsWith("rare")) {
                tier = 2;
                rarTitle = "Rare";
            } else if (rar.startsWith("uncommon")) {
                tier = 1;
                rarTitle = "Uncommon";
            } else if (rar.startsWith("common")) {
                tier = 0;
                rarTitle = "Common";
            }
            String petId = petRaw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
            long pp = lookupPriceKey(petId + ";" + tier);
            if (pp <= 0 && tier == 4)
                pp = lookupPriceKey("LVL_1_LEGENDARY_" + petId);
            if (pp <= 0 && tier == 3)
                pp = lookupPriceKey("LVL_1_EPIC_" + petId);
            if (pp > 0) {
                return new PriceMatch(rarTitle + " " + humanizeWords(petId), pp);
            }
        }

        // 3. Exact display name / ID / Enchant / Rune / Dye match
        long exactDirect = lookupPriceKey(clean);
        if (exactDirect > 0) {
            return new PriceMatch(humanizeItemId(clean), exactDirect);
        }
        long structuredPrice = resolveChatDropMarketPrice(clean, "", null);
        if (structuredPrice > 0) {
            String pretty = livePriceDisplayNames.get(lower);
            if (pretty == null) {
                Matcher enchM = Pattern.compile("^(.+?)\\s+(\\d+|[IVX]+)$", Pattern.CASE_INSENSITIVE).matcher(clean);
                if (enchM.matches()) {
                    pretty = humanizeWords(enchM.group(1).replaceAll("\\s+", "_")) + " "
                            + toRomanNumeral(enchM.group(2).toUpperCase(Locale.ROOT));
                } else {
                    pretty = humanizeWords(clean.replaceAll("\\s+", "_"));
                }
            }
            return new PriceMatch(pretty, structuredPrice);
        }

        // 4. Tokenized fuzzy search across display names & livePrices keys
        String[] tokens = lower.replace("'", "").split("[^a-z0-9]+");
        List<String> validTokens = new ArrayList<>();
        for (String t : tokens) {
            if (!t.isEmpty())
                validTokens.add(t);
        }
        if (validTokens.isEmpty())
            return null;

        String bestDisplay = null;
        long bestPrice = 0L;
        int bestScore = Integer.MAX_VALUE;

        // Pass A: Search human display names first (SKYBLOCK_ITEMS + Elite Bazaar +
        // API_ITEM_IDS)
        for (Map.Entry<String, String> entry : livePriceDisplayNames.entrySet()) {
            String candidateDisp = entry.getValue();
            String candNorm = candidateDisp.toLowerCase(Locale.ROOT).replace("'", "");
            boolean allMatch = true;
            for (String tok : validTokens) {
                if (!candNorm.contains(tok)) {
                    allMatch = false;
                    break;
                }
            }
            if (!allMatch)
                continue;
            long price = lookupPriceKey(candidateDisp);
            if (price <= 0)
                price = lookupPriceKey(entry.getKey());
            if (price <= 0)
                price = resolveChatDropMarketPrice(candidateDisp, "", null);
            if (price <= 0)
                continue;

            int score = candNorm.length() * 10;
            if (candNorm.startsWith(validTokens.get(0)))
                score -= 25;
            if (candNorm.equals(String.join(" ", validTokens)))
                score -= 100;
            if (score < bestScore) {
                bestScore = score;
                bestDisplay = candidateDisp;
                bestPrice = price;
            }
        }
        if (bestDisplay != null && bestPrice > 0) {
            return new PriceMatch(bestDisplay, bestPrice);
        }

        // Pass B: Search raw livePrices keys (NEU Auction IDs & Bazaar IDs)
        for (Map.Entry<String, Long> entry : livePrices.entrySet()) {
            long price = entry.getValue() != null ? entry.getValue() : 0L;
            if (price <= 0)
                continue;
            String rawKey = entry.getKey();
            String candNorm = rawKey.toLowerCase(Locale.ROOT).replace("'", "").replace('_', ' ');
            boolean allMatch = true;
            for (String tok : validTokens) {
                if (!candNorm.contains(tok)) {
                    allMatch = false;
                    break;
                }
            }
            if (!allMatch)
                continue;
            int score = candNorm.length() * 10;
            if (rawKey.contains(";"))
                score += 40; // Prefer base items over pet tiers unless explicitly requested
            if (candNorm.startsWith(validTokens.get(0)))
                score -= 25;
            if (score < bestScore) {
                bestScore = score;
                bestDisplay = humanizeItemId(rawKey);
                bestPrice = price;
            }
        }
        if (bestDisplay != null && bestPrice > 0) {
            return new PriceMatch(bestDisplay, bestPrice);
        }
        return null;
    }

    private static void handlePriceCommand(Minecraft client, String rawQuery, String channelPrefix,
            BotCoordinator.PendingTask task, String cmdKey) {
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        // Guarantee livePrices is populated even right after game launch!
        if (livePrices.isEmpty()) {
            fetchPricesFromApis();
        } else {
            ensureLivePrices();
        }

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }

        ParsedPriceInput parsed = parsePriceQuantity(rawQuery);
        PriceMatch match = resolveItemPriceQuery(parsed.itemQuery);
        if (match != null && match.unitPrice > 0) {
            String response;
            if (parsed.quantity > 1) {
                double total = (double) match.unitPrice * (double) parsed.quantity;
                response = parsed.quantity + "x " + match.displayName + " --> Price: "
                        + formatCoins(total) + " (" + formatCoins(match.unitPrice) + " each)";
            } else {
                response = match.displayName + " --> Price: " + formatCoinsDetail(match.unitPrice);
            }
            BotCoordinator.sendIfUnclaimed(client, task, cmdKey, channelPrefix + appendAd(response));
            return;
        }

        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(
                        Component.literal("§c[LiveVA] No market price found for: " + parsed.itemQuery));
            }
        });
    }

    private static String canonicalHelpTopic(String rawTopic) {
        if (rawTopic == null)
            return "all";
        String t = rawTopic.trim().toLowerCase(Locale.ROOT).replaceFirst("^[?!]+", "");
        if (t.isEmpty())
            return "all";
        if ("cata".equals(t) || "catacombs".equals(t))
            return "cata";
        if ("pb".equals(t))
            return "pb";
        if ("nw".equals(t) || "networth".equals(t))
            return "nw";
        if ("price".equals(t) || "lbin".equals(t) || "bz".equals(t) || "bazaar".equals(t))
            return "price";
        if ("purse".equals(t) || "coins".equals(t) || "paisa".equals(t) || "piasa".equals(t))
            return "purse";
        if ("bank".equals(t) || "bankc".equals(t) || "bankp".equals(t))
            return "bank";
        if ("power".equals(t) || "mp".equals(t))
            return "power";
        if ("rtca".equals(t) || "maxclass".equals(t) || "ca50".equals(t))
            return "rtca";
        if ("class".equals(t) || "classes".equals(t))
            return "class";
        if ("dt".equals(t) || "downtime".equals(t))
            return "dt";
        if ("math".equals(t) || "calc".equals(t))
            return "math";
        if ("p".equals(t) || "invite".equals(t))
            return "p";
        if ("who".equals(t))
            return "who";
        return "all";
    }

    private static void handleHelpCommand(Minecraft client, String topicKey, String channelPrefix,
            BotCoordinator.PendingTask task, String cmdKey) {
        if ((task != null && task.cancelled.get()) || (cmdKey != null && BotCoordinator.isRecentlyAnswered(cmdKey))) {
            return;
        }
        // Note: Never include ':' inside reply body so outgoing help text never
        // triggers any chat command regex!
        String response;
        if ("cata".equals(topicKey)) {
            response = "Help (!cata) --> !cata [player] - Shows Catacombs level, class, secrets/run & F7/M7 clears";
        } else if ("pb".equals(topicKey)) {
            response = "Help (!pb) --> !pb [player] - Shows fastest S+ Personal Best times (M7, F7, M6, M5)";
        } else if ("nw".equals(topicKey)) {
            response = "Help (!nw) --> !nw [player] - Shows Total & Unsoulbound Networth (Alias !networth)";
        } else if ("price".equals(topicKey)) {
            response = "Help (!price) --> !price <item> | !price 64x recomb | !price leg edrag (Aliases !lbin, !bz)";
        } else if ("purse".equals(topicKey)) {
            response = "Help (!purse) --> !purse [player] - Shows live Purse balance (Aliases !coins, !paisa)";
        } else if ("bank".equals(topicKey)) {
            response = "Help (!bank) --> !bank [player] | !bankc [player] (Co-op) | !bankp [player] (Personal)";
        } else if ("power".equals(topicKey)) {
            response = "Help (!power) --> !power [player] - Shows Power Stone, Tunings & Magical Power";
        } else if ("rtca".equals(topicKey)) {
            response = "Help (!rtca) --> !rtca [player] - M7 runs needed for Class Average 50";
        } else if ("class".equals(topicKey)) {
            response = "Help (!class) --> !class - Scans & shows current Party Dungeon Classes";
        } else if ("dt".equals(topicKey)) {
            response = "Help (!dt) --> !dt [reason] - Alerts party leader for Downtime at end of run";
        } else if ("math".equals(topicKey)) {
            response = "Help (!math) --> !math <expr> - Calculator (+ - * / ^ ! sqrt sin cos tan log pi)";
        } else if ("p".equals(topicKey)) {
            response = "Help (!p) --> !p - Sends an automatic party invite";
        } else if ("who".equals(topicKey)) {
            response = "Help (!who) --> !who - Replies with player identity";
        } else {
            response = "Cmds --> !cata !pb !nw !price !purse !bank !power !rtca !class !dt !math !p";
        }
        BotCoordinator.sendIfUnclaimed(client, task, cmdKey, channelPrefix + appendAd(response));
    }

    private static CurrencyResult fetchCurrencyData(Minecraft client, String target) {
        return fetchCurrencyData(client, target, null);
    }

    private static CurrencyResult fetchCurrencyData(Minecraft client, String target, String claimKey) {
        String cacheKey = target != null ? target.trim().toLowerCase(Locale.ROOT) : "";

        // 0ms local UUID check only
        String targetUuid = resolveUuidFast(target);

        // Public offline build: external currency HTTP endpoint stripped

        // Resolve full UUID only if Flask failed and we need direct EliteSkyblock
        // fallback
        if (targetUuid == null || targetUuid.isEmpty()) {
            targetUuid = resolveUuid(target);
        }

        // Priority 2: Fallback to direct client call to EliteSkyblock API (selected
        // profile — always live, 12s timeout for cold players)
        if (targetUuid != null && !targetUuid.isEmpty()) {
            String cleanTargetUuid = targetUuid.replace("-", "").toLowerCase();
            try {
                JsonObject eliteRoot = fetchEliteSkyblockProfileDirect(cleanTargetUuid, 12_000);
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

        // Priority 3 (Last): Emergency fallback to recent memory cache or local
        // skyblockapi/currency.json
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