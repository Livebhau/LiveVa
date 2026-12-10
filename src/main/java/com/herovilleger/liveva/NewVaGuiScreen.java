package com.herovilleger.liveva;

import com.herovilleger.liveva.api.LiveVaAddon;
import com.herovilleger.liveva.cosmetics.CosmeticData;
import com.herovilleger.liveva.cosmetics.CosmeticManager;
import com.herovilleger.liveva.cosmetics.TextReplacer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Modern unified Studio GUI (/va new) with floating profile header, gradient borders,
 * animated widgets, crisp hover bars, inline text inputs,
 * collapsible HSB color picker, live global search (Ctrl+F), and 3D Cosmetics studio.
 */
public class NewVaGuiScreen extends Screen {

    // ===================== THEME PALETTES =====================
    // { accentPrimary, accentSecondary, borderSubtle, panelBg, surfaceBg, surfaceHover, toggleOff }
    private static final int[][] PALETTES = {
            // 0: LiveVA Magenta
            { 0xFFD94FA8, 0xFFF298D4, 0xFF522A55, 0xE6110D19, 0xD0191326, 0xE8241B35, 0xFF2D223B },
            // 1: Neon Cyan
            { 0xFF63B0D9, 0xFF98D4F2, 0xFF2E4E68, 0xE60D121B, 0xD0131B29, 0xE81B273A, 0xFF223044 },
            // 2: Emerald
            { 0xFF4FD98A, 0xFF98F2C4, 0xFF2A5840, 0xE60D1812, 0xD013221A, 0xE81A2E23, 0xFF223B2D },
            // 3: Gold
            { 0xFFE5B84F, 0xFFF7DC94, 0xFF5D4B28, 0xE617130C, 0xD0211B11, 0xE82D2417, 0xFF3A2F1F },
            // 4: Soft Mauve
            { 0xFF865DD4, 0xFFCBA6F7, 0xFF45376B, 0xEA11111B, 0xD8181825, 0xEE1E1E2E, 0xFF313244 }
    };
    private static final String[] THEME_NAMES = { "Magenta", "Cyan", "Emerald", "Gold", "Mauve" };

    // Catppuccin Mocha text roles
    private static final int COL_TEXT = 0xFFCDD6F4;
    private static final int COL_SUBTEXT = 0xFFBAC2DE;
    private static final int COL_MUTED = 0xFF7F849C;
    private static final int COL_SUCCESS = 0xFFA6E3A1;
    private static final int COL_CARD_DARK = 0xB80E0E17;

    private int accent1, accent2, borderCol, panelBg, surfaceBg, surfaceHover, toggleOff;

    // ===================== NAVIGATION & LAYOUT =====================
    private static final List<String> CATEGORIES = List.of(
            "General", "Party & Text", "Dungeons", "Slayer & Brand", "Cosmetics", "Settings"
    );
    private String currentCategory = "General";

    private int winX, winY, winW, winH;
    private int sidebarW = 132;
    private int topBarH = 38;
    private int footerH = 24;
    private int previewW = 148;

    // Animations & Scroll
    private long openTimeMs;
    private long closeTimeMs;
    private boolean isClosing = false;
    private long lastFrameNs;
    private float catPillY = -1f;
    private float scrollTarget = 0f;
    private float scrollCurrent = 0f;
    private long lastScrollMs = 0L;

    // Hover & Tooltip
    private String hoveredTooltip = null;

    // Focus & Drag State
    private TextBoxState activeTextBox = null;
    private final TextBoxState searchBox = new TextBoxState("Search settings (Ctrl+F)...", 40, false, () -> "", v -> {});
    private SliderItem draggingSlider = null;
    private ColorPickerItem draggingPicker = null;
    private int dragPickerMode = 0; // 1 = SB square, 2 = Hue bar

    private boolean cosmeticsDirty = false;
    private boolean configDirty = false;

    private final List<GuiItem> items = new ArrayList<>();

    public NewVaGuiScreen() {
        super(Component.literal("LiveVA Studio"));
    }

    private void applyPalette() {
        int idx = Math.max(0, Math.min(PALETTES.length - 1, LiveModClient.guiTheme));
        int[] p = PALETTES[idx];
        accent1 = p[0];
        accent2 = p[1];
        borderCol = p[2];
        panelBg = p[3];
        surfaceBg = p[4];
        surfaceHover = p[5];
        toggleOff = p[6];
    }

    @Override
    protected void init() {
        this.openTimeMs = System.currentTimeMillis();
        this.lastFrameNs = System.nanoTime();
        this.isClosing = false;
        this.cosmeticsDirty = false;
        this.configDirty = false;
        applyPalette();
        computeLayout();
        this.clearWidgets();
        buildItems();
        catPillY = -1f;
    }

    private void computeLayout() {
        double mcScale = (this.minecraft != null && this.minecraft.getWindow() != null)
                ? this.minecraft.getWindow().getGuiScale() : 2.0;
        float comp = (float) (2.0 / Math.max(1.0, mcScale));
        float scale = clamp(LiveModClient.guiScale, 0.6f, 1.8f) * comp;

        this.winW = Math.max(360, Math.min((int) (585 * scale), this.width - 28));
        this.winH = Math.max(210, Math.min((int) (326 * scale), this.height - 62));
        this.sidebarW = Math.max(96, Math.min((int) (132 * scale), winW * 24 / 100));
        this.previewW = Math.max(118, Math.min((int) (148 * scale), winW * 27 / 100));
        this.winX = (this.width - this.winW) / 2;
        int topOffset = Math.min(44, Math.max(18, (this.height - this.winH) / 2));
        this.winY = Math.max(46, Math.min(this.height - this.winH - 12, (this.height - this.winH) / 2 + 16));
        if (this.winY < topOffset + 4) this.winY = (this.height - this.winH) / 2 + 14;
    }

    @Override
    public void onClose() {
        commitActiveTextBox();
        if (cosmeticsDirty) {
            cosmeticsDirty = false;
            CosmeticManager.saveAndSyncSelf();
        }
        if (configDirty) {
            configDirty = false;
            LiveModClient.saveConfig();
        }
        setFocusedTextBox(null);
        if (!isClosing) {
            isClosing = true;
            closeTimeMs = System.currentTimeMillis();
        }
    }

    // ===================== BUILD SETTINGS REGISTRY =====================

