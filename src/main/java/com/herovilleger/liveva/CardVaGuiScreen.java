package com.herovilleger.liveva;

import com.herovilleger.liveva.api.LiveVaAddon;
import com.herovilleger.liveva.cosmetics.CosmeticData;
import com.herovilleger.liveva.cosmetics.CosmeticManager;
import com.herovilleger.liveva.cosmetics.TextReplacer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Modern Card Config GUI accessible via /va card.
 * Features LiveVA shield logo, 9 selectable TTF/MC fonts, Bold toggle,
 * precomputed SDF anti-aliased corners, Live 3D Cosmetics Doll preview,
 * custom Halo hex input, per-tab scroll memory, right-click Restore Default menu,
 * automatic WCAG contrast across all 8 themes, and built-in Visual Hub.
 */
public class CardVaGuiScreen extends Screen {

    // LiveVA mod logo texture & 100% open-source (SIL OFL) / built-in Minecraft fonts
    private static final Identifier LOGO_TEX = Identifier.fromNamespaceAndPath("liveva", "textures/gui/logo.png");
    private static final String[] FONT_NAMES = {
            "Inter", "Montserrat", "Rajdhani", "Minecraft", "Uniform"
    };
    private static final FontDescription FONT_RAJDHANI_BOLD = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("liveva", "rajdhani_bold"));
    private static final FontDescription[] FONT_DESCS = {
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("liveva", "inter")),
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("liveva", "montserrat")),
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("liveva", "rajdhani")),
            FontDescription.DEFAULT,
            new FontDescription.Resource(Identifier.withDefaultNamespace("uniform"))
    };

    // Precomputed SDF corner coverage LUTs for fast anti-aliased rendering (zero hypot() per frame)
    private static final Map<Integer, float[][]> FILL_COV_LUT = new HashMap<>();
    private static final Map<Integer, float[][]> RING_COV_LUT = new HashMap<>();

    // ===================== ORIGINAL LIVEVA THEME PALETTES =====================
    private static final String[] CARD_THEMES = {
            "LiveVA Aqua", "Neon Mint", "Amethyst", "Sunset Amber", "Rose Quartz", "Arctic Blue", "Obsidian", "Solar Lime"
    };

    private static final int[][] CARD_PALETTES = {
            // 0: LiveVA Aqua (Default - matches LiveVA Shield Logo cyan + warm gold)
            { 0xFF22D3EE, 0xFF67E8F9, 0xFFFBBF24, 0xFF1E5A6E, 0xFF07131B, 0xFF03080D,
              0xFF0B1C27, 0xFF102836, 0xFF050F16, 0xFF163242, 0xFFF0FDFF, 0xFFF0FDFF, 0xFFA5CEDC, 0xFF6B94A6 },
            // 1: Neon Mint
            { 0xFF10B981, 0xFF34D399, 0xFFA7F3D0, 0xFF1A5E48, 0xFF061410, 0xFF020806,
              0xFF0A1F18, 0xFF102B22, 0xFF040E0B, 0xFF15382C, 0xFFECFDF5, 0xFFECFDF5, 0xFFA7D6C4, 0xFF6B9988 },
            // 2: Amethyst
            { 0xFF8B5CF6, 0xFFA78BFA, 0xFFDDD6FE, 0xFF4C3382, 0xFF0E0A1B, 0xFF05030B,
              0xFF161029, 0xFF1F1738, 0xFF090612, 0xFF281E47, 0xFFF5F3FF, 0xFFF5F3FF, 0xFFC8BCE6, 0xFF887CA8 },
            // 3: Sunset Amber
            { 0xFFF59E0B, 0xFFFBBF24, 0xFFFDE68A, 0xFF784E14, 0xFF160E07, 0xFF080502,
              0xFF21160B, 0xFF2E1E0F, 0xFF0E0904, 0xFF3D2814, 0xFFFFFBEB, 0xFFFFFBEB, 0xFFE6CFA3, 0xFFA38C62 },
            // 4: Rose Quartz
            { 0xFFFB7185, 0xFFFDA4AF, 0xFFFFE4E6, 0xFF7A2E3D, 0xFF15090D, 0xFF070305,
              0xFF200E14, 0xFF2C141C, 0xFF0D0508, 0xFF3B1B25, 0xFFFFF1F2, 0xFFFFF1F2, 0xFFE8BBC4, 0xFFA37680 },
            // 5: Arctic Blue
            { 0xFF38BDF8, 0xFF7DD3FC, 0xFFE0F2FE, 0xFF265578, 0xFF070F1B, 0xFF02060C,
              0xFF0C1829, 0xFF12233B, 0xFF050B14, 0xFF192E4A, 0xFFF0F9FF, 0xFFF0F9FF, 0xFFB5D1E8, 0xFF7393AD },
            // 6: Obsidian
            { 0xFFCBD5E1, 0xFFF1F5F9, 0xFFFFFFFF, 0xFF3E4856, 0xFF090B0F, 0xFF030406,
              0xFF11141B, 0xFF191E28, 0xFF07090D, 0xFF232A36, 0xFF0B0E14, 0xFFF8FAFC, 0xFFBAC4D1, 0xFF7D8896 },
            // 7: Solar Lime
            { 0xFF84CC16, 0xFFA3E635, 0xFFD9F99D, 0xFF3F6212, 0xFF091308, 0xFF030702,
              0xFF101E0D, 0xFF172B12, 0xFF060D05, 0xFF213B19, 0xFFF7FEE7, 0xFFF7FEE7, 0xFFC5DDA8, 0xFF809C65 }
    };

    private static final String[] MAIN_CATEGORIES = {
            "General", "Commands", "Party & Text", "Sounds", "Dungeons", "Slayer & Brand", "Cosmetics", "Addons"
    };
    private static final String[] HUB_CATEGORIES = {
            "GUI & Visual"
    };

    // Active Palette
    private int pAccent, pAccentHot, pAccentGlow, pBorder;
    private int pPanelStart, pPanelEnd, pSurface, pBtnSurface, pModalSurface;
    private int pToggleOff, pKnob, pText, pMuted, pDisabled;

    // Layout
    private int winX, winY, winW, winH;
    private int sidebarW, headerH;
    private int contentX, contentY, contentW, contentH;

    // Navigation & Per-Tab Scroll Memory
    private boolean hubMode = false;
    private int selectedMainCat = 0;
    private int selectedHubCat = 0;
    private final float[] mainTabScroll = new float[MAIN_CATEGORIES.length];
    private final float[] hubTabScroll = new float[HUB_CATEGORIES.length];
    private float scroll = 0f;
    private float targetScroll = 0f;
    private float maxScroll = 0f;
    private float catPillY = -1f;
    private boolean draggingScrollbar = false;
    private int scrollbarGrabOffset = 0;

    // Open/Close Animations
    private long openTimeMs = 0L;
    private long lastFrameMs = 0L;
    private boolean isClosing = false;
    private long closeStartMs = 0L;
    private Screen nextScreenOnClose = null;
    private long resetConfirmUntilMs = 0L;

    // Dirty flags
    private boolean configDirty = false;
    private String nickTargetInput = "";
    private String nickAliasInput = "";

    // Custom Sound Alerts UI state
    private String soundTriggerInput = "";
    private String soundPrefixInput = "";
    private String soundSuffixInput = "";
    private LiveModClient.SoundMatchMode soundModeInput = LiveModClient.SoundMatchMode.CONTAINS;
    private String soundSelectedFile = "";
    private float soundRuleVolumeInput = 1.0f;
    private List<String> cachedSoundFiles = new ArrayList<>();
    private int soundFilePage = 0;
    private String soundStatusHint = "";
    private long soundStatusUntilMs = 0L;
    private boolean cosmeticsDirty = false;

    // Items & Active Overlays
    private final List<CardItem> mainItems = new ArrayList<>();
    private final List<CardItem> hubItems = new ArrayList<>();
    private final TextBoxState searchBox = new TextBoxState("Search settings...", 36, false, null, null);
    private TextBoxState focusedBox = null;
    private SliderCard draggingSlider = null;

    // Floating Dropdown Overlay (anchor coords never mutated)
    private DropdownCard openDropdown = null;
    private int ddAnchorX, ddAnchorY, ddDrawX, ddDrawY, ddW, ddH, ddScroll = 0;

    // Right-Click "Restore Default" Context Menu
    private CardItem contextMenuCard = null;
    private int ctxX, ctxY, ctxW = 104, ctxH = 24;

    private String hoverTooltip = null;

    public CardVaGuiScreen() {
        super(Component.literal("LiveVA Card Config"));
    }

    private static Style resolveUiStyle(boolean bold) {
        int idx = Math.max(0, Math.min(FONT_DESCS.length - 1, LiveModClient.cardGuiFont));
        boolean effBold = bold || LiveModClient.cardGuiBold;
        if (idx == 2) { // Rajdhani dedicated bold face
            return Style.EMPTY.withFont(effBold ? FONT_RAJDHANI_BOLD : FONT_DESCS[2]);
        }
        Style s = Style.EMPTY.withFont(FONT_DESCS[idx]);
        return effBold ? s.withBold(Boolean.TRUE) : s;
    }

    private static Component uiText(String s) {
        return Component.literal(s != null ? s : "").withStyle(resolveUiStyle(false));
    }

    private static Component uiBold(String s) {
        return Component.literal(s != null ? s : "").withStyle(resolveUiStyle(true));
    }

    private int uiWidth(String s, boolean bold) {
        if (s == null || s.isEmpty()) return 0;
        return this.font.width(bold ? uiBold(s) : uiText(s));
    }

    private void drawUiText(GuiGraphicsExtractor ctx, String s, int x, int y, int color, boolean bold, boolean shadow) {
        if (s == null || s.isEmpty()) return;
        int safeAlpha = Math.max(20, (color >>> 24) & 0xFF);
        int safeCol = (color & 0x00FFFFFF) | (safeAlpha << 24);
        ctx.text(this.font, bold ? uiBold(s) : uiText(s), x, y, safeCol, shadow);
    }

    private String ellipsize(String s, int maxW, boolean bold) {
        if (s == null || s.isEmpty() || maxW <= 6) return "";
        if (uiWidth(s, bold) <= maxW) return s;
        String dots = "...";
        int dotsW = uiWidth(dots, bold);
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (uiWidth(s.substring(0, mid), bold) + dotsW <= maxW) lo = mid;
            else hi = mid - 1;
        }
        return lo > 0 ? s.substring(0, lo) + dots : dots;
    }

    private List<String> wrapLines(String s, int maxW, int maxLines) {
        List<String> lines = new ArrayList<>();
        if (s == null || s.isEmpty() || maxW <= 20) return lines;
        String[] words = s.split("\\s+");
        StringBuilder cur = new StringBuilder();
        for (String w : words) {
            String candidate = cur.isEmpty() ? w : cur + " " + w;
            if (uiWidth(candidate, false) <= maxW) {
                cur = new StringBuilder(candidate);
            } else {
                if (!cur.isEmpty()) {
                    lines.add(cur.toString());
                    if (lines.size() >= maxLines) {
                        int lastIdx = lines.size() - 1;
                        lines.set(lastIdx, ellipsize(lines.get(lastIdx) + " " + w, maxW, false));
                        return lines;
                    }
                }
                cur = new StringBuilder(uiWidth(w, false) <= maxW ? w : ellipsize(w, maxW, false));
            }
        }
        if (!cur.isEmpty() && lines.size() < maxLines) {
            lines.add(cur.toString());
        }
        return lines;
    }

    private void syncPalette() {
        int idx = Math.max(0, Math.min(CARD_PALETTES.length - 1, LiveModClient.cardGuiTheme));
        int[] p = CARD_PALETTES[idx];
        pAccent = p[0];
        pAccentHot = p[1];
        pAccentGlow = p[2];
        pBorder = p[3];
        pPanelStart = p[4];
        pPanelEnd = p[5];
        pSurface = p[6];
        pBtnSurface = p[7];
        pModalSurface = p[8];
        pToggleOff = p[9];
        pKnob = p[10];
        pText = p[11];
        pMuted = p[12];
        pDisabled = p[13];
    }

    @Override
    protected void init() {
        super.init();
        openTimeMs = System.currentTimeMillis();
        lastFrameMs = openTimeMs;
        syncPalette();
        buildAllItems();
        computeLayout();
    }

    private void computeLayout() {
        openDropdown = null;
        contextMenuCard = null;
        float scale = clamp(LiveModClient.guiScale, 0.70f, 1.45f);
        winW = Math.min(this.width - 24, Math.max(490, Math.round(640 * scale)));
        winH = Math.min(this.height - 24, Math.max(305, Math.round(380 * scale)));
        winX = (this.width - winW) / 2;
        winY = (this.height - winH) / 2;
        sidebarW = Math.max(148, Math.min(176, Math.round(winW * 0.25f)));
        headerH = 46;
        contentX = winX + sidebarW + 14;
        contentY = winY + headerH + 10;
        contentW = winW - sidebarW - 32;
        contentH = winH - headerH - 36;
    }

    private void saveCurrentTabScroll() {
        if (hubMode) hubTabScroll[selectedHubCat] = targetScroll;
        else if (searchBox.text.trim().isEmpty()) mainTabScroll[selectedMainCat] = targetScroll;
    }

    private void restoreCurrentTabScroll() {
        float saved = hubMode ? hubTabScroll[selectedHubCat] : mainTabScroll[selectedMainCat];
        scroll = saved;
        targetScroll = saved;
    }

    private void markConfigDirty() {
        configDirty = true;
    }

    private void markCosmeticDirty() {
        cosmeticsDirty = true;
        CosmeticManager.saveLocalOnly();
    }

    // ===================== BUILD LIVEVA CARD ITEMS =====================

    private void buildAllItems() {
        mainItems.clear();
        hubItems.clear();

        // ---------- GENERAL ----------
        mainItems.add(new SectionPill("General", "CORE UTILITIES"));
        mainItems.add(new ButtonCard("General", "Next-Gen Studio (/va new)", "Try the new Bento Grid, Ctrl+K Spotlight & Sticky 3D Cosmetics Dock GUI",
                "TRY /VA NEW", () -> startCloseTo(new NextGenVaGuiScreen())));
        mainItems.add(new ButtonCard("General", "Cosmetics Studio", "Open your free 3D Cosmetics, animated gradients & self-alias editor",
                "OPEN", () -> {
                    saveCurrentTabScroll();
                    hubMode = false;
                    if (searchBox != null && !searchBox.text.isEmpty()) {
                        searchBox.text = "";
                        searchBox.cursor = 0;
                    }
                    for (int i = 0; i < MAIN_CATEGORIES.length; i++) {
                        if ("Cosmetics".equals(MAIN_CATEGORIES[i])) {
                            selectedMainCat = i;
                            break;
                        }
                    }
                    restoreCurrentTabScroll();
                    openDropdown = null;
                    contextMenuCard = null;
                }));
        mainItems.add(new ButtonCard("General", "HUD Editor (/va hud)", "Drag, scale & toggle LiveVA HUD overlays on your screen",
                "EDIT HUD", () -> {
                    if (minecraft != null) {
                        minecraft.gui.setScreen(new HudEditorScreen(this));
                    }
                }));
        mainItems.add(new ToggleCard("General", "Modrinth Update Notifier", "Checks Modrinth once per session and alerts when a newer LiveVA build is out",
                () -> ModrinthUpdateChecker.checkUpdatesEnabled, v -> { ModrinthUpdateChecker.checkUpdatesEnabled = v; markConfigDirty(); })
                .withReset(() -> { ModrinthUpdateChecker.checkUpdatesEnabled = true; markConfigDirty(); }));
        mainItems.add(new ButtonCard("General", "Check Modrinth Updates Now", "Immediately checks Modrinth for a newer LiveVA version",
                "CHECK", ModrinthUpdateChecker::checkManualAsync));
        mainItems.add(new ButtonCard("General", "LiveVA Public Build", "Remote web sync is disabled in the open-source repository build",
                "INFO", () -> {
                    if (minecraft != null && minecraft.player != null) {
                        minecraft.player.sendSystemMessage(Component.literal("§7[LiveVA] Local-only public build — external links disabled."));
                    }
                }));
        mainItems.add(new ToggleCard("General", "AFK Auto-Reply", "Automatically replies with your AFK message when mentioned or messaged",
                () -> LiveModClient.isAfk, v -> { LiveModClient.isAfk = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.isAfk = false; markConfigDirty(); }));
        // ---------- COMMANDS ----------
        mainItems.add(new SectionPill("Commands", "ALL COMMANDS — 1-CLICK CHANNELS (P • G • PUB • DM)"));
        mainItems.add(new CommandRowCard("Commands", "All Commands (Master)", "1-click Party, Guild, Public, or Private DM toggle for all commands below",
                null, null,
                LiveModClient::isAllCmdsPartyOn, v -> { LiveModClient.setAllCmdsParty(v); markConfigDirty(); },
                LiveModClient::isAllCmdsGuildOn, v -> { LiveModClient.setAllCmdsGuild(v); markConfigDirty(); },
                LiveModClient::isAllCmdsPublicOn, v -> { LiveModClient.setAllCmdsPublic(v); markConfigDirty(); },
                LiveModClient::isAllCmdsDmOn, v -> { LiveModClient.setAllCmdsDm(v); markConfigDirty(); })
                .withReset(() -> {
                    LiveModClient.setAllCmdsParty(true);
                    LiveModClient.setAllCmdsGuild(false);
                    LiveModClient.setAllCmdsPublic(false);
                    LiveModClient.setAllCmdsDm(true);
                    markConfigDirty();
                }));

        mainItems.add(new SectionPill("Commands", "PER-COMMAND CHANNELS (ON • P • G • PUB • DM)"));
        mainItems.add(new CommandRowCard("Commands", "!math", "Evaluates math expressions in chat",
                () -> LiveModClient.mathBot, v -> { LiveModClient.mathBot = v; markConfigDirty(); },
                () -> LiveModClient.mathParty, v -> { LiveModClient.mathParty = v; markConfigDirty(); },
                () -> LiveModClient.mathGuild, v -> { LiveModClient.mathGuild = v; markConfigDirty(); },
                () -> LiveModClient.mathPublic, v -> { LiveModClient.mathPublic = v; markConfigDirty(); },
                () -> LiveModClient.mathDm, v -> { LiveModClient.mathDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.mathBot = true; LiveModClient.mathParty = true; LiveModClient.mathGuild = false; LiveModClient.mathPublic = false; LiveModClient.mathDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "?power / !power", "Magical Power, Power Stone & Tunings",
                () -> LiveModClient.powerCommand, v -> { LiveModClient.powerCommand = v; markConfigDirty(); },
                () -> LiveModClient.powerParty, v -> { LiveModClient.powerParty = v; markConfigDirty(); },
                () -> LiveModClient.powerGuild, v -> { LiveModClient.powerGuild = v; markConfigDirty(); },
                () -> LiveModClient.powerPublic, v -> { LiveModClient.powerPublic = v; markConfigDirty(); },
                () -> LiveModClient.powerDm, v -> { LiveModClient.powerDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.powerCommand = true; LiveModClient.powerParty = true; LiveModClient.powerGuild = false; LiveModClient.powerPublic = false; LiveModClient.powerDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!coins / !purse", "Purse coin balance with anti-spam sync",
                () -> LiveModClient.coinsCommand, v -> { LiveModClient.coinsCommand = v; markConfigDirty(); },
                () -> LiveModClient.coinsParty, v -> { LiveModClient.coinsParty = v; markConfigDirty(); },
                () -> LiveModClient.coinsGuild, v -> { LiveModClient.coinsGuild = v; markConfigDirty(); },
                () -> LiveModClient.coinsPublic, v -> { LiveModClient.coinsPublic = v; markConfigDirty(); },
                () -> LiveModClient.coinsDm, v -> { LiveModClient.coinsDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.coinsCommand = true; LiveModClient.coinsParty = true; LiveModClient.coinsGuild = false; LiveModClient.coinsPublic = false; LiveModClient.coinsDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!bank", "Co-op & Personal bank balance",
                () -> LiveModClient.bankCommand, v -> { LiveModClient.bankCommand = v; markConfigDirty(); },
                () -> LiveModClient.bankParty, v -> { LiveModClient.bankParty = v; markConfigDirty(); },
                () -> LiveModClient.bankGuild, v -> { LiveModClient.bankGuild = v; markConfigDirty(); },
                () -> LiveModClient.bankPublic, v -> { LiveModClient.bankPublic = v; markConfigDirty(); },
                () -> LiveModClient.bankDm, v -> { LiveModClient.bankDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.bankCommand = true; LiveModClient.bankParty = true; LiveModClient.bankGuild = false; LiveModClient.bankPublic = false; LiveModClient.bankDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!cata", "Catacombs level, class, secrets & SPR",
                () -> LiveModClient.cataCommand, v -> { LiveModClient.cataCommand = v; markConfigDirty(); },
                () -> LiveModClient.cataParty, v -> { LiveModClient.cataParty = v; markConfigDirty(); },
                () -> LiveModClient.cataGuild, v -> { LiveModClient.cataGuild = v; markConfigDirty(); },
                () -> LiveModClient.cataPublic, v -> { LiveModClient.cataPublic = v; markConfigDirty(); },
                () -> LiveModClient.cataDm, v -> { LiveModClient.cataDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.cataCommand = true; LiveModClient.cataParty = true; LiveModClient.cataGuild = false; LiveModClient.cataPublic = false; LiveModClient.cataDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!nw / !networth", "Total & unsoulbound SkyBlock networth",
                () -> LiveModClient.nwCommand, v -> { LiveModClient.nwCommand = v; markConfigDirty(); },
                () -> LiveModClient.nwParty, v -> { LiveModClient.nwParty = v; markConfigDirty(); },
                () -> LiveModClient.nwGuild, v -> { LiveModClient.nwGuild = v; markConfigDirty(); },
                () -> LiveModClient.nwPublic, v -> { LiveModClient.nwPublic = v; markConfigDirty(); },
                () -> LiveModClient.nwDm, v -> { LiveModClient.nwDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.nwCommand = true; LiveModClient.nwParty = true; LiveModClient.nwGuild = false; LiveModClient.nwPublic = false; LiveModClient.nwDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!price / !bz", "Live Bazaar & Lowest BIN item prices",
                () -> LiveModClient.priceCommand, v -> { LiveModClient.priceCommand = v; markConfigDirty(); },
                () -> LiveModClient.priceParty, v -> { LiveModClient.priceParty = v; markConfigDirty(); },
                () -> LiveModClient.priceGuild, v -> { LiveModClient.priceGuild = v; markConfigDirty(); },
                () -> LiveModClient.pricePublic, v -> { LiveModClient.pricePublic = v; markConfigDirty(); },
                () -> LiveModClient.priceDm, v -> { LiveModClient.priceDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.priceCommand = true; LiveModClient.priceParty = true; LiveModClient.priceGuild = false; LiveModClient.pricePublic = false; LiveModClient.priceDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!pb", "Fastest S+ Personal Bests (M7, F7, M6, M5)",
                () -> LiveModClient.pbCommand, v -> { LiveModClient.pbCommand = v; markConfigDirty(); },
                () -> LiveModClient.pbParty, v -> { LiveModClient.pbParty = v; markConfigDirty(); },
                () -> LiveModClient.pbGuild, v -> { LiveModClient.pbGuild = v; markConfigDirty(); },
                () -> LiveModClient.pbPublic, v -> { LiveModClient.pbPublic = v; markConfigDirty(); },
                () -> LiveModClient.pbDm, v -> { LiveModClient.pbDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.pbCommand = true; LiveModClient.pbParty = true; LiveModClient.pbGuild = false; LiveModClient.pbPublic = false; LiveModClient.pbDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!rtca / !maxclass", "M7 runs needed for Class Average 50",
                () -> LiveModClient.maxclassCommand, v -> { LiveModClient.maxclassCommand = v; markConfigDirty(); },
                () -> LiveModClient.rtcaParty, v -> { LiveModClient.rtcaParty = v; markConfigDirty(); },
                () -> LiveModClient.rtcaGuild, v -> { LiveModClient.rtcaGuild = v; markConfigDirty(); },
                () -> LiveModClient.rtcaPublic, v -> { LiveModClient.rtcaPublic = v; markConfigDirty(); },
                () -> LiveModClient.rtcaDm, v -> { LiveModClient.rtcaDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.maxclassCommand = true; LiveModClient.rtcaParty = true; LiveModClient.rtcaGuild = false; LiveModClient.rtcaPublic = false; LiveModClient.rtcaDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!who", "Auto-reply template when someone types !who",
                () -> LiveModClient.whoCommand, v -> { LiveModClient.whoCommand = v; markConfigDirty(); },
                () -> LiveModClient.whoParty, v -> { LiveModClient.whoParty = v; markConfigDirty(); },
                () -> LiveModClient.whoGuild, v -> { LiveModClient.whoGuild = v; markConfigDirty(); },
                () -> LiveModClient.whoPublic, v -> { LiveModClient.whoPublic = v; markConfigDirty(); },
                () -> LiveModClient.whoDm, v -> { LiveModClient.whoDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.whoCommand = true; LiveModClient.whoParty = true; LiveModClient.whoGuild = false; LiveModClient.whoPublic = false; LiveModClient.whoDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "!help", "Compact list of enabled bot commands",
                () -> LiveModClient.helpCommand, v -> { LiveModClient.helpCommand = v; markConfigDirty(); },
                () -> LiveModClient.helpParty, v -> { LiveModClient.helpParty = v; markConfigDirty(); },
                () -> LiveModClient.helpGuild, v -> { LiveModClient.helpGuild = v; markConfigDirty(); },
                () -> LiveModClient.helpPublic, v -> { LiveModClient.helpPublic = v; markConfigDirty(); },
                () -> LiveModClient.helpDm, v -> { LiveModClient.helpDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.helpCommand = true; LiveModClient.helpParty = true; LiveModClient.helpGuild = false; LiveModClient.helpPublic = false; LiveModClient.helpDm = true; markConfigDirty(); }));

        // ---------- PARTY & TEXT ----------
        mainItems.add(new SectionPill("Party & Text", "PARTY MANAGEMENT"));
        mainItems.add(new ToggleCard("Party & Text", "Auto-Accept Party", "Automatically accepts party invites from whitelisted players",
                () -> LiveModClient.autoAccept, v -> { LiveModClient.autoAccept = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.autoAccept = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Party & Text", "Auto Welcome", "Sends your welcome template when players join the party",
                () -> LiveModClient.autoWelcome, v -> { LiveModClient.autoWelcome = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.autoWelcome = true; markConfigDirty(); }));

        GroupCard inviteGroup = new GroupCard("Party & Text", "Party Invite Channels (!p)", "Control which chats can trigger automatic party invites (DM ON by default)");
        inviteGroup.addChild(new ToggleCard("Party & Text", "Guild !p Invites", "Allow Guild chat to trigger !p invites",
                () -> LiveModClient.guildP, v -> { LiveModClient.guildP = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.guildP = false; markConfigDirty(); }));
        inviteGroup.addChild(new ToggleCard("Party & Text", "Private !p Invites", "Allow DMs (/msg) to trigger !p invites",
                () -> LiveModClient.privateP, v -> { LiveModClient.privateP = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.privateP = true; markConfigDirty(); }));
        inviteGroup.addChild(new ToggleCard("Party & Text", "Public !p Invites", "Allow Public chat to trigger !p invites",
                () -> LiveModClient.publicP, v -> { LiveModClient.publicP = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.publicP = false; markConfigDirty(); }));
        mainItems.add(inviteGroup);

        mainItems.add(new SectionPill("Party & Text", "MESSAGE TEMPLATES"));
        mainItems.add(new TextCard("Party & Text", "Welcome Template", "Sent on party join (supports {player})",
                "Welcome {player}", 64, false,
                () -> LiveModClient.welcomeTemplate, v -> { LiveModClient.welcomeTemplate = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.welcomeTemplate = "Welcome {player} ( \uFF9F\u25E1\uFF9F)/"; markConfigDirty(); }));
        mainItems.add(new TextCard("Party & Text", "Boom Template", "Sent on Dungeon death (supports {player})",
                "BOOM {player}", 64, false,
                () -> LiveModClient.boomTemplate, v -> { LiveModClient.boomTemplate = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.boomTemplate = "BOOM {player}"; markConfigDirty(); }));
        mainItems.add(new TextCard("Party & Text", "!who Template", "Auto-reply for !who command (supports {player})",
                "Main {player} hu!", 64, false,
                () -> LiveModClient.whoTemplate, v -> { LiveModClient.whoTemplate = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.whoTemplate = "Main {player} hu!"; markConfigDirty(); }));
        mainItems.add(new TextCard("Party & Text", "AFK Reply Template", "Sent automatically when AFK Auto-Reply is enabled",
                "afk hu", 64, false,
                () -> LiveModClient.afkTemplate, v -> { LiveModClient.afkTemplate = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.afkTemplate = "afk hu"; markConfigDirty(); }));

        // ---------- SOUNDS ----------
        cachedSoundFiles = LiveModClient.listAvailableSoundFiles();
        if (soundSelectedFile.isEmpty() && !cachedSoundFiles.isEmpty()) {
            soundSelectedFile = cachedSoundFiles.get(0);
        }
        mainItems.add(new SectionPill("Sounds", "CUSTOM SOUND ALERTS (NO COLOUR)"));
        mainItems.add(new SliderCard("Sounds", "Master Sound Volume",
                "Global volume multiplier for all custom sound alerts (0.00x - 1.50x)",
                0.0f, 1.50f, 0.05f, "x",
                () -> LiveModClient.customSoundMasterVolume,
                v -> { LiveModClient.customSoundMasterVolume = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.customSoundMasterVolume = 1.0f; markConfigDirty(); }));
        mainItems.add(new SoundBuilderCard("Sounds"));
        mainItems.add(new SectionPill("Sounds", "ACTIVE SOUND ALERTS"));
        mainItems.add(new SoundRulesListCard("Sounds"));

        // ---------- DUNGEONS ----------
        mainItems.add(new SectionPill("Dungeons", "DUNGEON UTILITIES"));
        GroupCard dtGroup = new GroupCard("Dungeons", "!dt Downtime Alerts", "Alerts with Title, Sound & Party Reminder at end of run when someone types !dt");
        dtGroup.addChild(new ToggleCard("Dungeons", "Enable !dt Alerts", "Tracks !dt / !downtime requests in Party Chat and alerts at run end",
                () -> DowntimeManager.dtAlertEnabled, v -> { DowntimeManager.dtAlertEnabled = v; markConfigDirty(); })
                .withReset(() -> { DowntimeManager.dtAlertEnabled = true; markConfigDirty(); }));
        dtGroup.addChild(new ToggleCard("Dungeons", "Party Chat DT Reminder", "Sends a single Downtime Reminder to Party Chat at end of run",
                () -> DowntimeManager.dtPartyRemind, v -> { DowntimeManager.dtPartyRemind = v; markConfigDirty(); })
                .withReset(() -> { DowntimeManager.dtPartyRemind = true; markConfigDirty(); }));
        dtGroup.addChild(new ToggleCard("Dungeons", "Play DT Alert Sound", "Plays a chime when the Downtime Alert triggers at end of run",
                () -> DowntimeManager.dtPlaySound, v -> { DowntimeManager.dtPlaySound = v; markConfigDirty(); })
                .withReset(() -> { DowntimeManager.dtPlaySound = true; markConfigDirty(); }));
        mainItems.add(dtGroup);
        mainItems.add(new ToggleCard("Dungeons", "Smart PF Join Card", "Shows clickable [PV] [KICK] [MSG] + Cata/SPR/MP/PB when players join PF",
                () -> LiveModClient.pfSmartCard, v -> { LiveModClient.pfSmartCard = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.pfSmartCard = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "Trusted Friend Party Cmds", "Whitelisted friends can run !warp, !pt, !allinv, !f1-f7, !m1-m7 in Party Chat",
                () -> LiveModClient.trustedPartyCmds, v -> { LiveModClient.trustedPartyCmds = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.trustedPartyCmds = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "Boom Death Bot", "Sends your boom message when a teammate dies in Dungeons",
                () -> LiveModClient.deathBot, v -> { LiveModClient.deathBot = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.deathBot = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "Chest Profit/Loss (Local)", "Displays local SkyBlock dungeon chest profit in chat",
                () -> LiveModClient.showChestProfit, v -> { LiveModClient.showChestProfit = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.showChestProfit = true; markConfigDirty(); }));

        mainItems.add(new SectionPill("Dungeons", "CHEST FLEX CHANNELS"));
        mainItems.add(new ToggleCard("Dungeons", "Chest Flex (Public)", "Broadcasts dungeon chest pulls to Public chat",
                () -> LiveModClient.chestAll, v -> { LiveModClient.chestAll = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.chestAll = false; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "Chest Flex (Party)", "Broadcasts dungeon chest pulls to Party chat",
                () -> LiveModClient.chestParty, v -> { LiveModClient.chestParty = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.chestParty = false; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "Chest Flex (Guild)", "Broadcasts dungeon chest pulls to Guild chat",
                () -> LiveModClient.chestGuild, v -> { LiveModClient.chestGuild = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.chestGuild = false; markConfigDirty(); }));

        // ---------- SLAYER & BRAND ----------
        mainItems.add(new SectionPill("Slayer & Brand", "PRICE-ALERT WATCHDOG (/va watch)"));
        GroupCard watchGroup = new GroupCard("Slayer & Brand", "Live Price Watchdog", "Alert on movable Price Watch HUD (/va hud) + Sound when BZ/AH items hit target");
        watchGroup.addChild(new ToggleCard("Slayer & Brand", "Enable Price Watchdog", "Checks your watched items every 20s against live Bazaar & AH prices",
                () -> PriceWatchManager.enabled, v -> { PriceWatchManager.enabled = v; markConfigDirty(); })
                .withReset(() -> { PriceWatchManager.enabled = true; markConfigDirty(); }));
        watchGroup.addChild(new ButtonCard("Slayer & Brand", "Move Price Watch HUD", "Drag & scale the Price Watchdog Alert overlay on your screen (/va hud)",
                "MOVE HUD", () -> {
                    if (minecraft != null) {
                        minecraft.gui.setScreen(new HudEditorScreen(this));
                    }
                }));
        watchGroup.addChild(new ButtonCard("Slayer & Brand", "List Watched Items", "Prints all active price alerts with live current price",
                "LIST", () -> PriceWatchManager.printListToChat(Minecraft.getInstance(), null)));
        watchGroup.addChild(new ButtonCard("Slayer & Brand", "Clear All Watches", "Removes every active price watch rule",
                "CLEAR", () -> {
                    int n = PriceWatchManager.clearAll();
                    if (minecraft != null && minecraft.player != null) {
                        minecraft.player.sendSystemMessage(Component.literal("§a[LiveVA] Cleared §e" + n + " §aprice watch(es)."));
                    }
                }));
        mainItems.add(watchGroup);

        mainItems.add(new SectionPill("Slayer & Brand", "SLAYER & RNG FLEX"));
        mainItems.add(new ToggleCard("Slayer & Brand", "Slayer Flex (Public)", "Flexes rare slayer drops into Public chat",
                () -> LiveModClient.chatAll, v -> { LiveModClient.chatAll = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.chatAll = false; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Slayer & Brand", "Slayer Flex (Party)", "Flexes rare slayer drops into Party chat",
                () -> LiveModClient.chatParty, v -> { LiveModClient.chatParty = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.chatParty = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Slayer & Brand", "Slayer Flex (Guild)", "Flexes rare slayer drops into Guild chat",
                () -> LiveModClient.chatGuild, v -> { LiveModClient.chatGuild = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.chatGuild = false; markConfigDirty(); }));

        mainItems.add(new SectionPill("Slayer & Brand", "BRANDING"));
        mainItems.add(new ToggleCard("Slayer & Brand", "[LiveVA] Tag Prefix", "Prepends [LiveVA] to automated bot chat messages",
                () -> LiveModClient.showAds, v -> { LiveModClient.showAds = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.showAds = false; markConfigDirty(); }));

        // ---------- COSMETICS ----------
        CosmeticData d = CosmeticManager.selfCosmetics;
        mainItems.add(new PreviewBannerCard("Cosmetics"));
        mainItems.add(new ButtonCard("Cosmetics", "Local Cosmetics Storage",
                "Cosmetics are saved locally in config/liveva_cosmetics.json",
                "SAVE", () -> {
                    cosmeticsDirty = false;
                    CosmeticManager.saveAndSyncSelf();
                }));

        mainItems.add(new SectionPill("Cosmetics", "NAME COLOR & ANIMATION"));
        mainItems.add(new DropdownCard("Cosmetics", "Name Gradient Preset", "Built-in gradient synced live to all LiveVA users",
                CosmeticManager.NAME_COLOR_NAMES,
                () -> {
                    String base = TextReplacer.stripAnimPrefix(d.nameColor != null ? d.nameColor : "");
                    if (base.isEmpty()) return 0;
                    for (int i = 1; i < CosmeticManager.NAME_COLOR_VALUES.length; i++) {
                        if (CosmeticManager.NAME_COLOR_VALUES[i].equalsIgnoreCase(base)) return i;
                    }
                    return -1; // Shows "CUSTOM" instead of "OFF"
                },
                idx -> {
                    d.nameColor = (idx == 0) ? ""
                            : TextReplacer.setAnimatedColor(CosmeticManager.NAME_COLOR_VALUES[idx], TextReplacer.isAnimatedColor(d.nameColor));
                    markCosmeticDirty();
                }).withReset(() -> { d.nameColor = ""; markCosmeticDirty(); }));
        mainItems.add(new SegmentCard("Cosmetics", "Gradient Motion", "Switch between static gradient or zero-lag flowing animation",
                "STATIC", "ANIMATED",
                () -> TextReplacer.isAnimatedColor(d.nameColor),
                anim -> {
                    d.nameColor = TextReplacer.setAnimatedColor(d.nameColor, anim);
                    markCosmeticDirty();
                }).withReset(() -> { d.nameColor = TextReplacer.setAnimatedColor(d.nameColor, false); markCosmeticDirty(); }));
        mainItems.add(new TextCard("Cosmetics", "Custom Gradient / Hex", "Use #HEX, #HEX1@60:#HEX2@100, or anim:#00FFFF:#FFAA00",
                "anim:#00FFFF:#FFAA00:#00FFFF", 64, false,
                () -> d.nameColor, val -> { d.nameColor = val; markCosmeticDirty(); })
                .withSwatch(() -> TextReplacer.samplePreviewSwatchArgb(d.nameColor, pBtnSurface))
                .withReset(() -> { d.nameColor = ""; markCosmeticDirty(); }));

        mainItems.add(new SectionPill("Cosmetics", "SHADOW COLOR & GLOW"));
        mainItems.add(new DropdownCard("Cosmetics", "Shadow Color Preset", "Custom text drop-shadow synced live across Chat, Tab & NameTag",
                CosmeticManager.SHADOW_COLOR_NAMES,
                () -> {
                    String raw = d.shadowColor != null ? d.shadowColor : "";
                    if (TextReplacer.isAutoShadow(raw)) return 0;
                    if (TextReplacer.isNoShadow(raw)) return 1;
                    String base = TextReplacer.stripAnimPrefix(raw);
                    for (int i = 2; i < CosmeticManager.SHADOW_COLOR_VALUES.length; i++) {
                        if (CosmeticManager.SHADOW_COLOR_VALUES[i].equalsIgnoreCase(base)) return i;
                    }
                    return -1; // Shows "CUSTOM"
                },
                idx -> {
                    if (idx <= 0) {
                        d.shadowColor = "";
                    } else if (idx == 1) {
                        d.shadowColor = "none";
                    } else {
                        d.shadowColor = TextReplacer.setAnimatedShadow(
                                CosmeticManager.SHADOW_COLOR_VALUES[idx],
                                TextReplacer.isAnimatedColor(d.shadowColor));
                    }
                    markCosmeticDirty();
                }).withReset(() -> { d.shadowColor = ""; markCosmeticDirty(); }));
        mainItems.add(new SegmentCard("Cosmetics", "Shadow Motion", "Switch between static drop-shadow or flowing animated shadow glow",
                "STATIC", "ANIMATED",
                () -> TextReplacer.isAnimatedColor(d.shadowColor),
                anim -> {
                    d.shadowColor = TextReplacer.setAnimatedShadow(d.shadowColor, anim);
                    markCosmeticDirty();
                }).withReset(() -> { d.shadowColor = TextReplacer.setAnimatedShadow(d.shadowColor, false); markCosmeticDirty(); }));
        mainItems.add(new TextCard("Cosmetics", "Custom Shadow / Hex", "Use auto, none, #HEX, #HEX1@60:#HEX2@100, or anim:#00E5FF:#FF007F",
                "anim:#00E5FF:#FF007F", 64, false,
                () -> d.shadowColor, val -> { d.shadowColor = val; markCosmeticDirty(); })
                .withSwatch(() -> TextReplacer.samplePreviewSwatchArgb(d.shadowColor, pBtnSurface))
                .withReset(() -> { d.shadowColor = ""; markCosmeticDirty(); }));

        mainItems.add(new TextCard("Cosmetics", "Self-Only Custom Alias", "Visible ONLY to you; friends still see your real IGN + colors",
                "&b&lLive&6&lBhai", 48, true,
                () -> d.customName, val -> { d.customName = val; markCosmeticDirty(); })
                .withReset(() -> { d.customName = ""; markCosmeticDirty(); }));

        GroupCard localNickGroup = new GroupCard("Cosmetics", "Local Player Nicknames",
                "Rename ANY player locally (only visible to you) — or use /va nick <IGN> <Alias>");
        localNickGroup.addChild(new TextCard("Cosmetics", "Target Player IGN", "Real Minecraft username of the player you want to rename",
                "PlayerIGN", 32, false,
                () -> nickTargetInput, val -> nickTargetInput = val)
                .withReset(() -> nickTargetInput = ""));
        localNickGroup.addChild(new TextCard("Cosmetics", "Local Custom Alias (& codes)", "Supports & color codes; leave empty or type 'off' to remove",
                "&b&lFriend", 48, true,
                () -> nickAliasInput, val -> nickAliasInput = val)
                .withReset(() -> nickAliasInput = ""));
        localNickGroup.addChild(new ButtonCard("Cosmetics", "Apply / Remove Local Nick",
                "Saves locally to liveva_local_nicks.json (never sent to other players)", "APPLY", () -> {
            String target = nickTargetInput != null ? nickTargetInput.trim() : "";
            if (target.isEmpty()) {
                if (minecraft != null && minecraft.player != null) {
                    minecraft.player.sendSystemMessage(Component.literal("§c[LiveVA] Enter a Target Player IGN first."));
                }
                return;
            }
            boolean applied = CosmeticManager.setLocalNick(target, nickAliasInput);
            if (minecraft != null && minecraft.player != null) {
                if (applied) {
                    minecraft.player.sendSystemMessage(Component.literal("§a[LiveVA] Local nick set (only visible to you): §f" + target + " §7➔ ")
                            .append(CosmeticManager.buildLocalNickPreview(nickAliasInput)));
                } else {
                    minecraft.player.sendSystemMessage(Component.literal("§a[LiveVA] Removed local nickname for §e" + target + "§a."));
                }
            }
        }));
        localNickGroup.addChild(new ButtonCard("Cosmetics", "List Active Local Nicks",
                "Prints all client-side player nicknames into chat", "LIST", () -> {
            if (minecraft != null && minecraft.player != null) {
                Map<String, String> nicks = CosmeticManager.getLocalNicksSnapshot();
                if (nicks.isEmpty()) {
                    minecraft.player.sendSystemMessage(Component.literal("§7[LiveVA] No local player nicknames set."));
                } else {
                    minecraft.player.sendSystemMessage(Component.literal("§d§lLiveVA Local Nicknames (" + nicks.size() + "):"));
                    for (Map.Entry<String, String> e : nicks.entrySet()) {
                        minecraft.player.sendSystemMessage(Component.literal("§8• §f" + e.getKey() + " §7➔ ")
                                .append(CosmeticManager.buildLocalNickPreview(e.getValue())));
                    }
                }
            }
        }));
        localNickGroup.addChild(new ButtonCard("Cosmetics", "Clear All Local Nicks",
                "Removes every client-side player nickname", "CLEAR", () -> {
            int cleared = CosmeticManager.clearLocalNicks();
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.sendSystemMessage(Component.literal("§a[LiveVA] Cleared §e" + cleared + " §alocal player nickname(s)."));
            }
        }));
        mainItems.add(localNickGroup);

        GroupCard styleGroup = new GroupCard("Cosmetics", "Text Style, Rank & Badge", "Bold, Italic, Hypixel rank hiding & Tab/NameTag badge");
        styleGroup.addChild(new ToggleCard("Cosmetics", "Bold Name", "Renders your IGN in Bold across Chat, Tab & NameTag",
                () -> d.nameBold, v -> { d.nameBold = v; markCosmeticDirty(); })
                .withReset(() -> { d.nameBold = false; markCosmeticDirty(); }));
        styleGroup.addChild(new ToggleCard("Cosmetics", "Italic Name", "Renders your IGN in Italic across Chat, Tab & NameTag",
                () -> d.nameItalic, v -> { d.nameItalic = v; markCosmeticDirty(); })
                .withReset(() -> { d.nameItalic = false; markCosmeticDirty(); }));
        styleGroup.addChild(new ToggleCard("Cosmetics", "Hide My Hypixel Rank", "Hides [VIP]/[MVP+]/[MVP++] before your IGN for LiveVA users",
                () -> d.hideRank, v -> { d.hideRank = v; markCosmeticDirty(); })
                .withReset(() -> { d.hideRank = false; markCosmeticDirty(); }));
        styleGroup.addChild(new DropdownCard("Cosmetics", "Badge Preset", "Quick badge shown before your name in Tab List & NameTag",
                new String[]{"Off", "LiveVA", "VIP", "PRO", "Heart"},
                () -> {
                    if (d.badgeText == null || d.badgeText.isEmpty()) return 0;
                    for (int i = 1; i < CosmeticManager.BADGE_PRESETS.length; i++) {
                        if (CosmeticManager.BADGE_PRESETS[i].equals(d.badgeText)) return i;
                    }
                    return -1; // Shows "CUSTOM"
                },
                idx -> { d.badgeText = CosmeticManager.BADGE_PRESETS[idx]; markCosmeticDirty(); })
                .withReset(() -> { d.badgeText = ""; markCosmeticDirty(); }));
        styleGroup.addChild(new TextCard("Cosmetics", "Custom Badge (& codes)", "Custom Tab & NameTag prefix with & color codes",
                "&d[King]", 24, true,
                () -> d.badgeText, val -> { d.badgeText = val; markCosmeticDirty(); })
                .withReset(() -> { d.badgeText = ""; markCosmeticDirty(); }));
        mainItems.add(styleGroup);

        mainItems.add(new SectionPill("Cosmetics", "3D MODEL & LAYERS"));
        mainItems.add(new SliderCard("Cosmetics", "Player Body Scale", "Smoothly scales your player model (0.30x to 2.20x)",
                0.30f, 2.20f, 0.05f, "x",
                () -> Math.abs(d.sizeY),
                val -> {
                    float sign = d.isFlipped() ? -1f : 1f;
                    d.sizeX = val;
                    d.sizeZ = val;
                    d.sizeY = val * sign;
                    markCosmeticDirty();
                }).withReset(() -> { d.sizeX = 1.0f; d.sizeY = 1.0f; d.sizeZ = 1.0f; markCosmeticDirty(); }));
        mainItems.add(new SegmentCard("Cosmetics", "Player Orientation", "Render your player right-side up or Dinnerbone flipped",
                "NORMAL", "FLIPPED",
                d::isFlipped,
                flip -> {
                    float mag = Math.abs(d.sizeY);
                    d.sizeY = flip ? -mag : mag;
                    markCosmeticDirty();
                }).withReset(() -> { d.sizeY = Math.abs(d.sizeY); markCosmeticDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "3D Floating Halo", "Renders an animated 3D halo above your head",
                () -> d.showHalo, v -> { d.showHalo = v; markCosmeticDirty(); })
                .withReset(() -> { d.showHalo = false; markCosmeticDirty(); }));
        mainItems.add(new DropdownCard("Cosmetics", "Halo Color Preset", "Choose a built-in 3D Halo neon glow color",
                CosmeticManager.HALO_COLOR_NAMES,
                () -> {
                    int rgb = d.haloColor & 0xFFFFFF;
                    for (int i = 0; i < CosmeticManager.HALO_COLOR_VALUES.length; i++) {
                        if ((CosmeticManager.HALO_COLOR_VALUES[i] & 0xFFFFFF) == rgb) return i;
                    }
                    return -1; // Shows "CUSTOM"
                },
                idx -> {
                    d.haloColor = CosmeticManager.HALO_COLOR_VALUES[idx];
                    d.showHalo = true;
                    markCosmeticDirty();
                }).withReset(() -> { d.haloColor = 0xFF00E5FF; markCosmeticDirty(); }));
        mainItems.add(new TextCard("Cosmetics", "Custom Halo Hex (#RRGGBB)", "Enter any custom RGB hex color for your 3D Halo",
                "#00E5FF", 7, false,
                () -> String.format(Locale.ROOT, "#%06X", d.haloColor & 0xFFFFFF),
                val -> {
                    int parsed = CosmeticManager.parseColorInput(val);
                    if (parsed != -1) {
                        d.haloColor = parsed;
                        d.showHalo = true;
                        markCosmeticDirty();
                    }
                }).withSwatch(() -> d.haloColor | 0xFF000000)
                .withReset(() -> { d.haloColor = 0xFF00E5FF; markCosmeticDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Dragon Wings", "Renders animated Ender Dragon wings on your back",
                () -> d.showWings, v -> { d.showWings = v; markCosmeticDirty(); })
                .withReset(() -> { d.showWings = false; markCosmeticDirty(); }));
        mainItems.add(new SliderCard("Cosmetics", "Dragon Wings Scale", "Adjusts the size of your Dragon Wings (0.40x to 2.00x)",
                0.40f, 2.00f, 0.05f, "x",
                () -> d.wingsScale,
                val -> { d.wingsScale = val; d.showWings = true; markCosmeticDirty(); })
                .withReset(() -> { d.wingsScale = 1.0f; markCosmeticDirty(); }));
        mainItems.add(new DropdownCard("Cosmetics", "3D Particle Aura", "Free orbiting 3D particle aura synced live to all LiveVA users",
                CosmeticManager.AURA_NAMES,
                () -> {
                    String cur = d.auraType != null ? d.auraType : "";
                    for (int i = 0; i < CosmeticManager.AURA_VALUES.length; i++) {
                        if (CosmeticManager.AURA_VALUES[i].equalsIgnoreCase(cur)) return i;
                    }
                    return 0;
                },
                idx -> {
                    d.auraType = CosmeticManager.AURA_VALUES[Math.max(0, Math.min(CosmeticManager.AURA_VALUES.length - 1, idx))];
                    markCosmeticDirty();
                }).withReset(() -> { d.auraType = ""; markCosmeticDirty(); }));
        mainItems.add(new ButtonCard("Cosmetics", "Share Cosmetic Preset Code", "Copies a 1-click LV1-... code of your exact style to clipboard",
                "COPY CODE", () -> {
                    String code = CosmeticManager.exportShareCode(d);
                    if (minecraft != null && minecraft.keyboardHandler != null) {
                        minecraft.keyboardHandler.setClipboard(code);
                    }
                    if (minecraft != null && minecraft.player != null) {
                        minecraft.player.sendSystemMessage(Component.literal("§a[LiveVA] Share Code copied: §b" + code));
                    }
                }));
        mainItems.add(new ButtonCard("Cosmetics", "Import Preset from Clipboard", "Applies a friend's LV1-... cosmetic preset code from your clipboard",
                "IMPORT", () -> {
                    String clip = (minecraft != null && minecraft.keyboardHandler != null)
                            ? minecraft.keyboardHandler.getClipboard() : "";
                    boolean ok = CosmeticManager.importShareCode(clip);
                    if (minecraft != null && minecraft.player != null) {
                        minecraft.player.sendSystemMessage(Component.literal(ok
                                ? "§a[LiveVA] Imported & synced cosmetic preset from clipboard!"
                                : "§c[LiveVA] Clipboard does not contain a valid LV1-... preset code."));
                    }
                }));

        GroupCard visGroup = new GroupCard("Cosmetics", "Visibility Settings", "Control which cosmetic layers render locally");
        visGroup.addChild(new ToggleCard("Cosmetics", "Enable All Cosmetics", "Master switch for all LiveVA cosmetics",
                () -> CosmeticManager.cosmeticsEnabled, v -> { CosmeticManager.cosmeticsEnabled = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); })
                .withReset(() -> { CosmeticManager.cosmeticsEnabled = true; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));
        visGroup.addChild(new ToggleCard("Cosmetics", "Show Player Sizes", "Render custom scales & flips on players",
                () -> CosmeticManager.renderSizes, v -> { CosmeticManager.renderSizes = v; markConfigDirty(); })
                .withReset(() -> { CosmeticManager.renderSizes = true; markConfigDirty(); }));
        visGroup.addChild(new ToggleCard("Cosmetics", "Show 3D Halos", "Render 3D floating halos above players",
                () -> CosmeticManager.renderHalos, v -> { CosmeticManager.renderHalos = v; markConfigDirty(); })
                .withReset(() -> { CosmeticManager.renderHalos = true; markConfigDirty(); }));
        visGroup.addChild(new ToggleCard("Cosmetics", "Show Dragon Wings", "Render Ender Dragon wings on players",
                () -> CosmeticManager.renderWings, v -> { CosmeticManager.renderWings = v; markConfigDirty(); })
                .withReset(() -> { CosmeticManager.renderWings = true; markConfigDirty(); }));
        visGroup.addChild(new ToggleCard("Cosmetics", "Show 3D Particle Auras", "Render orbiting 3D particle auras around LiveVA players",
                () -> CosmeticManager.renderAuras, v -> { CosmeticManager.renderAuras = v; markConfigDirty(); })
                .withReset(() -> { CosmeticManager.renderAuras = true; markConfigDirty(); }));
        visGroup.addChild(new ToggleCard("Cosmetics", "Show Custom Badges", "Render custom badges in Tab & NameTags",
                () -> CosmeticManager.renderBadges, v -> { CosmeticManager.renderBadges = v; markConfigDirty(); })
                .withReset(() -> { CosmeticManager.renderBadges = true; markConfigDirty(); }));
        visGroup.addChild(new ToggleCard("Cosmetics", "Show Name Colors & Text", "Render gradient/colored IGNs everywhere",
                () -> CosmeticManager.renderCustomNames, v -> { CosmeticManager.renderCustomNames = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); })
                .withReset(() -> { CosmeticManager.renderCustomNames = true; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));
        visGroup.addChild(new ToggleCard("Cosmetics", "Show Own NameTag (F5)", "Shows your badge & colored nametag in third person",
                () -> CosmeticManager.showOwnNameTag, v -> { CosmeticManager.showOwnNameTag = v; markConfigDirty(); })
                .withReset(() -> { CosmeticManager.showOwnNameTag = true; markConfigDirty(); }));
        visGroup.addChild(new ToggleCard("Cosmetics", "Hide All Hypixel Ranks", "Locally hides Hypixel rank tags for everyone",
                () -> CosmeticManager.hideAllHypixelRanks, v -> { CosmeticManager.hideAllHypixelRanks = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); })
                .withReset(() -> { CosmeticManager.hideAllHypixelRanks = false; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));
        mainItems.add(visGroup);

        // ---------- ADDONS ----------
        mainItems.add(new SectionPill("Addons", "EXTERNAL LIVEVA ADDONS"));
        List<LiveVaAddon> addons = LiveModClient.getLoadedAddons();
        if (addons.isEmpty()) {
            mainItems.add(new ButtonCard("Addons", "No Addons Detected", "Drop LiveVA addon JARs into your mods folder to manage them here",
                    "RELOAD", () -> CosmeticManager.fetchAllAsync(true)));
        } else {
            for (LiveVaAddon addon : addons) {
                mainItems.add(new ToggleCard("Addons", addon.getAddonName(),
                        "External LiveVA addon (" + addon.getClass().getSimpleName() + ")",
                        addon::isEnabled, v -> {
                            if (addon.isEnabled() != v) addon.toggle();
                        }));
            }
        }
        mainItems.add(new SectionPill("Addons", "CLOUD TOOLS"));
        mainItems.add(new ButtonCard("Addons", "Refresh Cosmetics Registry", "Immediately download latest synced cosmetics from server",
                "REFRESH", () -> CosmeticManager.fetchAllAsync(true)));
        mainItems.add(new ButtonCard("Addons", "Recent Cosmetics Logs", "Print recent cosmetic changes into chat",
                "LOGS", () -> CosmeticManager.fetchRecentChangesAsync(Minecraft.getInstance())));

        // ---------- HUB: GUI & VISUAL ----------
        hubItems.add(new DropdownCard("GUI & Visual", "GUI Theme", "Choose the LiveVA Card config color palette",
                CARD_THEMES,
                () -> Math.max(0, Math.min(CARD_THEMES.length - 1, LiveModClient.cardGuiTheme)),
                idx -> {
                    LiveModClient.cardGuiTheme = idx;
                    syncPalette();
                    markConfigDirty();
                }).withReset(() -> { LiveModClient.cardGuiTheme = 5; syncPalette(); markConfigDirty(); }));
        hubItems.add(new DropdownCard("GUI & Visual", "GUI Font", "Choose from 5 open-source & Minecraft UI fonts",
                FONT_NAMES,
                () -> Math.max(0, Math.min(FONT_NAMES.length - 1, LiveModClient.cardGuiFont)),
                idx -> {
                    LiveModClient.cardGuiFont = idx;
                    markConfigDirty();
                }).withReset(() -> { LiveModClient.cardGuiFont = 4; markConfigDirty(); }));
        hubItems.add(new ToggleCard("GUI & Visual", "Bold UI Text", "Makes all GUI labels, descriptions & controls Bold",
                () -> LiveModClient.cardGuiBold,
                v -> { LiveModClient.cardGuiBold = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.cardGuiBold = true; markConfigDirty(); }));
        hubItems.add(new SliderCard("GUI & Visual", "GUI Opacity", "Controls config panel transparency",
                0.45f, 1.00f, 0.05f, "",
                () -> LiveModClient.cardGuiOpacity,
                val -> { LiveModClient.cardGuiOpacity = val; markConfigDirty(); })
                .withReset(() -> { LiveModClient.cardGuiOpacity = 0.88f; markConfigDirty(); }));
        hubItems.add(new SliderCard("GUI & Visual", "UI Scale", "Scales the LiveVA Card config screen",
                0.70f, 1.40f, 0.05f, "",
                () -> LiveModClient.guiScale,
                val -> { LiveModClient.guiScale = val; markConfigDirty(); computeLayout(); })
                .withReset(() -> { LiveModClient.guiScale = 1.0f; markConfigDirty(); computeLayout(); }));
        hubItems.add(new SliderCard("GUI & Visual", "Animation Speed", "Controls transition responsiveness",
                0.20f, 1.50f, 0.05f, "",
                () -> LiveModClient.cardAnimSpeed,
                val -> { LiveModClient.cardAnimSpeed = val; markConfigDirty(); })
                .withReset(() -> { LiveModClient.cardAnimSpeed = 0.70f; markConfigDirty(); }));
        hubItems.add(new ToggleCard("GUI & Visual", "Outline / Shadow", "Adds glowing accent border around the config panel",
                () -> LiveModClient.cardOutlineShadow,
                v -> { LiveModClient.cardOutlineShadow = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.cardOutlineShadow = true; markConfigDirty(); }));

        hubItems.add(new ButtonCard("GUI & Visual", "Upload & Sync Cosmetics", "Push your current cosmetics live to all LiveVA players",
                "SYNC", () -> {
                    cosmeticsDirty = false;
                    CosmeticManager.saveAndSyncSelf();
                }));
    }

    private List<CardItem> getVisibleItems() {
        List<CardItem> out = new ArrayList<>();
        if (hubMode) {
            String activeCat = HUB_CATEGORIES[selectedHubCat];
            for (CardItem item : hubItems) {
                if (item.category.equals(activeCat)) out.add(item);
            }
            return out;
        }
        String q = searchBox.text.trim().toLowerCase(Locale.ROOT);
        if (!q.isEmpty()) {
            // Flatten GroupCards cleanly during search so duplicates never appear
            for (CardItem item : mainItems) {
                if (item instanceof SectionPill || item instanceof PreviewBannerCard) continue;
                if (item instanceof GroupCard g) {
                    boolean groupMatches = g.matches(q);
                    for (CardItem c : g.children) {
                        if (groupMatches || c.matches(q)) out.add(c);
                    }
                } else if (item.matches(q)) {
                    out.add(item);
                }
            }
            return out;
        }
        String activeCat = MAIN_CATEGORIES[selectedMainCat];
        for (CardItem item : mainItems) {
            if (item.category.equals(activeCat)) out.add(item);
        }
        return out;
    }

    // ===================== RENDERING =====================

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        boolean prevSuppress = TextReplacer.suppress;
        TextReplacer.suppress = true;
        try {
            renderCardUi(ctx, mouseX, mouseY);
        } finally {
            TextReplacer.suppress = prevSuppress;
        }
    }

    private void renderCardUi(GuiGraphicsExtractor ctx, int mouseX, int mouseY) {
        syncPalette();
        long now = System.currentTimeMillis();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameMs) / 1000f));
        lastFrameMs = now;
        float speedMul = clamp(LiveModClient.cardAnimSpeed, 0.25f, 1.5f) * 1.4f;

        if (isClosing) {
            float cp = Math.min(1f, (now - closeStartMs) / 130f);
            if (cp >= 1f) {
                finishClose();
                return;
            }
        }

        float openT = Math.min(1f, (now - openTimeMs) / (180f / Math.max(0.4f, LiveModClient.cardAnimSpeed)));
        float alphaMul = isClosing
                ? Math.max(0.08f, 1f - Math.min(1f, (now - closeStartMs) / 130f))
                : Math.max(0.15f, easeOutCubic(openT));

        // Soft dark backdrop scrim
        ctx.fill(0, 0, this.width, this.height, withAlpha(0xFF000000, (int) (145 * alphaMul)));

        int panelAlpha = (int) (clamp(LiveModClient.cardGuiOpacity, 0.45f, 1.0f) * 245 * alphaMul);

        // Single clean lightweight outer glow ring (precomputed SDF LUT)
        if (LiveModClient.cardOutlineShadow) {
            drawRoundedHollowRect(ctx, winX - 2, winY - 2, winW + 4, winH + 4, withAlpha(pAccent, (int) (48 * alphaMul)), 13);
            drawRoundedHollowRect(ctx, winX - 1, winY - 1, winW + 2, winH + 2, withAlpha(pAccent, (int) (85 * alphaMul)), 12);
        }

        // Main panel smooth gradient background
        drawVerticalGradientRounded(ctx, winX, winY, winW, winH,
                withAlpha(pPanelStart, panelAlpha), withAlpha(pPanelEnd, panelAlpha), 11);

        // Smooth anti-aliased outer border
        drawRoundedHollowRect(ctx, winX, winY, winW, winH, withAlpha(pBorder, (int) (210 * alphaMul)), 11);

        // Sidebar divider, header divider, and bottom status bar divider
        int divCol = withAlpha(pBorder, (int) (145 * alphaMul));
        int footerY = winY + winH - 20;
        ctx.fill(winX + sidebarW, winY + headerH + 1, winX + sidebarW + 1, footerY, divCol);
        ctx.fill(winX + 2, winY + headerH, winX + winW - 2, winY + headerH + 1, divCol);
        ctx.fill(winX + 2, footerY, winX + winW - 2, footerY + 1, divCol);

        hoverTooltip = null;

        renderSidebar(ctx, mouseX, mouseY, dt * speedMul, alphaMul, now);
        renderHeader(ctx, mouseX, mouseY, alphaMul, now);
        renderContentList(ctx, mouseX, mouseY, dt * speedMul, alphaMul, now);
        renderBottomStatusBar(ctx, footerY, alphaMul);

        // Floating Dropdown Overlay (always on top of cards)
        if (openDropdown != null) {
            renderDropdownOverlay(ctx, mouseX, mouseY, alphaMul);
        }

        // Right-Click "Restore Default" Context Menu
        if (contextMenuCard != null) {
            renderContextMenu(ctx, mouseX, mouseY, alphaMul);
        }

        // Floating Tooltip (always on very top)
        if (hoverTooltip != null && openDropdown == null && contextMenuCard == null) {
            renderFloatingTooltip(ctx, mouseX, mouseY, hoverTooltip, alphaMul);
        }
    }

    private void renderSidebar(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float dt, float alphaMul, long now) {
        // Brand icon box with LiveVA mod logo
        int iconX = winX + 12;
        int iconY = winY + 9;
        drawRoundedRect(ctx, iconX, iconY, 28, 28, withAlpha(pSurface, (int) (240 * alphaMul)), 7);
        ctx.blit(RenderPipelines.GUI_TEXTURED, LOGO_TEX, iconX + 2, iconY + 2, 0f, 0f, 24, 24, 24, 24);
        drawRoundedHollowRect(ctx, iconX, iconY, 28, 28, withAlpha(pBorder, (int) (195 * alphaMul)), 7);

        int brandMaxW = sidebarW - 52;
        drawUiText(ctx, ellipsize("LiveVA", brandMaxW, true), iconX + 34, winY + 11,
                withAlpha(pText, (int) (255 * alphaMul)), true, true);
        drawUiText(ctx, ellipsize(hubMode ? "CONFIG HUB" : "Studio GUI", brandMaxW, false), iconX + 34, winY + 23,
                withAlpha(pMuted, (int) (235 * alphaMul)), false, true);

        // Category List
        String[] cats = hubMode ? HUB_CATEGORIES : MAIN_CATEGORIES;
        int activeIdx = hubMode ? selectedHubCat : selectedMainCat;
        int catStartY = winY + headerH + 14;
        int catRowH = 26;

        float targetPillY = catStartY + activeIdx * (catRowH + 3) + (activeIdx > 0 && !hubMode ? 7 : 0);
        if (catPillY < 0f) catPillY = targetPillY;
        else catPillY += (targetPillY - catPillY) * Math.min(1f, dt * 16f);

        int px = winX + 10;
        int pw = sidebarW - 20;
        int py = Math.round(catPillY);

        int pillLeft = lerpArgb(pSurface, pAccent, 0.52f);
        int pillRight = lerpArgb(pSurface, pAccent, 0.22f);
        drawHGradientRounded(ctx, px, py, pw, catRowH - 2,
                withAlpha(pillLeft, (int) (235 * alphaMul)),
                withAlpha(pillRight, (int) (215 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, px, py, pw, catRowH - 2, withAlpha(pAccentHot, (int) (195 * alphaMul)), 6);
        drawRoundedRect(ctx, px, py + 2, 4, catRowH - 6, withAlpha(pAccentHot, (int) (255 * alphaMul)), 2);

        int activeInk = contrastInk(pillLeft);
        boolean activeShadow = isLightColor(activeInk);

        for (int i = 0; i < cats.length; i++) {
            int ry = catStartY + i * (catRowH + 3) + (i > 0 && !hubMode ? 7 : 0);
            boolean sel = (i == activeIdx);
            boolean hov = isIn(mouseX, mouseY, px, ry, pw, catRowH - 2);
            if (!sel && hov) {
                drawRoundedRect(ctx, px, ry, pw, catRowH - 2, withAlpha(pAccent, (int) (32 * alphaMul)), 6);
            }
            int col = sel ? activeInk : (hov ? pText : pMuted);
            String catLabel = ellipsize(cats[i], pw - 18, sel);
            drawUiText(ctx, catLabel, px + 11, ry + 7, withAlpha(col, (int) (255 * alphaMul)), sel, !sel || activeShadow);

            if (!hubMode && i == 0) {
                ctx.fill(px + 2, ry + catRowH + 3, px + pw - 2, ry + catRowH + 4, withAlpha(pBorder, (int) (115 * alphaMul)));
            }
        }
        int afterLastY = catStartY + cats.length * (catRowH + 3) + (!hubMode ? 11 : 5);
        ctx.fill(px + 2, afterLastY, px + pw - 2, afterLastY + 1, withAlpha(pBorder, (int) (115 * alphaMul)));

        // Bottom Outlined Pill Button
        int btnH = 24;
        int btnY = winY + winH - 64;
        boolean btnHov = isIn(mouseX, mouseY, px, btnY, pw, btnH);
        String btnLabel;
        if (hubMode) {
            boolean armed = resetConfirmUntilMs > now;
            btnLabel = armed ? "CONFIRM RESET" : "RESET DEFAULTS";
        } else {
            btnLabel = cosmeticsDirty ? "SYNC COSMETICS*" : "SYNC COSMETICS";
        }
        btnLabel = ellipsize(btnLabel, pw - 12, true);
        int btnBg = btnHov ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface;
        int btnEdge = (btnHov || (!hubMode && cosmeticsDirty) || (hubMode && resetConfirmUntilMs > now))
                ? withAlpha(pAccentHot, (int) (240 * alphaMul))
                : withAlpha(pAccent, (int) (175 * alphaMul));
        drawRoundedRect(ctx, px, btnY, pw, btnH, withAlpha(btnBg, (int) (215 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, px, btnY, pw, btnH, btnEdge, 6);
        int lw = uiWidth(btnLabel, true);
        int btnInk = contrastInk(btnBg);
        drawUiText(ctx, btnLabel, px + (pw - lw) / 2, btnY + 7,
                withAlpha(btnInk, (int) (255 * alphaMul)), true, isLightColor(btnInk));

        String ver = ellipsize("LiveVA Studio", sidebarW - 16, false);
        int vw = uiWidth(ver, false);
        drawUiText(ctx, ver, winX + (sidebarW - vw) / 2, winY + winH - 36,
                withAlpha(pDisabled, (int) (215 * alphaMul)), false, true);
    }

    private void renderBottomStatusBar(GuiGraphicsExtractor ctx, int footerY, float alphaMul) {
        int themeIdx = Math.max(0, Math.min(CARD_THEMES.length - 1, LiveModClient.cardGuiTheme));
        int fontIdx = Math.max(0, Math.min(FONT_NAMES.length - 1, LiveModClient.cardGuiFont));
        String left = "LiveVA v26.0.6  •  " + CARD_THEMES[themeIdx] + "  •  " + FONT_NAMES[fontIdx];
        String right = "Right-click card to reset  •  ESC to close";
        int rw = uiWidth(right, false);
        int maxLeft = Math.max(80, winW - rw - 36);
        drawUiText(ctx, ellipsize(left, maxLeft, false), winX + 12, footerY + 6,
                withAlpha(pMuted, (int) (225 * alphaMul)), false, true);
        if (winW > 420) {
            drawUiText(ctx, right, winX + winW - rw - 12, footerY + 6,
                    withAlpha(pDisabled, (int) (225 * alphaMul)), false, true);
        }
    }

    private void renderHeader(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul, long now) {
        int rx = winX + sidebarW + 1;
        int rw = winW - sidebarW - 1;

        int closeX = winX + winW - 33;
        int gearX = closeX - 27;
        int by = winY + 12;
        boolean gearHov = isIn(mouseX, mouseY, gearX, by, 22, 22);
        boolean closeHov = isIn(mouseX, mouseY, closeX, by, 22, 22);

        drawRoundedRect(ctx, gearX, by, 22, 22, withAlpha(pBtnSurface, (int) ((gearHov ? 240 : 195) * alphaMul)), 6);
        drawRoundedHollowRect(ctx, gearX, by, 22, 22, withAlpha(gearHov ? pAccentHot : pBorder, (int) (205 * alphaMul)), 6);
        String gearSym = hubMode ? "<" : "\u2699";
        int gw = uiWidth(gearSym, true);
        drawUiText(ctx, gearSym, gearX + (22 - gw + 1) / 2, by + 6,
                withAlpha(gearHov ? pAccentHot : pText, (int) (255 * alphaMul)), true, true);
        if (gearHov) hoverTooltip = hubMode ? "Back to Main Config" : "GUI & Visual Theme Hub";

        drawRoundedRect(ctx, closeX, by, 22, 22, withAlpha(pBtnSurface, (int) ((closeHov ? 240 : 195) * alphaMul)), 6);
        drawRoundedHollowRect(ctx, closeX, by, 22, 22, withAlpha(closeHov ? 0xFFF43F5E : pBorder, (int) (205 * alphaMul)), 6);
        drawVectorCrossIcon(ctx, closeX, by, 22, 22, 8, withAlpha(closeHov ? 0xFFFF8A9B : pText, (int) (255 * alphaMul)));

        if (hubMode) {
            int maxHeaderW = gearX - (rx + 24);
            String title = ellipsize(HUB_CATEGORIES[selectedHubCat], maxHeaderW, true);
            String sub = ellipsize(selectedHubCat == 0
                    ? "Theme, fonts, colors & animation behavior."
                    : "Switch between LiveVA GUI layouts or sync.", maxHeaderW, false);
            drawUiText(ctx, title, rx + 14, winY + 10, withAlpha(pText, (int) (255 * alphaMul)), true, true);
            drawUiText(ctx, sub, rx + 14, winY + 24, withAlpha(pMuted, (int) (235 * alphaMul)), false, true);
        } else {
            int sw = Math.min(240, Math.max(130, winW - 260));
            int minSx = winX + 118;
            int maxSx = gearX - sw - 12;
            int sx = Math.max(minSx, Math.min(maxSx, winX + (winW - sw) / 2));
            int sy = winY + (headerH - 22) / 2;
            boolean focused = (focusedBox == searchBox);
            boolean hov = isIn(mouseX, mouseY, sx, sy, sw, 22);
            drawRoundedRect(ctx, sx, sy, sw, 22, withAlpha(pModalSurface, (int) (240 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, sx, sy, sw, 22,
                    withAlpha(focused ? pAccentHot : (hov ? pAccent : pBorder), (int) ((focused ? 240 : 165) * alphaMul)), 6);
            drawUiText(ctx, "\u2315", sx + 8, sy + 6, withAlpha(focused ? pAccentHot : pMuted, (int) (235 * alphaMul)), false, false);
            searchBox.renderTextOnly(ctx, sx + 20, sy + 6, sw - 28, focused, pText, pDisabled, pAccentHot, now);
        }
    }

    private void renderContentList(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float dt, float alphaMul, long now) {
        List<CardItem> visible = getVisibleItems();
        int totalH = 0;
        for (CardItem item : visible) {
            totalH += item.getTotalHeight(contentW) + 8;
        }
        maxScroll = Math.max(0f, totalH - contentH + 10);
        targetScroll = clamp(targetScroll, 0f, maxScroll);
        scroll += (targetScroll - scroll) * Math.min(1f, dt * 18f);

        ctx.enableScissor(contentX - 3, contentY, contentX + contentW + 4, contentY + contentH);
        int curY = contentY - Math.round(scroll);
        for (CardItem item : visible) {
            int ih = item.getTotalHeight(contentW);
            boolean inView = (curY + ih >= contentY - 6) && (curY <= contentY + contentH + 6);
            boolean hovered = openDropdown == null && contextMenuCard == null && inView
                    && isIn(mouseX, mouseY, contentX, curY, contentW, ih)
                    && isIn(mouseX, mouseY, contentX, contentY, contentW, contentH);
            item.updateAnim(dt, hovered);
            if (inView) {
                item.render(ctx, contentX, curY, contentW, mouseX, mouseY, alphaMul, now, 0);
            }
            curY += ih + 8;
        }
        ctx.disableScissor();

        if (visible.isEmpty()) {
            String empty = "No matching settings found.";
            int ew = uiWidth(empty, false);
            drawUiText(ctx, empty, contentX + (contentW - ew) / 2, contentY + 42,
                    withAlpha(pMuted, (int) (230 * alphaMul)), false, true);
        }

        if (maxScroll > 1f) {
            int sbX = winX + winW - 10;
            int sbY = contentY + 2;
            int sbH = contentH - 4;
            drawRoundedRect(ctx, sbX, sbY, 4, sbH, withAlpha(pSurface, (int) (190 * alphaMul)), 2);
            int thumbH = Math.max(26, Math.round(sbH * (contentH / (contentH + maxScroll))));
            int thumbY = sbY + Math.round((sbH - thumbH) * (scroll / maxScroll));
            drawRoundedRect(ctx, sbX, thumbY, 4, thumbH, withAlpha(pAccentHot, (int) (240 * alphaMul)), 2);
        }
    }

    private void renderDropdownOverlay(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul) {
        String[] opts = openDropdown.options;
        int visibleRows = Math.min(6, opts.length);
        int rowH = 22;
        ddH = visibleRows * rowH + 10;
        int active = openDropdown.getter.getAsInt();

        // Always clamp cleanly inside screen bounds without mutating anchor
        ddDrawX = Math.max(8, Math.min(this.width - ddW - 8, ddAnchorX));
        ddDrawY = (ddAnchorY + ddH > this.height - 8)
                ? Math.max(8, ddAnchorY - ddH - 28)
                : ddAnchorY;

        drawRoundedRect(ctx, ddDrawX - 2, ddDrawY - 2, ddW + 4, ddH + 4, withAlpha(0xFF000000, (int) (175 * alphaMul)), 8);
        drawRoundedRect(ctx, ddDrawX, ddDrawY, ddW, ddH, withAlpha(pModalSurface, (int) (250 * alphaMul)), 7);
        drawRoundedHollowRect(ctx, ddDrawX, ddDrawY, ddW, ddH, withAlpha(pAccent, (int) (220 * alphaMul)), 7);

        int maxDdScroll = Math.max(0, opts.length - visibleRows);
        ddScroll = Math.max(0, Math.min(maxDdScroll, ddScroll));

        for (int i = 0; i < visibleRows; i++) {
            int idx = ddScroll + i;
            if (idx >= opts.length) break;
            int ry = ddDrawY + 5 + i * rowH;
            boolean sel = (idx == active);
            boolean hov = isIn(mouseX, mouseY, ddDrawX + 4, ry, ddW - 8, rowH - 2);
            int rowBg = pModalSurface;
            if (sel) {
                rowBg = lerpArgb(pModalSurface, pAccent, 0.42f);
                drawRoundedRect(ctx, ddDrawX + 4, ry, ddW - 8, rowH - 2, withAlpha(rowBg, (int) (245 * alphaMul)), 5);
            } else if (hov) {
                rowBg = lerpArgb(pModalSurface, pAccent, 0.20f);
                drawRoundedRect(ctx, ddDrawX + 4, ry, ddW - 8, rowH - 2, withAlpha(rowBg, (int) (235 * alphaMul)), 5);
            }
            String lbl = ellipsize(opts[idx].toUpperCase(Locale.ROOT), ddW - 28, sel);
            int ink = sel ? contrastInk(rowBg) : (hov ? pText : pMuted);
            drawUiText(ctx, lbl, ddDrawX + 10, ry + 6, withAlpha(ink, (int) (255 * alphaMul)), sel, !sel || isLightColor(ink));
            if (sel) {
                drawUiText(ctx, "\u2713", ddDrawX + ddW - 17, ry + 6,
                        withAlpha(isLightColor(ink) ? pAccentHot : ink, (int) (255 * alphaMul)), true, isLightColor(ink));
            }
        }
        if (maxDdScroll > 0 && ddScroll < maxDdScroll) {
            drawUiText(ctx, "v", ddDrawX + ddW / 2 - 2, ddDrawY + ddH - 10, withAlpha(pMuted, 220), false, false);
        }
    }

    private void renderContextMenu(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul) {
        String lbl = "Restore default";
        ctxW = Math.max(96, uiWidth(lbl, true) + 22);
        ctxH = 24;
        int rx = Math.max(8, Math.min(this.width - ctxW - 8, ctxX));
        int ry = Math.max(8, Math.min(this.height - ctxH - 8, ctxY));
        ctxX = rx;
        ctxY = ry;

        boolean hov = isIn(mouseX, mouseY, rx, ry, ctxW, ctxH);
        int bg = hov ? lerpArgb(pModalSurface, pAccent, 0.32f) : pModalSurface;
        drawRoundedRect(ctx, rx - 1, ry - 1, ctxW + 2, ctxH + 2, withAlpha(0xFF000000, (int) (175 * alphaMul)), 7);
        drawRoundedRect(ctx, rx, ry, ctxW, ctxH, withAlpha(bg, (int) (250 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, rx, ry, ctxW, ctxH, withAlpha(hov ? pAccentHot : pAccent, (int) (220 * alphaMul)), 6);
        int ink = contrastInk(bg);
        drawUiText(ctx, lbl, rx + (ctxW - uiWidth(lbl, true)) / 2, ry + 7,
                withAlpha(ink, (int) (255 * alphaMul)), true, isLightColor(ink));
    }

    private void renderFloatingTooltip(GuiGraphicsExtractor ctx, int mouseX, int mouseY, String tip, float alphaMul) {
        int maxTipW = Math.min(260, Math.max(140, this.width - 32));
        List<String> lines = wrapLines(tip, maxTipW, 3);
        int textW = 0;
        for (String line : lines) {
            textW = Math.max(textW, uiWidth(line, false));
        }
        int tw = textW + 16;
        int th = 10 + lines.size() * 11;
        int tx = mouseX + 12;
        if (tx + tw > this.width - 8) {
            tx = Math.max(8, mouseX - tw - 10);
        }
        tx = Math.max(8, Math.min(this.width - tw - 8, tx));
        int ty = mouseY + 12;
        if (ty + th > this.height - 8) {
            ty = Math.max(8, mouseY - th - 8);
        }
        drawRoundedRect(ctx, tx, ty, tw, th, withAlpha(pModalSurface, (int) (248 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, tx, ty, tw, th, withAlpha(pAccent, (int) (215 * alphaMul)), 6);
        for (int i = 0; i < lines.size(); i++) {
            drawUiText(ctx, lines.get(i), tx + 8, ty + 6 + i * 11, withAlpha(pText, (int) (255 * alphaMul)), false, true);
        }
    }

    // ===================== INPUT HANDLING =====================

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (isClosing) return false;
        int mx = (int) click.x();
        int my = (int) click.y();
        int rawBtn = click.button();
        int btn = (rawBtn == InputConstants.MOUSE_BUTTON_LEFT) ? 0
                : (rawBtn == InputConstants.MOUSE_BUTTON_RIGHT) ? 1
                : -1;
        if (btn != 0 && btn != 1) return super.mouseClicked(click, doubled);

        // 0. Right-click context menu capture
        if (contextMenuCard != null) {
            if (btn == 0 && isIn(mx, my, ctxX, ctxY, ctxW, ctxH)) {
                if (contextMenuCard.resetAction != null) {
                    contextMenuCard.resetAction.run();
                }
            }
            contextMenuCard = null;
            return true;
        }

        // 1. Floating dropdown click capture
        if (openDropdown != null) {
            if (btn == 0 && isIn(mx, my, ddDrawX, ddDrawY, ddW, ddH)) {
                int rowH = 22;
                int visibleRows = Math.min(6, openDropdown.options.length);
                int rel = (my - (ddDrawY + 5)) / rowH;
                if (rel >= 0 && rel < visibleRows) {
                    int idx = ddScroll + rel;
                    if (idx >= 0 && idx < openDropdown.options.length) {
                        openDropdown.setter.accept(idx);
                    }
                }
            }
            openDropdown = null;
            return true;
        }

        // 2. Top-right Gear/Back & Close buttons
        int closeX = winX + winW - 33;
        int gearX = closeX - 27;
        int by = winY + 12;
        if (btn == 0 && isIn(mx, my, closeX, by, 22, 22)) {
            startCloseTo(null);
            return true;
        }
        if (btn == 0 && isIn(mx, my, gearX, by, 22, 22)) {
            commitFocusedBox();
            saveCurrentTabScroll();
            hubMode = !hubMode;
            restoreCurrentTabScroll();
            catPillY = -1f;
            resetConfirmUntilMs = 0L;
            return true;
        }

        // 3. Search box click
        if (!hubMode && btn == 0) {
            int sw = Math.min(240, Math.max(130, winW - 260));
            int minSx = winX + 118;
            int maxSx = gearX - sw - 12;
            int sx = Math.max(minSx, Math.min(maxSx, winX + (winW - sw) / 2));
            int sy = winY + (headerH - 22) / 2;
            if (isIn(mx, my, sx, sy, sw, 22)) {
                setFocusedBox(searchBox);
                searchBox.cursorToEnd();
                return true;
            }
        }

        // 5. Sidebar categories (preserves per-tab scroll)
        String[] cats = hubMode ? HUB_CATEGORIES : MAIN_CATEGORIES;
        int px = winX + 10;
        int pw = sidebarW - 20;
        int catStartY = winY + headerH + 14;
        int catRowH = 26;
        if (btn == 0) {
            for (int i = 0; i < cats.length; i++) {
                int ry = catStartY + i * (catRowH + 3) + (i > 0 && !hubMode ? 7 : 0);
                if (isIn(mx, my, px, ry, pw, catRowH - 2)) {
                    commitFocusedBox();
                    saveCurrentTabScroll();
                    if (hubMode) selectedHubCat = i;
                    else {
                        selectedMainCat = i;
                        searchBox.text = "";
                        searchBox.cursor = 0;
                    }
                    restoreCurrentTabScroll();
                    return true;
                }
            }

            // 6. Sidebar bottom button
            int btnY = winY + winH - 64;
            if (isIn(mx, my, px, btnY, pw, 24)) {
                commitFocusedBox();
                if (hubMode) {
                    long now = System.currentTimeMillis();
                    if (resetConfirmUntilMs > now) {
                        resetConfirmUntilMs = 0L;
                        LiveModClient.cardGuiTheme = 5;
                        LiveModClient.cardGuiOpacity = 0.88f;
                        LiveModClient.guiScale = 1.0f;
                        LiveModClient.cardAnimSpeed = 0.70f;
                        LiveModClient.cardOutlineShadow = true;
                        LiveModClient.cardGuiFont = 4;
                        LiveModClient.cardGuiBold = true;
                        syncPalette();
                        computeLayout();
                        markConfigDirty();
                    } else {
                        resetConfirmUntilMs = now + 3000L;
                    }
                } else {
                    cosmeticsDirty = false;
                    CosmeticManager.saveAndSyncSelf();
                }
                return true;
            }
        }

        // 7. Scrollbar drag
        if (btn == 0 && maxScroll > 1f) {
            int sbX = winX + winW - 13;
            if (isIn(mx, my, sbX, contentY, 11, contentH)) {
                draggingScrollbar = true;
                int sbH = contentH - 4;
                int thumbH = Math.max(26, Math.round(sbH * (contentH / (contentH + maxScroll))));
                int thumbY = contentY + 2 + Math.round((sbH - thumbH) * (scroll / maxScroll));
                scrollbarGrabOffset = (my >= thumbY && my <= thumbY + thumbH) ? (my - thumbY) : (thumbH / 2);
                updateScrollbarFromMouse(my);
                return true;
            }
        }

        // 8. Content Cards (including right-click Restore Default)
        if (isIn(mx, my, contentX, contentY, contentW, contentH)) {
            List<CardItem> visible = getVisibleItems();
            int curY = contentY - Math.round(scroll);
            for (CardItem item : visible) {
                int ih = item.getTotalHeight(contentW);
                if (my >= curY && my < curY + ih) {
                    if (btn == 1) {
                        CardItem target = item.findRightClickTarget(contentX, curY, contentW, mx, my);
                        if (target != null && target.resetAction != null) {
                            contextMenuCard = target;
                            ctxX = mx + 4;
                            ctxY = my + 4;
                            return true;
                        }
                    } else if (item.mouseClicked(contentX, curY, contentW, mx, my, btn, 0)) {
                        return true;
                    }
                }
                curY += ih + 8;
            }
        }

        setFocusedBox(null);
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (draggingScrollbar) {
            updateScrollbarFromMouse((int) click.y());
            return true;
        }
        if (draggingSlider != null) {
            draggingSlider.updateFromMouse((int) click.x());
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        draggingScrollbar = false;
        draggingSlider = null;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        contextMenuCard = null;
        if (openDropdown != null) {
            int maxDdScroll = Math.max(0, openDropdown.options.length - 6);
            ddScroll = Math.max(0, Math.min(maxDdScroll, ddScroll - (verticalAmount > 0 ? 1 : -1)));
            return true;
        }
        if (maxScroll > 0f && isIn((int) mouseX, (int) mouseY, contentX - 8, contentY, contentW + 24, contentH)) {
            targetScroll = clamp(targetScroll - (float) verticalAmount * 28f, 0f, maxScroll);
            saveCurrentTabScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void updateScrollbarFromMouse(int my) {
        int sbY = contentY + 2;
        int sbH = contentH - 4;
        int thumbH = Math.max(26, Math.round(sbH * (contentH / (contentH + maxScroll))));
        float pct = clamp((my - sbY - scrollbarGrabOffset) / (float) Math.max(1, sbH - thumbH), 0f, 1f);
        targetScroll = pct * maxScroll;
        scroll = targetScroll;
        saveCurrentTabScroll();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        boolean ctrl = event.hasControlDown();

        if (key == InputConstants.KEY_ESCAPE) {
            if (contextMenuCard != null) {
                contextMenuCard = null;
                return true;
            }
            if (openDropdown != null) {
                openDropdown = null;
                return true;
            }
            if (focusedBox != null) {
                commitFocusedBox();
                setFocusedBox(null);
                return true;
            }
            if (hubMode) {
                saveCurrentTabScroll();
                hubMode = false;
                restoreCurrentTabScroll();
                catPillY = -1f;
                return true;
            }
            startCloseTo(null);
            return true;
        }
        if (ctrl && key == InputConstants.KEY_F && !hubMode) {
            setFocusedBox(searchBox);
            searchBox.cursorToEnd();
            return true;
        }
        if (focusedBox != null) {
            if (focusedBox.handleKey(key, ctrl, this.minecraft)) {
                if (focusedBox == searchBox) {
                    scroll = 0f;
                    targetScroll = 0f;
                }
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (focusedBox != null && event.isAllowedChatCharacter()) {
            focusedBox.insertText(event.codepointAsString());
            if (focusedBox == searchBox) {
                scroll = 0f;
                targetScroll = 0f;
            }
            return true;
        }
        return super.charTyped(event);
    }

    public boolean capturesInput() {
        return focusedBox != null;
    }

    private void setFocusedBox(TextBoxState box) {
        if (focusedBox != null && focusedBox != box) {
            focusedBox.commit();
        }
        focusedBox = box;
        if (this.minecraft != null) {
            this.minecraft.onTextInputFocusChange(this, box != null);
            VersionCompat.setTextInputActive(this.minecraft, this, box != null);
        }
    }

    private void commitFocusedBox() {
        if (focusedBox != null) focusedBox.commit();
    }

    private void startCloseTo(Screen next) {
        if (isClosing) return;
        commitFocusedBox();
        isClosing = true;
        closeStartMs = System.currentTimeMillis();
        nextScreenOnClose = next;
    }

    private void finishClose() {
        isClosing = false;
        saveAllPending();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(nextScreenOnClose);
        }
    }

    private void saveAllPending() {
        commitFocusedBox();
        if (configDirty) {
            configDirty = false;
            LiveModClient.saveConfig();
        }
        if (cosmeticsDirty) {
            cosmeticsDirty = false;
            CosmeticManager.saveAndSyncSelf();
        }
    }

    @Override
    public void onClose() {
        saveAllPending();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ===================== CARD WIDGET HIERARCHY =====================

    private abstract class CardItem {
        final String category, title, desc;
        float hoverAnim = 0f;
        Runnable resetAction = null;

        CardItem(String category, String title, String desc) {
            this.category = category;
            this.title = title;
            this.desc = desc;
        }

        CardItem withReset(Runnable action) {
            this.resetAction = action;
            return this;
        }

        CardItem findRightClickTarget(int x, int y, int w, int mx, int my) {
            return (resetAction != null && isIn(mx, my, x, y, w, getHeight(w))) ? this : null;
        }

        boolean matches(String q) {
            return title.toLowerCase(Locale.ROOT).contains(q) || desc.toLowerCase(Locale.ROOT).contains(q);
        }

        int getTotalHeight(int w) { return getHeight(w); }
        abstract int getHeight(int w);

        int textAreaWidth(int w, int rightControlW, int depth) {
            int leftPad = depth > 0 ? 15 : 14;
            return Math.max(80, w - leftPad - rightControlW - 22);
        }

        int dynamicHeightForText(int textW) {
            if (desc.isEmpty()) return 38;
            List<String> lines = wrapLines(desc, textW, 2);
            return lines.size() >= 2 ? 56 : 44;
        }

        void updateAnim(float dt, boolean hovered) {
            float tgt = hovered ? 1f : 0f;
            hoverAnim += (tgt - hoverAnim) * Math.min(1f, dt * 14f);
        }

        abstract void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth);

        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) { return false; }

        void drawCardShell(GuiGraphicsExtractor ctx, int x, int y, int w, int h, float alphaMul, boolean accentBar) {
            int bg = lerpArgb(withAlpha(pSurface, (int) (198 * alphaMul)),
                    withAlpha(pBtnSurface, (int) (232 * alphaMul)), hoverAnim);
            int edge = lerpArgb(withAlpha(pBorder, (int) (105 * alphaMul)),
                    withAlpha(pAccent, (int) (195 * alphaMul)), hoverAnim);
            drawRoundedRect(ctx, x, y, w, h, bg, 7);
            drawRoundedHollowRect(ctx, x, y, w, h, edge, 7);
            if (accentBar || hoverAnim > 0.15f) {
                int barAlpha = accentBar ? (int) (245 * alphaMul) : (int) (hoverAnim * 215 * alphaMul);
                drawRoundedRect(ctx, x + 2, y + 7, 3, h - 14, withAlpha(pAccentHot, barAlpha), 2);
            }
        }

        void drawTitleAndDesc(GuiGraphicsExtractor ctx, int x, int y, int maxW, float alphaMul, int leftPad) {
            String safeTitle = ellipsize(title, maxW, true);
            drawUiText(ctx, safeTitle, x + leftPad, y + 9, withAlpha(pText, (int) (255 * alphaMul)), true, true);
            if (!desc.isEmpty()) {
                List<String> lines = wrapLines(desc, maxW, 2);
                int dy = y + 23;
                for (String ln : lines) {
                    drawUiText(ctx, ln, x + leftPad, dy, withAlpha(pMuted, (int) (235 * alphaMul)), false, true);
                    dy += 12;
                }
            }
        }
    }

    private class SectionPill extends CardItem {
        SectionPill(String cat, String title) { super(cat, title, ""); }
        @Override int getHeight(int w) { return 22; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            String lbl = title.toUpperCase(Locale.ROOT);
            int midY = y + 11;
            drawSmoothCircle(ctx, x + 4, midY - 2, 5, withAlpha(pAccentHot, (int) (235 * alphaMul)));
            String safe = ellipsize(lbl, w - 30, true);
            int sw = uiWidth(safe, true);
            drawUiText(ctx, safe, x + 14, y + 7, withAlpha(pAccentHot, (int) (235 * alphaMul)), true, true);
            int lineX = x + 22 + sw;
            if (lineX < x + w - 8) {
                ctx.fill(lineX, midY, x + w - 4, midY + 1, withAlpha(pBorder, (int) (115 * alphaMul)));
            }
        }
    }

    private class CommandRowCard extends CardItem {
        final Supplier<Boolean> masterGet, partyGet, guildGet, publicGet, dmGet;
        final Consumer<Boolean> masterSet, partySet, guildSet, publicSet, dmSet;

        CommandRowCard(String cat, String title, String desc,
                Supplier<Boolean> masterGet, Consumer<Boolean> masterSet,
                Supplier<Boolean> partyGet, Consumer<Boolean> partySet,
                Supplier<Boolean> guildGet, Consumer<Boolean> guildSet,
                Supplier<Boolean> publicGet, Consumer<Boolean> publicSet,
                Supplier<Boolean> dmGet, Consumer<Boolean> dmSet) {
            super(cat, title, desc);
            this.masterGet = masterGet; this.masterSet = masterSet;
            this.partyGet = partyGet; this.partySet = partySet;
            this.guildGet = guildGet; this.guildSet = guildSet;
            this.publicGet = publicGet; this.publicSet = publicSet;
            this.dmGet = dmGet; this.dmSet = dmSet;
        }

        @Override int getHeight(int w) { return 40; }

        private void drawPill(GuiGraphicsExtractor ctx, int px, int py, int pw, int ph, String lbl,
                boolean on, boolean hovered, int onColor, float alphaMul) {
            int bg = on ? (hovered ? lerpArgb(onColor, 0xFFFFFFFF, 0.14f) : onColor)
                        : (hovered ? lerpArgb(pModalSurface, pAccent, 0.25f) : pModalSurface);
            int border = on ? onColor : (hovered ? pAccentHot : pBorder);
            drawRoundedRect(ctx, px, py, pw, ph, withAlpha(bg, (int) ((on ? 235 : 205) * alphaMul)), 5);
            drawRoundedHollowRect(ctx, px, py, pw, ph, withAlpha(border, (int) (185 * alphaMul)), 5);
            int ink = on ? contrastInk(onColor) : (hovered ? pText : pDisabled);
            int tw = uiWidth(lbl, true);
            drawUiText(ctx, lbl, px + (pw - tw) / 2, py + (ph - 8) / 2,
                    withAlpha(ink, (int) (255 * alphaMul)), true, isLightColor(ink));
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            boolean masterOn = masterGet == null || masterGet.get();
            drawCardShell(ctx, x, y, w, h, alphaMul, depth > 0);

            int ph = 20;
            int py = y + (h - ph) / 2;
            int dmW = 28, pubW = 32, gW = 22, pW = 22, onW = (masterGet != null ? 32 : 0);
            int gap = 4;
            int dmX = x + w - 10 - dmW;
            int pubX = dmX - gap - pubW;
            int gX = pubX - gap - gW;
            int pX = gX - gap - pW;
            int onX = pX - (onW > 0 ? (gap + onW) : 0);

            int textMaxW = Math.max(50, (onW > 0 ? onX : pX) - (x + 14) - 8);
            drawUiText(ctx, ellipsize(title, textMaxW, true), x + 13, y + 7,
                    withAlpha(masterOn ? pText : pDisabled, (int) (255 * alphaMul)), true, true);
            drawUiText(ctx, ellipsize(desc, textMaxW, false), x + 13, y + 21,
                    withAlpha(pMuted, (int) (220 * alphaMul)), false, true);

            boolean allowHov = openDropdown == null && contextMenuCard == null;
            if (masterGet != null) {
                boolean hOn = allowHov && isIn(mouseX, mouseY, onX, py, onW, ph);
                drawPill(ctx, onX, py, onW, ph, masterOn ? "ON" : "OFF", masterOn, hOn, pAccent, alphaMul);
            }
            drawPill(ctx, pX, py, pW, ph, "P", partyGet.get(), allowHov && isIn(mouseX, mouseY, pX, py, pW, ph), 0xFF38BDF8, alphaMul);
            drawPill(ctx, gX, py, gW, ph, "G", guildGet.get(), allowHov && isIn(mouseX, mouseY, gX, py, gW, ph), 0xFF22C55E, alphaMul);
            drawPill(ctx, pubX, py, pubW, ph, "Pub", publicGet.get(), allowHov && isIn(mouseX, mouseY, pubX, py, pubW, ph), 0xFFF59E0B, alphaMul);
            drawPill(ctx, dmX, py, dmW, ph, "DM", dmGet.get(), allowHov && isIn(mouseX, mouseY, dmX, py, dmW, ph), 0xFFC084FC, alphaMul);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int btn, int depth) {
            if (btn != 0) return false;
            int h = getHeight(w);
            int ph = 20;
            int py = y + (h - ph) / 2;
            int dmW = 28, pubW = 32, gW = 22, pW = 22, onW = (masterGet != null ? 32 : 0);
            int gap = 4;
            int dmX = x + w - 10 - dmW;
            int pubX = dmX - gap - pubW;
            int gX = pubX - gap - gW;
            int pX = gX - gap - pW;
            int onX = pX - (onW > 0 ? (gap + onW) : 0);

            if (masterGet != null && isIn(mx, my, onX, py, onW, ph)) {
                masterSet.accept(!masterGet.get());
                return true;
            }
            if (isIn(mx, my, pX, py, pW, ph)) {
                partySet.accept(!partyGet.get());
                return true;
            }
            if (isIn(mx, my, gX, py, gW, ph)) {
                guildSet.accept(!guildGet.get());
                return true;
            }
            if (isIn(mx, my, pubX, py, pubW, ph)) {
                publicSet.accept(!publicGet.get());
                return true;
            }
            if (isIn(mx, my, dmX, py, dmW, ph)) {
                dmSet.accept(!dmGet.get());
                return true;
            }
            return false;
        }
    }

    private class ToggleCard extends CardItem {
        final Supplier<Boolean> getter;
        final Consumer<Boolean> setter;
        float switchAnim = -1f;

        ToggleCard(String cat, String title, String desc, Supplier<Boolean> getter, Consumer<Boolean> setter) {
            super(cat, title, desc);
            this.getter = getter;
            this.setter = setter;
        }

        @Override int getHeight(int w) { return dynamicHeightForText(textAreaWidth(w, 40, 0)); }

        @Override
        void updateAnim(float dt, boolean hovered) {
            super.updateAnim(dt, hovered);
            float tgt = getter.get() ? 1f : 0f;
            if (switchAnim < 0f) switchAnim = tgt;
            else switchAnim += (tgt - switchAnim) * Math.min(1f, dt * 16f);
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, depth > 0);
            int swW = 36, swH = 18;
            int swX = x + w - swW - 14;
            int swY = y + (h - swH) / 2;
            int leftPad = depth > 0 ? 15 : 14;
            drawTitleAndDesc(ctx, x, y, swX - x - leftPad - 12, alphaMul, leftPad);

            int trackCol = lerpArgb(withAlpha(pToggleOff, (int) (240 * alphaMul)),
                    withAlpha(pAccent, (int) (248 * alphaMul)), switchAnim);
            drawRoundedRect(ctx, swX, swY, swW, swH, trackCol, swH / 2);
            drawRoundedHollowRect(ctx, swX, swY, swW, swH,
                    lerpArgb(withAlpha(pBorder, (int) (160 * alphaMul)), withAlpha(pAccentHot, (int) (230 * alphaMul)), switchAnim), swH / 2);

            int knobSize = 14;
            int knobX = swX + 2 + Math.round((swW - knobSize - 4) * switchAnim);
            int knobCol = switchAnim > 0.5f ? contrastInk(pAccent) : 0xFFF8FAFC;
            drawSmoothCircle(ctx, knobX, swY + 2, knobSize, withAlpha(knobCol, (int) (255 * alphaMul)));
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button == 0 && isIn(mx, my, x, y, w, getHeight(w))) {
                setter.accept(!getter.get());
                return true;
            }
            return false;
        }
    }

    private class ButtonCard extends CardItem {
        final String btnLabel;
        final Runnable action;

        ButtonCard(String cat, String title, String desc, String btnLabel, Runnable action) {
            super(cat, title, desc);
            this.btnLabel = btnLabel;
            this.action = action;
        }

        private int btnWidth() { return Math.max(60, uiWidth(btnLabel, true) + 24); }

        @Override int getHeight(int w) { return dynamicHeightForText(textAreaWidth(w, btnWidth() + 4, 0)); }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, depth > 0);
            int bw = btnWidth();
            int bh = 22;
            int bx = x + w - bw - 14;
            int by = y + (h - bh) / 2;
            int leftPad = depth > 0 ? 15 : 14;
            drawTitleAndDesc(ctx, x, y, bx - x - leftPad - 12, alphaMul, leftPad);

            boolean hov = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, bx, by, bw, bh);
            int bg = hov ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface;
            drawRoundedRect(ctx, bx, by, bw, bh, withAlpha(bg, (int) (225 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, bw, bh,
                    withAlpha(hov ? pAccentHot : pAccent, (int) (215 * alphaMul)), 6);
            int lw = uiWidth(btnLabel, true);
            int ink = contrastInk(bg);
            drawUiText(ctx, btnLabel, bx + (bw - lw) / 2, by + 6, withAlpha(ink, (int) (255 * alphaMul)), true, isLightColor(ink));
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int h = getHeight(w);
            int bw = btnWidth();
            int bh = 22;
            int bx = x + w - bw - 14;
            int by = y + (h - bh) / 2;
            // Only trigger when clicking the actual button (prevents accidental card background clicks)
            if (isIn(mx, my, bx, by, bw, bh)) {
                action.run();
                return true;
            }
            return false;
        }
    }

    private class SegmentCard extends CardItem {
        final String leftLabel, rightLabel;
        final Supplier<Boolean> isRightGetter;
        final Consumer<Boolean> setter;

        SegmentCard(String cat, String title, String desc, String leftLabel, String rightLabel,
                    Supplier<Boolean> isRightGetter, Consumer<Boolean> setter) {
            super(cat, title, desc);
            this.leftLabel = leftLabel;
            this.rightLabel = rightLabel;
            this.isRightGetter = isRightGetter;
            this.setter = setter;
        }

        private int segWidth() {
            return Math.max(54, Math.max(uiWidth(leftLabel, true), uiWidth(rightLabel, true)) + 16);
        }

        @Override int getHeight(int w) { return dynamicHeightForText(textAreaWidth(w, segWidth() * 2 + 8, 0)); }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, depth > 0);
            int segW = segWidth();
            int totalW = segW * 2 + 4;
            int bh = 22;
            int bx = x + w - totalW - 14;
            int by = y + (h - bh) / 2;
            int leftPad = depth > 0 ? 15 : 14;
            drawTitleAndDesc(ctx, x, y, bx - x - leftPad - 12, alphaMul, leftPad);

            boolean right = isRightGetter.get();
            drawRoundedRect(ctx, bx, by, totalW, bh, withAlpha(pModalSurface, (int) (235 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, totalW, bh, withAlpha(pBorder, (int) (185 * alphaMul)), 6);

            int actX = right ? (bx + segW + 2) : (bx + 2);
            drawRoundedRect(ctx, actX, by + 2, segW, bh - 4, withAlpha(pAccent, (int) (240 * alphaMul)), 5);

            int actInk = contrastInk(pAccent);
            boolean actShadow = isLightColor(actInk);
            int lw1 = uiWidth(leftLabel, !right);
            int lw2 = uiWidth(rightLabel, right);
            drawUiText(ctx, leftLabel, bx + 2 + (segW - lw1) / 2, by + 6,
                    withAlpha(!right ? actInk : pMuted, (int) (255 * alphaMul)), !right, !right ? actShadow : true);
            drawUiText(ctx, rightLabel, bx + segW + 2 + (segW - lw2) / 2, by + 6,
                    withAlpha(right ? actInk : pMuted, (int) (255 * alphaMul)), right, right ? actShadow : true);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int h = getHeight(w);
            int segW = segWidth();
            int totalW = segW * 2 + 4;
            int bx = x + w - totalW - 14;
            int by = y + (h - 22) / 2;
            if (isIn(mx, my, bx, by, segW + 2, 22)) {
                setter.accept(false);
                return true;
            }
            if (isIn(mx, my, bx + segW + 2, by, segW + 2, 22)) {
                setter.accept(true);
                return true;
            }
            return false;
        }
    }

    private class DropdownCard extends CardItem {
        final String[] options;
        final IntSupplier getter;
        final IntConsumer setter;

        DropdownCard(String cat, String title, String desc, String[] options, IntSupplier getter, IntConsumer setter) {
            super(cat, title, desc);
            this.options = options;
            this.getter = getter;
            this.setter = setter;
        }

        private int boxWidth(int w) { return Math.min(130, Math.max(90, w / 4)); }

        @Override int getHeight(int w) { return dynamicHeightForText(textAreaWidth(w, boxWidth(w) + 6, 0)); }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, depth > 0);
            int bw = boxWidth(w);
            int bh = 22;
            int bx = x + w - bw - 14;
            int by = y + (h - bh) / 2;
            int leftPad = depth > 0 ? 15 : 14;
            drawTitleAndDesc(ctx, x, y, bx - x - leftPad - 12, alphaMul, leftPad);

            boolean isOpen = (openDropdown == this);
            boolean hov = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, bx, by, bw, bh);
            drawRoundedRect(ctx, bx, by, bw, bh, withAlpha(pModalSurface, (int) (240 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, bw, bh,
                    withAlpha((isOpen || hov) ? pAccentHot : pBorder, (int) (205 * alphaMul)), 6);

            int idx = getter.getAsInt();
            String rawLbl = (idx >= 0 && idx < options.length) ? options[idx].toUpperCase(Locale.ROOT) : "CUSTOM";
            String lbl = ellipsize(rawLbl, bw - 22, true);
            drawUiText(ctx, lbl, bx + 9, by + 6, withAlpha(idx < 0 ? pAccentHot : pText, (int) (255 * alphaMul)), true, true);
            drawUiText(ctx, isOpen ? "v" : ">", bx + bw - 12, by + 6,
                    withAlpha(isOpen ? pAccentHot : pMuted, (int) (240 * alphaMul)), true, false);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int h = getHeight(w);
            int bw = boxWidth(w);
            int bh = 22;
            int bx = x + w - bw - 14;
            int by = y + (h - bh) / 2;
            if (isIn(mx, my, bx, by, bw, bh)) {
                openDropdown = this;
                ddAnchorX = bx;
                ddAnchorY = by + bh + 4;
                ddW = Math.max(bw, 124);
                ddScroll = Math.max(0, getter.getAsInt() - 2);
                return true;
            }
            return false;
        }
    }

    private class SliderCard extends CardItem {
        final float min, max, step;
        final String suffix;
        final Supplier<Float> getter;
        final Consumer<Float> setter;
        int trackX, trackW;

        SliderCard(String cat, String title, String desc, float min, float max, float step, String suffix,
                   Supplier<Float> getter, Consumer<Float> setter) {
            super(cat, title, desc);
            this.min = min;
            this.max = max;
            this.step = step;
            this.suffix = suffix;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        int getHeight(int w) {
            int ctrlW = Math.min(116, Math.max(76, w / 4)) + 54;
            return dynamicHeightForText(textAreaWidth(w, ctrlW, 0));
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            boolean active = (draggingSlider == this);
            drawCardShell(ctx, x, y, w, h, alphaMul, depth > 0 || active);

            float val = clamp(getter.get(), min, max);
            float pct = (val - min) / Math.max(0.0001f, max - min);
            String valStr = String.format(Locale.ROOT, "%.2f%s", val, suffix);

            int valBoxW = 42;
            trackW = Math.min(116, Math.max(76, w / 4));
            int valBoxX = x + w - valBoxW - 14;
            trackX = valBoxX - trackW - 10;
            int midY = y + h / 2;
            int leftPad = depth > 0 ? 15 : 14;

            drawTitleAndDesc(ctx, x, y, trackX - x - leftPad - 12, alphaMul, leftPad);

            drawRoundedRect(ctx, trackX, midY - 3, trackW, 6, withAlpha(pToggleOff, (int) (235 * alphaMul)), 3);
            int fillW = Math.max(6, Math.round(trackW * pct));
            drawRoundedRect(ctx, trackX, midY - 3, fillW, 6, withAlpha(pAccent, (int) (245 * alphaMul)), 3);

            int thumbX = trackX + Math.round((trackW - 6) * pct);
            drawRoundedRect(ctx, thumbX, midY - 7, 6, 14, withAlpha(0xFFF8FAFC, (int) (255 * alphaMul)), 3);

            drawRoundedRect(ctx, valBoxX, midY - 10, valBoxW, 20, withAlpha(pModalSurface, (int) (235 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, valBoxX, midY - 10, valBoxW, 20,
                    withAlpha(active ? pAccentHot : pBorder, (int) (195 * alphaMul)), 5);
            int vw = uiWidth(valStr, true);
            drawUiText(ctx, valStr, valBoxX + (valBoxW - vw) / 2, midY - 4,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button == 0 && isIn(mx, my, trackX - 6, y + 6, trackW + 12, getHeight(w) - 12)) {
                draggingSlider = this;
                updateFromMouse(mx);
                return true;
            }
            return false;
        }

        void updateFromMouse(int mx) {
            float pct = clamp((mx - trackX) / (float) Math.max(1, trackW), 0f, 1f);
            float raw = min + pct * (max - min);
            float snapped = Math.round(raw / step) * step;
            setter.accept(clamp(snapped, min, max));
        }
    }

    private class TextCard extends CardItem {
        final TextBoxState box;
        final boolean ampPreview;
        Supplier<Integer> swatchSupplier = null;

        TextCard(String cat, String title, String desc, String placeholder, int maxLen, boolean ampPreview,
                 Supplier<String> getter, Consumer<String> setter) {
            super(cat, title, desc);
            this.ampPreview = ampPreview;
            this.box = new TextBoxState(placeholder, maxLen, true, getter, setter);
        }

        TextCard withSwatch(Supplier<Integer> swatch) {
            this.swatchSupplier = swatch;
            return this;
        }

        @Override int getHeight(int w) { return 66; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            boolean focused = (focusedBox == box);
            if (!focused) box.syncFromGetterIfIdle();
            drawCardShell(ctx, x, y, w, h, alphaMul, depth > 0 || focused);

            int pad = depth > 0 ? 15 : 14;
            int rightReserve = 14;
            if (swatchSupplier != null) {
                int swCol = swatchSupplier.get();
                drawRoundedRect(ctx, x + w - 30, y + 7, 16, 14, withAlpha(swCol, (int) (255 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, x + w - 30, y + 7, 16, 14, withAlpha(pBorder, (int) (210 * alphaMul)), 4);
                rightReserve = 38;
            } else if (ampPreview && !box.text.isEmpty()) {
                // Always render & color preview safely clipped without disappearing when long
                int maxPrevW = Math.max(60, w / 2 - 16);
                Component prev = TextReplacer.buildNameComponent(box.text, "", false, false);
                int pw = Math.min(maxPrevW, font.width(prev));
                int px = x + w - pw - 14;
                int sy1 = Math.max(contentY, y + 5);
                int sy2 = Math.min(contentY + contentH, y + 21);
                if (sy2 > sy1) {
                    ctx.enableScissor(px, sy1, x + w - 12, sy2);
                    ctx.text(font, prev, px, y + 8, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)), true);
                    ctx.disableScissor();
                }
                rightReserve = pw + 24;
            }

            drawUiText(ctx, ellipsize(title, w - pad - rightReserve, true), x + pad, y + 8,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);
            if (!desc.isEmpty()) {
                drawUiText(ctx, ellipsize(desc, w - pad - 14, false), x + pad, y + 21,
                        withAlpha(pMuted, (int) (230 * alphaMul)), false, true);
            }

            int bx = x + pad;
            int by = y + 35;
            int bw = w - pad - 14;
            int bh = 22;
            drawRoundedRect(ctx, bx, by, bw, bh, withAlpha(pModalSurface, (int) (242 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, bw, bh,
                    withAlpha(focused ? pAccentHot : pBorder, (int) ((focused ? 240 : 165) * alphaMul)), 6);
            box.renderTextOnly(ctx, bx + 8, by + 6, bw - 16, focused, pText, pDisabled, pAccentHot, now);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            int pad = depth > 0 ? 15 : 14;
            if (button == 0 && isIn(mx, my, x + pad, y + 35, w - pad - 14, 22)) {
                setFocusedBox(box);
                box.cursorToEnd();
                return true;
            }
            return false;
        }
    }

    private class GroupCard extends CardItem {
        final List<CardItem> children = new ArrayList<>();
        boolean expanded = false;

        GroupCard(String cat, String title, String desc) {
            super(cat, title, desc);
        }

        void addChild(CardItem c) { children.add(c); }

        @Override int getHeight(int w) { return 34; }

        @Override
        int getTotalHeight(int w) {
            int h = getHeight(w);
            if (expanded) {
                int childW = w - 14;
                for (CardItem c : children) h += c.getTotalHeight(childW) + 6;
            }
            return h;
        }

        @Override
        CardItem findRightClickTarget(int x, int y, int w, int mx, int my) {
            if (expanded) {
                int cy = y + getHeight(w) + 6;
                int indent = 14;
                int childW = w - indent;
                for (CardItem c : children) {
                    int ch = c.getTotalHeight(childW);
                    if (my >= cy && my < cy + ch) {
                        return c.findRightClickTarget(x + indent, cy, childW, mx, my);
                    }
                    cy += ch + 6;
                }
            }
            return null;
        }

        @Override
        void updateAnim(float dt, boolean hovered) {
            super.updateAnim(dt, hovered);
            if (expanded) {
                for (CardItem c : children) c.updateAnim(dt, false);
            }
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int hdrH = getHeight(w);
            boolean hdrHov = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, x, y, w, hdrH);
            if (hdrHov && !desc.isEmpty()) hoverTooltip = desc;

            drawCardShell(ctx, x, y, w, hdrH, alphaMul, true);

            String badge = children.size() + " items";
            int bw = uiWidth(badge, false) + 16;
            int bx = x + w - bw - 26;
            int by = y + (hdrH - 18) / 2;

            drawUiText(ctx, ellipsize(title, bx - x - 24, true), x + 15, y + 12,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);

            drawRoundedRect(ctx, bx, by, bw, 18, withAlpha(pModalSurface, (int) (220 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, bx, by, bw, 18, withAlpha(pBorder, (int) (185 * alphaMul)), 5);
            drawUiText(ctx, badge, bx + 8, by + 4, withAlpha(pMuted, (int) (235 * alphaMul)), false, true);
            drawUiText(ctx, expanded ? "v" : ">", x + w - 17, y + 12,
                    withAlpha(expanded ? pAccentHot : pText, (int) (245 * alphaMul)), true, false);

            if (expanded) {
                int cy = y + hdrH + 6;
                int indent = 14;
                int childW = w - indent;
                for (CardItem c : children) {
                    int ch = c.getTotalHeight(childW);
                    boolean cHov = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, x + indent, cy, childW, ch);
                    c.hoverAnim += ((cHov ? 1f : 0f) - c.hoverAnim) * 0.25f;
                    c.render(ctx, x + indent, cy, childW, mouseX, mouseY, alphaMul, now, depth + 1);
                    cy += ch + 6;
                }
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            int hdrH = getHeight(w);
            if (button == 0 && isIn(mx, my, x, y, w, hdrH)) {
                expanded = !expanded;
                return true;
            }
            if (expanded) {
                int cy = y + hdrH + 6;
                int indent = 14;
                int childW = w - indent;
                for (CardItem c : children) {
                    int ch = c.getTotalHeight(childW);
                    if (my >= cy && my < cy + ch) {
                        if (c.mouseClicked(x + indent, cy, childW, mx, my, button, depth + 1)) {
                            return true;
                        }
                    }
                    cy += ch + 6;
                }
            }
            return false;
        }
    }

    /** Live 3D Cosmetics Studio Card (mouse-following 3D player doll + clipped Name/Badge + quick actions). */
    private class PreviewBannerCard extends CardItem {
        PreviewBannerCard(String cat) { super(cat, "Live 3D Cosmetics Studio", ""); }
        @Override int getHeight(int w) { return 108; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, true);
            CosmeticData d = CosmeticManager.selfCosmetics;

            // Left 3D Player Doll Viewport
            int dollW = 74, dollH = h - 16;
            int dollX = x + 12, dollY = y + 8;
            drawRoundedRect(ctx, dollX, dollY, dollW, dollH, withAlpha(pModalSurface, (int) (235 * alphaMul)), 7);
            drawRoundedHollowRect(ctx, dollX, dollY, dollW, dollH, withAlpha(pBorder, (int) (185 * alphaMul)), 7);
            if (minecraft != null && minecraft.player != null) {
                InventoryScreen.extractEntityInInventoryFollowsMouse(
                        ctx,
                        dollX + 2, dollY + 2,
                        dollX + dollW - 2, dollY + dollH - 2,
                        28,
                        0.0625f,
                        (float) mouseX, (float) mouseY,
                        minecraft.player
                );
            }

            // Right Studio Info & Controls
            int infoX = dollX + dollW + 14;
            int infoW = Math.max(80, x + w - infoX - 14);

            // Clipped Live Name + Badge strip (never overlaps buttons or edges!)
            int stripY = y + 10;
            drawRoundedRect(ctx, infoX, stripY, infoW, 24, withAlpha(pModalSurface, (int) (225 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, infoX, stripY, infoW, 24, withAlpha(pBorder, (int) (150 * alphaMul)), 6);
            int clipY1 = Math.max(contentY, stripY + 2);
            int clipY2 = Math.min(contentY + contentH, stripY + 22);
            if (clipY2 > clipY1) {
                ctx.enableScissor(infoX + 6, clipY1, infoX + infoW - 6, clipY2);
                int cx = infoX + 8;
                if (d.badgeText != null && !d.badgeText.isEmpty()) {
                    Component b = Component.literal(d.badgeText.replace("&", "\u00A7") + " ");
                    ctx.text(font, b, cx, stripY + 8, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)), true);
                    cx += font.width(b);
                }
                ctx.text(font, CosmeticManager.buildStyledNamePreview(d), cx, stripY + 8, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)), true);
                ctx.disableScissor();
            }

            // Live stats & sync line
            String shadowState = TextReplacer.isAutoShadow(d.shadowColor) ? "Auto"
                    : (TextReplacer.isNoShadow(d.shadowColor) ? "None"
                    : (TextReplacer.isAnimatedColor(d.shadowColor) ? "Anim" : "Custom"));
            String stats = String.format(Locale.ROOT, "Scale: %.2fx%s  |  Shadow: %s  |  Halo: %s  |  Wings: %s",
                    Math.abs(d.sizeY), d.isFlipped() ? " (Flip)" : "",
                    shadowState, d.showHalo ? "ON" : "OFF", d.showWings ? "ON" : "OFF");
            drawUiText(ctx, ellipsize(stats, infoW, false), infoX + 2, y + 42,
                    withAlpha(pMuted, (int) (235 * alphaMul)), false, true);

            String status = "Cloud: " + (cosmeticsDirty ? "Unsaved*" : CosmeticManager.lastSyncStatus)
                    + (d.customName != null && !d.customName.isEmpty() ? "  |  Self Alias Active" : "");
            drawUiText(ctx, ellipsize(status, infoW, false), infoX + 2, y + 56,
                    withAlpha(cosmeticsDirty ? pAccentHot : pDisabled, (int) (240 * alphaMul)), false, true);

            // Bottom quick action pills: Flip, 1.0x, SYNC
            int btnY = y + h - 30;
            int bh = 22;
            int gap = 6;
            int bw = (infoW - gap * 2) / 3;
            drawStudioPill(ctx, infoX, btnY, bw, bh, "FLIP", d.isFlipped(), mouseX, mouseY, alphaMul);
            drawStudioPill(ctx, infoX + bw + gap, btnY, bw, bh, "1.0x", !d.hasCustomSize(), mouseX, mouseY, alphaMul);
            drawStudioPill(ctx, infoX + (bw + gap) * 2, btnY, infoW - (bw + gap) * 2, bh,
                    cosmeticsDirty ? "SYNC*" : "SYNC", cosmeticsDirty, mouseX, mouseY, alphaMul);
        }

        private void drawStudioPill(GuiGraphicsExtractor ctx, int bx, int by, int bw, int bh,
                                    String lbl, boolean active, int mx, int my, float alphaMul) {
            boolean hov = openDropdown == null && contextMenuCard == null && isIn(mx, my, bx, by, bw, bh);
            int bg = active ? pAccent : (hov ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface);
            drawRoundedRect(ctx, bx, by, bw, bh, withAlpha(bg, (int) (230 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, bw, bh,
                    withAlpha((active || hov) ? pAccentHot : pBorder, (int) (210 * alphaMul)), 6);
            int ink = contrastInk(bg);
            String safe = ellipsize(lbl, bw - 8, true);
            drawUiText(ctx, safe, bx + (bw - uiWidth(safe, true)) / 2, by + 6,
                    withAlpha(ink, (int) (255 * alphaMul)), true, isLightColor(ink));
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int h = getHeight(w);
            int infoX = x + 12 + 74 + 14;
            int infoW = Math.max(80, x + w - infoX - 14);
            int btnY = y + h - 30;
            int bh = 22;
            int gap = 6;
            int bw = (infoW - gap * 2) / 3;
            CosmeticData d = CosmeticManager.selfCosmetics;

            if (isIn(mx, my, infoX, btnY, bw, bh)) {
                d.sizeY = -d.sizeY;
                markCosmeticDirty();
                return true;
            }
            if (isIn(mx, my, infoX + bw + gap, btnY, bw, bh)) {
                d.sizeX = 1.0f; d.sizeY = 1.0f; d.sizeZ = 1.0f;
                markCosmeticDirty();
                return true;
            }
            if (isIn(mx, my, infoX + (bw + gap) * 2, btnY, infoW - (bw + gap) * 2, bh)) {
                cosmeticsDirty = false;
                CosmeticManager.saveAndSyncSelf();
                return true;
            }
            return false;
        }
    }

    // ===================== INLINE TEXT BOX =====================

    private final class TextBoxState {
        final String placeholder;
        final int maxLen;
        final boolean liveUpdate;
        final Supplier<String> getter;
        final Consumer<String> setter;
        String text = "";
        int cursor = 0;

        TextBoxState(String placeholder, int maxLen, boolean liveUpdate, Supplier<String> getter, Consumer<String> setter) {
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
                this.text = g != null ? g : "";
                this.cursor = Math.min(this.cursor, this.text.length());
            }
        }

        void cursorToEnd() { this.cursor = this.text.length(); }

        void insertText(String s) {
            if (s == null || s.isEmpty()) return;
            String clean = s.replace("\r", "").replace("\n", "");
            int avail = Math.max(0, maxLen - text.length());
            if (avail <= 0) return;
            if (clean.length() > avail) clean = clean.substring(0, avail);
            text = text.substring(0, cursor) + clean + text.substring(cursor);
            cursor += clean.length();
            if (liveUpdate) commit();
        }

        boolean handleKey(int key, boolean ctrl, Minecraft mc) {
            if (ctrl && key == InputConstants.KEY_V && mc != null) {
                insertText(mc.keyboardHandler.getClipboard());
                return true;
            }
            if (ctrl && key == InputConstants.KEY_C && mc != null) {
                mc.keyboardHandler.setClipboard(text);
                return true;
            }
            if (key == InputConstants.KEY_BACKSPACE) {
                if (cursor > 0 && !text.isEmpty()) {
                    text = text.substring(0, cursor - 1) + text.substring(cursor);
                    cursor--;
                    if (liveUpdate) commit();
                }
                return true;
            }
            if (key == InputConstants.KEY_DELETE) {
                if (cursor < text.length()) {
                    text = text.substring(0, cursor) + text.substring(cursor + 1);
                    if (liveUpdate) commit();
                }
                return true;
            }
            if (key == InputConstants.KEY_LEFT) { cursor = Math.max(0, cursor - 1); return true; }
            if (key == InputConstants.KEY_RIGHT) { cursor = Math.min(text.length(), cursor + 1); return true; }
            if (key == InputConstants.KEY_HOME) { cursor = 0; return true; }
            if (key == InputConstants.KEY_END) { cursor = text.length(); return true; }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) { commit(); return true; }
            return false;
        }

        void commit() {
            if (setter != null) setter.accept(text);
        }

        void renderTextOnly(GuiGraphicsExtractor ctx, int tx, int ty, int maxW,
                            boolean focused, int textCol, int placeholderCol, int cursorCol, long now) {
            if (text.isEmpty() && !focused) {
                drawUiText(ctx, ellipsize(placeholder, maxW, false), tx, ty, placeholderCol, false, false);
                return;
            }
            String before = text.substring(0, Math.min(cursor, text.length()));
            int curPx = uiWidth(before, false);
            String shown = text;
            int drawCurX = tx + curPx;
            if (uiWidth(text, false) > maxW) {
                int start = 0;
                while (start < cursor && uiWidth(text.substring(start, cursor), false) > maxW - 8) {
                    start++;
                }
                int end = text.length();
                while (end > start && uiWidth(text.substring(start, end), false) > maxW) {
                    end--;
                }
                shown = text.substring(start, end);
                drawCurX = tx + uiWidth(text.substring(start, Math.min(cursor, end)), false);
            }
            drawUiText(ctx, shown, tx, ty, textCol, false, true);
            if (focused && ((now / 480L) % 2L == 0L)) {
                ctx.fill(drawCurX, ty - 1, drawCurX + 1, ty + 9, cursorCol);
            }
        }
    }

    // ===================== PRECOMPUTED SDF ANTI-ALIASED HELPERS =====================

    private static float[][] getFillCovLut(int r) {
        return FILL_COV_LUT.computeIfAbsent(r, rad -> {
            float[][] lut = new float[rad][rad];
            for (int py = 0; py < rad; py++) {
                double dy = rad - py - 0.5;
                for (int px = 0; px < rad; px++) {
                    double dx = rad - px - 0.5;
                    lut[py][px] = (float) clampD(rad - Math.hypot(dx, dy) + 0.5, 0.0, 1.0);
                }
            }
            return lut;
        });
    }

    private static float[][] getRingCovLut(int r) {
        return RING_COV_LUT.computeIfAbsent(r, rad -> {
            float[][] lut = new float[rad][rad];
            double ringR = rad - 0.5;
            for (int py = 0; py < rad; py++) {
                double dy = rad - py - 0.5;
                for (int px = 0; px < rad; px++) {
                    double dx = rad - px - 0.5;
                    lut[py][px] = (float) clampD(1.0 - Math.abs(Math.hypot(dx, dy) - ringR), 0.0, 1.0);
                }
            }
            return lut;
        });
    }

    private static boolean isIn(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static double clampD(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float easeOutCubic(float t) {
        float inv = 1f - clamp(t, 0f, 1f);
        return 1f - inv * inv * inv;
    }

    private static int withAlpha(int col, int alpha) {
        return (col & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    private static boolean isLightColor(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return (0.299 * r + 0.587 * g + 0.114 * b) > 142.0;
    }

    private static int contrastInk(int bgArgb) {
        return isLightColor(bgArgb) ? 0xFF0A0E12 : 0xFFF8FAFC;
    }

    private static int lerpArgb(int c0, int c1, float t) {
        float f = clamp(t, 0f, 1f);
        int a0 = (c0 >> 24) & 0xFF, r0 = (c0 >> 16) & 0xFF, g0 = (c0 >> 8) & 0xFF, b0 = c0 & 0xFF;
        int a1 = (c1 >> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        return ((int) (a0 + (a1 - a0) * f) << 24)
                | ((int) (r0 + (r1 - r0) * f) << 16)
                | ((int) (g0 + (g1 - g0) * f) << 8)
                | (int) (b0 + (b1 - b0) * f);
    }

    private static void drawRoundedRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color, int radius) {
        if (w <= 0 || h <= 0) return;
        int baseA = (color >>> 24) & 0xFF;
        if (baseA == 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        ctx.fill(x + r, y, x + w - r, y + h, color);
        ctx.fill(x, y + r, x + r, y + h - r, color);
        ctx.fill(x + w - r, y + r, x + w, y + h - r, color);

        float[][] lut = getFillCovLut(r);
        for (int py = 0; py < r; py++) {
            float[] rowLut = lut[py];
            int solidStart = r;
            for (int px = 0; px < r; px++) {
                float cov = rowLut[px];
                if (cov >= 0.99f) { solidStart = px; break; }
                if (cov > 0.06f) {
                    int c = withAlpha(color, Math.round(baseA * cov));
                    ctx.fill(x + px, y + py, x + px + 1, y + py + 1, c);
                    ctx.fill(x + w - px - 1, y + py, x + w - px, y + py + 1, c);
                    ctx.fill(x + px, y + h - py - 1, x + px + 1, y + h - py, c);
                    ctx.fill(x + w - px - 1, y + h - py - 1, x + w - px, y + h - py, c);
                }
            }
            if (solidStart < r) {
                ctx.fill(x + solidStart, y + py, x + r, y + py + 1, color);
                ctx.fill(x + w - r, y + py, x + w - solidStart, y + py + 1, color);
                ctx.fill(x + solidStart, y + h - py - 1, x + r, y + h - py, color);
                ctx.fill(x + w - r, y + h - py - 1, x + w - solidStart, y + h - py, color);
            }
        }
    }

    private static void drawSmoothCircle(GuiGraphicsExtractor ctx, int x, int y, int size, int color) {
        drawRoundedRect(ctx, x, y, size, size, color, size / 2);
    }

    private static void drawVerticalGradientRounded(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                                                    int topCol, int botCol, int radius) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        float invH = 1f / Math.max(1, h - 1);
        float[][] lut = r > 0 ? getFillCovLut(r) : null;

        for (int py = 0; py < r; py++) {
            int rowCol = lerpArgb(topCol, botCol, py * invH);
            int baseA = (rowCol >>> 24) & 0xFF;
            float[] rowLut = lut[py];
            int solidStart = r;
            for (int px = 0; px < r; px++) {
                float cov = rowLut[px];
                if (cov >= 0.99f) { solidStart = px; break; }
                if (cov > 0.06f) {
                    int c = withAlpha(rowCol, Math.round(baseA * cov));
                    ctx.fill(x + px, y + py, x + px + 1, y + py + 1, c);
                    ctx.fill(x + w - px - 1, y + py, x + w - px, y + py + 1, c);
                }
            }
            ctx.fill(x + solidStart, y + py, x + w - solidStart, y + py + 1, rowCol);
        }

        int step = 3;
        for (int row = r; row < h - r; row += step) {
            int segH = Math.min(step, h - r - row);
            ctx.fill(x, y + row, x + w, y + row + segH, lerpArgb(topCol, botCol, row * invH));
        }

        for (int py = 0; py < r; py++) {
            int row = h - 1 - py;
            int rowCol = lerpArgb(topCol, botCol, row * invH);
            int baseA = (rowCol >>> 24) & 0xFF;
            float[] rowLut = lut[py];
            int solidStart = r;
            for (int px = 0; px < r; px++) {
                float cov = rowLut[px];
                if (cov >= 0.99f) { solidStart = px; break; }
                if (cov > 0.06f) {
                    int c = withAlpha(rowCol, Math.round(baseA * cov));
                    ctx.fill(x + px, y + row, x + px + 1, y + row + 1, c);
                    ctx.fill(x + w - px - 1, y + row, x + w - px, y + row + 1, c);
                }
            }
            ctx.fill(x + solidStart, y + row, x + w - solidStart, y + row + 1, rowCol);
        }
    }

    private static void drawHGradientRounded(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                                             int leftCol, int rightCol, int radius) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        float invW = 1f / Math.max(1, w - 1);
        float[][] lut = r > 0 ? getFillCovLut(r) : null;

        for (int px = 0; px < r; px++) {
            int colL = lerpArgb(leftCol, rightCol, px * invW);
            int colR = lerpArgb(leftCol, rightCol, (w - 1 - px) * invW);
            int aL = (colL >>> 24) & 0xFF;
            int aR = (colR >>> 24) & 0xFF;
            int solidStart = r;
            for (int py = 0; py < r; py++) {
                float cov = lut[py][px];
                if (cov >= 0.99f) { solidStart = py; break; }
                if (cov > 0.06f) {
                    int cL = withAlpha(colL, Math.round(aL * cov));
                    int cR = withAlpha(colR, Math.round(aR * cov));
                    ctx.fill(x + px, y + py, x + px + 1, y + py + 1, cL);
                    ctx.fill(x + px, y + h - py - 1, x + px + 1, y + h - py, cL);
                    ctx.fill(x + w - px - 1, y + py, x + w - px, y + py + 1, cR);
                    ctx.fill(x + w - px - 1, y + h - py - 1, x + w - px, y + h - py, cR);
                }
            }
            ctx.fill(x + px, y + solidStart, x + px + 1, y + h - solidStart, colL);
            ctx.fill(x + w - px - 1, y + solidStart, x + w - px, y + h - solidStart, colR);
        }

        int step = 3;
        for (int cx = r; cx < w - r; cx += step) {
            int segW = Math.min(step, w - r - cx);
            ctx.fill(x + cx, y, x + cx + segW, y + h, lerpArgb(leftCol, rightCol, cx * invW));
        }
    }

    private class SoundBuilderCard extends CardItem {
        final TextBoxState triggerBox;
        final TextBoxState prefixBox;
        final TextBoxState suffixBox;
        static final int FILES_PER_PAGE = 5;

        SoundBuilderCard(String cat) {
            super(cat, "Add Custom Sound Alert", "Match plain chat text (no colour codes) with .wav or .ogg from config/liveva_sounds");
            this.triggerBox = new TextBoxState("Trigger text (no colour)", 80, true,
                    () -> soundTriggerInput, v -> soundTriggerInput = v);
            this.prefixBox = new TextBoxState("Prefix (before text)", 48, true,
                    () -> soundPrefixInput, v -> soundPrefixInput = v);
            this.suffixBox = new TextBoxState("Suffix (after text)", 48, true,
                    () -> soundSuffixInput, v -> soundSuffixInput = v);
        }

        private boolean needsPrefix() {
            return soundModeInput == LiveModClient.SoundMatchMode.PREFIX_TEXT
                    || soundModeInput == LiveModClient.SoundMatchMode.PREFIX_TEXT_SUFFIX;
        }

        private boolean needsSuffix() {
            return soundModeInput == LiveModClient.SoundMatchMode.TEXT_SUFFIX
                    || soundModeInput == LiveModClient.SoundMatchMode.PREFIX_TEXT_SUFFIX;
        }

        @Override
        int getHeight(int w) {
            return (needsPrefix() || needsSuffix()) ? 210 : 186;
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            boolean anyFocused = (focusedBox == triggerBox || focusedBox == prefixBox || focusedBox == suffixBox);
            if (focusedBox != triggerBox) triggerBox.syncFromGetterIfIdle();
            if (focusedBox != prefixBox) prefixBox.syncFromGetterIfIdle();
            if (focusedBox != suffixBox) suffixBox.syncFromGetterIfIdle();

            drawCardShell(ctx, x, y, w, h, alphaMul, anyFocused);

            int pad = 12;
            int gap = 10;
            int innerW = w - pad * 2;
            int leftW = Math.max(150, (int) (innerW * 0.58f));
            int rightX = x + pad + leftW + gap;
            int rightW = Math.max(100, innerW - leftW - gap);
            int lx = x + pad;
            int cy = y + 10;

            // --- LEFT COLUMN: Trigger Text + Match Mode + Prefix/Suffix + Volume + Actions ---
            drawUiText(ctx, "TRIGGER TEXT (NO COLOUR)", lx, cy, withAlpha(pMuted, (int) (235 * alphaMul)), true, false);
            cy += 12;
            drawRoundedRect(ctx, lx, cy, leftW, 22, withAlpha(pModalSurface, (int) (242 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, lx, cy, leftW, 22,
                    withAlpha(focusedBox == triggerBox ? pAccentHot : pBorder, (int) ((focusedBox == triggerBox ? 240 : 165) * alphaMul)), 6);
            triggerBox.renderTextOnly(ctx, lx + 8, cy + 6, leftW - 16, focusedBox == triggerBox, pText, pDisabled, pAccentHot, now);
            cy += 28;

            // Match Mode selector row
            drawUiText(ctx, "CONDITION:", lx, cy + 6, withAlpha(pMuted, (int) (230 * alphaMul)), true, false);
            int modeLblW = uiWidth("CONDITION:", true) + 8;
            int modeBtnX = lx + modeLblW;
            int modeBtnW = Math.max(80, leftW - modeLblW);
            boolean hovMode = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, modeBtnX, cy, modeBtnW, 20);
            int modeBg = hovMode ? lerpArgb(pBtnSurface, pAccent, 0.30f) : pBtnSurface;
            drawRoundedRect(ctx, modeBtnX, cy, modeBtnW, 20, withAlpha(modeBg, (int) (235 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, modeBtnX, cy, modeBtnW, 20,
                    withAlpha(hovMode ? pAccentHot : pAccent, (int) (210 * alphaMul)), 5);
            String modeTxt = ellipsize(soundModeInput.label.toUpperCase(Locale.ROOT) + "  \u25BE", modeBtnW - 14, true);
            drawUiText(ctx, modeTxt, modeBtnX + 7, cy + 6, withAlpha(contrastInk(modeBg), (int) (255 * alphaMul)), true, isLightColor(contrastInk(modeBg)));
            cy += 26;

            // Conditional Prefix / Suffix boxes
            if (needsPrefix() || needsSuffix()) {
                if (needsPrefix() && needsSuffix()) {
                    int halfW = (leftW - 6) / 2;
                    drawUiText(ctx, "PREFIX", lx, cy, withAlpha(pMuted, (int) (225 * alphaMul)), true, false);
                    drawUiText(ctx, "SUFFIX", lx + halfW + 6, cy, withAlpha(pMuted, (int) (225 * alphaMul)), true, false);
                    cy += 11;
                    drawRoundedRect(ctx, lx, cy, halfW, 20, withAlpha(pModalSurface, (int) (242 * alphaMul)), 5);
                    drawRoundedHollowRect(ctx, lx, cy, halfW, 20,
                            withAlpha(focusedBox == prefixBox ? pAccentHot : pBorder, (int) ((focusedBox == prefixBox ? 240 : 165) * alphaMul)), 5);
                    prefixBox.renderTextOnly(ctx, lx + 6, cy + 5, halfW - 12, focusedBox == prefixBox, pText, pDisabled, pAccentHot, now);

                    drawRoundedRect(ctx, lx + halfW + 6, cy, halfW, 20, withAlpha(pModalSurface, (int) (242 * alphaMul)), 5);
                    drawRoundedHollowRect(ctx, lx + halfW + 6, cy, halfW, 20,
                            withAlpha(focusedBox == suffixBox ? pAccentHot : pBorder, (int) ((focusedBox == suffixBox ? 240 : 165) * alphaMul)), 5);
                    suffixBox.renderTextOnly(ctx, lx + halfW + 12, cy + 5, halfW - 12, focusedBox == suffixBox, pText, pDisabled, pAccentHot, now);
                } else if (needsPrefix()) {
                    drawUiText(ctx, "PREFIX (MUST APPEAR BEFORE TEXT)", lx, cy, withAlpha(pMuted, (int) (225 * alphaMul)), true, false);
                    cy += 11;
                    drawRoundedRect(ctx, lx, cy, leftW, 20, withAlpha(pModalSurface, (int) (242 * alphaMul)), 5);
                    drawRoundedHollowRect(ctx, lx, cy, leftW, 20,
                            withAlpha(focusedBox == prefixBox ? pAccentHot : pBorder, (int) ((focusedBox == prefixBox ? 240 : 165) * alphaMul)), 5);
                    prefixBox.renderTextOnly(ctx, lx + 7, cy + 5, leftW - 14, focusedBox == prefixBox, pText, pDisabled, pAccentHot, now);
                } else {
                    drawUiText(ctx, "SUFFIX (MUST APPEAR AFTER TEXT)", lx, cy, withAlpha(pMuted, (int) (225 * alphaMul)), true, false);
                    cy += 11;
                    drawRoundedRect(ctx, lx, cy, leftW, 20, withAlpha(pModalSurface, (int) (242 * alphaMul)), 5);
                    drawRoundedHollowRect(ctx, lx, cy, leftW, 20,
                            withAlpha(focusedBox == suffixBox ? pAccentHot : pBorder, (int) ((focusedBox == suffixBox ? 240 : 165) * alphaMul)), 5);
                    suffixBox.renderTextOnly(ctx, lx + 7, cy + 5, leftW - 14, focusedBox == suffixBox, pText, pDisabled, pAccentHot, now);
                }
                cy += 25;
            }

            // Rule Volume Row
            int volPct = Math.round(soundRuleVolumeInput * 100f);
            String volLbl = "VOLUME: " + volPct + "%";
            drawUiText(ctx, volLbl, lx, cy + 5, withAlpha(pText, (int) (240 * alphaMul)), true, true);
            int plusX = lx + leftW - 22;
            int minusX = plusX - 26;
            boolean hovMinus = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, minusX, cy, 22, 18);
            boolean hovPlus = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, plusX, cy, 22, 18);
            drawRoundedRect(ctx, minusX, cy, 22, 18, withAlpha(hovMinus ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface, (int) (235 * alphaMul)), 4);
            drawRoundedHollowRect(ctx, minusX, cy, 22, 18, withAlpha(hovMinus ? pAccentHot : pBorder, (int) (195 * alphaMul)), 4);
            drawVectorMinusIcon(ctx, minusX, cy, 22, 18, withAlpha(pText, (int) (255 * alphaMul)));

            drawRoundedRect(ctx, plusX, cy, 22, 18, withAlpha(hovPlus ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface, (int) (235 * alphaMul)), 4);
            drawRoundedHollowRect(ctx, plusX, cy, 22, 18, withAlpha(hovPlus ? pAccentHot : pBorder, (int) (195 * alphaMul)), 4);
            drawVectorPlusIcon(ctx, plusX, cy, 22, 18, withAlpha(pText, (int) (255 * alphaMul)));
            cy += 24;

            // Bottom buttons: TEST + ADD SOUND
            int testW = 58;
            int addX = lx + testW + 8;
            int addW = Math.max(80, leftW - testW - 8);
            boolean hovTest = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, lx, cy, testW, 22);
            boolean hovAdd = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, addX, cy, addW, 22);

            int testBg = hovTest ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface;
            drawRoundedRect(ctx, lx, cy, testW, 22, withAlpha(testBg, (int) (235 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, lx, cy, testW, 22, withAlpha(hovTest ? pAccentHot : pBorder, (int) (205 * alphaMul)), 6);
            String testTxt = "\u25B6 TEST";
            drawUiText(ctx, testTxt, lx + (testW - uiWidth(testTxt, true)) / 2, cy + 7,
                    withAlpha(contrastInk(testBg), (int) (255 * alphaMul)), true, isLightColor(contrastInk(testBg)));

            int addBg = hovAdd ? pAccentHot : pAccent;
            drawRoundedRect(ctx, addX, cy, addW, 22, withAlpha(addBg, (int) (245 * alphaMul)), 6);
            int addInk = contrastInk(addBg);
            String addTxt = "+ ADD SOUND ALERT";
            drawUiText(ctx, addTxt, addX + (addW - uiWidth(addTxt, true)) / 2, cy + 7,
                    withAlpha(addInk, (int) (255 * alphaMul)), true, isLightColor(addInk));

            if (now < soundStatusUntilMs && !soundStatusHint.isEmpty()) {
                drawUiText(ctx, ellipsize(soundStatusHint, leftW, false), lx, cy + 25,
                        withAlpha(pAccentHot, (int) (255 * alphaMul)), false, true);
            }

            // --- RIGHT COLUMN: Clickable Folder Sounds List ---
            int rTop = y + 10;
            int rH = h - 20;
            drawRoundedRect(ctx, rightX, rTop, rightW, rH, withAlpha(pModalSurface, (int) (225 * alphaMul)), 7);
            drawRoundedHollowRect(ctx, rightX, rTop, rightW, rH, withAlpha(pBorder, (int) (175 * alphaMul)), 7);

            String hdr = "SOUNDS (" + cachedSoundFiles.size() + ")";
            drawUiText(ctx, hdr, rightX + 8, rTop + 7, withAlpha(pAccentHot, (int) (245 * alphaMul)), true, true);

            // Open Folder + Refresh buttons
            int refX = rightX + rightW - 22;
            int openBtnW = 36;
            int openBtnX = refX - openBtnW - 4;
            boolean hovOpen = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, openBtnX, rTop + 4, openBtnW, 16);
            boolean hovRef = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, refX, rTop + 4, 18, 16);

            int openBg = hovOpen ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface;
            drawRoundedRect(ctx, openBtnX, rTop + 4, openBtnW, 16, withAlpha(openBg, (int) (230 * alphaMul)), 4);
            drawRoundedHollowRect(ctx, openBtnX, rTop + 4, openBtnW, 16, withAlpha(hovOpen ? pAccentHot : pBorder, (int) (185 * alphaMul)), 4);
            String openLbl = "OPEN";
            drawUiText(ctx, openLbl, openBtnX + (openBtnW - uiWidth(openLbl, true)) / 2, rTop + 8,
                    withAlpha(contrastInk(openBg), (int) (255 * alphaMul)), true, isLightColor(contrastInk(openBg)));

            int refBg = hovRef ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface;
            drawRoundedRect(ctx, refX, rTop + 4, 18, 16, withAlpha(refBg, (int) (230 * alphaMul)), 4);
            drawRoundedHollowRect(ctx, refX, rTop + 4, 18, 16, withAlpha(hovRef ? pAccentHot : pBorder, (int) (185 * alphaMul)), 4);
            // Crisp pixel-centered 8x8 clockwise refresh icon (font-independent, exact 5px H / 4px V margins)
            int ix = refX + 5;
            int iy = rTop + 8;
            int ic = withAlpha(contrastInk(refBg), (int) (255 * alphaMul));
            ctx.fill(ix + 2, iy, ix + 6, iy + 1, ic);         // top arc
            ctx.fill(ix + 1, iy + 1, ix + 2, iy + 2, ic);     // top-left corner
            ctx.fill(ix, iy + 2, ix + 1, iy + 6, ic);         // left arc
            ctx.fill(ix + 1, iy + 6, ix + 2, iy + 7, ic);     // bottom-left corner
            ctx.fill(ix + 2, iy + 7, ix + 6, iy + 8, ic);     // bottom arc
            ctx.fill(ix + 6, iy + 6, ix + 7, iy + 7, ic);     // bottom-right corner
            ctx.fill(ix + 7, iy + 4, ix + 8, iy + 6, ic);     // lower-right arc
            // Clockwise arrow head at top-right
            ctx.fill(ix + 6, iy + 1, ix + 8, iy + 2, ic);
            ctx.fill(ix + 7, iy, ix + 8, iy + 3, ic);
            ctx.fill(ix + 5, iy + 2, ix + 8, iy + 3, ic);

            int listTop = rTop + 24;
            int totalFiles = cachedSoundFiles.size();
            int totalPages = Math.max(1, (totalFiles + FILES_PER_PAGE - 1) / FILES_PER_PAGE);
            soundFilePage = Math.max(0, Math.min(totalPages - 1, soundFilePage));

            if (totalFiles == 0) {
                drawUiText(ctx, "No .wav/.ogg files", rightX + 8, listTop + 14, withAlpha(pMuted, (int) (220 * alphaMul)), false, false);
                drawUiText(ctx, "config/liveva_sounds", rightX + 8, listTop + 28, withAlpha(pDisabled, (int) (210 * alphaMul)), false, false);
            } else {
                int startIdx = soundFilePage * FILES_PER_PAGE;
                int rowH = 20;
                for (int i = 0; i < FILES_PER_PAGE && (startIdx + i) < totalFiles; i++) {
                    String fName = cachedSoundFiles.get(startIdx + i);
                    int ry = listTop + i * (rowH + 2);
                    boolean sel = fName.equalsIgnoreCase(soundSelectedFile);
                    boolean hov = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, rightX + 5, ry, rightW - 10, rowH);
                    int rBg = sel ? lerpArgb(pSurface, pAccent, 0.42f) : (hov ? lerpArgb(pSurface, pAccent, 0.18f) : pSurface);
                    drawRoundedRect(ctx, rightX + 5, ry, rightW - 10, rowH, withAlpha(rBg, (int) (235 * alphaMul)), 5);
                    if (sel) {
                        drawRoundedHollowRect(ctx, rightX + 5, ry, rightW - 10, rowH, withAlpha(pAccentHot, (int) (230 * alphaMul)), 5);
                    }
                    int ink = sel ? contrastInk(rBg) : (hov ? pText : pMuted);
                    String disp = ellipsize((sel ? "\u2713 " : "\u266A ") + fName, rightW - 20, sel);
                    drawUiText(ctx, disp, rightX + 10, ry + 6, withAlpha(ink, (int) (255 * alphaMul)), sel, !sel || isLightColor(ink));
                }

                if (totalPages > 1) {
                    int navY = rTop + rH - 18;
                    String pgLbl = (soundFilePage + 1) + "/" + totalPages;
                    drawUiText(ctx, pgLbl, rightX + (rightW - uiWidth(pgLbl, false)) / 2, navY + 3, withAlpha(pMuted, (int) (225 * alphaMul)), false, false);
                    drawRoundedRect(ctx, rightX + 6, navY, 20, 14, withAlpha(pBtnSurface, (int) (220 * alphaMul)), 4);
                    drawVectorChevronIcon(ctx, rightX + 6, navY, 20, 14, false, withAlpha(pText, (int) (245 * alphaMul)));
                    drawRoundedRect(ctx, rightX + rightW - 26, navY, 20, 14, withAlpha(pBtnSurface, (int) (220 * alphaMul)), 4);
                    drawVectorChevronIcon(ctx, rightX + rightW - 26, navY, 20, 14, true, withAlpha(pText, (int) (245 * alphaMul)));
                }
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int h = getHeight(w);
            int pad = 12;
            int gap = 10;
            int innerW = w - pad * 2;
            int leftW = Math.max(150, (int) (innerW * 0.58f));
            int rightX = x + pad + leftW + gap;
            int rightW = Math.max(100, innerW - leftW - gap);
            int lx = x + pad;
            int cy = y + 10 + 12;

            // Trigger box
            if (isIn(mx, my, lx, cy, leftW, 22)) {
                setFocusedBox(triggerBox);
                triggerBox.cursorToEnd();
                return true;
            }
            cy += 28;

            // Match Mode cycle button
            int modeLblW = uiWidth("CONDITION:", true) + 8;
            int modeBtnX = lx + modeLblW;
            int modeBtnW = Math.max(80, leftW - modeLblW);
            if (isIn(mx, my, modeBtnX, cy, modeBtnW, 20)) {
                LiveModClient.SoundMatchMode[] vals = LiveModClient.SoundMatchMode.values();
                soundModeInput = vals[(soundModeInput.ordinal() + 1) % vals.length];
                return true;
            }
            cy += 26;

            // Prefix / Suffix boxes
            if (needsPrefix() || needsSuffix()) {
                cy += 11;
                if (needsPrefix() && needsSuffix()) {
                    int halfW = (leftW - 6) / 2;
                    if (isIn(mx, my, lx, cy, halfW, 20)) {
                        setFocusedBox(prefixBox);
                        prefixBox.cursorToEnd();
                        return true;
                    }
                    if (isIn(mx, my, lx + halfW + 6, cy, halfW, 20)) {
                        setFocusedBox(suffixBox);
                        suffixBox.cursorToEnd();
                        return true;
                    }
                } else if (needsPrefix()) {
                    if (isIn(mx, my, lx, cy, leftW, 20)) {
                        setFocusedBox(prefixBox);
                        prefixBox.cursorToEnd();
                        return true;
                    }
                } else {
                    if (isIn(mx, my, lx, cy, leftW, 20)) {
                        setFocusedBox(suffixBox);
                        suffixBox.cursorToEnd();
                        return true;
                    }
                }
                cy += 25;
            }

            // Volume - / +
            int plusX = lx + leftW - 22;
            int minusX = plusX - 26;
            if (isIn(mx, my, minusX, cy, 22, 18)) {
                soundRuleVolumeInput = Math.max(0.05f, Math.round((soundRuleVolumeInput - 0.05f) * 20f) / 20f);
                return true;
            }
            if (isIn(mx, my, plusX, cy, 22, 18)) {
                soundRuleVolumeInput = Math.min(1.50f, Math.round((soundRuleVolumeInput + 0.05f) * 20f) / 20f);
                return true;
            }
            cy += 24;

            // TEST & ADD buttons
            int testW = 58;
            int addX = lx + testW + 8;
            int addW = Math.max(80, leftW - testW - 8);
            if (isIn(mx, my, lx, cy, testW, 22)) {
                if (!soundSelectedFile.isEmpty()) {
                    LiveModClient.playSound(soundSelectedFile, soundRuleVolumeInput);
                    soundStatusHint = "Playing " + soundSelectedFile + " (" + Math.round(soundRuleVolumeInput * 100) + "%)";
                } else {
                    soundStatusHint = "Select a sound file on the right first!";
                }
                soundStatusUntilMs = System.currentTimeMillis() + 2600L;
                return true;
            }
            if (isIn(mx, my, addX, cy, addW, 22)) {
                commitFocusedBox();
                String trig = LiveModClient.SoundRule.stripColorCodes(soundTriggerInput).trim();
                if (trig.isEmpty()) {
                    soundStatusHint = "Enter Trigger Text first!";
                } else if (soundSelectedFile.isEmpty()) {
                    soundStatusHint = "Click a sound file on the right first!";
                } else {
                    LiveModClient.addCustomSoundRule(trig, soundPrefixInput, soundSuffixInput,
                            soundModeInput, soundSelectedFile, soundRuleVolumeInput);
                    soundTriggerInput = "";
                    soundPrefixInput = "";
                    soundSuffixInput = "";
                    triggerBox.syncFromGetterIfIdle();
                    prefixBox.syncFromGetterIfIdle();
                    suffixBox.syncFromGetterIfIdle();
                    soundStatusHint = "Added alert for \"" + trig + "\"!";
                }
                soundStatusUntilMs = System.currentTimeMillis() + 3000L;
                return true;
            }

            // Right column: open folder, refresh, file selection, pagination
            int rTop = y + 10;
            int rH = h - 20;
            int refX = rightX + rightW - 22;
            int openBtnW = 36;
            int openBtnX = refX - openBtnW - 4;
            if (isIn(mx, my, openBtnX, rTop + 4, openBtnW, 16)) {
                LiveModClient.openSoundsFolder();
                soundStatusHint = "Opened config/liveva_sounds folder!";
                soundStatusUntilMs = System.currentTimeMillis() + 2500L;
                return true;
            }
            if (isIn(mx, my, refX, rTop + 4, 18, 16)) {
                cachedSoundFiles = LiveModClient.listAvailableSoundFiles();
                if (!cachedSoundFiles.contains(soundSelectedFile)) {
                    soundSelectedFile = cachedSoundFiles.isEmpty() ? "" : cachedSoundFiles.get(0);
                }
                soundStatusHint = "Found " + cachedSoundFiles.size() + " audio file(s)";
                soundStatusUntilMs = System.currentTimeMillis() + 2200L;
                return true;
            }

            int listTop = rTop + 24;
            int totalFiles = cachedSoundFiles.size();
            int totalPages = Math.max(1, (totalFiles + FILES_PER_PAGE - 1) / FILES_PER_PAGE);
            int startIdx = soundFilePage * FILES_PER_PAGE;
            int rowH = 20;
            for (int i = 0; i < FILES_PER_PAGE && (startIdx + i) < totalFiles; i++) {
                int ry = listTop + i * (rowH + 2);
                if (isIn(mx, my, rightX + 5, ry, rightW - 10, rowH)) {
                    soundSelectedFile = cachedSoundFiles.get(startIdx + i);
                    LiveModClient.playSound(soundSelectedFile, soundRuleVolumeInput);
                    return true;
                }
            }

            if (totalPages > 1) {
                int navY = rTop + rH - 18;
                if (isIn(mx, my, rightX + 6, navY, 20, 14)) {
                    soundFilePage = Math.max(0, soundFilePage - 1);
                    return true;
                }
                if (isIn(mx, my, rightX + rightW - 26, navY, 20, 14)) {
                    soundFilePage = Math.min(totalPages - 1, soundFilePage + 1);
                    return true;
                }
            }
            return false;
        }
    }

    private class SoundRulesListCard extends CardItem {
        static final int ROW_H = 38;

        SoundRulesListCard(String cat) {
            super(cat, "Active Sound Alerts", "Click play to test, +/- to adjust volume, or X to remove");
        }

        @Override
        int getHeight(int w) {
            int count = LiveModClient.customSoundRules.size();
            if (count == 0) return 44;
            return 16 + count * (ROW_H + 5);
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, false);
            List<LiveModClient.SoundRule> rules = LiveModClient.customSoundRules;
            if (rules.isEmpty()) {
                drawUiText(ctx, "No custom sound alerts added yet. Add one above!",
                        x + 14, y + 17, withAlpha(pMuted, (int) (220 * alphaMul)), false, false);
                return;
            }

            int pad = 10;
            int rx = x + pad;
            int rw = w - pad * 2;
            int ry = y + 8;

            for (int i = 0; i < rules.size(); i++) {
                LiveModClient.SoundRule rule = rules.get(i);
                if (rule == null) continue;
                drawRoundedRect(ctx, rx, ry, rw, ROW_H, withAlpha(pModalSurface, (int) (230 * alphaMul)), 6);
                drawRoundedHollowRect(ctx, rx, ry, rw, ROW_H, withAlpha(pBorder, (int) (165 * alphaMul)), 6);

                // Action buttons on right: [Play] [-] [+] [X]
                int delX = rx + rw - 24;
                int plusX = delX - 22;
                int minusX = plusX - 22;
                int playX = minusX - 24;
                int btnY = ry + (ROW_H - 18) / 2;

                boolean hovPlay = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, playX, btnY, 20, 18);
                boolean hovMinus = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, minusX, btnY, 18, 18);
                boolean hovPlus = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, plusX, btnY, 18, 18);
                boolean hovDel = openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, delX, btnY, 20, 18);

                drawRoundedRect(ctx, playX, btnY, 20, 18, withAlpha(hovPlay ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface, (int) (235 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, playX, btnY, 20, 18, withAlpha(hovPlay ? pAccentHot : pBorder, (int) (175 * alphaMul)), 4);
                drawVectorPlayIcon(ctx, playX, btnY, 20, 18, withAlpha(pAccentHot, (int) (255 * alphaMul)));

                drawRoundedRect(ctx, minusX, btnY, 18, 18, withAlpha(hovMinus ? lerpArgb(pBtnSurface, pAccent, 0.30f) : pBtnSurface, (int) (235 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, minusX, btnY, 18, 18, withAlpha(hovMinus ? pAccentHot : pBorder, (int) (175 * alphaMul)), 4);
                drawVectorMinusIcon(ctx, minusX, btnY, 18, 18, withAlpha(pText, (int) (255 * alphaMul)));

                drawRoundedRect(ctx, plusX, btnY, 18, 18, withAlpha(hovPlus ? lerpArgb(pBtnSurface, pAccent, 0.30f) : pBtnSurface, (int) (235 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, plusX, btnY, 18, 18, withAlpha(hovPlus ? pAccentHot : pBorder, (int) (175 * alphaMul)), 4);
                drawVectorPlusIcon(ctx, plusX, btnY, 18, 18, withAlpha(pText, (int) (255 * alphaMul)));

                drawRoundedRect(ctx, delX, btnY, 20, 18, withAlpha(hovDel ? 0xFFDC2626 : 0xFF7F1D1D, (int) (235 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, delX, btnY, 20, 18, withAlpha(hovDel ? 0xFFFCA5A5 : 0xFFB91C1C, (int) (185 * alphaMul)), 4);
                drawVectorCrossIcon(ctx, delX, btnY, 20, 18, 6, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)));

                // Left content: Mode pill + pattern on line 1; file + volume on line 2
                int availW = Math.max(60, playX - rx - 14);
                String tag = (rule.mode != null ? rule.mode.shortTag : "ANY");
                int tagW = uiWidth(tag, true) + 10;
                drawRoundedRect(ctx, rx + 8, ry + 6, tagW, 13, withAlpha(pAccent, (int) (215 * alphaMul)), 4);
                int tagInk = contrastInk(pAccent);
                drawUiText(ctx, tag, rx + 13, ry + 9, withAlpha(tagInk, (int) (255 * alphaMul)), true, isLightColor(tagInk));

                String pat = ellipsize(rule.describePattern(), Math.max(40, availW - tagW - 8), true);
                drawUiText(ctx, pat, rx + 8 + tagW + 6, ry + 8, withAlpha(pText, (int) (255 * alphaMul)), true, true);

                String sub = ellipsize("\u266A " + rule.fileName + "  \u2022  Vol " + Math.round(rule.volume * 100) + "%", availW, false);
                drawUiText(ctx, sub, rx + 8, ry + 23, withAlpha(pMuted, (int) (230 * alphaMul)), false, false);

                ry += ROW_H + 5;
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            List<LiveModClient.SoundRule> rules = LiveModClient.customSoundRules;
            if (rules.isEmpty()) return false;

            int pad = 10;
            int rx = x + pad;
            int rw = w - pad * 2;
            int ry = y + 8;

            for (int i = 0; i < rules.size(); i++) {
                LiveModClient.SoundRule rule = rules.get(i);
                int delX = rx + rw - 24;
                int plusX = delX - 22;
                int minusX = plusX - 22;
                int playX = minusX - 24;
                int btnY = ry + (ROW_H - 18) / 2;

                if (isIn(mx, my, playX, btnY, 20, 18)) {
                    LiveModClient.playSound(rule.fileName, rule.volume);
                    return true;
                }
                if (isIn(mx, my, minusX, btnY, 18, 18)) {
                    LiveModClient.updateCustomSoundRuleVolume(i, rule.volume - 0.05f);
                    return true;
                }
                if (isIn(mx, my, plusX, btnY, 18, 18)) {
                    LiveModClient.updateCustomSoundRuleVolume(i, rule.volume + 0.05f);
                    return true;
                }
                if (isIn(mx, my, delX, btnY, 20, 18)) {
                    LiveModClient.removeCustomSoundRule(i);
                    return true;
                }
                ry += ROW_H + 5;
            }
            return false;
        }
    }

    private static void drawVectorPlayIcon(GuiGraphicsExtractor ctx, int bx, int by, int bw, int bh, int col) {
        int ix = bx + (bw - 6) / 2;
        int iy = by + (bh - 8) / 2;
        ctx.fill(ix, iy, ix + 2, iy + 1, col);
        ctx.fill(ix, iy + 1, ix + 3, iy + 2, col);
        ctx.fill(ix, iy + 2, ix + 5, iy + 3, col);
        ctx.fill(ix, iy + 3, ix + 6, iy + 5, col);
        ctx.fill(ix, iy + 5, ix + 5, iy + 6, col);
        ctx.fill(ix, iy + 6, ix + 3, iy + 7, col);
        ctx.fill(ix, iy + 7, ix + 2, iy + 8, col);
    }

    private static void drawVectorMinusIcon(GuiGraphicsExtractor ctx, int bx, int by, int bw, int bh, int col) {
        int ix = bx + (bw - 6) / 2;
        int iy = by + (bh - 2) / 2;
        ctx.fill(ix, iy, ix + 6, iy + 2, col);
    }

    private static void drawVectorPlusIcon(GuiGraphicsExtractor ctx, int bx, int by, int bw, int bh, int col) {
        int hx = bx + (bw - 6) / 2;
        int hy = by + (bh - 2) / 2;
        int vx = bx + (bw - 2) / 2;
        int vy = by + (bh - 6) / 2;
        ctx.fill(hx, hy, hx + 6, hy + 2, col);
        ctx.fill(vx, vy, vx + 2, vy + 6, col);
    }

    private static void drawVectorCrossIcon(GuiGraphicsExtractor ctx, int bx, int by, int bw, int bh, int size, int col) {
        int s = Math.max(4, (size / 2) * 2); // Always even (6 or 8) for exact integer centering in even buttons
        int ix = bx + (bw - s) / 2;
        int iy = by + (bh - s) / 2;
        for (int i = 0; i <= s - 2; i++) {
            ctx.fill(ix + i, iy + i, ix + i + 2, iy + i + 2, col);
            ctx.fill(ix + s - 2 - i, iy + i, ix + s - i, iy + i + 2, col);
        }
    }

    private static void drawVectorChevronIcon(GuiGraphicsExtractor ctx, int bx, int by, int bw, int bh, boolean right, int col) {
        int ix = bx + (bw - 4) / 2;
        int iy = by + (bh - 6) / 2;
        if (right) {
            ctx.fill(ix, iy, ix + 2, iy + 1, col);
            ctx.fill(ix + 1, iy + 1, ix + 3, iy + 2, col);
            ctx.fill(ix + 2, iy + 2, ix + 4, iy + 4, col);
            ctx.fill(ix + 1, iy + 4, ix + 3, iy + 5, col);
            ctx.fill(ix, iy + 5, ix + 2, iy + 6, col);
        } else {
            ctx.fill(ix + 2, iy, ix + 4, iy + 1, col);
            ctx.fill(ix + 1, iy + 1, ix + 3, iy + 2, col);
            ctx.fill(ix, iy + 2, ix + 2, iy + 4, col);
            ctx.fill(ix + 1, iy + 4, ix + 3, iy + 5, col);
            ctx.fill(ix + 2, iy + 5, ix + 4, iy + 6, col);
        }
    }

    private static void drawRoundedHollowRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color, int radius) {
        if (w <= 1 || h <= 1) return;
        int baseA = (color >>> 24) & 0xFF;
        if (baseA == 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            ctx.fill(x, y, x + w, y + 1, color);
            ctx.fill(x, y + h - 1, x + w, y + h, color);
            ctx.fill(x, y, x + 1, y + h, color);
            ctx.fill(x + w - 1, y, x + w, y + h, color);
            return;
        }
        ctx.fill(x + r, y, x + w - r, y + 1, color);
        ctx.fill(x + r, y + h - 1, x + w - r, y + h, color);
        ctx.fill(x, y + r, x + 1, y + h - r, color);
        ctx.fill(x + w - 1, y + r, x + w, y + h - r, color);

        float[][] lut = getRingCovLut(r);
        for (int py = 0; py < r; py++) {
            float[] rowLut = lut[py];
            for (int px = 0; px < r; px++) {
                float cov = rowLut[px];
                if (cov > 0.06f) {
                    int c = withAlpha(color, Math.round(baseA * cov));
                    ctx.fill(x + px, y + py, x + px + 1, y + py + 1, c);
                    ctx.fill(x + w - px - 1, y + py, x + w - px, y + py + 1, c);
                    ctx.fill(x + px, y + h - py - 1, x + px + 1, y + h - py, c);
                    ctx.fill(x + w - px - 1, y + h - py - 1, x + w - px, y + h - py, c);
                }
            }
        }
    }
}