    private void buildItems() {
        items.clear();

        // --- GENERAL ---
        items.add(new HeaderItem("General", "CORE AUTOMATION"));
        items.add(new ToggleItem("General", "AFK Mode", "Auto-replies to mentions & DMs with your AFK message.",
                () -> LiveModClient.isAfk, v -> { LiveModClient.isAfk = v; markConfigDirty(); }));

        ToggleItem math = new ToggleItem("General", "Math Bot", "Automatically evaluates !math expressions in chat.",
                () -> LiveModClient.mathBot, v -> { LiveModClient.mathBot = v; markConfigDirty(); });
        math.addChild(new ToggleItem("General", "!math Public", "Allow Math Bot to answer in All/Public chat.",
                () -> LiveModClient.mathPublic, v -> { LiveModClient.mathPublic = v; markConfigDirty(); }));
        items.add(math);

        items.add(new ToggleItem("General", "!who Auto-Reply", "Responds to !who with your configured template.",
                () -> LiveModClient.whoCommand, v -> { LiveModClient.whoCommand = v; markConfigDirty(); }));

        ToggleItem power = new ToggleItem("General", "?power Command", "Looks up Magical Power, Stone & Tunings.",
                () -> LiveModClient.powerCommand, v -> { LiveModClient.powerCommand = v; markConfigDirty(); });
        power.addChild(new ToggleItem("General", "?power Guild", "Enable ?power in Guild chat.",
                () -> LiveModClient.powerGuild, v -> { LiveModClient.powerGuild = v; markConfigDirty(); }));
        power.addChild(new ToggleItem("General", "?power Party", "Enable ?power in Party chat.",
                () -> LiveModClient.powerParty, v -> { LiveModClient.powerParty = v; markConfigDirty(); }));
        power.addChild(new ToggleItem("General", "?power Public", "Enable ?power in Public lobby chat.",
                () -> LiveModClient.powerPublic, v -> { LiveModClient.powerPublic = v; markConfigDirty(); }));
        items.add(power);

        ToggleItem coins = new ToggleItem("General", "!coins Command", "Shows purse coin balance with anti-spam sync.",
                () -> LiveModClient.coinsCommand, v -> { LiveModClient.coinsCommand = v; markConfigDirty(); });
        coins.addChild(new ToggleItem("General", "!coins Guild", "Enable !coins in Guild chat.",
                () -> LiveModClient.coinsGuild, v -> { LiveModClient.coinsGuild = v; markConfigDirty(); }));
        coins.addChild(new ToggleItem("General", "!coins Party", "Enable !coins in Party chat.",
                () -> LiveModClient.coinsParty, v -> { LiveModClient.coinsParty = v; markConfigDirty(); }));
        coins.addChild(new ToggleItem("General", "!coins Public", "Enable !coins in Public lobby chat.",
                () -> LiveModClient.coinsPublic, v -> { LiveModClient.coinsPublic = v; markConfigDirty(); }));
        items.add(coins);

        ToggleItem bank = new ToggleItem("General", "!bank Command", "Shows Co-op & Personal bank balance.",
                () -> LiveModClient.bankCommand, v -> { LiveModClient.bankCommand = v; markConfigDirty(); });
        bank.addChild(new ToggleItem("General", "!bank Guild", "Enable !bank in Guild chat.",
                () -> LiveModClient.bankGuild, v -> { LiveModClient.bankGuild = v; markConfigDirty(); }));
        bank.addChild(new ToggleItem("General", "!bank Party", "Enable !bank in Party chat.",
                () -> LiveModClient.bankParty, v -> { LiveModClient.bankParty = v; markConfigDirty(); }));
        bank.addChild(new ToggleItem("General", "!bank Public", "Enable !bank in Public lobby chat.",
                () -> LiveModClient.bankPublic, v -> { LiveModClient.bankPublic = v; markConfigDirty(); }));
        items.add(bank);

        // --- PARTY & TEXT ---
        items.add(new HeaderItem("Party & Text", "PARTY MANAGEMENT"));
        items.add(new ToggleItem("Party & Text", "Auto-Accept Party", "Automatically accepts party invites from whitelisted players.",
                () -> LiveModClient.autoAccept, v -> { LiveModClient.autoAccept = v; markConfigDirty(); }));
        items.add(new ToggleItem("Party & Text", "Auto Welcome", "Sends your welcome message when players join the party.",
                () -> LiveModClient.autoWelcome, v -> { LiveModClient.autoWelcome = v; markConfigDirty(); }));
        items.add(new ToggleItem("Party & Text", "Guild !p Invites", "Allow Guild members to trigger !p invites.",
                () -> LiveModClient.guildP, v -> { LiveModClient.guildP = v; markConfigDirty(); }));
        items.add(new ToggleItem("Party & Text", "Private !p Invites", "Allow DMs (/msg) to trigger !p invites.",
                () -> LiveModClient.privateP, v -> { LiveModClient.privateP = v; markConfigDirty(); }));
        items.add(new ToggleItem("Party & Text", "Public !p Invites", "Allow Public chat to trigger !p invites.",
                () -> LiveModClient.publicP, v -> { LiveModClient.publicP = v; markConfigDirty(); }));

        items.add(new HeaderItem("Party & Text", "INLINE MESSAGE TEMPLATES"));
        items.add(new TextInputItem("Party & Text", "Welcome Template", "Template for party joins (supports {player}).",
                "Welcome {player}", 64, false,
                () -> LiveModClient.welcomeTemplate, v -> { LiveModClient.welcomeTemplate = v; markConfigDirty(); }));
        items.add(new TextInputItem("Party & Text", "Boom Template", "Template sent when someone dies in Dungeons ({player}).",
                "BOOM {player}", 64, false,
                () -> LiveModClient.boomTemplate, v -> { LiveModClient.boomTemplate = v; markConfigDirty(); }));
        items.add(new TextInputItem("Party & Text", "!who Template", "Reply template for !who ({player}).",
                "Main {player} hu!", 64, false,
                () -> LiveModClient.whoTemplate, v -> { LiveModClient.whoTemplate = v; markConfigDirty(); }));
        items.add(new TextInputItem("Party & Text", "AFK Reply Template", "Auto-reply message sent while AFK Mode is ON.",
                "afk hu", 64, false,
                () -> LiveModClient.afkTemplate, v -> { LiveModClient.afkTemplate = v; markConfigDirty(); }));

        // --- DUNGEONS ---
        items.add(new HeaderItem("Dungeons", "DUNGEON TOOLS"));
        items.add(new ToggleItem("Dungeons", "Boom Death Bot", "Sends your boom template when a teammate dies in Dungeons.",
                () -> LiveModClient.deathBot, v -> { LiveModClient.deathBot = v; markConfigDirty(); }));
        items.add(new ToggleItem("Dungeons", "!maxclass / !rtca", "Replies with dungeon class and M7 runs needed for CA50.",
                () -> LiveModClient.maxclassCommand, v -> { LiveModClient.maxclassCommand = v; markConfigDirty(); }));
        items.add(new ToggleItem("Dungeons", "Chest Profit/Loss (Local)", "Displays local SkyBlock chest profit calculation in chat.",
                () -> LiveModClient.showChestProfit, v -> { LiveModClient.showChestProfit = v; markConfigDirty(); }));

        items.add(new HeaderItem("Dungeons", "CHEST FLEX CHANNELS"));
        items.add(new ToggleItem("Dungeons", "Chest Flex (Public)", "Broadcasts dungeon chest pulls to Public chat.",
                () -> LiveModClient.chestAll, v -> { LiveModClient.chestAll = v; markConfigDirty(); }));
        items.add(new ToggleItem("Dungeons", "Chest Flex (Party)", "Broadcasts dungeon chest pulls to Party chat.",
                () -> LiveModClient.chestParty, v -> { LiveModClient.chestParty = v; markConfigDirty(); }));
        items.add(new ToggleItem("Dungeons", "Chest Flex (Guild)", "Broadcasts dungeon chest pulls to Guild chat.",
                () -> LiveModClient.chestGuild, v -> { LiveModClient.chestGuild = v; markConfigDirty(); }));

        // --- SLAYER & BRAND ---
        items.add(new HeaderItem("Slayer & Brand", "SLAYER & RNG FLEX"));
        items.add(new ToggleItem("Slayer & Brand", "Slayer Flex (Public)", "Flexes rare drops into Public chat.",
                () -> LiveModClient.chatAll, v -> { LiveModClient.chatAll = v; markConfigDirty(); }));
        items.add(new ToggleItem("Slayer & Brand", "Slayer Flex (Party)", "Flexes rare drops into Party chat.",
                () -> LiveModClient.chatParty, v -> { LiveModClient.chatParty = v; markConfigDirty(); }));
        items.add(new ToggleItem("Slayer & Brand", "Slayer Flex (Guild)", "Flexes rare drops into Guild chat.",
                () -> LiveModClient.chatGuild, v -> { LiveModClient.chatGuild = v; markConfigDirty(); }));

        items.add(new HeaderItem("Slayer & Brand", "BRANDING"));
        items.add(new ToggleItem("Slayer & Brand", "[LiveVA] Tag Prefix", "Prepends [LiveVA] to automated bot chat messages.",
                () -> LiveModClient.showAds, v -> { LiveModClient.showAds = v; markConfigDirty(); }));

        // --- COSMETICS STUDIO ---
        CosmeticData d = CosmeticManager.selfCosmetics;
        items.add(new HeaderItem("Cosmetics", "PLAYER MODEL & 3D LAYERS"));
        items.add(new SliderItem("Cosmetics", "Player Body Scale", "Smoothly scales your player model (0.3x to 2.2x).",
                0.3f, 2.2f, 0.05f, "x", false,
                () -> Math.abs(d.sizeY),
                val -> {
                    float sign = d.isFlipped() ? -1f : 1f;
                    d.sizeX = val;
                    d.sizeZ = val;
                    d.sizeY = val * sign;
                    markCosmeticDirty();
                }));
        items.add(new PresetChipsItem("Cosmetics", "Quick Scale & Flip", "One-click size presets or flip your player upside down.",
                new String[]{"0.5x", "1.0x", "1.5x", "2.0x", "Flip"},
                null,
                idx -> switch (idx) {
                    case 0 -> !d.isFlipped() && Math.abs(d.sizeY - 0.5f) < 0.04f;
                    case 1 -> !d.hasCustomSize();
                    case 2 -> !d.isFlipped() && Math.abs(d.sizeY - 1.5f) < 0.04f;
                    case 3 -> !d.isFlipped() && Math.abs(d.sizeY - 2.0f) < 0.04f;
                    default -> d.isFlipped();
                },
                idx -> {
                    switch (idx) {
                        case 0 -> { d.sizeX = 0.5f; d.sizeY = 0.5f; d.sizeZ = 0.5f; }
                        case 1 -> { d.sizeX = 1.0f; d.sizeY = 1.0f; d.sizeZ = 1.0f; }
                        case 2 -> { d.sizeX = 1.5f; d.sizeY = 1.5f; d.sizeZ = 1.5f; }
                        case 3 -> { d.sizeX = 2.0f; d.sizeY = 2.0f; d.sizeZ = 2.0f; }
                        case 4 -> d.sizeY = -d.sizeY;
                    }
                    markCosmeticDirty();
                }));
        items.add(new ColorPickerItem("Cosmetics", "3D Halo & Color", "Full RGB Saturation/Brightness/Hue picker for your animated 3D Halo.",
                () -> d.showHalo, v -> { d.showHalo = v; markCosmeticDirty(); },
                () -> d.haloColor, col -> { d.haloColor = col; d.showHalo = true; markCosmeticDirty(); }));
        items.add(new ToggleItem("Cosmetics", "Dragon Wings", "Renders animated Ender Dragon wings on your back.",
                () -> d.showWings, v -> { d.showWings = v; markCosmeticDirty(); }));
        items.add(new SliderItem("Cosmetics", "Dragon Wings Scale", "Adjusts the size of your Dragon Wings (0.4x to 2.0x).",
                0.4f, 2.0f, 0.05f, "x", false,
                () -> d.wingsScale,
                val -> { d.wingsScale = val; d.showWings = true; markCosmeticDirty(); }));

        items.add(new HeaderItem("Cosmetics", "NAME COLOR, TEXT & RANK"));
        items.add(new TextInputItem("Cosmetics", "Custom Text (& codes)", "Self-only alias (only YOU see it; others see your real IGN). Supports & codes.",
                "&b&lLive&6&lBhai", 48, true,
                () -> d.customName,
                val -> { d.customName = val; markCosmeticDirty(); }));
        items.add(new PresetChipsItem("Cosmetics", "Name Gradient Presets", "Colors your IGN (visible to all LiveVA users) & self alias.",
                CosmeticManager.NAME_COLOR_NAMES,
                CosmeticManager.NAME_COLOR_SWATCH,
                idx -> {
                    String base = TextReplacer.stripAnimPrefix(d.nameColor != null ? d.nameColor : "");
                    return idx == 0 ? base.isEmpty() : CosmeticManager.NAME_COLOR_VALUES[idx].equalsIgnoreCase(base);
                },
                idx -> {
                    d.nameColor = (idx == 0) ? ""
                            : TextReplacer.setAnimatedColor(CosmeticManager.NAME_COLOR_VALUES[idx], TextReplacer.isAnimatedColor(d.nameColor));
                    markCosmeticDirty();
                }));
        items.add(new ToggleItem("Cosmetics", "Animate Gradient", "Smoothly flows your name gradient (zero FPS lag).",
                () -> TextReplacer.isAnimatedColor(d.nameColor),
                v -> { d.nameColor = TextReplacer.setAnimatedColor(d.nameColor, v); markCosmeticDirty(); }));
        items.add(new TextInputItem("Cosmetics", "Custom Gradient / Hex", "Type #HEX, #HEX1:#HEX2, or anim:#00FFFF:#FFAA00:#00FFFF.",
                "anim:#00FFFF:#FFAA00:#00FFFF", 48, false,
                () -> d.nameColor,
                val -> { d.nameColor = val; markCosmeticDirty(); }));
        items.add(new PresetChipsItem("Cosmetics", "Text Style & Hypixel Rank", "Toggle Bold, Italic, hide your own rank globally, or hide all ranks locally.",
                new String[]{"Bold", "Italic", "No My Rank", "No All Ranks"},
                null,
                idx -> switch (idx) {
                    case 0 -> d.nameBold;
                    case 1 -> d.nameItalic;
                    case 2 -> d.hideRank;
                    default -> CosmeticManager.hideAllHypixelRanks;
                },
                idx -> {
                    if (idx == 0) { d.nameBold = !d.nameBold; markCosmeticDirty(); }
                    else if (idx == 1) { d.nameItalic = !d.nameItalic; markCosmeticDirty(); }
                    else if (idx == 2) { d.hideRank = !d.hideRank; markCosmeticDirty(); }
                    else {
                        CosmeticManager.hideAllHypixelRanks = !CosmeticManager.hideAllHypixelRanks;
                        markConfigDirty();
                        CosmeticManager.rebuildTextReplacer();
                    }
                }));
        items.add(new PresetChipsItem("Cosmetics", "NameTag & Tab Badge", "Quick badge prefixes shown before your name in Tab List & NameTag.",
                new String[]{"Off", "LiveVA", "VIP", "PRO", "Heart"},
                null,
                idx -> CosmeticManager.BADGE_PRESETS[idx].equals(d.badgeText),
                idx -> { d.badgeText = CosmeticManager.BADGE_PRESETS[idx]; markCosmeticDirty(); }));
        items.add(new TextInputItem("Cosmetics", "Custom Badge (& codes)", "Type any custom prefix badge with & colors (shown in Tab & NameTag).",
                "&d[King]", 24, true,
                () -> d.badgeText,
                val -> { d.badgeText = val; markCosmeticDirty(); }));

        items.add(new HeaderItem("Cosmetics", "VISIBILITY & SYNC"));
        items.add(new ActionButtonItem("Cosmetics", "Cloud Cosmetics Sync", "Uploads your cosmetics live to all LiveVA players.",
                "Upload & Sync", () -> {
                    cosmeticsDirty = false;
                    CosmeticManager.saveAndSyncSelf();
                }));
        items.add(new ActionButtonItem("Cosmetics", "Refresh Other Players", "Immediately downloads latest cosmetics from the server.",
                "Refresh", () -> CosmeticManager.fetchAllAsync(true)));
        items.add(new ActionButtonItem("Cosmetics", "Recent Cosmetics Logs", "Prints recent synced cosmetic changes into chat.",
                "View Logs", () -> CosmeticManager.fetchRecentChangesAsync(Minecraft.getInstance())));

        items.add(new ToggleItem("Cosmetics", "Enable All Cosmetics", "Master switch for rendering all LiveVA cosmetics.",
                () -> CosmeticManager.cosmeticsEnabled, v -> { CosmeticManager.cosmeticsEnabled = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));
        items.add(new ToggleItem("Cosmetics", "Show Player Sizes", "Render custom scales & flips on players.",
                () -> CosmeticManager.renderSizes, v -> { CosmeticManager.renderSizes = v; markConfigDirty(); }));
        items.add(new ToggleItem("Cosmetics", "Show 3D Halos", "Render 3D floating halos above players.",
                () -> CosmeticManager.renderHalos, v -> { CosmeticManager.renderHalos = v; markConfigDirty(); }));
        items.add(new ToggleItem("Cosmetics", "Show Dragon Wings", "Render Ender Dragon wings on players.",
                () -> CosmeticManager.renderWings, v -> { CosmeticManager.renderWings = v; markConfigDirty(); }));
        items.add(new ToggleItem("Cosmetics", "Show Custom Badges", "Render custom badges in Tab List & NameTags.",
                () -> CosmeticManager.renderBadges, v -> { CosmeticManager.renderBadges = v; markConfigDirty(); }));
        items.add(new ToggleItem("Cosmetics", "Show Name Colors & Text", "Render gradient/colored & custom IGNs across Chat/Tab/NameTags.",
                () -> CosmeticManager.renderCustomNames, v -> { CosmeticManager.renderCustomNames = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));
        items.add(new ToggleItem("Cosmetics", "Show Own NameTag (F5)", "Renders your own overhead badge & colored nametag in third person.",
                () -> CosmeticManager.showOwnNameTag, v -> { CosmeticManager.showOwnNameTag = v; markConfigDirty(); }));
        items.add(new ToggleItem("Cosmetics", "Hide All Hypixel Ranks", "Locally hides Hypixel [VIP]/[MVP+]/[MVP++] tags for everyone.",
                () -> CosmeticManager.hideAllHypixelRanks, v -> { CosmeticManager.hideAllHypixelRanks = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));
        items.add(new ToggleItem("Cosmetics", "Notify Lobby Edits", "Alerts in chat when a lobby player updates their cosmetics.",
                () -> CosmeticManager.notifyChanges, v -> { CosmeticManager.notifyChanges = v; markConfigDirty(); }));

        // --- SETTINGS & ADDONS ---
        items.add(new HeaderItem("Settings", "APPEARANCE & SCALING"));
        items.add(new SliderItem("Settings", "GUI Scale", "Adjusts overall dashboard size (0.60x to 1.80x).",
                0.6f, 1.8f, 0.05f, "%", true,
                () -> LiveModClient.guiScale,
                val -> { LiveModClient.guiScale = val; markConfigDirty(); computeLayout(); }));
        items.add(new SliderItem("Settings", "Text Scale", "Adjusts UI label scale (0.70x to 1.60x).",
                0.7f, 1.6f, 0.05f, "%", true,
                () -> LiveModClient.textScale,
                val -> { LiveModClient.textScale = val; markConfigDirty(); }));
        items.add(new PresetChipsItem("Settings", "Theme Palette", "Switches accent colors across LiveVA GUIs.",
                THEME_NAMES,
                new int[]{0xFFD94FA8, 0xFF63B0D9, 0xFF4FD98A, 0xFFE5B84F, 0xFF865DD4},
                idx -> LiveModClient.guiTheme == idx,
                idx -> {
                    LiveModClient.guiTheme = idx;
                    applyPalette();
                    markConfigDirty();
                }));

        items.add(new HeaderItem("Settings", "INSTALLED ADDONS & CLASSIC GUI"));
        List<LiveVaAddon> addons = LiveModClient.getLoadedAddons();
        if (addons.isEmpty()) {
            items.add(new ActionButtonItem("Settings", "No External Addons Detected", "Install GlowAddon / DungeonAddon / DancingSquared jars for extra modules.",
                    "OK", () -> {}));
        } else {
            for (LiveVaAddon addon : addons) {
                items.add(new ToggleItem("Settings", "Addon: " + addon.getAddonName(), "Toggle external LiveVA addon module.",
                        addon::isEnabled, v -> {
                            if (addon.isEnabled() != v) addon.toggle();
                        }));
            }
        }
        items.add(new ActionButtonItem("Settings", "Classic LiveVA Menu (/va)", "Switch back to the original LiveVA config screen.",
                "Open Classic", () -> {
                    if (this.minecraft != null) {
                        commitActiveTextBox();
                        if (cosmeticsDirty) CosmeticManager.saveAndSyncSelf();
                        if (configDirty) LiveModClient.saveConfig();
                        this.minecraft.gui.setScreen(new SbaGuiScreen());
                    }
                }));

        scrollTarget = 0f;
        scrollCurrent = 0f;
    }

    private void markCosmeticDirty() {
        cosmeticsDirty = true;
        CosmeticManager.saveLocalOnly();
    }

    private void markConfigDirty() {
        configDirty = true;
        LiveModClient.saveConfig();
    }

    // ===================== RENDER PIPELINE =====================

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // Rendered inside extractRenderState for smooth backdrop gradient
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        boolean prevSuppress = TextReplacer.suppress;
        TextReplacer.suppress = true;
        try {
            renderStudio(ctx, mouseX, mouseY, delta);
        } finally {
            TextReplacer.suppress = prevSuppress;
        }
    }

    private void renderStudio(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        long nowNs = System.nanoTime();
        float dtSec = Math.min(0.05f, Math.max(0.001f, (nowNs - lastFrameNs) / 1_000_000_000f));
        lastFrameNs = nowNs;
        long nowMs = System.currentTimeMillis();

        applyPalette();

        // Backdrop
        float openT = clamp((nowMs - openTimeMs) / 220f, 0f, 1f);
        float closeT = isClosing ? clamp((nowMs - closeTimeMs) / 150f, 0f, 1f) : 0f;
        if (isClosing && closeT >= 1f) {
            super.onClose();
            return;
        }
        float alphaMul = isClosing ? (1f - easeOutQuad(closeT)) : easeOutQuad(openT);
        float slideY = (1f - alphaMul) * 10f;

        ctx.fillGradient(0, 0, this.width, this.height,
                withAlpha(0xFF06070D, (int) (130 * alphaMul)),
                withAlpha(0xFF04050A, (int) (185 * alphaMul)));

        int wx = winX;
        int wy = winY + Math.round(slideY);
        int ww = winW;
        int wh = winH;

        // 1. Floating Top Profile Pill
        renderTopProfilePill(ctx, wx, wy, ww, mouseX, mouseY, alphaMul);

        // 2. Main Glass Container + 2px Gradient Border
        drawRoundedRect(ctx, wx - 2, wy - 2, ww + 4, wh + 4, withAlpha(0xFF000000, (int) (95 * alphaMul)), 10);
        drawGradientBorderBox(ctx, wx, wy, ww, wh, panelBg, accent1, accent2, 9, alphaMul);

        // 3. Top Header Bar (Logo + Search + Classic Switch + Close)
        renderTopBar(ctx, wx, wy, ww, mouseX, mouseY, alphaMul, nowMs);

        // Divider below top bar
        drawHGradient(ctx, wx + 8, wy + topBarH, ww - 16, 1,
                withAlpha(accent1, (int) (140 * alphaMul)),
                withAlpha(accent2, (int) (60 * alphaMul)));

        // 4. Left Sidebar Categories
        renderSidebar(ctx, wx, wy, wh, mouseX, mouseY, dtSec, alphaMul);

        // Vertical divider between sidebar and main content
        ctx.fill(wx + sidebarW, wy + topBarH + 6, wx + sidebarW + 1, wy + wh - footerH - 6,
                withAlpha(borderCol, (int) (130 * alphaMul)));

        // 5. Right 3D Cosmetics Preview Pane (shown on Cosmetics tab when not searching)
        boolean searching = !searchBox.text.trim().isEmpty();
        boolean showPreview = "Cosmetics".equals(currentCategory) && !searching;
        int contentX = wx + sidebarW + 8;
        int contentY = wy + topBarH + 6;
        int contentW = ww - sidebarW - 16 - (showPreview ? previewW + 8 : 0);
        int contentH = wh - topBarH - footerH - 12;

        if (showPreview) {
            renderCosmeticPreviewPane(ctx, wx + ww - previewW - 8, contentY, previewW, contentH, mouseX, mouseY, alphaMul);
        }

        // 6. Scrollable Main Setting List
        List<GuiItem> visible = getVisibleItems(searching);
        float maxScroll = Math.max(0f, computeTotalHeight(visible, searching) - contentH + 8);
        scrollTarget = clamp(scrollTarget, -maxScroll, 0f);
        scrollCurrent += (scrollTarget - scrollCurrent) * Math.min(1f, dtSec * 16f);

        hoveredTooltip = null;
        ctx.enableScissor(contentX - 2, contentY, contentX + contentW + 2, contentY + contentH);
        int drawY = contentY + Math.round(scrollCurrent) + 2;
        for (GuiItem item : visible) {
            if (searching && item instanceof HeaderItem) continue;
            int h = item.getHeight();
            if (drawY + h >= contentY && drawY <= contentY + contentH) {
                boolean cardHover = isIn(mouseX, mouseY, contentX, drawY, contentW, h)
                        && isIn(mouseX, mouseY, contentX, contentY, contentW, contentH);
                item.updateAnimations(dtSec, cardHover);
                item.render(ctx, contentX, drawY, contentW, mouseX, mouseY, alphaMul, nowMs, searching);
                if (cardHover && item.description != null && !item.description.isEmpty()) {
                    hoveredTooltip = item.description;
                }
            }
            drawY += h + item.bottomGap();
        }
        ctx.disableScissor();

        // Scrollbar
        float totalH = computeTotalHeight(visible, searching) + 8;
        if (totalH > contentH) {
            int sbX = contentX + contentW + 2;
            float frac = Math.abs(scrollCurrent) / Math.max(1f, totalH - contentH);
            int thumbH = Math.max(20, (int) (contentH * (contentH / totalH)));
            int thumbY = contentY + (int) (frac * (contentH - thumbH));
            boolean sbActive = (nowMs - lastScrollMs) < 900;
            ctx.fill(sbX, contentY + 2, sbX + 2, contentY + contentH - 2, withAlpha(0xFFFFFFFF, 24));
            ctx.fill(sbX, thumbY, sbX + 2, thumbY + thumbH, withAlpha(accent1, sbActive ? 235 : 140));
        }

        // 7. Bottom Footer Tooltip / Keybind Hints
        renderFooter(ctx, wx, wy, ww, wh, nowMs, alphaMul);

        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void renderTopProfilePill(GuiGraphicsExtractor ctx, int wx, int wy, int ww, int mouseX, int mouseY, float alphaMul) {
        int pillW = Math.min(ww - 16, 330);
        int pillH = 36;
        int px = wx + (ww - pillW) / 2;
        int py = Math.max(6, wy - pillH - 6);

        drawGradientBorderBox(ctx, px, py, pillW, pillH, panelBg, accent1, accent2, 16, alphaMul);

        // Skin avatar
        if (this.minecraft != null && this.minecraft.player != null) {
            PlayerFaceExtractor.extractRenderState(ctx, this.minecraft.player.getSkin(), px + 9, py + 7, 22);
        } else {
            drawRoundedRect(ctx, px + 9, py + 7, 22, 22, withAlpha(accent1, 140), 5);
        }

        // Live name + badge preview
        CosmeticData d = CosmeticManager.selfCosmetics;
        Component styledName = CosmeticManager.buildStyledNamePreview(d);
        int nameX = px + 38;
        int curX = nameX;
        if (d.badgeText != null && !d.badgeText.isEmpty()) {
            Component bComp = Component.literal(d.badgeText.replace("&", "§") + " ");
            ctx.text(this.font, bComp, curX, py + 7, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)));
            curX += this.font.width(bComp);
        }
        ctx.text(this.font, styledName, curX, py + 7, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)));

        String sub = "LiveVA 26.0.4 • " + (CosmeticManager.cosmeticsEnabled ? "Cosmetics Active" : "Cosmetics Off");
        ctx.text(this.font, Component.literal(sub), nameX, py + 20, withAlpha(COL_MUTED, (int) (240 * alphaMul)));

        // Sync button pill on right
        String syncLabel = cosmeticsDirty ? "Sync*" : CosmeticManager.lastSyncStatus;
        int btnW = Math.max(58, this.font.width(syncLabel) + 14);
        int bx = px + pillW - btnW - 8;
        int by = py + 9;
        boolean hov = isIn(mouseX, mouseY, bx, by, btnW, 18);
        drawRoundedRect(ctx, bx, by, btnW, 18,
                withAlpha(cosmeticsDirty ? accent1 : surfaceBg, hov ? 220 : 170), 8);
        drawRoundedHollowRect(ctx, bx, by, btnW, 18, withAlpha(accent2, hov ? 220 : 110), 8);
        int tw = this.font.width(syncLabel);
        ctx.text(this.font, Component.literal(syncLabel), bx + (btnW - tw) / 2, by + 5,
                withAlpha(cosmeticsDirty ? 0xFFFFFFFF : COL_SUCCESS, (int) (255 * alphaMul)));
    }

    private void renderTopBar(GuiGraphicsExtractor ctx, int wx, int wy, int ww, int mouseX, int mouseY, float alphaMul, long nowMs) {
        int barY = wy + 8;
        ctx.text(this.font, Component.literal("LiveVA"), wx + 14, barY + 6, withAlpha(COL_TEXT, (int) (255 * alphaMul)));
        int badgeX = wx + 16 + this.font.width("LiveVA") + 4;
        drawRoundedRect(ctx, badgeX, barY + 4, 32, 13, withAlpha(accent1, 65), 4);
        drawRoundedHollowRect(ctx, badgeX, barY + 4, 32, 13, withAlpha(accent2, 140), 4);
        ctx.text(this.font, Component.literal("NEW"), badgeX + 6, barY + 6, withAlpha(accent2, (int) (255 * alphaMul)));

        // Close button + Classic /va toggle
        int closeX = wx + ww - 26;
        int closeY = barY + 2;
        boolean cHov = isIn(mouseX, mouseY, closeX, closeY, 18, 18);
        drawRoundedRect(ctx, closeX, closeY, 18, 18, withAlpha(cHov ? 0xFFF38BA8 : surfaceBg, cHov ? 180 : 160), 4);
        ctx.text(this.font, Component.literal("x"), closeX + 6, closeY + 5, withAlpha(cHov ? 0xFFFFFFFF : COL_MUTED, 255));

        int classicW = 68;
        int classicX = closeX - classicW - 6;
        boolean clHov = isIn(mouseX, mouseY, classicX, closeY, classicW, 18);
        drawRoundedRect(ctx, classicX, closeY, classicW, 18, withAlpha(surfaceBg, clHov ? 235 : 170), 4);
        drawRoundedHollowRect(ctx, classicX, closeY, classicW, 18, withAlpha(clHov ? accent1 : borderCol, 170), 4);
        int cw = this.font.width("Classic /va");
        ctx.text(this.font, Component.literal("Classic /va"), classicX + (classicW - cw) / 2, closeY + 5,
                withAlpha(clHov ? COL_TEXT : COL_SUBTEXT, 255));

        // Search bar centered-right
        int searchW = Math.min(180, classicX - (badgeX + 42));
        if (searchW >= 90) {
            int searchX = classicX - searchW - 8;
            searchBox.renderBox(ctx, this.font, searchX, closeY, searchW, 18,
                    activeTextBox == searchBox, accent1, accent2, borderCol, surfaceBg, mouseX, mouseY, nowMs);
            if (!searchBox.text.isEmpty()) {
                int clrX = searchX + searchW - 14;
                boolean clrHov = isIn(mouseX, mouseY, clrX, closeY, 14, 18);
                ctx.text(this.font, Component.literal("x"), clrX + 4, closeY + 5, clrHov ? 0xFFF38BA8 : COL_MUTED);
            }
        }
    }

    private void renderSidebar(GuiGraphicsExtractor ctx, int wx, int wy, int wh, int mouseX, int mouseY, float dtSec, float alphaMul) {
        int listTop = wy + topBarH + 10;
        int rowH = 25;
        int targetY = listTop;
        boolean searching = !searchBox.text.trim().isEmpty();
        for (int i = 0; i < CATEGORIES.size(); i++) {
            if (CATEGORIES.get(i).equals(currentCategory)) {
                targetY = listTop + i * rowH;
                break;
            }
        }
        if (catPillY < 0f) catPillY = targetY;
        else catPillY += (targetY - catPillY) * Math.min(1f, dtSec * 18f);

        if (!searching) {
            int py = Math.round(catPillY);
            drawRoundedRect(ctx, wx + 8, py, sidebarW - 16, 21, withAlpha(accent1, (int) (72 * alphaMul)), 5);
            ctx.fill(wx + 8, py + 3, wx + 10, py + 18, withAlpha(accent2, (int) (245 * alphaMul)));
        }

        for (int i = 0; i < CATEGORIES.size(); i++) {
            String cat = CATEGORIES.get(i);
            int cy = listTop + i * rowH;
            boolean active = !searching && cat.equals(currentCategory);
            boolean hov = isIn(mouseX, mouseY, wx + 8, cy, sidebarW - 16, 21);
            if (!active && hov) {
                drawRoundedRect(ctx, wx + 8, cy, sidebarW - 16, 21, withAlpha(0xFFFFFFFF, 18), 5);
            }
            int tx = wx + 16 + (active ? 3 : 0);
            ctx.text(this.font, Component.literal(cat), tx, cy + 7,
                    withAlpha(active ? 0xFFFFFFFF : (hov ? COL_TEXT : COL_SUBTEXT), (int) (255 * alphaMul)));
        }
    }

    private void renderCosmeticPreviewPane(GuiGraphicsExtractor ctx, int px, int py, int pw, int ph,
                                           int mouseX, int mouseY, float alphaMul) {
        drawRoundedRect(ctx, px, py, pw, ph, withAlpha(COL_CARD_DARK, (int) (220 * alphaMul)), 7);
        drawRoundedHollowRect(ctx, px, py, pw, ph, withAlpha(borderCol, (int) (145 * alphaMul)), 7);

        ctx.text(this.font, Component.literal("Live 3D Preview"), px + 10, py + 7, withAlpha(COL_SUBTEXT, 255));

        // Live Name + Badge Preview strip
        int stripY = py + 20;
        drawRoundedRect(ctx, px + 6, stripY, pw - 12, 22, withAlpha(surfaceBg, 220), 4);
        CosmeticData d = CosmeticManager.selfCosmetics;
        Component styled = CosmeticManager.buildStyledNamePreview(d);
        int nameStart = px + 10;
        ctx.enableScissor(px + 8, stripY, px + pw - 8, stripY + 22);
        if (d.badgeText != null && !d.badgeText.isEmpty()) {
            Component b = Component.literal(d.badgeText.replace("&", "§") + " ");
            ctx.text(this.font, b, nameStart, stripY + 7, 0xFFFFFFFF);
            nameStart += this.font.width(b);
        }
        ctx.text(this.font, styled, nameStart, stripY + 7, 0xFFFFFFFF);
        ctx.disableScissor();

        // 3D Doll Viewport
        int boxY1 = stripY + 26;
        int boxY2 = py + ph - 52;
        if (boxY2 > boxY1 + 50 && this.minecraft != null && this.minecraft.player != null) {
            drawRoundedRect(ctx, px + 6, boxY1, pw - 12, boxY2 - boxY1, withAlpha(0xFF07080F, 180), 5);
            int entityScale = Math.max(22, Math.min(44, (boxY2 - boxY1) / 3));
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    ctx,
                    px + 8, boxY1 + 4,
                    px + pw - 8, boxY2 - 4,
                    entityScale,
                    0.0625f,
                    (float) mouseX, (float) mouseY,
                    this.minecraft.player
            );
        }

        // Bottom Quick Action Buttons: Flip, Reset Size, Sync
        int bY1 = py + ph - 46;
        int bY2 = py + ph - 24;
        int halfW = (pw - 16) / 2;
        drawPillBtn(ctx, px + 6, bY1, halfW, 18, "Flip", d.isFlipped(), mouseX, mouseY);
        drawPillBtn(ctx, px + 10 + halfW, bY1, halfW, 18, "1.0x", !d.hasCustomSize(), mouseX, mouseY);
        drawPillBtn(ctx, px + 6, bY2, pw - 12, 18, cosmeticsDirty ? "Save & Sync Live" : CosmeticManager.lastSyncStatus,
                cosmeticsDirty, mouseX, mouseY);
    }

    private void renderFooter(GuiGraphicsExtractor ctx, int wx, int wy, int ww, int wh, long nowMs, float alphaMul) {
        int fy = wy + wh - footerH;
        ctx.fill(wx + 8, fy, wx + ww - 8, fy + 1, withAlpha(borderCol, (int) (100 * alphaMul)));
        String msg;
        int col;
        if (hoveredTooltip != null) {
            msg = hoveredTooltip;
            col = COL_TEXT;
        } else {
            msg = "Ctrl+F: Search  |  Supports & color codes in Custom Text  |  ESC: Save & Close";
            col = COL_MUTED;
        }
        ctx.enableScissor(wx + 12, fy + 2, wx + ww - 12, wy + wh - 2);
        ctx.text(this.font, Component.literal(msg), wx + 14, fy + 7, withAlpha(col, (int) (245 * alphaMul)));
        ctx.disableScissor();
    }

    // ===================== INPUT HANDLING =====================

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (isClosing) return false;
        int mx = (int) click.x();
        int my = (int) click.y();
        int btn = click.button();
        if (btn != 0 && btn != 1) return super.mouseClicked(click, doubled);

        // 1. Floating Profile Pill Sync Button
        int pillW = Math.min(winW - 16, 330);
        int pillH = 36;
        int ppx = winX + (winW - pillW) / 2;
        int ppy = Math.max(6, winY - pillH - 6);
        String syncLabel = cosmeticsDirty ? "Sync*" : CosmeticManager.lastSyncStatus;
        int syncW = Math.max(58, this.font.width(syncLabel) + 14);
        if (btn == 0 && isIn(mx, my, ppx + pillW - syncW - 8, ppy + 9, syncW, 18)) {
            commitActiveTextBox();
            cosmeticsDirty = false;
            CosmeticManager.saveAndSyncSelf();
            return true;
        }

        // 2. Top Bar Controls
        int barY = winY + 8;
        int closeX = winX + winW - 26;
        int closeY = barY + 2;
        if (btn == 0 && isIn(mx, my, closeX, closeY, 18, 18)) {
            this.onClose();
            return true;
        }

        int classicW = 68;
        int classicX = closeX - classicW - 6;
        if (btn == 0 && isIn(mx, my, classicX, closeY, classicW, 18)) {
            commitActiveTextBox();
            if (cosmeticsDirty) { cosmeticsDirty = false; CosmeticManager.saveAndSyncSelf(); }
            if (configDirty) { configDirty = false; LiveModClient.saveConfig(); }
            if (this.minecraft != null) this.minecraft.gui.setScreen(new SbaGuiScreen());
            return true;
        }

        int badgeX = winX + 16 + this.font.width("LiveVA") + 4;
        int searchW = Math.min(180, classicX - (badgeX + 42));
        if (btn == 0 && searchW >= 90) {
            int searchX = classicX - searchW - 8;
            if (!searchBox.text.isEmpty() && isIn(mx, my, searchX + searchW - 14, closeY, 14, 18)) {
                searchBox.setText("");
                scrollTarget = 0f;
                return true;
            }
            if (isIn(mx, my, searchX, closeY, searchW, 18)) {
                setFocusedTextBox(searchBox);
                searchBox.cursorToEnd();
                return true;
            }
        }

        // 3. Left Sidebar Categories
        int listTop = winY + topBarH + 10;
        for (int i = 0; i < CATEGORIES.size(); i++) {
            int cy = listTop + i * 25;
            if (btn == 0 && isIn(mx, my, winX + 8, cy, sidebarW - 16, 21)) {
                commitActiveTextBox();
                setFocusedTextBox(null);
                searchBox.setText("");
                currentCategory = CATEGORIES.get(i);
                scrollTarget = 0f;
                scrollCurrent = 0f;
                return true;
            }
        }

        // 4. Right Preview Pane Quick Buttons
        boolean searching = !searchBox.text.trim().isEmpty();
        boolean showPreview = "Cosmetics".equals(currentCategory) && !searching;
        int contentY = winY + topBarH + 6;
        int contentH = winH - topBarH - footerH - 12;
        if (btn == 0 && showPreview) {
            int pPaneX = winX + winW - previewW - 8;
            int bY1 = contentY + contentH - 46;
            int bY2 = contentY + contentH - 24;
            int halfW = (previewW - 16) / 2;
            CosmeticData d = CosmeticManager.selfCosmetics;
            if (isIn(mx, my, pPaneX + 6, bY1, halfW, 18)) {
                d.sizeY = -d.sizeY;
                markCosmeticDirty();
                return true;
            }
            if (isIn(mx, my, pPaneX + 10 + halfW, bY1, halfW, 18)) {
                d.sizeX = 1.0f; d.sizeY = 1.0f; d.sizeZ = 1.0f;
                markCosmeticDirty();
                return true;
            }
            if (isIn(mx, my, pPaneX + 6, bY2, previewW - 12, 18)) {
                commitActiveTextBox();
                cosmeticsDirty = false;
                CosmeticManager.saveAndSyncSelf();
                return true;
            }
        }

        // 5. Main Scrollable Setting Items
        int contentX = winX + sidebarW + 8;
        int contentW = winW - sidebarW - 16 - (showPreview ? previewW + 8 : 0);
        if (isIn(mx, my, contentX, contentY, contentW, contentH)) {
            List<GuiItem> visible = getVisibleItems(searching);
            int drawY = contentY + Math.round(scrollCurrent) + 2;
            for (GuiItem item : visible) {
                if (searching && item instanceof HeaderItem) continue;
                int h = item.getHeight();
                if (isIn(mx, my, contentX, drawY, contentW, h)) {
                    if (item.mouseClicked(contentX, drawY, contentW, mx, my, btn)) {
                        if (!(item instanceof TextInputItem)) {
                            commitActiveTextBox();
                            setFocusedTextBox(null);
                        }
                        return true;
                    }
                }
                drawY += h + item.bottomGap();
            }
        }

        commitActiveTextBox();
        setFocusedTextBox(null);
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        int mx = (int) click.x();
        int my = (int) click.y();
        if (draggingSlider != null) {
            draggingSlider.updateFromMouse(mx);
            return true;
        }
        if (draggingPicker != null) {
            draggingPicker.updateDrag(mx, my, dragPickerMode);
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (draggingSlider != null || draggingPicker != null) {
            draggingSlider = null;
            draggingPicker = null;
            dragPickerMode = 0;
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isClosing) return false;
        boolean searching = !searchBox.text.trim().isEmpty();
        boolean showPreview = "Cosmetics".equals(currentCategory) && !searching;
        int contentX = winX + sidebarW + 8;
        int contentY = winY + topBarH + 6;
        int contentW = winW - sidebarW - 16 - (showPreview ? previewW + 8 : 0);
        int contentH = winH - topBarH - footerH - 12;

        if (isIn((int) mouseX, (int) mouseY, contentX, contentY, contentW, contentH)) {
            List<GuiItem> visible = getVisibleItems(searching);
            float maxScroll = Math.max(0f, computeTotalHeight(visible, searching) - contentH + 8);
            if (maxScroll > 0f) {
                scrollTarget = clamp(scrollTarget + (float) (scrollY * 34.0), -maxScroll, 0f);
                lastScrollMs = System.currentTimeMillis();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int mods = event.modifiers();
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;

        if (ctrl && key == GLFW.GLFW_KEY_F) {
            setFocusedTextBox(searchBox);
            searchBox.cursorToEnd();
            return true;
        }

        if (activeTextBox != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commitActiveTextBox();
                setFocusedTextBox(null);
                return true;
            }
            if (activeTextBox.handleKey(key, ctrl, this.minecraft)) {
                if (activeTextBox == searchBox) scrollTarget = 0f;
                return true;
            }
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (activeTextBox != null && event.isAllowedChatCharacter()) {
            activeTextBox.insert(event.codepointAsString());
            if (activeTextBox == searchBox) scrollTarget = 0f;
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void setFocusedTextBox(TextBoxState box) {
        if (activeTextBox == box) return;
        activeTextBox = box;
        if (this.minecraft != null) {
            this.minecraft.onTextInputFocusChange(this, box != null);
        }
    }

    private void commitActiveTextBox() {
        if (activeTextBox != null && activeTextBox != searchBox) {
            activeTextBox.commit();
        }
    }

    // ===================== FILTERING & HEIGHTS =====================

    private List<GuiItem> getVisibleItems(boolean searching) {
        String q = searchBox.text.trim().toLowerCase(Locale.ROOT);
        List<GuiItem> out = new ArrayList<>();
        for (GuiItem item : items) {
            if (searching) {
                if (item instanceof HeaderItem) continue;
                if (item.matchesQuery(q)) {
                    out.add(item);
                }
            } else {
                if (currentCategory.equals(item.category)) {
                    out.add(item);
                }
            }
        }
        return out;
    }

    private int computeTotalHeight(List<GuiItem> list, boolean searching) {
        int sum = 0;
        for (GuiItem item : list) {
            if (searching && item instanceof HeaderItem) continue;
            sum += item.getHeight() + item.bottomGap();
        }
        return sum;
    }

    // ===================== WIDGET CLASSES =====================

    private abstract class GuiItem {
        final String category;
        final String label;
        final String description;
        float hoverAnim = 0f;

        GuiItem(String category, String label, String description) {
            this.category = category;
            this.label = label;
            this.description = description;
        }

        boolean matchesQuery(String q) {
            return (label != null && label.toLowerCase(Locale.ROOT).contains(q))
                    || (description != null && description.toLowerCase(Locale.ROOT).contains(q))
                    || (category != null && category.toLowerCase(Locale.ROOT).contains(q));
        }

        void updateAnimations(float dtSec, boolean hovered) {
            hoverAnim += ((hovered ? 1f : 0f) - hoverAnim) * Math.min(1f, dtSec * 15f);
        }

        abstract int getHeight();

        int bottomGap() { return 5; }

        abstract void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY,
                             float alphaMul, long nowMs, boolean showCategoryBadge);

        abstract boolean mouseClicked(int x, int y, int w, int mx, int my, int button);

        protected void drawCardBase(GuiGraphicsExtractor ctx, int x, int y, int w, int h, float alphaMul) {
            int bg = lerpArgb(surfaceBg, surfaceHover, hoverAnim);
            drawRoundedRect(ctx, x, y, w, h, withAlpha(bg, (int) (215 * alphaMul)), 5);
            int brd = lerpArgb(borderCol, accent1, hoverAnim * 0.65f);
            drawRoundedHollowRect(ctx, x, y, w, h, withAlpha(brd, (int) ((95 + 100 * hoverAnim) * alphaMul)), 5);
            if (hoverAnim > 0.02f) {
                int barH = Math.max(8, (int) ((h - 10) * hoverAnim));
                int barY = y + (h - barH) / 2;
                ctx.fill(x + 1, barY, x + 3, barY + barH, withAlpha(accent1, (int) (240 * hoverAnim * alphaMul)));
            }
        }
    }

    private class HeaderItem extends GuiItem {
        HeaderItem(String category, String label) {
            super(category, label, "");
        }

        @Override int getHeight() { return 20; }
        @Override int bottomGap() { return 3; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long nowMs, boolean showCat) {
            ctx.text(font, Component.literal(label), x + 4, y + 7, withAlpha(accent2, (int) (235 * alphaMul)));
            int lw = font.width(label) + 10;
            if (w > lw + 10) {
                drawHGradient(ctx, x + lw, y + 11, w - lw - 4, 1,
                        withAlpha(accent1, (int) (130 * alphaMul)),
                        withAlpha(accent2, 0));
            }
        }

        @Override boolean mouseClicked(int x, int y, int w, int mx, int my, int button) { return false; }
    }

    private class ToggleItem extends GuiItem {
        final Supplier<Boolean> getter;
        final Consumer<Boolean> setter;
        final List<ToggleItem> children = new ArrayList<>();
        boolean expanded = false;
        float toggleAnim = -1f;
        float expandAnim = 0f;

        ToggleItem(String cat, String label, String desc, Supplier<Boolean> getter, Consumer<Boolean> setter) {
            super(cat, label, desc);
            this.getter = getter;
            this.setter = setter;
        }

        void addChild(ToggleItem child) { children.add(child); }

        @Override
        boolean matchesQuery(String q) {
            if (super.matchesQuery(q)) return true;
            for (ToggleItem c : children) {
                if (c.matchesQuery(q)) return true;
            }
            return false;
        }

        @Override
        int getHeight() {
            int ch = children.size() * 27;
            return 32 + Math.round(ch * expandAnim);
        }

        @Override
        void updateAnimations(float dtSec, boolean hovered) {
            super.updateAnimations(dtSec, hovered);
            float tgt = getter.get() ? 1f : 0f;
            if (toggleAnim < 0f) toggleAnim = tgt;
            else toggleAnim += (tgt - toggleAnim) * Math.min(1f, dtSec * 16f);

            float expTgt = (!children.isEmpty() && expanded) ? 1f : 0f;
            expandAnim += (expTgt - expandAnim) * Math.min(1f, dtSec * 14f);
            for (ToggleItem c : children) c.updateAnimations(dtSec, false);
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long nowMs, boolean showCat) {
            drawCardBase(ctx, x, y, w, getHeight(), alphaMul);

            float nudge = hoverAnim * 2.5f;
            int tx = x + 10 + Math.round(nudge);
            if (!children.isEmpty()) {
                String caret = expanded ? "v" : ">";
                ctx.text(font, Component.literal(caret), tx, y + 12, withAlpha(accent2, 230));
                tx += 10;
            }
            drawScaledLabel(ctx, label, tx, y + 12, withAlpha(lerpArgb(COL_SUBTEXT, COL_TEXT, hoverAnim), (int) (255 * alphaMul)));

            if (showCat) {
                drawTinyTag(ctx, category, x + w - 46 - font.width(category) - 10, y + 10, alphaMul);
            }

            drawSwitch(ctx, x + w - 42, y + 9, toggleAnim, alphaMul);

            // Render expanded children
            if (!children.isEmpty() && expandAnim > 0.05f) {
                int cy = y + 32;
                ctx.enableScissor(x + 2, y + 31, x + w - 2, y + getHeight() - 1);
                for (ToggleItem child : children) {
                    boolean cHov = isIn(mouseX, mouseY, x + 12, cy, w - 20, 24);
                    int cBg = cHov ? withAlpha(0xFFFFFFFF, 16) : withAlpha(0xFF0A0B12, 130);
                    drawRoundedRect(ctx, x + 12, cy, w - 20, 24, cBg, 4);
                    drawScaledLabel(ctx, child.label, x + 20, cy + 8, withAlpha(cHov ? COL_TEXT : COL_MUTED, 255));
                    float cVal = child.getter.get() ? 1f : 0f;
                    drawSwitch(ctx, x + w - 42, cy + 5, child.toggleAnim >= 0 ? child.toggleAnim : cVal, alphaMul);
                    cy += 27;
                }
                ctx.disableScissor();
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button) {
            if (!children.isEmpty() && expandAnim > 0.4f && my > y + 32) {
                int cy = y + 32;
                for (ToggleItem child : children) {
                    if (isIn(mx, my, x + 10, cy, w - 16, 25)) {
                        child.setter.accept(!child.getter.get());
                        return true;
                    }
                    cy += 27;
                }
            }
            if (isIn(mx, my, x, y, w, 32)) {
                if (!children.isEmpty() && (button == 1 || mx < x + w - 52)) {
                    expanded = !expanded;
                } else {
                    setter.accept(!getter.get());
                }
                return true;
            }
            return false;
        }
    }

    private class SliderItem extends GuiItem {
        final float min, max, step;
        final String suffix;
        final boolean asPercent;
        final Supplier<Float> getter;
        final Consumer<Float> setter;
        float visualPct = -1f;
        int trackX, trackW;

        SliderItem(String cat, String label, String desc, float min, float max, float step,
                   String suffix, boolean asPercent, Supplier<Float> getter, Consumer<Float> setter) {
            super(cat, label, desc);
            this.min = min; this.max = max; this.step = step;
            this.suffix = suffix; this.asPercent = asPercent;
            this.getter = getter; this.setter = setter;
        }

        @Override int getHeight() { return 44; }

        @Override
        void updateAnimations(float dtSec, boolean hovered) {
            super.updateAnimations(dtSec, hovered);
            float tgt = clamp((getter.get() - min) / (max - min), 0f, 1f);
            if (visualPct < 0f || draggingSlider == this) visualPct = tgt;
            else visualPct += (tgt - visualPct) * Math.min(1f, dtSec * 18f);
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long nowMs, boolean showCat) {
            drawCardBase(ctx, x, y, w, getHeight(), alphaMul);

            float v = clamp(getter.get(), min, max);
            String valStr = asPercent
                    ? String.format(Locale.ROOT, "%.0f%%", v * 100f)
                    : String.format(Locale.ROOT, "%.2f%s", v, suffix);

            drawScaledLabel(ctx, label, x + 10 + Math.round(hoverAnim * 2f), y + 7, withAlpha(COL_TEXT, 255));
            int vw = font.width(valStr);
            ctx.text(font, Component.literal(valStr), x + w - vw - 10, y + 7, withAlpha(accent2, 255));

            trackX = x + 12;
            trackW = w - 24;
            int ty = y + 28;
            drawRoundedRect(ctx, trackX, ty, trackW, 4, withAlpha(toggleOff, 220), 2);
            int fillW = Math.max(4, Math.round(trackW * clamp(visualPct, 0f, 1f)));
            drawHGradient(ctx, trackX, ty, fillW, 4, accent1, accent2);
            int knobX = trackX + Math.round(trackW * clamp(visualPct, 0f, 1f)) - 4;
            drawRoundedRect(ctx, knobX, ty - 3, 9, 10, 0xFFFFFFFF, 3);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button) {
            trackX = x + 12;
            trackW = w - 24;
            if (button == 0 && isIn(mx, my, trackX - 4, y + 20, trackW + 8, 20)) {
                draggingSlider = this;
                updateFromMouse(mx);
                return true;
            }
            return false;
        }

        void updateFromMouse(int mx) {
            float pct = clamp((float) (mx - trackX) / Math.max(1, trackW), 0f, 1f);
            float raw = min + pct * (max - min);
            float snapped = Math.round(raw / step) * step;
            snapped = Math.round(clamp(snapped, min, max) * 100f) / 100f;
            setter.accept(snapped);
        }
    }

    private class PresetChipsItem extends GuiItem {
        final String[] labels;
        final int[] swatches;
        final java.util.function.IntPredicate isActiveFn;
        final java.util.function.IntConsumer onSelectFn;

        PresetChipsItem(String cat, String label, String desc, String[] labels, int[] swatches,
                        java.util.function.IntPredicate isActiveFn, java.util.function.IntConsumer onSelectFn) {
            super(cat, label, desc);
            this.labels = labels;
            this.swatches = swatches;
            this.isActiveFn = isActiveFn;
            this.onSelectFn = onSelectFn;
        }

        @Override int getHeight() { return 46; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long nowMs, boolean showCat) {
            drawCardBase(ctx, x, y, w, getHeight(), alphaMul);
            drawScaledLabel(ctx, label, x + 10 + Math.round(hoverAnim * 2f), y + 6, withAlpha(COL_TEXT, 255));

            int count = labels.length;
            int gap = 4;
            int chipW = (w - 20 - gap * (count - 1)) / count;
            int chipY = y + 21;
            for (int i = 0; i < count; i++) {
                int cx = x + 10 + i * (chipW + gap);
                boolean act = isActiveFn.test(i);
                boolean hov = isIn(mouseX, mouseY, cx, chipY, chipW, 17);
                if (swatches != null && i > 0) {
                    int sw = swatches[i];
                    drawRoundedRect(ctx, cx, chipY, chipW, 17, withAlpha(sw, (act || hov) ? 215 : 135), 4);
                    if (act) drawRoundedHollowRect(ctx, cx - 1, chipY - 1, chipW + 2, 19, 0xFFFFFFFF, 4);
                    int tw = font.width(labels[i]);
                    if (tw + 4 <= chipW) {
                        ctx.text(font, Component.literal(labels[i]), cx + (chipW - tw) / 2, chipY + 5, 0xFFFFFFFF);
                    }
                } else {
                    drawPillBtn(ctx, cx, chipY, chipW, 17, labels[i], act, mouseX, mouseY);
                }
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button) {
            if (button != 0) return false;
            int count = labels.length;
            int gap = 4;
            int chipW = (w - 20 - gap * (count - 1)) / count;
            int chipY = y + 21;
            for (int i = 0; i < count; i++) {
                int cx = x + 10 + i * (chipW + gap);
                if (isIn(mx, my, cx, chipY, chipW, 17)) {
                    onSelectFn.accept(i);
                    return true;
                }
            }
            return false;
        }
    }

    private class TextInputItem extends GuiItem {
        final TextBoxState box;
        final boolean ampPreview;

        TextInputItem(String cat, String label, String desc, String placeholder, int maxLen,
                      boolean ampPreview, Supplier<String> getter, Consumer<String> setter) {
            super(cat, label, desc);
            this.ampPreview = ampPreview;
            this.box = new TextBoxState(placeholder, maxLen, true, getter, setter);
        }

        @Override int getHeight() { return 52; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long nowMs, boolean showCat) {
            drawCardBase(ctx, x, y, w, getHeight(), alphaMul);
            drawScaledLabel(ctx, label, x + 10 + Math.round(hoverAnim * 2f), y + 6, withAlpha(COL_TEXT, 255));

            boolean focused = (activeTextBox == box);
            if (!focused) box.syncFromGetterIfIdle();

            if (ampPreview && !box.text.isEmpty()) {
                Component prev = TextReplacer.buildNameComponent(box.text, "", false, false);
                int pw = font.width(prev);
                if (pw + font.width(label) + 26 < w) {
                    ctx.text(font, prev, x + w - pw - 10, y + 6, 0xFFFFFFFF);
                }
            }

            box.renderBox(ctx, font, x + 10, y + 22, w - 20, 21,
                    focused, accent1, accent2, borderCol, COL_CARD_DARK, mouseX, mouseY, nowMs);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button) {
            if (button == 0 && isIn(mx, my, x + 10, y + 22, w - 20, 21)) {
                setFocusedTextBox(box);
                box.cursorToEnd();
                return true;
            }
            return false;
        }
    }

    private class ColorPickerItem extends GuiItem {
        final Supplier<Boolean> enabledGetter;
        final Consumer<Boolean> enabledSetter;
        final Supplier<Integer> colorGetter;
        final Consumer<Integer> colorSetter;
        boolean expanded = false;
        float expandAnim = 0f;
        float hue = 0.52f, sat = 1f, bri = 1f;
        int boxX, boxY, boxW = 100, boxH = 74;
        int hueX, hueY, hueW = 14, hueH = 74;

        ColorPickerItem(String cat, String label, String desc, Supplier<Boolean> enabledGetter,
                        Consumer<Boolean> enabledSetter, Supplier<Integer> colorGetter, Consumer<Integer> colorSetter) {
            super(cat, label, desc);
            this.enabledGetter = enabledGetter;
            this.enabledSetter = enabledSetter;
            this.colorGetter = colorGetter;
            this.colorSetter = colorSetter;
            syncHsbFromColor(colorGetter.get());
        }

        private void syncHsbFromColor(int argb) {
            float[] hsb = Color.RGBtoHSB((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, null);
            hue = hsb[0]; sat = hsb[1]; bri = hsb[2];
        }

        @Override int getHeight() { return 44 + Math.round(92f * expandAnim); }

        @Override
        void updateAnimations(float dtSec, boolean hovered) {
            super.updateAnimations(dtSec, hovered);
            float tgt = expanded ? 1f : 0f;
            expandAnim += (tgt - expandAnim) * Math.min(1f, dtSec * 14f);
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long nowMs, boolean showCat) {
            drawCardBase(ctx, x, y, w, getHeight(), alphaMul);
            boolean on = enabledGetter.get();
            int col = colorGetter.get() | 0xFF000000;

            drawScaledLabel(ctx, label, x + 10 + Math.round(hoverAnim * 2f), y + 7, withAlpha(COL_TEXT, 255));
            drawPillBtn(ctx, x + w - 82, y + 5, 36, 14, on ? "ON" : "OFF", on, mouseX, mouseY);
            drawPillBtn(ctx, x + w - 42, y + 5, 32, 14, expanded ? "Hide" : "Pick", expanded, mouseX, mouseY);

            // Preset swatches row + active color hex
            int count = CosmeticManager.HALO_COLOR_VALUES.length;
            int gap = 4;
            int swW = (w - 80 - gap * (count - 1)) / count;
            int swY = y + 23;
            for (int i = 0; i < count; i++) {
                int sx = x + 10 + i * (swW + gap);
                int pCol = CosmeticManager.HALO_COLOR_VALUES[i];
                boolean act = (col & 0xFFFFFF) == (pCol & 0xFFFFFF);
                drawRoundedRect(ctx, sx, swY, swW, 12, pCol, 3);
                if (act) drawRoundedHollowRect(ctx, sx - 1, swY - 1, swW + 2, 14, 0xFFFFFFFF, 3);
            }
            String hexStr = String.format(Locale.ROOT, "#%06X", col & 0xFFFFFF);
            drawRoundedRect(ctx, x + w - 64, swY, 12, 12, col, 3);
            ctx.text(font, Component.literal(hexStr), x + w - 49, swY + 2, withAlpha(COL_SUBTEXT, 255));

            // Expanded HSB Picker
            if (expandAnim > 0.1f) {
                ctx.enableScissor(x + 2, y + 40, x + w - 2, y + getHeight() - 2);
                boxX = x + 10;
                boxY = y + 44;
                boxW = Math.min(130, w - 50);
                boxH = 74;

                // 2D Saturation/Brightness grid (step 3px for crisp fast rendering)
                for (int sx = 0; sx < boxW; sx += 3) {
                    int cw = Math.min(3, boxW - sx);
                    float sVal = (float) sx / Math.max(1, boxW - 1);
                    for (int sy = 0; sy < boxH; sy += 3) {
                        int ch = Math.min(3, boxH - sy);
                        float bVal = 1f - (float) sy / Math.max(1, boxH - 1);
                        ctx.fill(boxX + sx, boxY + sy, boxX + sx + cw, boxY + sy + ch, Color.HSBtoRGB(hue, sVal, bVal) | 0xFF000000);
                    }
                }
                drawHollowRect(ctx, boxX - 1, boxY - 1, boxW + 2, boxH + 2, withAlpha(borderCol, 200));
                int selX = boxX + Math.round(sat * (boxW - 1));
                int selY = boxY + Math.round((1f - bri) * (boxH - 1));
                drawHollowRect(ctx, selX - 2, selY - 2, 5, 5, 0xFFFFFFFF);

                // Vertical Hue strip
                hueX = boxX + boxW + 10;
                hueY = boxY;
                hueW = 16;
                hueH = boxH;
                int[] hueStops = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
                int segH = hueH / 6;
                for (int i = 0; i < 6; i++) {
                    int sy0 = hueY + i * segH;
                    int sy1 = (i == 5) ? hueY + hueH : sy0 + segH;
                    ctx.fillGradient(hueX, sy0, hueX + hueW, sy1, hueStops[i], hueStops[i + 1]);
                }
                drawHollowRect(ctx, hueX - 1, hueY - 1, hueW + 2, hueH + 2, withAlpha(borderCol, 200));
                int hy = hueY + Math.round(hue * (hueH - 1));
                ctx.fill(hueX - 2, hy - 1, hueX + hueW + 2, hy + 1, 0xFFFFFFFF);

                ctx.disableScissor();
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button) {
            if (button != 0) return false;
            if (isIn(mx, my, x + w - 82, y + 5, 36, 14)) {
                enabledSetter.accept(!enabledGetter.get());
                return true;
            }
            if (isIn(mx, my, x + w - 42, y + 5, 32, 14)) {
                expanded = !expanded;
                if (expanded) syncHsbFromColor(colorGetter.get());
                return true;
            }
            int count = CosmeticManager.HALO_COLOR_VALUES.length;
            int gap = 4;
            int swW = (w - 80 - gap * (count - 1)) / count;
            int swY = y + 23;
            for (int i = 0; i < count; i++) {
                int sx = x + 10 + i * (swW + gap);
                if (isIn(mx, my, sx, swY, swW, 12)) {
                    int chosen = CosmeticManager.HALO_COLOR_VALUES[i];
                    syncHsbFromColor(chosen);
                    colorSetter.accept(chosen);
                    return true;
                }
            }
            if (expanded && expandAnim > 0.5f) {
                if (isIn(mx, my, boxX, boxY, boxW, boxH)) {
                    draggingPicker = this;
                    dragPickerMode = 1;
                    updateDrag(mx, my, 1);
                    return true;
                }
                if (isIn(mx, my, hueX, hueY, hueW, hueH)) {
                    draggingPicker = this;
                    dragPickerMode = 2;
                    updateDrag(mx, my, 2);
                    return true;
                }
            }
            return false;
        }

        void updateDrag(int mx, int my, int mode) {
            if (mode == 1) {
                sat = clamp((float) (mx - boxX) / Math.max(1, boxW - 1), 0f, 1f);
                bri = 1f - clamp((float) (my - boxY) / Math.max(1, boxH - 1), 0f, 1f);
            } else if (mode == 2) {
                hue = clamp((float) (my - hueY) / Math.max(1, hueH - 1), 0f, 1f);
            }
            colorSetter.accept(Color.HSBtoRGB(hue, sat, bri) | 0xFF000000);
        }
    }

    private class ActionButtonItem extends GuiItem {
        final String btnLabel;
        final Runnable action;
        long pulseMs = 0L;

        ActionButtonItem(String cat, String label, String desc, String btnLabel, Runnable action) {
            super(cat, label, desc);
            this.btnLabel = btnLabel;
            this.action = action;
        }

        @Override int getHeight() { return 34; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long nowMs, boolean showCat) {
            drawCardBase(ctx, x, y, w, getHeight(), alphaMul);
            drawScaledLabel(ctx, label, x + 10 + Math.round(hoverAnim * 2f), y + 12, withAlpha(COL_TEXT, 255));
            boolean pulsing = (nowMs - pulseMs) < 250L;
            int bw = Math.max(66, font.width(btnLabel) + 18);
            drawPillBtn(ctx, x + w - bw - 8, y + 7, bw, 20, btnLabel, pulsing, mouseX, mouseY);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button) {
            int bw = Math.max(66, font.width(btnLabel) + 18);
            if (button == 0 && isIn(mx, my, x + w - bw - 8, y + 7, bw, 20)) {
                pulseMs = System.currentTimeMillis();
                action.run();
                return true;
            }
            return false;
        }
    }

    // ===================== INLINE TEXT INPUT STATE =====================

    private static final class TextBoxState {
        final String placeholder;
        final int maxLen;
        final boolean liveUpdate;
        final Supplier<String> getter;
        final Consumer<String> setter;
        String text = "";
        int cursor = 0;

        TextBoxState(String placeholder, int maxLen, boolean liveUpdate,
                     Supplier<String> getter, Consumer<String> setter) {
            this.placeholder = placeholder;
            this.maxLen = maxLen;
            this.liveUpdate = liveUpdate;
            this.getter = getter;
            this.setter = setter;
            syncFromGetterIfIdle();
        }

        void syncFromGetterIfIdle() {
            if (getter != null) {
                String g = getter.get();
                this.text = (g != null) ? g : "";
                this.cursor = Math.min(this.cursor, this.text.length());
            }
        }

        void setText(String val) {
            this.text = val != null ? val : "";
            this.cursor = this.text.length();
        }

        void cursorToEnd() {
            this.cursor = this.text.length();
        }

        void insert(String s) {
            if (s == null || s.isEmpty()) return;
            String clean = s.replace("\r", "").replace("\n", "");
            int room = maxLen - text.length();
            if (room <= 0) return;
            if (clean.length() > room) clean = clean.substring(0, room);
            text = text.substring(0, cursor) + clean + text.substring(cursor);
            cursor += clean.length();
            if (liveUpdate) commit();
        }

        boolean handleKey(int key, boolean ctrl, Minecraft mc) {
            if (ctrl && key == GLFW.GLFW_KEY_V && mc != null && mc.keyboardHandler != null) {
                insert(mc.keyboardHandler.getClipboard());
                return true;
            }
            if (ctrl && key == GLFW.GLFW_KEY_C && mc != null && mc.keyboardHandler != null) {
                mc.keyboardHandler.setClipboard(text);
                return true;
            }
            if (ctrl && key == GLFW.GLFW_KEY_BACKSPACE) {
                text = "";
                cursor = 0;
                if (liveUpdate) commit();
                return true;
            }
            if (key == GLFW.GLFW_KEY_BACKSPACE && cursor > 0) {
                text = text.substring(0, cursor - 1) + text.substring(cursor);
                cursor--;
                if (liveUpdate) commit();
                return true;
            }
            if (key == GLFW.GLFW_KEY_DELETE && cursor < text.length()) {
                text = text.substring(0, cursor) + text.substring(cursor + 1);
                if (liveUpdate) commit();
                return true;
            }
            if (key == GLFW.GLFW_KEY_LEFT) {
                cursor = Math.max(0, cursor - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_RIGHT) {
                cursor = Math.min(text.length(), cursor + 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_HOME) {
                cursor = 0;
                return true;
            }
            if (key == GLFW.GLFW_KEY_END) {
                cursor = text.length();
                return true;
            }
            return false;
        }

        void commit() {
            if (setter != null) setter.accept(text);
        }

        void renderBox(GuiGraphicsExtractor ctx, net.minecraft.client.gui.Font font,
                       int x, int y, int w, int h, boolean focused,
                       int accent1, int accent2, int borderCol, int bgCol,
                       int mouseX, int mouseY, long nowMs) {
            boolean hov = isIn(mouseX, mouseY, x, y, w, h);
            drawRoundedRect(ctx, x, y, w, h, withAlpha(bgCol, focused ? 240 : (hov ? 215 : 185)), 4);
            drawRoundedHollowRect(ctx, x, y, w, h, withAlpha(focused ? accent1 : borderCol, focused ? 235 : 140), 4);
            if (focused) {
                drawHGradient(ctx, x + 2, y + h - 2, w - 4, 2, accent1, accent2);
            }

            ctx.enableScissor(x + 4, y + 1, x + w - 6, y + h - 1);
            String disp = text.isEmpty() && !focused ? placeholder : text;
            int col = text.isEmpty() && !focused ? COL_MUTED : COL_TEXT;
            int twAll = font.width(disp);
            int scrollX = Math.max(0, twAll - (w - 14));
            int tx = x + 6 - scrollX;
            int ty = y + (h - 8) / 2;
            ctx.text(font, Component.literal(disp), tx, ty, col);
            if (focused && (nowMs / 450L) % 2L == 0L) {
                int cx = x + 6 + font.width(text.substring(0, Math.min(cursor, text.length()))) - scrollX;
                ctx.fill(cx, ty - 1, cx + 1, ty + 9, accent2);
            }
            ctx.disableScissor();
        }
    }

    // ===================== RENDER PRIMITIVES =====================

    private void drawSwitch(GuiGraphicsExtractor ctx, int x, int y, float anim, float alphaMul) {
        int trackCol = lerpArgb(toggleOff, accent1, clamp(anim, 0f, 1f));
        drawRoundedRect(ctx, x, y, 30, 14, withAlpha(trackCol, (int) (240 * alphaMul)), 7);
        int kx = x + 2 + Math.round(clamp(anim, 0f, 1f) * 16f);
        drawRoundedRect(ctx, kx, y + 2, 10, 10, withAlpha(0xFFF5F7FF, (int) (255 * alphaMul)), 5);
    }

    private void drawPillBtn(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                             String label, boolean active, int mouseX, int mouseY) {
        boolean hov = isIn(mouseX, mouseY, x, y, w, h);
        int bg = active ? accent1 : (hov ? surfaceHover : surfaceBg);
        drawRoundedRect(ctx, x, y, w, h, withAlpha(bg, active ? 130 : (hov ? 235 : 195)), 4);
        drawRoundedHollowRect(ctx, x, y, w, h, withAlpha(active ? accent2 : borderCol, (active || hov) ? 235 : 140), 4);
        int tw = this.font.width(label);
        ctx.text(this.font, Component.literal(label), x + (w - tw) / 2, y + (h - 8) / 2,
                active ? 0xFFFFFFFF : (hov ? COL_TEXT : COL_SUBTEXT));
    }

    private void drawTinyTag(GuiGraphicsExtractor ctx, String tag, int x, int y, float alphaMul) {
        int tw = this.font.width(tag) + 8;
        drawRoundedRect(ctx, x, y, tw, 12, withAlpha(accent1, (int) (45 * alphaMul)), 3);
        ctx.text(this.font, Component.literal(tag), x + 4, y + 2, withAlpha(accent2, (int) (220 * alphaMul)));
    }

    private void drawScaledLabel(GuiGraphicsExtractor ctx, String str, float x, float y, int color) {
        float sc = clamp(LiveModClient.textScale, 0.7f, 1.5f);
        if (Math.abs(sc - 1.0f) < 0.02f) {
            ctx.text(this.font, Component.literal(str), Math.round(x), Math.round(y), color);
            return;
        }
        float adjY = y + (9f * (1f - sc)) / 2f;
        ctx.pose().pushMatrix();
        ctx.pose().translate(x, adjY);
        ctx.pose().scale(sc, sc);
        ctx.text(this.font, Component.literal(str), 0, 0, color);
        ctx.pose().popMatrix();
    }

    private static void drawGradientBorderBox(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                                              int bg, int c1, int c2, int radius, float alphaMul) {
        drawRoundedRect(ctx, x, y, w, h, withAlpha(bg, (int) (((bg >>> 24) & 0xFF) * alphaMul)), radius);
        // 2px crisp gradient border top & bottom + side accents
        drawHGradient(ctx, x + radius, y, Math.max(0, w - radius * 2), 2,
                withAlpha(c1, (int) (235 * alphaMul)), withAlpha(c2, (int) (235 * alphaMul)));
        drawHGradient(ctx, x + radius, y + h - 2, Math.max(0, w - radius * 2), 2,
                withAlpha(c2, (int) (235 * alphaMul)), withAlpha(c1, (int) (235 * alphaMul)));
        ctx.fillGradient(x, y + radius, x + 2, y + h - radius,
                withAlpha(c1, (int) (235 * alphaMul)), withAlpha(c2, (int) (235 * alphaMul)));
        ctx.fillGradient(x + w - 2, y + radius, x + w, y + h - radius,
                withAlpha(c2, (int) (235 * alphaMul)), withAlpha(c1, (int) (235 * alphaMul)));
        drawRoundedHollowRect(ctx, x, y, w, h, withAlpha(lerpArgb(c1, c2, 0.5f), (int) (190 * alphaMul)), radius);
    }

    private static void drawHGradient(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int leftCol, int rightCol) {
        if (w <= 0 || h <= 0) return;
        int steps = Math.min(w, 32);
        int stepW = Math.max(1, w / steps);
        for (int cx = 0; cx < w; cx += stepW) {
            int segW = Math.min(stepW, w - cx);
            float t = (float) cx / Math.max(1, w - 1);
            ctx.fill(x + cx, y, x + cx + segW, y + h, lerpArgb(leftCol, rightCol, t));
        }
    }

    private static boolean isIn(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private static float easeOutQuad(float t) {
        float inv = 1f - clamp(t, 0f, 1f);
        return 1f - inv * inv;
    }

    private static int withAlpha(int col, int alpha) {
        return (col & 0x00FFFFFF) | ((Math.max(0, Math.min(255, alpha))) << 24);
    }

    private static int lerpArgb(int c0, int c1, float t) {
        float f = clamp(t, 0f, 1f);
        int a0 = (c0 >> 24) & 0xFF, r0 = (c0 >> 16) & 0xFF, g0 = (c0 >> 8) & 0xFF, b0 = c0 & 0xFF;
        int a1 = (c1 >> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        return ((int) (a0 + (a1 - a0) * f) << 24) | ((int) (r0 + (r1 - r0) * f) << 16)
                | ((int) (g0 + (g1 - g0) * f) << 8) | (int) (b0 + (b1 - b0) * f);
    }

    private static void drawHollowRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y, x + 1, y + h, color);
        ctx.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static void drawRoundedRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color, int radius) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) { ctx.fill(x, y, x + w, y + h, color); return; }
        ctx.fill(x + r, y, x + w - r, y + h, color);
        ctx.fill(x, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int ins = cornerInset(i, r);
            ctx.fill(x + ins, y + i, x + w - ins, y + i + 1, color);
            ctx.fill(x + ins, y + h - i - 1, x + w - ins, y + h - i, color);
        }
    }

    private static void drawRoundedHollowRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color, int radius) {
        if (w <= 1 || h <= 1) return;
        if (radius <= 0) { drawHollowRect(ctx, x, y, w, h, color); return; }
        int r = Math.min(radius, Math.min(w, h) / 2);
        for (int i = 0; i < r; i++) {
            int ins = cornerInset(i, r);
            ctx.fill(x + ins, y + i, x + w - ins, y + i + 1, color);
            ctx.fill(x + ins, y + h - i - 1, x + w - ins, y + h - i, color);
        }
        ctx.fill(x, y + r, x + 1, y + h - r, color);
        ctx.fill(x + w - 1, y + r, x + w, y + h - r, color);
    }

    private static int cornerInset(int row, int radius) {
        double dy = radius - row - 0.5;
        double dx = Math.sqrt(Math.max(0.0, radius * (double) radius - dy * dy));
        return Math.max(0, (int) Math.ceil(radius - dx));
    }
}
