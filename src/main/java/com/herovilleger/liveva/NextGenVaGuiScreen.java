package com.herovilleger.liveva;

import com.herovilleger.liveva.api.LiveVaAddon;
import com.herovilleger.liveva.cosmetics.CosmeticData;
import com.herovilleger.liveva.cosmetics.CosmeticManager;
import com.herovilleger.liveva.cosmetics.TextReplacer;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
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
import net.minecraft.sounds.SoundEvents;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Flagship Next-Gen Studio GUI accessible via /va new.
 * Features:
 *  - First-open 0.42s LiveVA Shield Splash + 16ms staggered card cascade animations
 *  - Collapsible animated sidebar with crisp pixel-vector category icons, accents & live count badges
 *  - 3-Level Hierarchy: Category -> Horizontal Sub-Tab Filter Chips -> 2-Column Bento Grid & Hero Cards
 *  - Persistent sticky right-side Live 3D Player Cosmetics Dock while scrolling & editing
 *  - Ctrl+K Floating Command Palette (Raycast-style instant search, match highlight, jump & pulse)
 *  - 1-Click Config Preset Profiles (Dungeon Grinder, Chill SkyBlock, Minimal Clean)
 *  - Visual Friend Whitelist Manager & Visual Price Watchdog Builder
 *  - Live Theme Hover Preview, In-Game Chat Sample Tooltips, Pulsing NEW Badges & 3-Step First-Open Tour
 */
public class NextGenVaGuiScreen extends Screen {

    private static final Identifier LOGO_TEX = Identifier.fromNamespaceAndPath("liveva", "textures/gui/logo.png");
    private static final Path TOUR_SEEN_FILE = FabricLoader.getInstance().getConfigDir().resolve("liveva_nextgen_tour.txt");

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

    // Precomputed SDF corner coverage LUTs for crisp anti-aliased geometry
    private static final Map<Integer, float[][]> FILL_COV_LUT = new HashMap<>();
    private static final Map<Integer, float[][]> RING_COV_LUT = new HashMap<>();

    private static final String[] CARD_THEMES = {
            "LiveVA Aqua", "Neon Mint", "Amethyst", "Sunset Amber", "Rose Quartz", "Arctic Blue", "Obsidian", "Solar Lime"
    };

    private static final int[][] CARD_PALETTES = {
            // 0: LiveVA Aqua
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

    private static final int[] CATEGORY_ACCENTS = {
            0xFF22D3EE, // General - Cyan
            0xFF38BDF8, // Commands - Sky
            0xFFA78BFA, // Party & Text - Violet
            0xFFF472B6, // Sounds - Pink
            0xFFF59E0B, // Dungeons - Amber
            0xFFFB7185, // Slayer & Brand - Rose
            0xFF34D399, // Cosmetics - Emerald Aqua
            0xFFA3E635  // Addons - Lime
    };

    private static final String[][] CATEGORY_SUBTABS = {
            { "All", "Quick Presets", "Studio & Web", "Updates & AFK" },
            { "All", "Master", "SkyBlock Stats", "Economy & Utility" },
            { "All", "Party & !p", "Templates", "Whitelist" },
            { "All", "Sound Studio", "Active Rules" },
            { "All", "PF & Team", "!dt Alerts", "Chest Flex" },
            { "All", "Price Watch", "Slayer Flex", "Branding" },
            { "All", "Name & Shadow", "3D & Auras", "Badges & Nicks", "Visibility" },
            { "All", "Installed", "Report", "Cloud Tools" }
    };

    private static final String[] HUB_CATEGORIES = { "GUI & Visual" };

    // Session-level UX state
    private static boolean sessionIntroShown = false;
    private static boolean uiClickSounds = true;
    private static boolean sidebarCollapsedPref = false;
    private static int activePresetIndex = -1;
    private static final Set<String> SEEN_NEW_BADGES = new HashSet<>();
    private static Boolean tourSeenCached = null;

    // Active Palette (supports live hover theme preview)
    private int previewThemeIdx = -1;
    private int pAccent, pAccentHot, pAccentGlow, pBorder;
    private int pPanelStart, pPanelEnd, pSurface, pBtnSurface, pModalSurface;
    private int pToggleOff, pKnob, pText, pMuted, pDisabled;

    // Layout & Collapsible Sidebar Animation
    private int winX, winY, winW, winH;
    private int expandedSidebarW = 172;
    private static final int COLLAPSED_SIDEBAR_W = 50;
    private float sidebarAnimW = -1f;
    private int sidebarW = 172;
    private int headerH = 46;
    private int subTabBarH = 26;
    private int contentX, contentY, contentW, contentH;
    private int listPaneW, dockX, dockW;
    private boolean showStickyCosmeticsDock = false;

    // Navigation & Per-Tab Scroll
    private boolean hubMode = false;
    private int selectedMainCat = 0;
    private final int[] selectedSubTab = new int[MAIN_CATEGORIES.length];
    private int selectedHubCat = 0;
    private final float[] mainTabScroll = new float[MAIN_CATEGORIES.length];
    private final float[] hubTabScroll = new float[HUB_CATEGORIES.length];
    private float scroll = 0f;
    private float targetScroll = 0f;
    private float maxScroll = 0f;
    private float catPillY = -1f;
    private boolean draggingScrollbar = false;
    private int scrollbarGrabOffset = 0;

    // Intro, Stagger, Pulse & Toast Animations
    private boolean playIntroThisOpen = false;
    private long openTimeMs = 0L;
    private long staggerStartMs = 0L;
    private long lastFrameMs = 0L;
    private boolean isClosing = false;
    private long closeStartMs = 0L;
    private Screen nextScreenOnClose = null;
    private long resetConfirmUntilMs = 0L;

    private CardItem highlightedCard = null;
    private long highlightUntilMs = 0L;

    private String toastText = "";
    private long toastUntilMs = 0L;

    // First-Open 3-Step Coachmark Tour
    private int tourStep = -1; // 0, 1, 2 when active; -1 when hidden

    // Dirty flags & Form state
    private boolean configDirty = false;
    private boolean cosmeticsDirty = false;
    private String nickTargetInput = "";
    private String nickAliasInput = "";
    private String whitelistAddInput = "";
    private String watchItemInput = "";
    private String watchPriceInput = "";
    private boolean watchBelowInput = true;

    // Player Report / Feedback UI state (Addons -> Report)
    private static final String[] REPORT_TYPES = { "Bug Report", "Addon / Idea", "Issue / Other" };
    private static volatile long lastReportSentAtMs = 0L;
    private int reportTypeIdx = 0;
    private String reportMessageInput = "";
    private volatile boolean reportSending = false;
    private volatile String reportStatusHint = "";
    private volatile boolean reportStatusSuccess = true;
    private volatile long reportStatusUntilMs = 0L;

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

    // Items & Overlays
    private final List<CardItem> mainItems = new ArrayList<>();
    private final List<CardItem> hubItems = new ArrayList<>();
    private final TextBoxState searchBox = new TextBoxState("Filter tab... (Ctrl+K Spotlight)", 36, false, null, null);
    private TextBoxState focusedBox = null;
    private SliderCard draggingSlider = null;

    // Ctrl+K Floating Command Palette State
    private boolean paletteOpen = false;
    private final TextBoxState paletteBox = new TextBoxState("Type any setting, !command, cosmetic, or preset...", 48, false, null, null);
    private int paletteSel = 0;
    private int paletteScroll = 0;
    private final List<PaletteEntry> paletteResults = new ArrayList<>();

    // Floating Dropdown Overlay
    private DropdownCard openDropdown = null;
    private int ddAnchorX, ddAnchorY, ddDrawX, ddDrawY, ddW, ddH, ddScroll = 0;

    // Right-Click Context Menu
    private CardItem contextMenuCard = null;
    private int ctxX, ctxY, ctxW = 104, ctxH = 24;

    // Rich Hover Tooltip (supports optional in-game chat sample line!)
    private String hoverTooltip = null;
    private String hoverSample = null;

    public NextGenVaGuiScreen() {
        super(Component.literal("LiveVA Next-Gen Studio"));
    }

    // ===================== TOUR & AUDIO FEEDBACK =====================

    private static boolean hasTourBeenSeen() {
        if (tourSeenCached != null) return tourSeenCached;
        tourSeenCached = Files.exists(TOUR_SEEN_FILE);
        return tourSeenCached;
    }

    private static void markTourSeen() {
        tourSeenCached = true;
        try {
            Files.writeString(TOUR_SEEN_FILE, "seen=true\n", StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    private void playUiClick(float pitch) {
        if (!uiClickSounds) return;
        try {
            if (this.minecraft != null && this.minecraft.player != null) {
                this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.18f, pitch);
            }
        } catch (Throwable ignored) {}
    }

    private void showToast(String msg) {
        this.toastText = msg;
        this.toastUntilMs = System.currentTimeMillis() + 2600L;
    }

    // ===================== TYPOGRAPHY & PALETTE =====================

    private static Style resolveUiStyle(boolean bold) {
        int idx = Math.max(0, Math.min(FONT_DESCS.length - 1, LiveModClient.cardGuiFont));
        boolean effBold = bold || LiveModClient.cardGuiBold;
        if (idx == 2) {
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

    /** Draws text with matching search/palette substring highlighted in highlightCol. */
    private void drawHighlightedText(GuiGraphicsExtractor ctx, String text, String query,
                                     int x, int y, int baseCol, int highlightCol, boolean bold, boolean shadow) {
        if (text == null || text.isEmpty()) return;
        if (query == null || query.isEmpty()) {
            drawUiText(ctx, text, x, y, baseCol, bold, shadow);
            return;
        }
        String lowerT = text.toLowerCase(Locale.ROOT);
        String lowerQ = query.toLowerCase(Locale.ROOT);
        int matchIdx = lowerT.indexOf(lowerQ);
        if (matchIdx < 0) {
            drawUiText(ctx, text, x, y, baseCol, bold, shadow);
            return;
        }
        String pre = text.substring(0, matchIdx);
        String mid = text.substring(matchIdx, Math.min(text.length(), matchIdx + query.length()));
        String post = text.substring(Math.min(text.length(), matchIdx + query.length()));
        int cx = x;
        if (!pre.isEmpty()) {
            drawUiText(ctx, pre, cx, y, baseCol, bold, shadow);
            cx += uiWidth(pre, bold);
        }
        if (!mid.isEmpty()) {
            drawRoundedRect(ctx, cx - 1, y - 1, uiWidth(mid, true) + 2, 10, withAlpha(highlightCol, 48), 2);
            drawUiText(ctx, mid, cx, y, highlightCol, true, shadow);
            cx += uiWidth(mid, true);
        }
        if (!post.isEmpty()) {
            drawUiText(ctx, post, cx, y, baseCol, bold, shadow);
        }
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
        int rawIdx = (previewThemeIdx >= 0 && previewThemeIdx < CARD_PALETTES.length)
                ? previewThemeIdx
                : LiveModClient.cardGuiTheme;
        int idx = Math.max(0, Math.min(CARD_PALETTES.length - 1, rawIdx));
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
        long now = System.currentTimeMillis();
        if (openTimeMs == 0L) {
            openTimeMs = now;
            staggerStartMs = now;
            if (!sessionIntroShown) {
                sessionIntroShown = true;
                playIntroThisOpen = true;
            }
            if (!hasTourBeenSeen()) {
                tourStep = 0;
            }
        }
        lastFrameMs = now;
        syncPalette();
        buildAllItems();
        computeLayout();
    }

    private void computeLayout() {
        openDropdown = null;
        contextMenuCard = null;
        float scale = clamp(LiveModClient.guiScale, 0.70f, 1.45f);
        winW = Math.min(this.width - 20, Math.max(510, Math.round(690 * scale)));
        winH = Math.min(this.height - 20, Math.max(315, Math.round(405 * scale)));
        winX = (this.width - winW) / 2;
        winY = (this.height - winH) / 2;
        expandedSidebarW = Math.max(164, Math.min(186, Math.round(winW * 0.25f)));
        float tgtSide = sidebarCollapsedPref ? COLLAPSED_SIDEBAR_W : expandedSidebarW;
        if (sidebarAnimW < 0f) sidebarAnimW = tgtSide;
        updateDynamicPanes();
    }

    private void updateDynamicPanes() {
        sidebarW = Math.round(sidebarAnimW);
        headerH = 46;
        boolean hasSubTabs = !hubMode && searchBox.text.trim().isEmpty();
        int topOffset = headerH + (hasSubTabs ? (subTabBarH + 8) : 10);
        contentX = winX + sidebarW + 14;
        contentY = winY + topOffset;
        contentW = Math.max(200, winW - sidebarW - 28);
        contentH = Math.max(120, winH - topOffset - 26);

        boolean isCosmeticsTab = !hubMode && searchBox.text.trim().isEmpty()
                && "Cosmetics".equals(MAIN_CATEGORIES[selectedMainCat]);
        showStickyCosmeticsDock = isCosmeticsTab && contentW >= 360;
        if (showStickyCosmeticsDock) {
            dockW = Math.min(164, Math.max(142, Math.round(contentW * 0.33f)));
            listPaneW = contentW - dockW - 12;
            dockX = contentX + listPaneW + 12;
        } else {
            dockW = 0;
            listPaneW = contentW;
            dockX = contentX + contentW;
        }
    }

    private void triggerStagger() {
        staggerStartMs = System.currentTimeMillis();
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

    // ===================== LIVE SIDEBAR BADGE COUNTERS =====================

    private String getCategoryBadge(int catIdx) {
        switch (catIdx) {
            case 0: // General
                return activePresetIndex >= 0 ? "P" + (activePresetIndex + 1) : "HUB";
            case 1: { // Commands
                int on = 0;
                if (LiveModClient.mathBot) on++;
                if (LiveModClient.powerCommand) on++;
                if (LiveModClient.coinsCommand) on++;
                if (LiveModClient.bankCommand) on++;
                if (LiveModClient.cataCommand) on++;
                if (LiveModClient.nwCommand) on++;
                if (LiveModClient.priceCommand) on++;
                if (LiveModClient.pbCommand) on++;
                if (LiveModClient.maxclassCommand) on++;
                if (LiveModClient.whoCommand) on++;
                if (LiveModClient.helpCommand) on++;
                return on + "/11";
            }
            case 2: // Party & Text
                return "WL " + LiveModClient.whitelist.size();
            case 3: // Sounds
                return String.valueOf(LiveModClient.customSoundRules.size());
            case 4: { // Dungeons
                int on = 0;
                if (DowntimeManager.dtAlertEnabled) on++;
                if (LiveModClient.pfSmartCard) on++;
                if (LiveModClient.trustedPartyCmds) on++;
                if (LiveModClient.deathBot) on++;
                if (LiveModClient.showChestProfit) on++;
                if (LiveModClient.chestAll) on++;
                if (LiveModClient.chestParty) on++;
                if (LiveModClient.chestGuild) on++;
                return on + "/8";
            }
            case 5: { // Slayer & Brand
                int w = PriceWatchManager.getCount();
                return w > 0 ? (w + "W") : (PriceWatchManager.enabled ? "ON" : "OFF");
            }
            case 6: { // Cosmetics
                CosmeticData d = CosmeticManager.selfCosmetics;
                int active = 0;
                if (d.nameColor != null && !d.nameColor.isEmpty()) active++;
                if (d.shadowColor != null && !TextReplacer.isAutoShadow(d.shadowColor)) active++;
                if (d.showHalo) active++;
                if (d.showWings) active++;
                if (d.auraType != null && !d.auraType.isEmpty()) active++;
                if (d.hasCustomSize() || d.isFlipped()) active++;
                if (d.badgeText != null && !d.badgeText.isEmpty()) active++;
                if (d.customName != null && !d.customName.isEmpty()) active++;
                return active > 0 ? ("\u2605" + active) : "FREE";
            }
            case 7: // Addons
                return String.valueOf(LiveModClient.getLoadedAddons().size());
            default:
                return "";
        }
    }

    // ===================== 1-CLICK CONFIG PRESETS =====================

    private void applyPresetProfile(int presetIdx) {
        activePresetIndex = presetIdx;
        if (presetIdx == 0) {
            // Dungeon Grinder
            LiveModClient.cataCommand = true;
            LiveModClient.pbCommand = true;
            LiveModClient.maxclassCommand = true;
            LiveModClient.powerCommand = true;
            LiveModClient.pfSmartCard = true;
            LiveModClient.trustedPartyCmds = true;
            DowntimeManager.dtAlertEnabled = true;
            DowntimeManager.dtPartyRemind = true;
            DowntimeManager.dtPlaySound = true;
            LiveModClient.deathBot = true;
            LiveModClient.showChestProfit = true;
            LiveModClient.setAllCmdsParty(true);
            LiveModClient.setAllCmdsDm(true);
            LiveModClient.setAllCmdsPublic(false);
            showToast("Applied Preset: Dungeon Grinder");
        } else if (presetIdx == 1) {
            // Chill SkyBlock
            LiveModClient.nwCommand = true;
            LiveModClient.coinsCommand = true;
            LiveModClient.bankCommand = true;
            LiveModClient.priceCommand = true;
            LiveModClient.powerCommand = true;
            LiveModClient.mathBot = true;
            LiveModClient.autoAccept = true;
            LiveModClient.autoWelcome = true;
            PriceWatchManager.enabled = true;
            LiveModClient.chatParty = true;
            LiveModClient.setAllCmdsParty(true);
            LiveModClient.setAllCmdsGuild(true);
            LiveModClient.setAllCmdsDm(true);
            showToast("Applied Preset: Chill SkyBlock");
        } else if (presetIdx == 2) {
            // Minimal Clean
            LiveModClient.autoWelcome = false;
            LiveModClient.deathBot = false;
            LiveModClient.chestAll = false;
            LiveModClient.chestParty = false;
            LiveModClient.chestGuild = false;
            LiveModClient.chatAll = false;
            LiveModClient.chatGuild = false;
            LiveModClient.showAds = false;
            LiveModClient.setAllCmdsPublic(false);
            LiveModClient.pfSmartCard = true;
            LiveModClient.showChestProfit = true;
            showToast("Applied Preset: Minimal Clean");
        }
        markConfigDirty();
        playUiClick(1.28f);
    }

    // ===================== BUILD ALL ITEMS =====================

    private void buildAllItems() {
        mainItems.clear();
        hubItems.clear();

        // ---------- 0: GENERAL ----------
        mainItems.add(new SectionPill("General", "Quick Presets", "1-CLICK PROFILES"));
        mainItems.add(new PresetProfilesCard("General", "Quick Presets"));

        mainItems.add(new SectionPill("General", "Studio & Web", "STUDIO & OVERLAYS"));
        mainItems.add(new ButtonCard("General", "Studio & Web", "3D Cosmetics Studio",
                "Jump to live 3D Halo, Wings, Particle Auras, Name & Shadow Glow dock",
                "OPEN STUDIO", () -> {
                    switchToCategory(6, 0);
                    playUiClick(1.2f);
                }));
        mainItems.add(new ButtonCard("General", "Studio & Web", "HUD Layout Editor (/va hud)",
                "Drag, scale & toggle LiveVA HUD widgets directly on your screen",
                "EDIT HUD", () -> {
                    playUiClick(1.15f);
                    if (minecraft != null) minecraft.gui.setScreen(new HudEditorScreen(this));
                }));
        mainItems.add(new ButtonCard("General", "Studio & Web", "LiveVA Public Build",
                "Remote web links are disabled in the open-source repository build",
                "INFO", () -> {
                    playUiClick(1.15f);
                    showToast("Local-only public source build");
                }));
        mainItems.add(new ButtonCard("General", "Studio & Web", "Classic Card GUI (/va)",
                "Switch to the classic single-pane /va card screen anytime",
                "CLASSIC /VA", () -> {
                    playUiClick(1.05f);
                    startCloseTo(new CardVaGuiScreen());
                }));

        mainItems.add(new SectionPill("General", "Updates & AFK", "UPDATES & AUTOMATION"));
        mainItems.add(new ToggleCard("General", "Updates & AFK", "Modrinth Update Notifier",
                "Checks Modrinth once per session for newer LiveVA releases",
                () -> ModrinthUpdateChecker.checkUpdatesEnabled,
                v -> { ModrinthUpdateChecker.checkUpdatesEnabled = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { ModrinthUpdateChecker.checkUpdatesEnabled = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("General", "Updates & AFK", "AFK Auto-Reply",
                "Replies automatically with your AFK template when DMed",
                () -> LiveModClient.isAfk,
                v -> { LiveModClient.isAfk = v; markConfigDirty(); })
                .bentoHalf()
                .withSample("To Friend: afk hu")
                .withReset(() -> { LiveModClient.isAfk = false; markConfigDirty(); }));
        mainItems.add(new ButtonCard("General", "Updates & AFK", "Check Modrinth Updates Now",
                "Runs an immediate async version check against Modrinth",
                "CHECK NOW", () -> {
                    playUiClick(1.15f);
                    ModrinthUpdateChecker.checkManualAsync();
                    showToast("Checking Modrinth for updates...");
                }));

        // ---------- 1: COMMANDS ----------
        mainItems.add(new SectionPill("Commands", "Master", "1-CLICK GLOBAL CHANNEL MATRIX (P • G • PUB • DM)"));
        mainItems.add(new CommandRowCard("Commands", "Master", "All Commands (Master)",
                "1-click Party, Guild, Public, or DM switch across every bot command",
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

        mainItems.add(new SectionPill("Commands", "SkyBlock Stats", "SKYBLOCK & DUNGEON STAT COMMANDS"));
        mainItems.add(new CommandRowCard("Commands", "SkyBlock Stats", "!cata",
                "Catacombs level, selected class, total secrets & secrets/run",
                () -> LiveModClient.cataCommand, v -> { LiveModClient.cataCommand = v; markConfigDirty(); },
                () -> LiveModClient.cataParty, v -> { LiveModClient.cataParty = v; markConfigDirty(); },
                () -> LiveModClient.cataGuild, v -> { LiveModClient.cataGuild = v; markConfigDirty(); },
                () -> LiveModClient.cataPublic, v -> { LiveModClient.cataPublic = v; markConfigDirty(); },
                () -> LiveModClient.cataDm, v -> { LiveModClient.cataDm = v; markConfigDirty(); })
                .withSample("Party > Player: Cata 50.0 (Archer 47) | Secrets: 52.4k (11.8/run)")
                .withReset(() -> { LiveModClient.cataCommand = true; LiveModClient.cataParty = true; LiveModClient.cataGuild = false; LiveModClient.cataPublic = false; LiveModClient.cataDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "SkyBlock Stats", "!pb",
                "Fastest S+ Personal Bests across M7, F7, M6 & M5",
                () -> LiveModClient.pbCommand, v -> { LiveModClient.pbCommand = v; markConfigDirty(); },
                () -> LiveModClient.pbParty, v -> { LiveModClient.pbParty = v; markConfigDirty(); },
                () -> LiveModClient.pbGuild, v -> { LiveModClient.pbGuild = v; markConfigDirty(); },
                () -> LiveModClient.pbPublic, v -> { LiveModClient.pbPublic = v; markConfigDirty(); },
                () -> LiveModClient.pbDm, v -> { LiveModClient.pbDm = v; markConfigDirty(); })
                .withNewBadge("cmd_pb")
                .withSample("Party > Player [PB]: F7 4:18 | M5 2:11 | M6 2:49 | M7 5:04")
                .withReset(() -> { LiveModClient.pbCommand = true; LiveModClient.pbParty = true; LiveModClient.pbGuild = false; LiveModClient.pbPublic = false; LiveModClient.pbDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "SkyBlock Stats", "?power / !power",
                "Magical Power, active Power Stone & Tuning points",
                () -> LiveModClient.powerCommand, v -> { LiveModClient.powerCommand = v; markConfigDirty(); },
                () -> LiveModClient.powerParty, v -> { LiveModClient.powerParty = v; markConfigDirty(); },
                () -> LiveModClient.powerGuild, v -> { LiveModClient.powerGuild = v; markConfigDirty(); },
                () -> LiveModClient.powerPublic, v -> { LiveModClient.powerPublic = v; markConfigDirty(); },
                () -> LiveModClient.powerDm, v -> { LiveModClient.powerDm = v; markConfigDirty(); })
                .withSample("Party > Player: 1,420 MP | Power: Fortuitous | Tunings: +42 Speed")
                .withReset(() -> { LiveModClient.powerCommand = true; LiveModClient.powerParty = true; LiveModClient.powerGuild = false; LiveModClient.powerPublic = false; LiveModClient.powerDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "SkyBlock Stats", "!rtca / !maxclass",
                "Estimated M7 runs remaining to reach Class Average 50",
                () -> LiveModClient.maxclassCommand, v -> { LiveModClient.maxclassCommand = v; markConfigDirty(); },
                () -> LiveModClient.rtcaParty, v -> { LiveModClient.rtcaParty = v; markConfigDirty(); },
                () -> LiveModClient.rtcaGuild, v -> { LiveModClient.rtcaGuild = v; markConfigDirty(); },
                () -> LiveModClient.rtcaPublic, v -> { LiveModClient.rtcaPublic = v; markConfigDirty(); },
                () -> LiveModClient.rtcaDm, v -> { LiveModClient.rtcaDm = v; markConfigDirty(); })
                .withSample("Party > Player [RTCA]: ~312 M7 runs left (H:48 M:50 B:49 A:50 T:47)")
                .withReset(() -> { LiveModClient.maxclassCommand = true; LiveModClient.rtcaParty = true; LiveModClient.rtcaGuild = false; LiveModClient.rtcaPublic = false; LiveModClient.rtcaDm = true; markConfigDirty(); }));

        mainItems.add(new SectionPill("Commands", "Economy & Utility", "ECONOMY, PRICE & UTILITY COMMANDS"));
        mainItems.add(new CommandRowCard("Commands", "Economy & Utility", "!nw / !networth",
                "Total & unsoulbound SkyBlock networth breakdown",
                () -> LiveModClient.nwCommand, v -> { LiveModClient.nwCommand = v; markConfigDirty(); },
                () -> LiveModClient.nwParty, v -> { LiveModClient.nwParty = v; markConfigDirty(); },
                () -> LiveModClient.nwGuild, v -> { LiveModClient.nwGuild = v; markConfigDirty(); },
                () -> LiveModClient.nwPublic, v -> { LiveModClient.nwPublic = v; markConfigDirty(); },
                () -> LiveModClient.nwDm, v -> { LiveModClient.nwDm = v; markConfigDirty(); })
                .withSample("Party > Player Networth: 18.4B (Unsoulbound: 14.9B)")
                .withReset(() -> { LiveModClient.nwCommand = true; LiveModClient.nwParty = true; LiveModClient.nwGuild = false; LiveModClient.nwPublic = false; LiveModClient.nwDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "Economy & Utility", "!price / !bz",
                "Live Bazaar & Smooth Lowest BIN item price lookup",
                () -> LiveModClient.priceCommand, v -> { LiveModClient.priceCommand = v; markConfigDirty(); },
                () -> LiveModClient.priceParty, v -> { LiveModClient.priceParty = v; markConfigDirty(); },
                () -> LiveModClient.priceGuild, v -> { LiveModClient.priceGuild = v; markConfigDirty(); },
                () -> LiveModClient.pricePublic, v -> { LiveModClient.pricePublic = v; markConfigDirty(); },
                () -> LiveModClient.priceDm, v -> { LiveModClient.priceDm = v; markConfigDirty(); })
                .withSample("Party > Recombobulator 3000: Insta-Buy 8.42M | Sell Offer 8.31M")
                .withReset(() -> { LiveModClient.priceCommand = true; LiveModClient.priceParty = true; LiveModClient.priceGuild = false; LiveModClient.pricePublic = false; LiveModClient.priceDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "Economy & Utility", "!coins / !purse",
                "Current purse coin balance with anti-spam coordination",
                () -> LiveModClient.coinsCommand, v -> { LiveModClient.coinsCommand = v; markConfigDirty(); },
                () -> LiveModClient.coinsParty, v -> { LiveModClient.coinsParty = v; markConfigDirty(); },
                () -> LiveModClient.coinsGuild, v -> { LiveModClient.coinsGuild = v; markConfigDirty(); },
                () -> LiveModClient.coinsPublic, v -> { LiveModClient.coinsPublic = v; markConfigDirty(); },
                () -> LiveModClient.coinsDm, v -> { LiveModClient.coinsDm = v; markConfigDirty(); })
                .withSample("Party > Player's Purse: 412.6M coins")
                .withReset(() -> { LiveModClient.coinsCommand = true; LiveModClient.coinsParty = true; LiveModClient.coinsGuild = false; LiveModClient.coinsPublic = false; LiveModClient.coinsDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "Economy & Utility", "!bank",
                "Co-op & Personal SkyBlock bank balance",
                () -> LiveModClient.bankCommand, v -> { LiveModClient.bankCommand = v; markConfigDirty(); },
                () -> LiveModClient.bankParty, v -> { LiveModClient.bankParty = v; markConfigDirty(); },
                () -> LiveModClient.bankGuild, v -> { LiveModClient.bankGuild = v; markConfigDirty(); },
                () -> LiveModClient.bankPublic, v -> { LiveModClient.bankPublic = v; markConfigDirty(); },
                () -> LiveModClient.bankDm, v -> { LiveModClient.bankDm = v; markConfigDirty(); })
                .withSample("Party > Player's Bank: 1.00B (Co-op) | 200M (Personal)")
                .withReset(() -> { LiveModClient.bankCommand = true; LiveModClient.bankParty = true; LiveModClient.bankGuild = false; LiveModClient.bankPublic = false; LiveModClient.bankDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "Economy & Utility", "!math",
                "Instant safe math expression calculator in chat",
                () -> LiveModClient.mathBot, v -> { LiveModClient.mathBot = v; markConfigDirty(); },
                () -> LiveModClient.mathParty, v -> { LiveModClient.mathParty = v; markConfigDirty(); },
                () -> LiveModClient.mathGuild, v -> { LiveModClient.mathGuild = v; markConfigDirty(); },
                () -> LiveModClient.mathPublic, v -> { LiveModClient.mathPublic = v; markConfigDirty(); },
                () -> LiveModClient.mathDm, v -> { LiveModClient.mathDm = v; markConfigDirty(); })
                .withSample("Party > Player, 64 * 8.4 = 537.6")
                .withReset(() -> { LiveModClient.mathBot = true; LiveModClient.mathParty = true; LiveModClient.mathGuild = false; LiveModClient.mathPublic = false; LiveModClient.mathDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "Economy & Utility", "!who",
                "Auto-reply with your custom !who template",
                () -> LiveModClient.whoCommand, v -> { LiveModClient.whoCommand = v; markConfigDirty(); },
                () -> LiveModClient.whoParty, v -> { LiveModClient.whoParty = v; markConfigDirty(); },
                () -> LiveModClient.whoGuild, v -> { LiveModClient.whoGuild = v; markConfigDirty(); },
                () -> LiveModClient.whoPublic, v -> { LiveModClient.whoPublic = v; markConfigDirty(); },
                () -> LiveModClient.whoDm, v -> { LiveModClient.whoDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.whoCommand = true; LiveModClient.whoParty = true; LiveModClient.whoGuild = false; LiveModClient.whoPublic = false; LiveModClient.whoDm = true; markConfigDirty(); }));
        mainItems.add(new CommandRowCard("Commands", "Economy & Utility", "!help",
                "Compact list of currently active bot commands",
                () -> LiveModClient.helpCommand, v -> { LiveModClient.helpCommand = v; markConfigDirty(); },
                () -> LiveModClient.helpParty, v -> { LiveModClient.helpParty = v; markConfigDirty(); },
                () -> LiveModClient.helpGuild, v -> { LiveModClient.helpGuild = v; markConfigDirty(); },
                () -> LiveModClient.helpPublic, v -> { LiveModClient.helpPublic = v; markConfigDirty(); },
                () -> LiveModClient.helpDm, v -> { LiveModClient.helpDm = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.helpCommand = true; LiveModClient.helpParty = true; LiveModClient.helpGuild = false; LiveModClient.helpPublic = false; LiveModClient.helpDm = true; markConfigDirty(); }));

        // ---------- 2: PARTY & TEXT ----------
        mainItems.add(new SectionPill("Party & Text", "Party & !p", "PARTY AUTOMATION & !P CHANNELS"));
        mainItems.add(new ToggleCard("Party & Text", "Party & !p", "Auto-Accept Party",
                "Auto-accepts party invites from whitelisted friends",
                () -> LiveModClient.autoAccept, v -> { LiveModClient.autoAccept = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.autoAccept = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Party & Text", "Party & !p", "Auto Welcome",
                "Sends welcome message when a player joins party",
                () -> LiveModClient.autoWelcome, v -> { LiveModClient.autoWelcome = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.autoWelcome = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Party & Text", "Party & !p", "Private !p Invites (DM)",
                "Allow /msg DMs to trigger automatic !p invites",
                () -> LiveModClient.privateP, v -> { LiveModClient.privateP = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.privateP = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Party & Text", "Party & !p", "Guild !p Invites",
                "Allow Guild chat to trigger automatic !p invites",
                () -> LiveModClient.guildP, v -> { LiveModClient.guildP = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.guildP = false; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Party & Text", "Party & !p", "Public !p Invites",
                "Allow All/Public chat to trigger automatic !p invites",
                () -> LiveModClient.publicP, v -> { LiveModClient.publicP = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.publicP = false; markConfigDirty(); }));

        mainItems.add(new SectionPill("Party & Text", "Templates", "CUSTOM CHAT TEMPLATES"));
        mainItems.add(new TextCard("Party & Text", "Templates", "Welcome Template",
                "Sent on verified party join (supports {player})",
                "Welcome {player}", 64, false,
                () -> LiveModClient.welcomeTemplate, v -> { LiveModClient.welcomeTemplate = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.welcomeTemplate = "Welcome {player} ( \uFF9F\u25E1\uFF9F)/"; markConfigDirty(); }));
        mainItems.add(new TextCard("Party & Text", "Templates", "Boom Death Template",
                "Sent on Dungeon teammate death (supports {player})",
                "BOOM {player}", 64, false,
                () -> LiveModClient.boomTemplate, v -> { LiveModClient.boomTemplate = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.boomTemplate = "BOOM {player}"; markConfigDirty(); }));
        mainItems.add(new TextCard("Party & Text", "Templates", "!who Reply Template",
                "Auto-reply for !who command (supports {player})",
                "Main {player} hu!", 64, false,
                () -> LiveModClient.whoTemplate, v -> { LiveModClient.whoTemplate = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.whoTemplate = "Main {player} hu!"; markConfigDirty(); }));
        mainItems.add(new TextCard("Party & Text", "Templates", "AFK Reply Template",
                "Sent automatically when AFK Auto-Reply is active",
                "afk hu", 64, false,
                () -> LiveModClient.afkTemplate, v -> { LiveModClient.afkTemplate = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.afkTemplate = "afk hu"; markConfigDirty(); }));

        mainItems.add(new SectionPill("Party & Text", "Whitelist", "TRUSTED FRIEND WHITELIST"));
        mainItems.add(new WhitelistManagerCard("Party & Text", "Whitelist"));

        // ---------- 3: SOUNDS ----------
        cachedSoundFiles = LiveModClient.listAvailableSoundFiles();
        if (soundSelectedFile.isEmpty() && !cachedSoundFiles.isEmpty()) {
            soundSelectedFile = cachedSoundFiles.get(0);
        }
        mainItems.add(new SectionPill("Sounds", "Sound Studio", "CUSTOM SOUND ALERT STUDIO"));
        mainItems.add(new SliderCard("Sounds", "Sound Studio", "Master Sound Volume",
                "Global volume multiplier for all custom sound alerts (0.00x - 1.50x)",
                0.0f, 1.50f, 0.05f, "x",
                () -> LiveModClient.customSoundMasterVolume,
                v -> { LiveModClient.customSoundMasterVolume = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.customSoundMasterVolume = 1.0f; markConfigDirty(); }));
        mainItems.add(new SoundBuilderCard("Sounds", "Sound Studio"));

        mainItems.add(new SectionPill("Sounds", "Active Rules", "ACTIVE SOUND ALERT RULES"));
        mainItems.add(new SoundRulesListCard("Sounds", "Active Rules"));

        // ---------- 4: DUNGEONS ----------
        mainItems.add(new SectionPill("Dungeons", "PF & Team", "PARTY FINDER & TEAM TOOLS"));
        mainItems.add(new ToggleCard("Dungeons", "PF & Team", "Smart PF Join Card",
                "Clickable [PV] [KICK] [MSG] + Cata/SPR/MP/PB on PF join",
                () -> LiveModClient.pfSmartCard, v -> { LiveModClient.pfSmartCard = v; markConfigDirty(); })
                .bentoHalf()
                .withNewBadge("dng_pfcard")
                .withSample("[LiveVA PF] Player (Arch 45 | Cata 48.4 | 11.2 SPR | M7 5:12) [PV] [KICK] [MSG]")
                .withReset(() -> { LiveModClient.pfSmartCard = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "PF & Team", "Trusted Friend Party Cmds",
                "Whitelisted friends can run !warp, !pt, !allinv, !f7/!m7",
                () -> LiveModClient.trustedPartyCmds, v -> { LiveModClient.trustedPartyCmds = v; markConfigDirty(); })
                .bentoHalf()
                .withNewBadge("dng_trusted")
                .withSample("Party > TrustedFriend: !m7  ->  Auto-queues Master Mode Floor 7")
                .withReset(() -> { LiveModClient.trustedPartyCmds = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "PF & Team", "Boom Death Bot",
                "Sends your boom message when a teammate dies",
                () -> LiveModClient.deathBot, v -> { LiveModClient.deathBot = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.deathBot = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "PF & Team", "Chest Profit/Loss (Local)",
                "Shows clean local Croesus/Dungeon chest profit in chat",
                () -> LiveModClient.showChestProfit, v -> { LiveModClient.showChestProfit = v; markConfigDirty(); })
                .bentoHalf()
                .withSample("[LiveVA] Bedrock Chest: +4.82M profit (Recombobulator 3000)")
                .withReset(() -> { LiveModClient.showChestProfit = true; markConfigDirty(); }));

        mainItems.add(new SectionPill("Dungeons", "!dt Alerts", "!DT DOWNTIME TRACKER"));
        mainItems.add(new ToggleCard("Dungeons", "!dt Alerts", "Enable !dt Alerts",
                "Queues !dt / !downtime requests and alerts at run end",
                () -> DowntimeManager.dtAlertEnabled, v -> { DowntimeManager.dtAlertEnabled = v; markConfigDirty(); })
                .bentoHalf()
                .withSample("Title: DOWNTIME REQUESTED!  |  Queued by: Teammate (bio)")
                .withReset(() -> { DowntimeManager.dtAlertEnabled = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "!dt Alerts", "Party Chat DT Reminder",
                "Sends a single DT reminder to Party Chat at run end",
                () -> DowntimeManager.dtPartyRemind, v -> { DowntimeManager.dtPartyRemind = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { DowntimeManager.dtPartyRemind = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "!dt Alerts", "Play DT Alert Sound",
                "Plays level-up chime when Downtime Alert fires",
                () -> DowntimeManager.dtPlaySound, v -> { DowntimeManager.dtPlaySound = v; markConfigDirty(); })
                .withReset(() -> { DowntimeManager.dtPlaySound = true; markConfigDirty(); }));

        mainItems.add(new SectionPill("Dungeons", "Chest Flex", "DUNGEON CHEST FLEX CHANNELS"));
        mainItems.add(new ToggleCard("Dungeons", "Chest Flex", "Chest Flex (Party)",
                "Broadcasts rare dungeon chest drops to Party chat",
                () -> LiveModClient.chestParty, v -> { LiveModClient.chestParty = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.chestParty = false; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "Chest Flex", "Chest Flex (Guild)",
                "Broadcasts rare dungeon chest drops to Guild chat",
                () -> LiveModClient.chestGuild, v -> { LiveModClient.chestGuild = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.chestGuild = false; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Dungeons", "Chest Flex", "Chest Flex (Public)",
                "Broadcasts rare dungeon chest drops to Public chat",
                () -> LiveModClient.chestAll, v -> { LiveModClient.chestAll = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.chestAll = false; markConfigDirty(); }));

        // ---------- 5: SLAYER & BRAND ----------
        mainItems.add(new SectionPill("Slayer & Brand", "Price Watch", "LIVE PRICE WATCHDOG (/va watch)"));
        mainItems.add(new ToggleCard("Slayer & Brand", "Price Watch", "Enable Price Watchdog",
                "Checks watched BZ & AH items every 20s and shows movable HUD alert",
                () -> PriceWatchManager.enabled, v -> { PriceWatchManager.enabled = v; markConfigDirty(); })
                .withNewBadge("sb_watchdog")
                .withSample("[LiveVA Price Alert] Ender Artifact -> 245.0M (Target: <= 250.0M)")
                .withReset(() -> { PriceWatchManager.enabled = true; markConfigDirty(); }));
        mainItems.add(new ButtonCard("Slayer & Brand", "Price Watch", "Price Watch Alert HUD Position",
                "Drag, resize & toggle the on-screen Price Watchdog Alert box (/va hud)",
                "MOVE HUD", () -> {
                    playUiClick(1.18f);
                    if (minecraft != null) minecraft.gui.setScreen(new HudEditorScreen(this));
                }));
        mainItems.add(new PriceWatchStudioCard("Slayer & Brand", "Price Watch"));

        mainItems.add(new SectionPill("Slayer & Brand", "Slayer Flex", "SLAYER & RNG DROP FLEX"));
        mainItems.add(new ToggleCard("Slayer & Brand", "Slayer Flex", "Slayer Flex (Party)",
                "Flexes rare slayer RNG drops into Party chat",
                () -> LiveModClient.chatParty, v -> { LiveModClient.chatParty = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.chatParty = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Slayer & Brand", "Slayer Flex", "Slayer Flex (Guild)",
                "Flexes rare slayer RNG drops into Guild chat",
                () -> LiveModClient.chatGuild, v -> { LiveModClient.chatGuild = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.chatGuild = false; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Slayer & Brand", "Slayer Flex", "Slayer Flex (Public)",
                "Flexes rare slayer RNG drops into Public chat",
                () -> LiveModClient.chatAll, v -> { LiveModClient.chatAll = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.chatAll = false; markConfigDirty(); }));

        mainItems.add(new SectionPill("Slayer & Brand", "Branding", "CHAT BRANDING"));
        mainItems.add(new ToggleCard("Slayer & Brand", "Branding", "[LiveVA] Tag Prefix",
                "Prepends [LiveVA] to automated bot chat messages",
                () -> LiveModClient.showAds, v -> { LiveModClient.showAds = v; markConfigDirty(); })
                .withReset(() -> { LiveModClient.showAds = false; markConfigDirty(); }));

        // ---------- 6: COSMETICS ----------
        CosmeticData d = CosmeticManager.selfCosmetics;
        mainItems.add(new InlinePreviewBannerCard("Cosmetics", "Name & Shadow"));

        mainItems.add(new SectionPill("Cosmetics", "Name & Shadow", "NAME GRADIENT & SHADOW GLOW"));
        mainItems.add(new DropdownCard("Cosmetics", "Name & Shadow", "Name Gradient Preset",
                "Built-in gradient synced live to all LiveVA players",
                CosmeticManager.NAME_COLOR_NAMES,
                () -> {
                    String base = TextReplacer.stripAnimPrefix(d.nameColor != null ? d.nameColor : "");
                    if (base.isEmpty()) return 0;
                    for (int i = 1; i < CosmeticManager.NAME_COLOR_VALUES.length; i++) {
                        if (CosmeticManager.NAME_COLOR_VALUES[i].equalsIgnoreCase(base)) return i;
                    }
                    return -1;
                },
                idx -> {
                    d.nameColor = (idx == 0) ? ""
                            : TextReplacer.setAnimatedColor(CosmeticManager.NAME_COLOR_VALUES[idx], TextReplacer.isAnimatedColor(d.nameColor));
                    markCosmeticDirty();
                }).withReset(() -> { d.nameColor = ""; markCosmeticDirty(); }));
        mainItems.add(new SegmentCard("Cosmetics", "Name & Shadow", "Gradient Motion",
                "Static gradient or 25fps zero-lag flowing wave",
                "STATIC", "ANIMATED",
                () -> TextReplacer.isAnimatedColor(d.nameColor),
                anim -> {
                    d.nameColor = TextReplacer.setAnimatedColor(d.nameColor, anim);
                    markCosmeticDirty();
                }).withReset(() -> { d.nameColor = TextReplacer.setAnimatedColor(d.nameColor, false); markCosmeticDirty(); }));
        mainItems.add(new TextCard("Cosmetics", "Name & Shadow", "Custom Gradient / Hex",
                "Supports #HEX, #HEX1@60:#HEX2@100, or anim:#00FFFF:#FFAA00",
                "anim:#00FFFF:#FFAA00:#00FFFF", 64, false,
                () -> d.nameColor, val -> { d.nameColor = val; markCosmeticDirty(); })
                .withSwatch(() -> TextReplacer.samplePreviewSwatchArgb(d.nameColor, pBtnSurface))
                .withReset(() -> { d.nameColor = ""; markCosmeticDirty(); }));

        mainItems.add(new DropdownCard("Cosmetics", "Name & Shadow", "Shadow Color Preset",
                "Custom neon drop-shadow synced across Chat, Tab & 3D NameTag",
                CosmeticManager.SHADOW_COLOR_NAMES,
                () -> {
                    String raw = d.shadowColor != null ? d.shadowColor : "";
                    if (TextReplacer.isAutoShadow(raw)) return 0;
                    if (TextReplacer.isNoShadow(raw)) return 1;
                    String base = TextReplacer.stripAnimPrefix(raw);
                    for (int i = 2; i < CosmeticManager.SHADOW_COLOR_VALUES.length; i++) {
                        if (CosmeticManager.SHADOW_COLOR_VALUES[i].equalsIgnoreCase(base)) return i;
                    }
                    return -1;
                },
                idx -> {
                    if (idx <= 0) d.shadowColor = "";
                    else if (idx == 1) d.shadowColor = "none";
                    else d.shadowColor = TextReplacer.setAnimatedShadow(
                            CosmeticManager.SHADOW_COLOR_VALUES[idx], TextReplacer.isAnimatedColor(d.shadowColor));
                    markCosmeticDirty();
                }).withReset(() -> { d.shadowColor = ""; markCosmeticDirty(); }));
        mainItems.add(new SegmentCard("Cosmetics", "Name & Shadow", "Shadow Motion",
                "Static drop-shadow or animated shadow glow wave",
                "STATIC", "ANIMATED",
                () -> TextReplacer.isAnimatedColor(d.shadowColor),
                anim -> {
                    d.shadowColor = TextReplacer.setAnimatedShadow(d.shadowColor, anim);
                    markCosmeticDirty();
                }).withReset(() -> { d.shadowColor = TextReplacer.setAnimatedShadow(d.shadowColor, false); markCosmeticDirty(); }));
        mainItems.add(new TextCard("Cosmetics", "Name & Shadow", "Custom Shadow / Hex",
                "Use auto, none, #HEX, #HEX1@60:#HEX2@100, or anim:#00E5FF:#FF007F",
                "anim:#00E5FF:#FF007F", 64, false,
                () -> d.shadowColor, val -> { d.shadowColor = val; markCosmeticDirty(); })
                .withSwatch(() -> TextReplacer.samplePreviewSwatchArgb(d.shadowColor, pBtnSurface))
                .withReset(() -> { d.shadowColor = ""; markCosmeticDirty(); }));

        mainItems.add(new SectionPill("Cosmetics", "3D & Auras", "3D MODEL, HALO, WINGS & PARTICLE AURAS"));
        mainItems.add(new DropdownCard("Cosmetics", "3D & Auras", "3D Particle Aura",
                "Free orbiting 3D particle aura synced to all LiveVA players",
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
                })
                .withNewBadge("cos_aura")
                .withReset(() -> { d.auraType = ""; markCosmeticDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "3D & Auras", "3D Floating Halo",
                "Renders an animated 3D glowing halo above your head",
                () -> d.showHalo, v -> { d.showHalo = v; markCosmeticDirty(); })
                .bentoHalf()
                .withReset(() -> { d.showHalo = false; markCosmeticDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "3D & Auras", "Dragon Wings",
                "Renders animated Ender Dragon wings on your back",
                () -> d.showWings, v -> { d.showWings = v; markCosmeticDirty(); })
                .bentoHalf()
                .withReset(() -> { d.showWings = false; markCosmeticDirty(); }));
        mainItems.add(new DropdownCard("Cosmetics", "3D & Auras", "Halo Color Preset",
                "Built-in neon glow palette for your 3D Halo",
                CosmeticManager.HALO_COLOR_NAMES,
                () -> {
                    int rgb = d.haloColor & 0xFFFFFF;
                    for (int i = 0; i < CosmeticManager.HALO_COLOR_VALUES.length; i++) {
                        if ((CosmeticManager.HALO_COLOR_VALUES[i] & 0xFFFFFF) == rgb) return i;
                    }
                    return -1;
                },
                idx -> {
                    d.haloColor = CosmeticManager.HALO_COLOR_VALUES[idx];
                    d.showHalo = true;
                    markCosmeticDirty();
                }).withReset(() -> { d.haloColor = 0xFF00E5FF; markCosmeticDirty(); }));
        mainItems.add(new TextCard("Cosmetics", "3D & Auras", "Custom Halo Hex (#RRGGBB)",
                "Enter any custom RGB hex color for your 3D Halo",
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
        mainItems.add(new SliderCard("Cosmetics", "3D & Auras", "Dragon Wings Scale",
                "Adjusts Dragon Wings size (0.40x to 2.00x)",
                0.40f, 2.00f, 0.05f, "x",
                () -> d.wingsScale,
                val -> { d.wingsScale = val; d.showWings = true; markCosmeticDirty(); })
                .withReset(() -> { d.wingsScale = 1.0f; markCosmeticDirty(); }));
        mainItems.add(new SliderCard("Cosmetics", "3D & Auras", "Player Body Scale",
                "Smoothly scales your player model (0.30x to 2.20x)",
                0.30f, 2.20f, 0.05f, "x",
                () -> Math.abs(d.sizeY),
                val -> {
                    float sign = d.isFlipped() ? -1f : 1f;
                    d.sizeX = val; d.sizeZ = val; d.sizeY = val * sign;
                    markCosmeticDirty();
                }).withReset(() -> { d.sizeX = 1.0f; d.sizeY = 1.0f; d.sizeZ = 1.0f; markCosmeticDirty(); }));
        mainItems.add(new SegmentCard("Cosmetics", "3D & Auras", "Player Orientation",
                "Right-side up or Dinnerbone upside-down flip",
                "NORMAL", "FLIPPED",
                d::isFlipped,
                flip -> {
                    float mag = Math.abs(d.sizeY);
                    d.sizeY = flip ? -mag : mag;
                    markCosmeticDirty();
                }).withReset(() -> { d.sizeY = Math.abs(d.sizeY); markCosmeticDirty(); }));

        mainItems.add(new SectionPill("Cosmetics", "Badges & Nicks", "TEXT STYLE, BADGES & LOCAL NICKS"));
        mainItems.add(new ToggleCard("Cosmetics", "Badges & Nicks", "Bold Name",
                "Renders your IGN in Bold across Chat, Tab & NameTag",
                () -> d.nameBold, v -> { d.nameBold = v; markCosmeticDirty(); })
                .bentoHalf()
                .withReset(() -> { d.nameBold = false; markCosmeticDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Badges & Nicks", "Italic Name",
                "Renders your IGN in Italic across Chat, Tab & NameTag",
                () -> d.nameItalic, v -> { d.nameItalic = v; markCosmeticDirty(); })
                .bentoHalf()
                .withReset(() -> { d.nameItalic = false; markCosmeticDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Badges & Nicks", "Hide My Hypixel Rank",
                "Hides [VIP]/[MVP+]/[MVP++] before your IGN for LiveVA users",
                () -> d.hideRank, v -> { d.hideRank = v; markCosmeticDirty(); })
                .withReset(() -> { d.hideRank = false; markCosmeticDirty(); }));
        mainItems.add(new DropdownCard("Cosmetics", "Badges & Nicks", "Badge Preset",
                "Quick prefix badge shown in Tab List & 3D NameTag",
                new String[]{"Off", "LiveVA", "VIP", "PRO", "Heart"},
                () -> {
                    if (d.badgeText == null || d.badgeText.isEmpty()) return 0;
                    for (int i = 1; i < CosmeticManager.BADGE_PRESETS.length; i++) {
                        if (CosmeticManager.BADGE_PRESETS[i].equals(d.badgeText)) return i;
                    }
                    return -1;
                },
                idx -> { d.badgeText = CosmeticManager.BADGE_PRESETS[idx]; markCosmeticDirty(); })
                .withReset(() -> { d.badgeText = ""; markCosmeticDirty(); }));
        mainItems.add(new TextCard("Cosmetics", "Badges & Nicks", "Custom Badge (& codes)",
                "Custom Tab & NameTag prefix supporting & color codes",
                "&d[King]", 24, true,
                () -> d.badgeText, val -> { d.badgeText = val; markCosmeticDirty(); })
                .withReset(() -> { d.badgeText = ""; markCosmeticDirty(); }));
        mainItems.add(new TextCard("Cosmetics", "Badges & Nicks", "Self-Only Custom Alias",
                "Visible ONLY to you; friends still see your real IGN + colors",
                "&b&lLive&6&lBhai", 48, true,
                () -> d.customName, val -> { d.customName = val; markCosmeticDirty(); })
                .withReset(() -> { d.customName = ""; markCosmeticDirty(); }));

        GroupCard localNickGroup = new GroupCard("Cosmetics", "Badges & Nicks", "Local Player Nicknames",
                "Rename ANY player locally (only visible to you) — /va nick <IGN> <Alias>");
        localNickGroup.addChild(new TextCard("Cosmetics", "Badges & Nicks", "Target Player IGN",
                "Real Minecraft username of the player you want to rename",
                "PlayerIGN", 32, false, () -> nickTargetInput, val -> nickTargetInput = val)
                .withReset(() -> nickTargetInput = ""));
        localNickGroup.addChild(new TextCard("Cosmetics", "Badges & Nicks", "Local Custom Alias (& codes)",
                "Supports & color codes; leave empty or type 'off' to remove",
                "&b&lFriend", 48, true, () -> nickAliasInput, val -> nickAliasInput = val)
                .withReset(() -> nickAliasInput = ""));
        localNickGroup.addChild(new ButtonCard("Cosmetics", "Badges & Nicks", "Apply / Remove Local Nick",
                "Saves locally to liveva_local_nicks.json", "APPLY", () -> {
            String target = nickTargetInput != null ? nickTargetInput.trim() : "";
            if (target.isEmpty()) {
                showToast("Enter a Target Player IGN first!");
                return;
            }
            boolean applied = CosmeticManager.setLocalNick(target, nickAliasInput);
            showToast(applied ? ("Local nick set for " + target) : ("Removed local nick for " + target));
        }));
        localNickGroup.addChild(new ButtonCard("Cosmetics", "Badges & Nicks", "List Active Local Nicks",
                "Prints all client-side player nicknames into chat", "LIST", () -> {
            if (minecraft != null && minecraft.player != null) {
                Map<String, String> nicks = CosmeticManager.getLocalNicksSnapshot();
                if (nicks.isEmpty()) {
                    minecraft.player.sendSystemMessage(Component.literal("§7[LiveVA] No local player nicknames set."));
                } else {
                    minecraft.player.sendSystemMessage(Component.literal("§d§lLiveVA Local Nicknames (" + nicks.size() + "):"));
                    for (Map.Entry<String, String> e : nicks.entrySet()) {
                        minecraft.player.sendSystemMessage(Component.literal("§7 - §f" + e.getKey() + " §7➔ ")
                                .append(CosmeticManager.buildLocalNickPreview(e.getValue())));
                    }
                }
            }
        }));
        localNickGroup.addChild(new ButtonCard("Cosmetics", "Badges & Nicks", "Clear All Local Nicks",
                "Removes every client-side player nickname", "CLEAR", () -> {
            int cleared = CosmeticManager.clearLocalNicks();
            showToast("Cleared " + cleared + " local nickname(s)");
        }));
        mainItems.add(localNickGroup);

        mainItems.add(new SectionPill("Cosmetics", "Visibility", "LOCAL COSMETIC LAYER VISIBILITY"));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Enable All Cosmetics",
                "Master switch for all LiveVA cosmetics",
                () -> CosmeticManager.cosmeticsEnabled,
                v -> { CosmeticManager.cosmeticsEnabled = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); })
                .bentoHalf()
                .withReset(() -> { CosmeticManager.cosmeticsEnabled = true; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Show 3D Particle Auras",
                "Render orbiting 3D particle auras on players",
                () -> CosmeticManager.renderAuras, v -> { CosmeticManager.renderAuras = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { CosmeticManager.renderAuras = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Show 3D Halos",
                "Render 3D floating halos above players",
                () -> CosmeticManager.renderHalos, v -> { CosmeticManager.renderHalos = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { CosmeticManager.renderHalos = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Show Dragon Wings",
                "Render Ender Dragon wings on players",
                () -> CosmeticManager.renderWings, v -> { CosmeticManager.renderWings = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { CosmeticManager.renderWings = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Show Player Sizes",
                "Render custom body scales & Dinnerbone flips",
                () -> CosmeticManager.renderSizes, v -> { CosmeticManager.renderSizes = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { CosmeticManager.renderSizes = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Show Custom Badges",
                "Render custom badges in Tab List & NameTags",
                () -> CosmeticManager.renderBadges, v -> { CosmeticManager.renderBadges = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { CosmeticManager.renderBadges = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Show Name Colors & Text",
                "Render gradient/colored IGNs & shadows everywhere",
                () -> CosmeticManager.renderCustomNames,
                v -> { CosmeticManager.renderCustomNames = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); })
                .bentoHalf()
                .withReset(() -> { CosmeticManager.renderCustomNames = true; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Show Own NameTag (F5)",
                "Shows your badge & colored nametag in third person",
                () -> CosmeticManager.showOwnNameTag, v -> { CosmeticManager.showOwnNameTag = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { CosmeticManager.showOwnNameTag = true; markConfigDirty(); }));
        mainItems.add(new ToggleCard("Cosmetics", "Visibility", "Hide All Hypixel Ranks",
                "Locally hides Hypixel rank tags for everyone",
                () -> CosmeticManager.hideAllHypixelRanks,
                v -> { CosmeticManager.hideAllHypixelRanks = v; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); })
                .withReset(() -> { CosmeticManager.hideAllHypixelRanks = false; markConfigDirty(); CosmeticManager.rebuildTextReplacer(); }));

        // ---------- 7: ADDONS ----------
        mainItems.add(new SectionPill("Addons", "Installed", "EXTERNAL LIVEVA ADDONS"));
        List<LiveVaAddon> addons = LiveModClient.getLoadedAddons();
        if (addons.isEmpty()) {
            mainItems.add(new ButtonCard("Addons", "Installed", "No External Addons Detected",
                    "Drop LiveVA addon JARs into your mods folder to manage them here",
                    "REFRESH", () -> {
                        CosmeticManager.fetchAllAsync(true);
                        showToast("Refreshed LiveVA registry");
                    }));
        } else {
            for (LiveVaAddon addon : addons) {
                mainItems.add(new ToggleCard("Addons", "Installed", addon.getAddonName(),
                        "External LiveVA addon (" + addon.getClass().getSimpleName() + ")",
                        addon::isEnabled, v -> {
                            if (addon.isEnabled() != v) addon.toggle();
                        }).bentoHalf());
            }
        }
        mainItems.add(new SectionPill("Addons", "Report", "REPORT & FEEDBACK TO ADMIN (IST)"));
        mainItems.add(new AddonReportCard("Addons", "Report")
                .withNewBadge("addons_report"));

        mainItems.add(new SectionPill("Addons", "Cloud Tools", "LIVE CLOUD REGISTRY"));
        mainItems.add(new ButtonCard("Addons", "Cloud Tools", "Refresh Cosmetics Registry",
                "Reloads your local cosmetics file (remote sync stripped in public build)",
                "REFRESH", () -> {
                    CosmeticManager.fetchAllAsync(true);
                    showToast("Syncing cosmetics registry...");
                }));
        mainItems.add(new ButtonCard("Addons", "Cloud Tools", "Recent Cosmetics Audit Logs",
                "Prints recent community cosmetic updates into chat",
                "LOGS", () -> CosmeticManager.fetchRecentChangesAsync(Minecraft.getInstance())));

        // ---------- HUB: GUI & VISUAL ----------
        hubItems.add(new ThemeSwatchCard("GUI & Visual"));
        DropdownCard themeDd = new DropdownCard("GUI & Visual", "All", "GUI Theme Palette",
                "Hover any option to preview the entire GUI live before clicking!",
                CARD_THEMES,
                () -> Math.max(0, Math.min(CARD_THEMES.length - 1, LiveModClient.cardGuiTheme)),
                idx -> {
                    LiveModClient.cardGuiTheme = idx;
                    previewThemeIdx = -1;
                    syncPalette();
                    markConfigDirty();
                    showToast("Theme: " + CARD_THEMES[idx]);
                });
        themeDd.liveThemeHoverPreview = true;
        hubItems.add(themeDd.withReset(() -> { LiveModClient.cardGuiTheme = 0; previewThemeIdx = -1; syncPalette(); markConfigDirty(); }));

        hubItems.add(new DropdownCard("GUI & Visual", "All", "GUI Typography Font",
                "Choose from 5 bundled TrueType & Minecraft UI fonts",
                FONT_NAMES,
                () -> Math.max(0, Math.min(FONT_NAMES.length - 1, LiveModClient.cardGuiFont)),
                idx -> {
                    LiveModClient.cardGuiFont = idx;
                    markConfigDirty();
                }).withReset(() -> { LiveModClient.cardGuiFont = 4; markConfigDirty(); }));

        hubItems.add(new ToggleCard("GUI & Visual", "All", "Bold UI Typography",
                "Renders labels, pills & controls in crisp Bold weight",
                () -> LiveModClient.cardGuiBold,
                v -> { LiveModClient.cardGuiBold = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.cardGuiBold = true; markConfigDirty(); }));
        hubItems.add(new ToggleCard("GUI & Visual", "All", "Outer Neon Glow Border",
                "Adds double anti-aliased accent aura around panel",
                () -> LiveModClient.cardOutlineShadow,
                v -> { LiveModClient.cardOutlineShadow = v; markConfigDirty(); })
                .bentoHalf()
                .withReset(() -> { LiveModClient.cardOutlineShadow = true; markConfigDirty(); }));
        hubItems.add(new ToggleCard("GUI & Visual", "All", "UI Micro-Click Sounds",
                "Subtle tactile audio click when toggling switches & tabs",
                () -> uiClickSounds,
                v -> uiClickSounds = v)
                .bentoHalf()
                .withReset(() -> uiClickSounds = true));
        hubItems.add(new ToggleCard("GUI & Visual", "All", "Compact Icon-Rail Sidebar",
                "Collapses sidebar to icon-only rail for wider Bento view",
                () -> sidebarCollapsedPref,
                v -> sidebarCollapsedPref = v)
                .bentoHalf()
                .withReset(() -> sidebarCollapsedPref = false));

        hubItems.add(new SliderCard("GUI & Visual", "All", "Glass Panel Opacity",
                "Controls glassmorphic panel background opacity",
                0.45f, 1.00f, 0.05f, "",
                () -> LiveModClient.cardGuiOpacity,
                val -> { LiveModClient.cardGuiOpacity = val; markConfigDirty(); })
                .withReset(() -> { LiveModClient.cardGuiOpacity = 0.88f; markConfigDirty(); }));
        hubItems.add(new SliderCard("GUI & Visual", "All", "UI Scale",
                "Scales the entire Next-Gen Studio dashboard",
                0.70f, 1.40f, 0.05f, "",
                () -> LiveModClient.guiScale,
                val -> { LiveModClient.guiScale = val; markConfigDirty(); computeLayout(); })
                .withReset(() -> { LiveModClient.guiScale = 1.0f; markConfigDirty(); computeLayout(); }));
        hubItems.add(new SliderCard("GUI & Visual", "All", "Animation Speed",
                "Controls spring transitions, stagger & scroll lerp speed",
                0.20f, 1.50f, 0.05f, "",
                () -> LiveModClient.cardAnimSpeed,
                val -> { LiveModClient.cardAnimSpeed = val; markConfigDirty(); })
                .withReset(() -> { LiveModClient.cardAnimSpeed = 0.70f; markConfigDirty(); }));
        hubItems.add(new ButtonCard("GUI & Visual", "All", "Replay Guided Spotlight Tour",
                "Shows the 3-step Next-Gen GUI quick tour again",
                "START TOUR", () -> {
                    hubMode = false;
                    tourStep = 0;
                    playUiClick(1.2f);
                }));
    }

    // ===================== FILTERING & 2-COLUMN BENTO ROW ENGINE =====================

    private record LayoutRow(CardItem left, CardItem right, int height) {}

    private List<CardItem> getFilteredItems() {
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
            for (CardItem item : mainItems) {
                if (item instanceof SectionPill || item instanceof InlinePreviewBannerCard) continue;
                if (item instanceof GroupCard g) {
                    boolean gm = g.matches(q);
                    for (CardItem c : g.children) {
                        if (gm || c.matches(q)) out.add(c);
                    }
                } else if (item.matches(q)) {
                    out.add(item);
                }
            }
            return out;
        }
        String activeCat = MAIN_CATEGORIES[selectedMainCat];
        String[] subs = CATEGORY_SUBTABS[selectedMainCat];
        int subIdx = Math.max(0, Math.min(subs.length - 1, selectedSubTab[selectedMainCat]));
        String activeSub = subs[subIdx];
        boolean allSubs = (subIdx == 0);

        for (CardItem item : mainItems) {
            if (!item.category.equals(activeCat)) continue;
            if (item instanceof InlinePreviewBannerCard && showStickyCosmeticsDock) continue;
            if (allSubs || activeSub.equalsIgnoreCase(item.subTab)) {
                out.add(item);
            }
        }
        return out;
    }

    private List<LayoutRow> buildBentoRows(List<CardItem> items, int paneW) {
        List<LayoutRow> rows = new ArrayList<>();
        boolean allowTwoCol = paneW >= 286;
        int halfW = (paneW - 8) / 2;
        int i = 0;
        while (i < items.size()) {
            CardItem cur = items.get(i);
            if (allowTwoCol && cur.isBentoHalf && (i + 1) < items.size() && items.get(i + 1).isBentoHalf) {
                CardItem nxt = items.get(i + 1);
                int h = Math.max(cur.getBentoHeight(halfW), nxt.getBentoHeight(halfW));
                rows.add(new LayoutRow(cur, nxt, h));
                i += 2;
            } else {
                rows.add(new LayoutRow(cur, null, cur.getTotalHeight(paneW)));
                i++;
            }
        }
        return rows;
    }

    private void switchToCategory(int catIdx, int subIdx) {
        commitFocusedBox();
        saveCurrentTabScroll();
        hubMode = false;
        selectedMainCat = Math.max(0, Math.min(MAIN_CATEGORIES.length - 1, catIdx));
        selectedSubTab[selectedMainCat] = Math.max(0, Math.min(CATEGORY_SUBTABS[selectedMainCat].length - 1, subIdx));
        searchBox.text = "";
        searchBox.cursor = 0;
        openDropdown = null;
        contextMenuCard = null;
        restoreCurrentTabScroll();
        triggerStagger();
    }

    private void jumpToAndHighlightCard(CardItem target, GroupCard parentGroup) {
        int catIdx = 0;
        for (int i = 0; i < MAIN_CATEGORIES.length; i++) {
            if (MAIN_CATEGORIES[i].equals(target.category)) {
                catIdx = i;
                break;
            }
        }
        if ("GUI & Visual".equals(target.category)) {
            commitFocusedBox();
            saveCurrentTabScroll();
            hubMode = true;
            selectedHubCat = 0;
        } else {
            switchToCategory(catIdx, 0); // "All" sub-tab ensures target is visible
        }
        if (parentGroup != null) {
            parentGroup.expanded = true;
        }
        updateDynamicPanes();
        List<LayoutRow> rows = buildBentoRows(getFilteredItems(), listPaneW);
        int accY = 0;
        CardItem seek = (parentGroup != null) ? parentGroup : target;
        for (LayoutRow r : rows) {
            if (r.left == seek || r.right == seek) {
                float centered = Math.max(0f, accY - contentH * 0.30f);
                targetScroll = centered;
                scroll = centered;
                break;
            }
            accY += r.height + 7;
        }
        highlightedCard = target;
        highlightUntilMs = System.currentTimeMillis() + 2300L;
    }

    // ===================== RENDERING =====================

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        boolean prevSuppress = TextReplacer.suppress;
        TextReplacer.suppress = true;
        try {
            renderStudioUi(ctx, mouseX, mouseY);
        } finally {
            TextReplacer.suppress = prevSuppress;
        }
    }

    private void renderStudioUi(GuiGraphicsExtractor ctx, int mouseX, int mouseY) {
        syncPalette();
        if (openDropdown == null || !openDropdown.liveThemeHoverPreview) {
            previewThemeIdx = -1;
        }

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

        // Smooth collapsible sidebar lerp
        float targetSideW = sidebarCollapsedPref ? COLLAPSED_SIDEBAR_W : expandedSidebarW;
        if (Math.abs(sidebarAnimW - targetSideW) > 0.3f) {
            sidebarAnimW += (targetSideW - sidebarAnimW) * Math.min(1f, dt * speedMul * 18f);
        } else {
            sidebarAnimW = targetSideW;
        }
        updateDynamicPanes();

        long elapsedOpen = now - openTimeMs;
        float splashAlpha = 0f;
        float openT;
        if (playIntroThisOpen) {
            // 0..170ms: Shield splash focus; 120..420ms: Dashboard morph-in
            if (elapsedOpen < 260L) {
                float sIn = Math.min(1f, elapsedOpen / 95f);
                float sOut = elapsedOpen > 155L ? Math.max(0f, 1f - (elapsedOpen - 155L) / 105f) : 1f;
                splashAlpha = sIn * sOut;
            }
            openT = clamp((elapsedOpen - 110f) / 260f, 0f, 1f);
        } else {
            openT = Math.min(1f, elapsedOpen / (180f / Math.max(0.4f, LiveModClient.cardAnimSpeed)));
        }

        float alphaMul = isClosing
                ? Math.max(0.08f, 1f - Math.min(1f, (now - closeStartMs) / 130f))
                : (playIntroThisOpen && elapsedOpen < 110L ? 0.01f : Math.max(0.05f, easeOutCubic(openT)));

        // Multi-layer glassmorphic backdrop scrim
        int scrimAlpha = isClosing ? (int) (155 * alphaMul) : (int) (160 * Math.min(1f, elapsedOpen / 160f));
        ctx.fill(0, 0, this.width, this.height, withAlpha(0xFF020509, scrimAlpha));

        if (alphaMul > 0.04f) {
            int panelAlpha = (int) (clamp(LiveModClient.cardGuiOpacity, 0.45f, 1.0f) * 246 * alphaMul);

            // Outer double anti-aliased neon aura
            if (LiveModClient.cardOutlineShadow) {
                int catAcc = hubMode ? pAccent : lerpArgb(pAccent, CATEGORY_ACCENTS[selectedMainCat], 0.45f);
                drawRoundedHollowRect(ctx, winX - 2, winY - 2, winW + 4, winH + 4, withAlpha(catAcc, (int) (54 * alphaMul)), 13);
                drawRoundedHollowRect(ctx, winX - 1, winY - 1, winW + 2, winH + 2, withAlpha(catAcc, (int) (96 * alphaMul)), 12);
            }

            // Main glass panel vertical gradient
            drawVerticalGradientRounded(ctx, winX, winY, winW, winH,
                    withAlpha(pPanelStart, panelAlpha), withAlpha(pPanelEnd, panelAlpha), 11);

            // Subtle ambient top accent wash bar
            int catTint = hubMode ? pAccent : CATEGORY_ACCENTS[selectedMainCat];
            drawHGradientRounded(ctx, winX + 2, winY + 2, winW - 4, headerH - 2,
                    withAlpha(catTint, (int) (26 * alphaMul)),
                    withAlpha(pAccent, (int) (10 * alphaMul)), 9);

            // Outer crisp 1px border
            drawRoundedHollowRect(ctx, winX, winY, winW, winH, withAlpha(pBorder, (int) (215 * alphaMul)), 11);

            // Structural 1px dividers
            int divCol = withAlpha(pBorder, (int) (145 * alphaMul));
            int footerY = winY + winH - 20;
            ctx.fill(winX + sidebarW, winY + headerH + 1, winX + sidebarW + 1, footerY, divCol);
            ctx.fill(winX + 2, winY + headerH, winX + winW - 2, winY + headerH + 1, divCol);
            ctx.fill(winX + 2, footerY, winX + winW - 2, footerY + 1, divCol);

            hoverTooltip = null;
            hoverSample = null;

            renderSidebar(ctx, mouseX, mouseY, dt * speedMul, alphaMul, now);
            renderHeader(ctx, mouseX, mouseY, alphaMul, now);
            if (!hubMode && searchBox.text.trim().isEmpty()) {
                renderSubTabChips(ctx, mouseX, mouseY, alphaMul);
            }
            renderBentoContent(ctx, mouseX, mouseY, dt * speedMul, alphaMul, now);
            if (showStickyCosmeticsDock) {
                renderStickyCosmeticsDock(ctx, mouseX, mouseY, alphaMul, now);
            }
            renderBottomStatusBar(ctx, footerY, alphaMul, now);

            // Floating Dropdown Overlay
            if (openDropdown != null) {
                renderDropdownOverlay(ctx, mouseX, mouseY, alphaMul);
            }

            // Right-Click Restore Default Context Menu
            if (contextMenuCard != null) {
                renderContextMenu(ctx, mouseX, mouseY, alphaMul);
            }

            // First-Open 3-Step Guided Tour Coachmark
            if (tourStep >= 0 && !paletteOpen && openDropdown == null) {
                renderTourCoachmark(ctx, mouseX, mouseY, alphaMul);
            }

            // Ctrl+K Floating Command Palette Modal
            if (paletteOpen) {
                renderCommandPaletteModal(ctx, mouseX, mouseY, alphaMul, now);
            }

            // Rich Floating Tooltip (with optional Chat Sample Output preview!)
            if (hoverTooltip != null && !paletteOpen && openDropdown == null && contextMenuCard == null) {
                renderFloatingTooltip(ctx, mouseX, mouseY, hoverTooltip, hoverSample, alphaMul);
            }
        }

        // First-open-in-session 0.42s Shield Logo Splash Overlay
        if (splashAlpha > 0.02f) {
            renderIntroSplash(ctx, splashAlpha, elapsedOpen);
        }
    }

    private void renderIntroSplash(GuiGraphicsExtractor ctx, float a, long elapsedMs) {
        int bw = 186, bh = 68;
        int bx = (this.width - bw) / 2;
        int by = (this.height - bh) / 2;
        drawRoundedRect(ctx, bx - 3, by - 3, bw + 6, bh + 6, withAlpha(pAccent, (int) (75 * a)), 14);
        drawVerticalGradientRounded(ctx, bx, by, bw, bh,
                withAlpha(pPanelStart, (int) (245 * a)),
                withAlpha(pModalSurface, (int) (245 * a)), 11);
        drawRoundedHollowRect(ctx, bx, by, bw, bh, withAlpha(pAccentHot, (int) (230 * a)), 11);

        int lx = bx + 14;
        int ly = by + (bh - 36) / 2;
        drawRoundedRect(ctx, lx, ly, 36, 36, withAlpha(pSurface, (int) (240 * a)), 8);
        ctx.blit(RenderPipelines.GUI_TEXTURED, LOGO_TEX, lx + 4, ly + 4, 0f, 0f, 28, 28, 28, 28);
        drawRoundedHollowRect(ctx, lx, ly, 36, 36, withAlpha(pAccentHot, (int) (210 * a)), 8);

        drawUiText(ctx, "LiveVA Studio", lx + 46, by + 17, withAlpha(pText, (int) (255 * a)), true, true);
        drawUiText(ctx, "LIVEVA STUDIO", lx + 46, by + 30, withAlpha(pAccentHot, (int) (245 * a)), true, false);
        int barW = bw - 68;
        int fillW = Math.min(barW, Math.max(8, Math.round(barW * Math.min(1f, elapsedMs / 210f))));
        drawRoundedRect(ctx, lx + 46, by + 44, barW, 4, withAlpha(pToggleOff, (int) (200 * a)), 2);
        drawRoundedRect(ctx, lx + 46, by + 44, fillW, 4, withAlpha(pAccentHot, (int) (250 * a)), 2);
    }

    // ===================== PIXEL-CRISP VECTOR CATEGORY ICONS =====================

    private void drawCategoryVectorIcon(GuiGraphicsExtractor ctx, int catIdx, int x, int y, int col) {
        switch (catIdx) {
            case 0: // General: 2x2 Bento Grid spark
                ctx.fill(x, y, x + 4, y + 4, col);
                ctx.fill(x + 6, y, x + 10, y + 4, col);
                ctx.fill(x, y + 6, x + 4, y + 10, col);
                ctx.fill(x + 6, y + 6, x + 10, y + 10, col);
                break;
            case 1: // Commands: Terminal >_
                ctx.fill(x, y + 1, x + 2, y + 3, col);
                ctx.fill(x + 2, y + 3, x + 4, y + 5, col);
                ctx.fill(x, y + 5, x + 2, y + 7, col);
                ctx.fill(x + 5, y + 7, x + 10, y + 9, col);
                break;
            case 2: // Party & Text: Chat bubble with tail
                ctx.fill(x + 1, y + 1, x + 9, y + 2, col);
                ctx.fill(x, y + 2, x + 10, y + 7, col);
                ctx.fill(x + 2, y + 7, x + 4, y + 9, col);
                break;
            case 3: // Sounds: Equalizer waveform bars
                ctx.fill(x, y + 4, x + 2, y + 7, col);
                ctx.fill(x + 3, y + 1, x + 5, y + 9, col);
                ctx.fill(x + 6, y + 3, x + 8, y + 8, col);
                ctx.fill(x + 9, y + 5, x + 10, y + 7, col);
                break;
            case 4: // Dungeons: Sword / Blade cross
                ctx.fill(x + 7, y, x + 10, y + 3, col);
                ctx.fill(x + 5, y + 2, x + 8, y + 5, col);
                ctx.fill(x + 3, y + 4, x + 6, y + 7, col);
                ctx.fill(x + 1, y + 5, x + 5, y + 9, col);
                ctx.fill(x, y + 8, x + 2, y + 10, col);
                break;
            case 5: // Slayer & Brand: Diamond Watchdog gem
                ctx.fill(x + 3, y, x + 7, y + 2, col);
                ctx.fill(x + 1, y + 2, x + 9, y + 5, col);
                ctx.fill(x + 2, y + 5, x + 8, y + 8, col);
                ctx.fill(x + 4, y + 8, x + 6, y + 10, col);
                break;
            case 6: // Cosmetics: 3-point Crown / Halo
                ctx.fill(x + 1, y + 1, x + 9, y + 2, col); // Halo ring above
                ctx.fill(x, y + 4, x + 2, y + 9, col);
                ctx.fill(x + 4, y + 3, x + 6, y + 9, col);
                ctx.fill(x + 8, y + 4, x + 10, y + 9, col);
                ctx.fill(x, y + 7, x + 10, y + 9, col);
                break;
            default: // Addons: Modular puzzle block
                ctx.fill(x + 3, y, x + 7, y + 2, col);
                ctx.fill(x + 1, y + 2, x + 9, y + 9, col);
                ctx.fill(x + 9, y + 4, x + 10, y + 7, col);
                break;
        }
    }

    private void renderSidebar(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float dt, float alphaMul, long now) {
        boolean collapsed = sidebarW < 92;

        // Top Logo + Collapse Toggle
        int iconX = collapsed ? (winX + (sidebarW - 28) / 2) : (winX + 10);
        int iconY = winY + 9;
        drawRoundedRect(ctx, iconX, iconY, 28, 28, withAlpha(pSurface, (int) (242 * alphaMul)), 7);
        ctx.blit(RenderPipelines.GUI_TEXTURED, LOGO_TEX, iconX + 2, iconY + 2, 0f, 0f, 24, 24, 24, 24);
        drawRoundedHollowRect(ctx, iconX, iconY, 28, 28, withAlpha(pBorder, (int) (195 * alphaMul)), 7);

        if (!collapsed) {
            int colBtnX = winX + sidebarW - 24;
            int colBtnY = winY + 14;
            boolean colHov = !paletteOpen && isIn(mouseX, mouseY, colBtnX, colBtnY, 18, 18);
            drawRoundedRect(ctx, colBtnX, colBtnY, 18, 18, withAlpha(pBtnSurface, (int) ((colHov ? 240 : 185) * alphaMul)), 5);
            drawRoundedHollowRect(ctx, colBtnX, colBtnY, 18, 18, withAlpha(colHov ? pAccentHot : pBorder, (int) (190 * alphaMul)), 5);
            int chevCol = withAlpha(colHov ? pAccentHot : pMuted, (int) (250 * alphaMul));
            drawVectorChevronIcon(ctx, colBtnX - 2, colBtnY, 18, 18, false, chevCol);
            drawVectorChevronIcon(ctx, colBtnX + 2, colBtnY, 18, 18, false, chevCol);
            if (colHov) hoverTooltip = "Collapse Sidebar to Icon Rail";

            int brandMaxW = Math.max(40, colBtnX - (iconX + 34) - 3);
            drawUiText(ctx, ellipsize("LiveVA", brandMaxW, true), iconX + 34, winY + 11,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);
            drawUiText(ctx, ellipsize(hubMode ? "CONFIG HUB" : "Studio GUI", brandMaxW, false), iconX + 34, winY + 23,
                    withAlpha(pMuted, (int) (235 * alphaMul)), false, true);
        } else {
            boolean logoHov = !paletteOpen && isIn(mouseX, mouseY, iconX, iconY, 28, 28);
            if (logoHov) hoverTooltip = "Click to Expand Sidebar (\u00BB)";
        }

        // Category Rows
        String[] cats = hubMode ? HUB_CATEGORIES : MAIN_CATEGORIES;
        int activeIdx = hubMode ? selectedHubCat : selectedMainCat;
        int catStartY = winY + headerH + 10;
        int catRowH = 26;

        float targetPillY = catStartY + activeIdx * (catRowH + 3);
        if (catPillY < 0f) catPillY = targetPillY;
        else catPillY += (targetPillY - catPillY) * Math.min(1f, dt * 17f);

        int px = winX + (collapsed ? 7 : 8);
        int pw = sidebarW - (collapsed ? 14 : 16);
        int py = Math.round(catPillY);

        int activeCatCol = hubMode ? pAccent : lerpArgb(pAccent, CATEGORY_ACCENTS[activeIdx], 0.42f);
        int pillLeft = lerpArgb(pSurface, activeCatCol, 0.50f);
        int pillRight = lerpArgb(pSurface, activeCatCol, 0.20f);
        drawHGradientRounded(ctx, px, py, pw, catRowH - 2,
                withAlpha(pillLeft, (int) (240 * alphaMul)),
                withAlpha(pillRight, (int) (215 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, px, py, pw, catRowH - 2, withAlpha(pAccentHot, (int) (205 * alphaMul)), 6);
        drawRoundedRect(ctx, px, py + 3, 3, catRowH - 8, withAlpha(pAccentHot, (int) (255 * alphaMul)), 2);

        int activeInk = contrastInk(pillLeft);
        boolean activeShadow = isLightColor(activeInk);

        for (int i = 0; i < cats.length; i++) {
            int ry = catStartY + i * (catRowH + 3);
            boolean sel = (i == activeIdx);
            boolean hov = !paletteOpen && isIn(mouseX, mouseY, px, ry, pw, catRowH - 2);
            int catCol = hubMode ? pAccentHot : CATEGORY_ACCENTS[i];
            if (!sel && hov) {
                drawRoundedRect(ctx, px, ry, pw, catRowH - 2, withAlpha(catCol, (int) (36 * alphaMul)), 6);
            }

            int iconCol = sel ? activeInk : (hov ? catCol : lerpArgb(pMuted, catCol, 0.55f));
            if (collapsed) {
                int ix = px + (pw - 10) / 2;
                int iy = ry + (catRowH - 2 - 10) / 2;
                drawCategoryVectorIcon(ctx, hubMode ? 0 : i, ix, iy, withAlpha(iconCol, (int) (255 * alphaMul)));
                if (hov) {
                    String badge = hubMode ? "" : getCategoryBadge(i);
                    hoverTooltip = cats[i] + (badge.isEmpty() ? "" : "  [" + badge + "]");
                }
            } else {
                drawCategoryVectorIcon(ctx, hubMode ? 0 : i, px + 8, ry + 7, withAlpha(iconCol, (int) (255 * alphaMul)));
                String badge = hubMode ? "" : getCategoryBadge(i);
                int badgeReserve = 0;
                if (!badge.isEmpty() && pw >= 118) {
                    int bw = uiWidth(badge, true) + 10;
                    int bx = px + pw - bw - 5;
                    int by = ry + 5;
                    int bBg = sel ? withAlpha(0xFF050B12, 130) : withAlpha(pModalSurface, 210);
                    drawRoundedRect(ctx, bx, by, bw, 14, withAlpha(bBg, (int) (215 * alphaMul)), 4);
                    int bInk = sel ? pAccentHot : (hov ? pText : pMuted);
                    drawUiText(ctx, badge, bx + 5, by + 3, withAlpha(bInk, (int) (245 * alphaMul)), true, false);
                    badgeReserve = bw + 8;
                }
                int col = sel ? activeInk : (hov ? pText : pMuted);
                String catLabel = ellipsize(cats[i], pw - 26 - badgeReserve, sel);
                drawUiText(ctx, catLabel, px + 23, ry + 7, withAlpha(col, (int) (255 * alphaMul)), sel, !sel || activeShadow);
            }
        }

        // Bottom Sync / Reset Action + Expand rail button
        int btnH = 24;
        int btnY = winY + winH - 52;
        boolean btnHov = !paletteOpen && isIn(mouseX, mouseY, px, btnY, pw, btnH);
        int btnBg = btnHov ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface;
        int btnEdge = (btnHov || (!hubMode && cosmeticsDirty) || (hubMode && resetConfirmUntilMs > now))
                ? withAlpha(pAccentHot, (int) (240 * alphaMul))
                : withAlpha(pAccent, (int) (175 * alphaMul));
        drawRoundedRect(ctx, px, btnY, pw, btnH, withAlpha(btnBg, (int) (220 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, px, btnY, pw, btnH, btnEdge, 6);
        int btnInk = contrastInk(btnBg);
        if (collapsed) {
            String sym = hubMode ? "\u21BA" : "\u2601";
            drawUiText(ctx, sym, px + (pw - uiWidth(sym, true)) / 2, btnY + 7,
                    withAlpha(btnInk, (int) (255 * alphaMul)), true, false);
            if (btnHov) hoverTooltip = hubMode ? "Reset GUI Visual Defaults" : "Upload & Sync Cosmetics";
        } else {
            String btnLabel = hubMode
                    ? (resetConfirmUntilMs > now ? "CONFIRM RESET" : "RESET DEFAULTS")
                    : (cosmeticsDirty ? "SYNC COSMETICS*" : "SYNC COSMETICS");
            btnLabel = ellipsize(btnLabel, pw - 10, true);
            drawUiText(ctx, btnLabel, px + (pw - uiWidth(btnLabel, true)) / 2, btnY + 7,
                    withAlpha(btnInk, (int) (255 * alphaMul)), true, isLightColor(btnInk));
        }
    }

    private void renderHeader(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul, long now) {
        int rx = winX + sidebarW + 1;
        int closeX = winX + winW - 33;
        int gearX = closeX - 26;
        int cmdKX = gearX - 58;
        int by = winY + 12;

        boolean cmdKHov = !paletteOpen && isIn(mouseX, mouseY, cmdKX, by, 54, 22);
        boolean gearHov = !paletteOpen && isIn(mouseX, mouseY, gearX, by, 22, 22);
        boolean closeHov = !paletteOpen && isIn(mouseX, mouseY, closeX, by, 22, 22);

        // Ctrl+K Spotlight Pill Button
        int kBg = cmdKHov ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pModalSurface;
        drawRoundedRect(ctx, cmdKX, by, 54, 22, withAlpha(kBg, (int) (238 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, cmdKX, by, 54, 22, withAlpha(cmdKHov ? pAccentHot : pAccent, (int) (205 * alphaMul)), 6);
        String kTxt = "Ctrl+K";
        drawUiText(ctx, kTxt, cmdKX + (54 - uiWidth(kTxt, true)) / 2, by + 7,
                withAlpha(cmdKHov ? pAccentHot : pText, (int) (255 * alphaMul)), true, true);
        if (cmdKHov) hoverTooltip = "Open Spotlight Command Palette (Ctrl+K)";

        // Gear / Back to Config
        drawRoundedRect(ctx, gearX, by, 22, 22, withAlpha(pBtnSurface, (int) ((gearHov ? 240 : 195) * alphaMul)), 6);
        drawRoundedHollowRect(ctx, gearX, by, 22, 22, withAlpha(gearHov ? pAccentHot : pBorder, (int) (205 * alphaMul)), 6);
        String gearSym = hubMode ? "<" : "\u2699";
        drawUiText(ctx, gearSym, gearX + (22 - uiWidth(gearSym, true) + 1) / 2, by + 6,
                withAlpha(gearHov ? pAccentHot : pText, (int) (255 * alphaMul)), true, true);
        if (gearHov) hoverTooltip = hubMode ? "Back to Main Categories" : "GUI Theme & Visual Studio";

        // Close X
        drawRoundedRect(ctx, closeX, by, 22, 22, withAlpha(pBtnSurface, (int) ((closeHov ? 240 : 195) * alphaMul)), 6);
        drawRoundedHollowRect(ctx, closeX, by, 22, 22, withAlpha(closeHov ? 0xFFF43F5E : pBorder, (int) (205 * alphaMul)), 6);
        drawVectorCrossIcon(ctx, closeX, by, 22, 22, 8, withAlpha(closeHov ? 0xFFFF8A9B : pText, (int) (255 * alphaMul)));

        if (hubMode) {
            int maxW = Math.max(60, cmdKX - (rx + 18));
            drawUiText(ctx, ellipsize("GUI & Visual Studio", maxW, true), rx + 14, winY + 10,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);
            drawUiText(ctx, ellipsize("Hover themes for live preview • Bento scale & fonts", maxW, false), rx + 14, winY + 24,
                    withAlpha(pMuted, (int) (235 * alphaMul)), false, true);
        } else {
            // Left Category Breadcrumb + Inline Quick Filter Box
            String catTitle = MAIN_CATEGORIES[selectedMainCat];
            String subTitle = CATEGORY_SUBTABS[selectedMainCat][selectedSubTab[selectedMainCat]];
            int crumbMaxW = Math.max(70, (cmdKX - rx) / 2 - 14);
            drawUiText(ctx, ellipsize(catTitle, crumbMaxW, true), rx + 14, winY + 10,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);
            drawUiText(ctx, ellipsize("/va  \u203A  " + subTitle, crumbMaxW + 24, false), rx + 14, winY + 24,
                    withAlpha(pMuted, (int) (225 * alphaMul)), false, true);

            int sw = Math.min(200, Math.max(115, (cmdKX - rx) / 2));
            int sx = cmdKX - sw - 8;
            int sy = winY + (headerH - 22) / 2;
            if (sx > rx + 85) {
                boolean focused = (focusedBox == searchBox);
                boolean hov = !paletteOpen && isIn(mouseX, mouseY, sx, sy, sw, 22);
                drawRoundedRect(ctx, sx, sy, sw, 22, withAlpha(pModalSurface, (int) (240 * alphaMul)), 6);
                drawRoundedHollowRect(ctx, sx, sy, sw, 22,
                        withAlpha(focused ? pAccentHot : (hov ? pAccent : pBorder), (int) ((focused ? 240 : 165) * alphaMul)), 6);
                drawUiText(ctx, "\u2315", sx + 7, sy + 6, withAlpha(focused ? pAccentHot : pMuted, (int) (235 * alphaMul)), false, false);
                searchBox.renderTextOnly(ctx, sx + 19, sy + 6, sw - 26, focused, pText, pDisabled, pAccentHot, now);
            }
        }
    }

    // ===================== HORIZONTAL SUB-TAB FILTER CHIPS =====================

    private void renderSubTabChips(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul) {
        String[] subs = CATEGORY_SUBTABS[selectedMainCat];
        int activeSub = selectedSubTab[selectedMainCat];
        int chipY = winY + headerH + 6;
        int cx = contentX;
        int catCol = lerpArgb(pAccent, CATEGORY_ACCENTS[selectedMainCat], 0.35f);

        for (int i = 0; i < subs.length; i++) {
            String lbl = subs[i];
            int cw = uiWidth(lbl, i == activeSub) + 20;
            if (cx + cw > winX + winW - 14) break;
            boolean sel = (i == activeSub);
            boolean hov = !paletteOpen && openDropdown == null && isIn(mouseX, mouseY, cx, chipY, cw, 20);

            int bg = sel ? catCol : (hov ? lerpArgb(pSurface, catCol, 0.25f) : pSurface);
            int border = sel ? pAccentHot : (hov ? catCol : pBorder);
            drawRoundedRect(ctx, cx, chipY, cw, 20, withAlpha(bg, (int) ((sel ? 240 : 205) * alphaMul)), 10);
            drawRoundedHollowRect(ctx, cx, chipY, cw, 20, withAlpha(border, (int) ((sel ? 235 : 150) * alphaMul)), 10);

            int ink = sel ? contrastInk(bg) : (hov ? pText : pMuted);
            drawUiText(ctx, lbl, cx + (cw - uiWidth(lbl, sel)) / 2, chipY + 6,
                    withAlpha(ink, (int) (255 * alphaMul)), sel, !sel || isLightColor(ink));
            cx += cw + 6;
        }
    }

    // ===================== BENTO GRID CONTENT & STAGGER CASCADE =====================

    private void renderBentoContent(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float dt, float alphaMul, long now) {
        List<CardItem> filtered = getFilteredItems();
        List<LayoutRow> rows = buildBentoRows(filtered, listPaneW);
        int totalH = 0;
        for (LayoutRow r : rows) {
            totalH += r.height + 7;
        }
        maxScroll = Math.max(0f, totalH - contentH + 10);
        targetScroll = clamp(targetScroll, 0f, maxScroll);
        scroll += (targetScroll - scroll) * Math.min(1f, dt * 18f);

        int halfW = (listPaneW - 8) / 2;
        boolean allowInteract = !paletteOpen && openDropdown == null && contextMenuCard == null;

        ctx.enableScissor(contentX - 3, contentY, contentX + listPaneW + 4, contentY + contentH);
        int curY = contentY - Math.round(scroll);
        int visRowIndex = 0;

        for (LayoutRow row : rows) {
            int rh = row.height;
            boolean inView = (curY + rh >= contentY - 8) && (curY <= contentY + contentH + 8);
            if (inView) {
                // Staggered card slide-up & fade cascade (15ms per visible row)
                long rowDelay = Math.min(180L, visRowIndex * 15L);
                float stagT = clamp((now - staggerStartMs - rowDelay) / 165f, 0f, 1f);
                float stagE = easeOutCubic(stagT);
                int yOff = Math.round((1f - stagE) * 6f);
                float rowAlpha = alphaMul * Math.max(0.05f, stagE);
                int drawY = curY + yOff;

                if (row.right != null) {
                    int lx = contentX;
                    int rx = contentX + halfW + 8;
                    boolean hovL = allowInteract && isIn(mouseX, mouseY, lx, drawY, halfW, rh)
                            && isIn(mouseX, mouseY, contentX, contentY, listPaneW, contentH);
                    boolean hovR = allowInteract && isIn(mouseX, mouseY, rx, drawY, halfW, rh)
                            && isIn(mouseX, mouseY, contentX, contentY, listPaneW, contentH);
                    row.left.updateAnim(dt, hovL);
                    row.right.updateAnim(dt, hovR);
                    row.left.renderBento(ctx, lx, drawY, halfW, rh, mouseX, mouseY, rowAlpha, now);
                    row.right.renderBento(ctx, rx, drawY, halfW, rh, mouseX, mouseY, rowAlpha, now);
                    renderPulseHighlightIfTarget(ctx, row.left, lx, drawY, halfW, rh, rowAlpha, now);
                    renderPulseHighlightIfTarget(ctx, row.right, rx, drawY, halfW, rh, rowAlpha, now);
                } else {
                    boolean hov = allowInteract && isIn(mouseX, mouseY, contentX, drawY, listPaneW, rh)
                            && isIn(mouseX, mouseY, contentX, contentY, listPaneW, contentH);
                    row.left.updateAnim(dt, hov);
                    row.left.render(ctx, contentX, drawY, listPaneW, mouseX, mouseY, rowAlpha, now, 0);
                    renderPulseHighlightIfTarget(ctx, row.left, contentX, drawY, listPaneW, rh, rowAlpha, now);
                }
                visRowIndex++;
            } else {
                row.left.updateAnim(dt, false);
                if (row.right != null) row.right.updateAnim(dt, false);
            }
            curY += rh + 7;
        }
        ctx.disableScissor();

        if (rows.isEmpty()) {
            String empty = "No matching settings found. Press Ctrl+K to search everything!";
            drawUiText(ctx, ellipsize(empty, listPaneW - 16, false),
                    contentX + Math.max(8, (listPaneW - uiWidth(empty, false)) / 2), contentY + 42,
                    withAlpha(pMuted, (int) (230 * alphaMul)), false, true);
        }

        if (maxScroll > 1f) {
            int sbX = showStickyCosmeticsDock ? (contentX + listPaneW + 3) : (winX + winW - 9);
            int sbY = contentY + 2;
            int sbH = contentH - 4;
            drawRoundedRect(ctx, sbX, sbY, 4, sbH, withAlpha(pSurface, (int) (190 * alphaMul)), 2);
            int thumbH = Math.max(24, Math.round(sbH * (contentH / (contentH + maxScroll))));
            int thumbY = sbY + Math.round((sbH - thumbH) * (scroll / maxScroll));
            drawRoundedRect(ctx, sbX, thumbY, 4, thumbH, withAlpha(pAccentHot, (int) (240 * alphaMul)), 2);
        }
    }

    private void renderPulseHighlightIfTarget(GuiGraphicsExtractor ctx, CardItem item,
                                              int x, int y, int w, int h, float alphaMul, long now) {
        if (highlightedCard == null || now >= highlightUntilMs) return;
        boolean match = (item == highlightedCard);
        if (!match && item instanceof GroupCard g && g.children.contains(highlightedCard)) {
            match = true;
        }
        if (match) {
            float rem = (highlightUntilMs - now) / 2300f;
            float pulse = 0.55f + 0.45f * (float) Math.sin(now * 0.014);
            int a = Math.round(245 * rem * pulse * alphaMul);
            drawRoundedHollowRect(ctx, x - 1, y - 1, w + 2, h + 2, withAlpha(pAccentGlow, a), 8);
            drawRoundedHollowRect(ctx, x, y, w, h, withAlpha(pAccentHot, a), 7);
        }
    }

    // ===================== STICKY RIGHT-SIDE LIVE 3D COSMETICS DOCK =====================

    private void renderStickyCosmeticsDock(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul, long now) {
        int dx = dockX;
        int dy = contentY;
        int dw = dockW;
        int dh = contentH;
        CosmeticData d = CosmeticManager.selfCosmetics;

        drawVerticalGradientRounded(ctx, dx, dy, dw, dh,
                withAlpha(pSurface, (int) (228 * alphaMul)),
                withAlpha(pModalSurface, (int) (240 * alphaMul)), 9);
        drawRoundedHollowRect(ctx, dx, dy, dw, dh, withAlpha(pAccent, (int) (185 * alphaMul)), 9);

        // Header label + live sync indicator dot
        drawSmoothCircle(ctx, dx + 9, dy + 9, 5,
                withAlpha(cosmeticsDirty ? 0xFFFBBF24 : 0xFF34D399, (int) (245 * alphaMul)));
        drawUiText(ctx, "LIVE 3D PREVIEW", dx + 18, dy + 7, withAlpha(pAccentHot, (int) (250 * alphaMul)), true, true);

        // 3D Player Doll Viewport
        int btnAreaH = 74;
        int nameStripH = 22;
        int statsH = 22;
        int dollY = dy + 20;
        int dollH = Math.max(72, dh - 24 - nameStripH - statsH - btnAreaH - 12);
        int dollX = dx + 8;
        int dollW = dw - 16;

        drawRoundedRect(ctx, dollX, dollY, dollW, dollH, withAlpha(pModalSurface, (int) (242 * alphaMul)), 7);
        drawRoundedHollowRect(ctx, dollX, dollY, dollW, dollH, withAlpha(pBorder, (int) (180 * alphaMul)), 7);

        // Animated Orbiting Aura Ring Preview inside the 3D viewport!
        if (d.auraType != null && !d.auraType.isEmpty()) {
            int auraCol = resolveAuraPreviewColor(d.auraType, now);
            int cx = dollX + dollW / 2;
            int cy = dollY + dollH - 22;
            double baseAng = (now % 3600L) / 3600.0 * Math.PI * 2.0;
            for (int p = 0; p < 8; p++) {
                double ang = baseAng + p * (Math.PI / 4.0);
                int ox = cx + (int) Math.round(Math.cos(ang) * (dollW * 0.31));
                int oy = cy + (int) Math.round(Math.sin(ang) * 7.0) - (p % 2) * 8;
                int sz = (Math.sin(ang) > 0) ? 4 : 3;
                drawSmoothCircle(ctx, ox - sz / 2, oy - sz / 2, sz,
                        withAlpha(auraCol, (int) ((Math.sin(ang) > 0 ? 240 : 135) * alphaMul)));
            }
        }

        if (minecraft != null && minecraft.player != null) {
            int entityScale = Math.max(22, Math.min(36, dollH / 3));
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    ctx,
                    dollX + 3, dollY + 3,
                    dollX + dollW - 3, dollY + dollH - 3,
                    entityScale,
                    0.0625f,
                    (float) mouseX, (float) mouseY,
                    minecraft.player
            );
        }

        // Clipped Live Badge + Name + Custom Shadow Preview Strip
        int stripY = dollY + dollH + 5;
        drawRoundedRect(ctx, dollX, stripY, dollW, nameStripH, withAlpha(pModalSurface, (int) (235 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, dollX, stripY, dollW, nameStripH, withAlpha(pBorder, (int) (160 * alphaMul)), 6);

        Component badgeComp = (d.badgeText != null && !d.badgeText.isEmpty())
                ? Component.literal(d.badgeText.replace("&", "\u00A7") + " ")
                : null;
        Component nameComp = CosmeticManager.buildStyledNamePreview(d);
        int totalNameW = (badgeComp != null ? font.width(badgeComp) : 0) + font.width(nameComp);
        int startNx = dollX + Math.max(5, (dollW - totalNameW) / 2);

        ctx.enableScissor(dollX + 4, stripY + 2, dollX + dollW - 4, stripY + nameStripH - 2);
        int nx = startNx;
        if (badgeComp != null) {
            ctx.text(font, badgeComp, nx, stripY + 7, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)), true);
            nx += font.width(badgeComp);
        }
        ctx.text(font, nameComp, nx, stripY + 7, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)), true);
        ctx.disableScissor();

        // Compact Live Telemetry Line
        int statY = stripY + nameStripH + 4;
        String shMode = TextReplacer.isAutoShadow(d.shadowColor) ? "Auto"
                : (TextReplacer.isNoShadow(d.shadowColor) ? "Off"
                : (TextReplacer.isAnimatedColor(d.shadowColor) ? "Anim" : "Glow"));
        String tele = String.format(Locale.ROOT, "%.2fx%s • Shd:%s",
                Math.abs(d.sizeY), d.isFlipped() ? " Flip" : "", shMode);
        drawUiText(ctx, ellipsize(tele, dollW - 4, false), dollX + 2, statY,
                withAlpha(pMuted, (int) (235 * alphaMul)), false, true);
        String syncTxt = cosmeticsDirty ? "Unsaved • Click SYNC" : ("Cloud: " + CosmeticManager.lastSyncStatus);
        drawUiText(ctx, ellipsize(syncTxt, dollW - 4, false), dollX + 2, statY + 11,
                withAlpha(cosmeticsDirty ? pAccentGlow : pDisabled, (int) (235 * alphaMul)), false, true);

        // 2x3 Quick Studio Action Grid: [FLIP] [1.0x] / [COPY] [IMPORT] / [WEB] [SYNC]
        int gridY = dy + dh - 70;
        int cellW = (dollW - 6) / 2;
        int cellH = 19;
        drawDockActionBtn(ctx, dollX, gridY, cellW, cellH, "FLIP", d.isFlipped(), mouseX, mouseY, alphaMul);
        drawDockActionBtn(ctx, dollX + cellW + 6, gridY, dollW - cellW - 6, cellH, "1.0x", !d.hasCustomSize(), mouseX, mouseY, alphaMul);

        drawDockActionBtn(ctx, dollX, gridY + 22, cellW, cellH, "COPY LV1", false, mouseX, mouseY, alphaMul);
        drawDockActionBtn(ctx, dollX + cellW + 6, gridY + 22, dollW - cellW - 6, cellH, "IMPORT", false, mouseX, mouseY, alphaMul);

        drawDockActionBtn(ctx, dollX, gridY + 44, cellW, cellH, "WEB", false, mouseX, mouseY, alphaMul);
        drawDockActionBtn(ctx, dollX + cellW + 6, gridY + 44, dollW - cellW - 6, cellH,
                cosmeticsDirty ? "SYNC*" : "SYNC", cosmeticsDirty, mouseX, mouseY, alphaMul);
    }

    private int resolveAuraPreviewColor(String aura, long now) {
        if (aura == null) return pAccentHot;
        return switch (aura.toLowerCase(Locale.ROOT)) {
            case "soul_flame" -> 0xFF38BDF8;
            case "cherry" -> 0xFFF472B6;
            case "enchant" -> 0xFFA78BFA;
            case "portal" -> 0xFFC084FC;
            case "gold_crown" -> 0xFFFBBF24;
            case "emerald_storm" -> 0xFF34D399;
            default -> ((now / 300L) % 2L == 0L) ? pAccentHot : pAccentGlow;
        };
    }

    private void drawDockActionBtn(GuiGraphicsExtractor ctx, int bx, int by, int bw, int bh,
                                   String lbl, boolean active, int mx, int my, float alphaMul) {
        boolean hov = !paletteOpen && openDropdown == null && contextMenuCard == null && isIn(mx, my, bx, by, bw, bh);
        int bg = active ? pAccent : (hov ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface);
        drawRoundedRect(ctx, bx, by, bw, bh, withAlpha(bg, (int) (232 * alphaMul)), 5);
        drawRoundedHollowRect(ctx, bx, by, bw, bh,
                withAlpha((active || hov) ? pAccentHot : pBorder, (int) (205 * alphaMul)), 5);
        int ink = contrastInk(bg);
        String safe = ellipsize(lbl, bw - 6, true);
        drawUiText(ctx, safe, bx + (bw - uiWidth(safe, true)) / 2, by + 5,
                withAlpha(ink, (int) (255 * alphaMul)), true, isLightColor(ink));
    }

    private boolean handleStickyDockClick(int mx, int my) {
        if (!showStickyCosmeticsDock || !isIn(mx, my, dockX, contentY, dockW, contentH)) return false;
        int dollX = dockX + 8;
        int dollW = dockW - 16;
        int gridY = contentY + contentH - 70;
        int cellW = (dollW - 6) / 2;
        int rightW = dollW - cellW - 6;
        int cellH = 19;
        CosmeticData d = CosmeticManager.selfCosmetics;

        if (isIn(mx, my, dollX, gridY, cellW, cellH)) {
            d.sizeY = -d.sizeY;
            markCosmeticDirty();
            playUiClick(1.2f);
            return true;
        }
        if (isIn(mx, my, dollX + cellW + 6, gridY, rightW, cellH)) {
            d.sizeX = 1.0f; d.sizeY = 1.0f; d.sizeZ = 1.0f;
            markCosmeticDirty();
            playUiClick(1.15f);
            return true;
        }
        if (isIn(mx, my, dollX, gridY + 22, cellW, cellH)) {
            String code = CosmeticManager.exportShareCode(d);
            if (minecraft != null && minecraft.keyboardHandler != null) {
                minecraft.keyboardHandler.setClipboard(code);
            }
            showToast("Copied LV1 Share Code to clipboard!");
            playUiClick(1.25f);
            return true;
        }
        if (isIn(mx, my, dollX + cellW + 6, gridY + 22, rightW, cellH)) {
            String clip = (minecraft != null && minecraft.keyboardHandler != null)
                    ? minecraft.keyboardHandler.getClipboard() : "";
            boolean ok = CosmeticManager.importShareCode(clip);
            showToast(ok ? "Imported LV1 preset from clipboard!" : "Clipboard has no valid LV1-... code");
            playUiClick(ok ? 1.3f : 0.85f);
            return true;
        }
        if (isIn(mx, my, dollX, gridY + 44, cellW, cellH)) {
            showToast("Web preview disabled in local public build");
            playUiClick(1.15f);
            return true;
        }
        if (isIn(mx, my, dollX + cellW + 6, gridY + 44, rightW, cellH)) {
            cosmeticsDirty = false;
            CosmeticManager.saveAndSyncSelf();
            showToast("Syncing 3D Cosmetics to LiveVA Cloud...");
            playUiClick(1.28f);
            return true;
        }
        return false;
    }

    // ===================== CTRL+K FLOATING COMMAND PALETTE =====================

    private static final class PaletteEntry {
        final String title;
        final String breadcrumb;
        final String keywords;
        final CardItem card;
        final GroupCard parentGroup;
        final Supplier<Boolean> toggleGet;
        final Consumer<Boolean> toggleSet;
        final Runnable directAction;

        PaletteEntry(String title, String breadcrumb, String keywords, CardItem card, GroupCard parentGroup,
                     Supplier<Boolean> toggleGet, Consumer<Boolean> toggleSet, Runnable directAction) {
            this.title = title;
            this.breadcrumb = breadcrumb;
            this.keywords = (title + " " + breadcrumb + " " + keywords).toLowerCase(Locale.ROOT);
            this.card = card;
            this.parentGroup = parentGroup;
            this.toggleGet = toggleGet;
            this.toggleSet = toggleSet;
            this.directAction = directAction;
        }
    }

    private void openCommandPalette() {
        paletteOpen = true;
        openDropdown = null;
        contextMenuCard = null;
        paletteBox.text = "";
        paletteBox.cursor = 0;
        paletteSel = 0;
        paletteScroll = 0;
        setFocusedBox(paletteBox);
        rebuildPaletteResults();
        playUiClick(1.22f);
    }

    private void closeCommandPalette() {
        paletteOpen = false;
        if (focusedBox == paletteBox) {
            setFocusedBox(null);
        }
    }

    private void rebuildPaletteResults() {
        paletteResults.clear();
        String q = paletteBox.text.trim().toLowerCase(Locale.ROOT);
        String[] tokens = q.isEmpty() ? new String[0] : q.split("\\s+");

        List<PaletteEntry> all = new ArrayList<>();
        // Quick Presets in Spotlight
        all.add(new PaletteEntry("Preset: Dungeon Grinder", "Quick Profile \u203A 1-Click Preset",
                "preset profile m7 f7 cata pb pf dt", null, null, null, null, () -> applyPresetProfile(0)));
        all.add(new PaletteEntry("Preset: Chill SkyBlock", "Quick Profile \u203A 1-Click Preset",
                "preset profile nw bazaar price watch party", null, null, null, null, () -> applyPresetProfile(1)));
        all.add(new PaletteEntry("Preset: Minimal Clean", "Quick Profile \u203A 1-Click Preset",
                "preset profile quiet clean minimal spam off", null, null, null, null, () -> applyPresetProfile(2)));

        for (CardItem item : mainItems) {
            if (item instanceof SectionPill || item instanceof InlinePreviewBannerCard || item instanceof PresetProfilesCard) continue;
            if (item instanceof GroupCard g) {
                for (CardItem c : g.children) {
                    addCardToPaletteList(all, c, g);
                }
            } else {
                addCardToPaletteList(all, item, null);
            }
        }
        for (CardItem item : hubItems) {
            if (item instanceof ThemeSwatchCard) continue;
            addCardToPaletteList(all, item, null);
        }

        for (PaletteEntry e : all) {
            boolean ok = true;
            for (String tok : tokens) {
                if (!e.keywords.contains(tok)) {
                    ok = false;
                    break;
                }
            }
            if (ok) paletteResults.add(e);
        }
        paletteSel = Math.max(0, Math.min(Math.max(0, paletteResults.size() - 1), paletteSel));
    }

    private void addCardToPaletteList(List<PaletteEntry> list, CardItem c, GroupCard parent) {
        String crumb = c.category + " \u203A " + (parent != null ? parent.title : c.subTab);
        Supplier<Boolean> tg = null;
        Consumer<Boolean> ts = null;
        Runnable act = null;
        if (c instanceof ToggleCard t) {
            tg = t.getter;
            ts = t.setter;
        } else if (c instanceof CommandRowCard cmd && cmd.masterGet != null) {
            tg = cmd.masterGet;
            ts = cmd.masterSet;
        } else if (c instanceof ButtonCard b) {
            act = b.action;
        }
        list.add(new PaletteEntry(c.title, crumb, c.desc, c, parent, tg, ts, act));
    }

    private void executePaletteSelection(PaletteEntry entry, boolean toggleInPlaceOnly) {
        if (entry == null) return;
        if (toggleInPlaceOnly && entry.toggleGet != null && entry.toggleSet != null) {
            entry.toggleSet.accept(!entry.toggleGet.get());
            playUiClick(entry.toggleGet.get() ? 1.28f : 0.95f);
            return;
        }
        closeCommandPalette();
        if (entry.card != null) {
            jumpToAndHighlightCard(entry.card, entry.parentGroup);
            playUiClick(1.2f);
        } else if (entry.directAction != null) {
            entry.directAction.run();
        }
    }

    private void renderCommandPaletteModal(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul, long now) {
        ctx.fill(0, 0, this.width, this.height, withAlpha(0xFF010408, (int) (145 * alphaMul)));

        int mw = Math.min(390, this.width - 40);
        int maxRows = 7;
        int rowH = 28;
        int visibleRows = Math.min(maxRows, Math.max(1, paletteResults.size()));
        int mh = 44 + visibleRows * rowH + 22;
        int mx = (this.width - mw) / 2;
        int my = Math.max(18, (this.height - mh) / 2 - 10);

        drawRoundedHollowRect(ctx, mx - 2, my - 2, mw + 4, mh + 4, withAlpha(pAccent, (int) (95 * alphaMul)), 12);
        drawVerticalGradientRounded(ctx, mx, my, mw, mh,
                withAlpha(pPanelStart, (int) (252 * alphaMul)),
                withAlpha(pModalSurface, (int) (252 * alphaMul)), 10);
        drawRoundedHollowRect(ctx, mx, my, mw, mh, withAlpha(pAccentHot, (int) (225 * alphaMul)), 10);

        // Search input row
        drawUiText(ctx, "\u2315", mx + 13, my + 13, withAlpha(pAccentHot, (int) (250 * alphaMul)), true, false);
        paletteBox.renderTextOnly(ctx, mx + 28, my + 13, mw - 72, focusedBox == paletteBox, pText, pDisabled, pAccentHot, now);
        drawRoundedRect(ctx, mx + mw - 38, my + 10, 26, 16, withAlpha(pSurface, (int) (225 * alphaMul)), 4);
        drawUiText(ctx, "ESC", mx + mw - 33, my + 14, withAlpha(pMuted, (int) (235 * alphaMul)), true, false);
        ctx.fill(mx + 4, my + 34, mx + mw - 4, my + 35, withAlpha(pBorder, (int) (155 * alphaMul)));

        String q = paletteBox.text.trim();
        int listY = my + 39;
        if (paletteResults.isEmpty()) {
            drawUiText(ctx, "No matching LiveVA settings or commands.", mx + 16, listY + 9,
                    withAlpha(pMuted, (int) (235 * alphaMul)), false, true);
        } else {
            if (paletteSel < paletteScroll) paletteScroll = paletteSel;
            if (paletteSel >= paletteScroll + maxRows) paletteScroll = paletteSel - maxRows + 1;
            int maxSc = Math.max(0, paletteResults.size() - maxRows);
            paletteScroll = Math.max(0, Math.min(maxSc, paletteScroll));

            for (int i = 0; i < visibleRows; i++) {
                int idx = paletteScroll + i;
                if (idx >= paletteResults.size()) break;
                PaletteEntry e = paletteResults.get(idx);
                int ry = listY + i * rowH;
                boolean hov = isIn(mouseX, mouseY, mx + 6, ry, mw - 12, rowH - 2);
                if (hov) paletteSel = idx;
                boolean sel = (idx == paletteSel);

                if (sel) {
                    int rBg = lerpArgb(pSurface, pAccent, 0.32f);
                    drawRoundedRect(ctx, mx + 6, ry, mw - 12, rowH - 2, withAlpha(rBg, (int) (242 * alphaMul)), 6);
                    drawRoundedHollowRect(ctx, mx + 6, ry, mw - 12, rowH - 2, withAlpha(pAccentHot, (int) (195 * alphaMul)), 6);
                }

                // Right state pill (clickable ON/OFF or JUMP)
                String pillTxt = e.toggleGet != null ? (e.toggleGet.get() ? "ON" : "OFF")
                        : (e.card == null ? "APPLY" : "JUMP \u21B5");
                boolean isOn = e.toggleGet != null && e.toggleGet.get();
                int pillW = Math.max(36, uiWidth(pillTxt, true) + 12);
                int pillX = mx + mw - pillW - 14;
                int pillY = ry + 5;
                int pillBg = isOn ? pAccent : pBtnSurface;
                drawRoundedRect(ctx, pillX, pillY, pillW, 16, withAlpha(pillBg, (int) (235 * alphaMul)), 4);
                int pillInk = isOn ? contrastInk(pAccent) : pMuted;
                drawUiText(ctx, pillTxt, pillX + (pillW - uiWidth(pillTxt, true)) / 2, pillY + 4,
                        withAlpha(pillInk, (int) (255 * alphaMul)), true, isLightColor(pillInk));

                int textMaxW = Math.max(80, pillX - (mx + 16) - 10);
                drawHighlightedText(ctx, ellipsize(e.title, textMaxW, true), q,
                        mx + 14, ry + 4, withAlpha(pText, (int) (255 * alphaMul)),
                        withAlpha(pAccentHot, (int) (255 * alphaMul)), true, true);
                drawUiText(ctx, ellipsize(e.breadcrumb, textMaxW, false),
                        mx + 14, ry + 15, withAlpha(pMuted, (int) (220 * alphaMul)), false, false);
            }
        }

        // Footer hint bar
        int fy = my + mh - 16;
        String hint = "\u2191\u2193 Navigate   \u2022   Enter: Jump to Setting   \u2022   Click ON/OFF: Instant Toggle";
        drawUiText(ctx, ellipsize(hint, mw - 20, false), mx + 12, fy,
                withAlpha(pDisabled, (int) (225 * alphaMul)), false, false);
    }

    // ===================== 3-STEP FIRST-OPEN COACHMARK TOUR =====================

    private void renderTourCoachmark(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul) {
        int tw = 248, th = 76;
        int tx = winX + winW - tw - 14;
        int ty = winY + winH - th - 26;

        String stepTitle;
        String stepDesc;
        if (tourStep == 0) {
            stepTitle = "1/3 • Sub-Tabs & Bento Grid";
            stepDesc = "Use horizontal Sub-Tab chips at the top & 2-column Bento tiles for 70% less scrolling.";
        } else if (tourStep == 1) {
            stepTitle = "2/3 • Press Ctrl+K Spotlight";
            stepDesc = "Hit Ctrl+K anywhere to fuzzy-search, toggle, or jump straight to any command or cosmetic.";
        } else {
            stepTitle = "3/3 • Live 3D Cosmetics & Themes";
            stepDesc = "Cosmetics keeps a sticky 3D player dock on the right, and Gear (\u2699) previews themes on hover!";
        }

        drawRoundedRect(ctx, tx - 2, ty - 2, tw + 4, th + 4, withAlpha(0xFF000000, (int) (175 * alphaMul)), 9);
        drawVerticalGradientRounded(ctx, tx, ty, tw, th,
                withAlpha(pSurface, (int) (250 * alphaMul)),
                withAlpha(pModalSurface, (int) (250 * alphaMul)), 8);
        drawRoundedHollowRect(ctx, tx, ty, tw, th, withAlpha(pAccentHot, (int) (235 * alphaMul)), 8);

        drawUiText(ctx, stepTitle, tx + 10, ty + 8, withAlpha(pAccentHot, (int) (255 * alphaMul)), true, true);
        List<String> lines = wrapLines(stepDesc, tw - 20, 2);
        for (int i = 0; i < lines.size(); i++) {
            drawUiText(ctx, lines.get(i), tx + 10, ty + 22 + i * 11, withAlpha(pText, (int) (245 * alphaMul)), false, true);
        }

        int btnY = ty + th - 22;
        int skipX = tx + tw - 106;
        int nextX = tx + tw - 54;
        boolean hovSkip = isIn(mouseX, mouseY, skipX, btnY, 46, 16);
        boolean hovNext = isIn(mouseX, mouseY, nextX, btnY, 46, 16);

        drawRoundedRect(ctx, skipX, btnY, 46, 16, withAlpha(pBtnSurface, (int) ((hovSkip ? 240 : 200) * alphaMul)), 4);
        drawUiText(ctx, "SKIP", skipX + (46 - uiWidth("SKIP", true)) / 2, btnY + 4,
                withAlpha(pMuted, (int) (245 * alphaMul)), true, false);

        String nxtLbl = (tourStep >= 2) ? "DONE" : "NEXT";
        drawRoundedRect(ctx, nextX, btnY, 46, 16, withAlpha(hovNext ? pAccentHot : pAccent, (int) (245 * alphaMul)), 4);
        int nInk = contrastInk(pAccent);
        drawUiText(ctx, nxtLbl, nextX + (46 - uiWidth(nxtLbl, true)) / 2, btnY + 4,
                withAlpha(nInk, (int) (255 * alphaMul)), true, isLightColor(nInk));
    }

    private void renderBottomStatusBar(GuiGraphicsExtractor ctx, int footerY, float alphaMul, long now) {
        if (now < toastUntilMs && !toastText.isEmpty()) {
            drawSmoothCircle(ctx, winX + 12, footerY + 7, 6, withAlpha(pAccentHot, (int) (250 * alphaMul)));
            drawUiText(ctx, ellipsize(toastText, winW - 180, true), winX + 22, footerY + 6,
                    withAlpha(pAccentHot, (int) (255 * alphaMul)), true, true);
        } else {
            int effTheme = (previewThemeIdx >= 0) ? previewThemeIdx
                    : Math.max(0, Math.min(CARD_THEMES.length - 1, LiveModClient.cardGuiTheme));
            int fontIdx = Math.max(0, Math.min(FONT_NAMES.length - 1, LiveModClient.cardGuiFont));
            String left = "LiveVA v26.0.6  \u2022  " + CARD_THEMES[effTheme]
                    + (previewThemeIdx >= 0 ? " (Preview)" : "") + "  \u2022  " + FONT_NAMES[fontIdx];
            drawUiText(ctx, ellipsize(left, Math.max(90, winW - 235), false), winX + 12, footerY + 6,
                    withAlpha(pMuted, (int) (225 * alphaMul)), false, true);
        }
        String right = "Ctrl+K Spotlight  \u2022  Right-click reset";
        int rw = uiWidth(right, false);
        if (winW > 450) {
            drawUiText(ctx, right, winX + winW - rw - 12, footerY + 6,
                    withAlpha(pDisabled, (int) (225 * alphaMul)), false, true);
        }
    }

    private void renderDropdownOverlay(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul) {
        String[] opts = openDropdown.options;
        int visibleRows = Math.min(6, opts.length);
        int rowH = 22;
        ddH = visibleRows * rowH + 10;
        int active = openDropdown.getter.getAsInt();

        ddDrawX = Math.max(8, Math.min(this.width - ddW - 8, ddAnchorX));
        ddDrawY = (ddAnchorY + ddH > this.height - 8)
                ? Math.max(8, ddAnchorY - ddH - 28)
                : ddAnchorY;

        drawRoundedRect(ctx, ddDrawX - 2, ddDrawY - 2, ddW + 4, ddH + 4, withAlpha(0xFF000000, (int) (180 * alphaMul)), 8);
        drawRoundedRect(ctx, ddDrawX, ddDrawY, ddW, ddH, withAlpha(pModalSurface, (int) (252 * alphaMul)), 7);
        drawRoundedHollowRect(ctx, ddDrawX, ddDrawY, ddW, ddH, withAlpha(pAccent, (int) (225 * alphaMul)), 7);

        int maxDdScroll = Math.max(0, opts.length - visibleRows);
        ddScroll = Math.max(0, Math.min(maxDdScroll, ddScroll));

        int hoveredThemeOption = -1;
        for (int i = 0; i < visibleRows; i++) {
            int idx = ddScroll + i;
            if (idx >= opts.length) break;
            int ry = ddDrawY + 5 + i * rowH;
            boolean sel = (idx == active);
            boolean hov = isIn(mouseX, mouseY, ddDrawX + 4, ry, ddW - 8, rowH - 2);
            if (hov && openDropdown.liveThemeHoverPreview) {
                hoveredThemeOption = idx;
            }
            int rowBg = pModalSurface;
            if (sel) {
                rowBg = lerpArgb(pModalSurface, pAccent, 0.42f);
                drawRoundedRect(ctx, ddDrawX + 4, ry, ddW - 8, rowH - 2, withAlpha(rowBg, (int) (245 * alphaMul)), 5);
            } else if (hov) {
                rowBg = lerpArgb(pModalSurface, pAccent, 0.22f);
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
        if (openDropdown.liveThemeHoverPreview) {
            previewThemeIdx = hoveredThemeOption;
        }
    }

    private void renderContextMenu(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float alphaMul) {
        String lbl = "Restore default";
        ctxW = Math.max(96, uiWidth(lbl, true) + 22);
        ctxH = 24;
        ctxX = Math.max(8, Math.min(this.width - ctxW - 8, ctxX));
        ctxY = Math.max(8, Math.min(this.height - ctxH - 8, ctxY));

        boolean hov = isIn(mouseX, mouseY, ctxX, ctxY, ctxW, ctxH);
        int bg = hov ? lerpArgb(pModalSurface, pAccent, 0.32f) : pModalSurface;
        drawRoundedRect(ctx, ctxX - 1, ctxY - 1, ctxW + 2, ctxH + 2, withAlpha(0xFF000000, (int) (175 * alphaMul)), 7);
        drawRoundedRect(ctx, ctxX, ctxY, ctxW, ctxH, withAlpha(bg, (int) (250 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, ctxX, ctxY, ctxW, ctxH, withAlpha(hov ? pAccentHot : pAccent, (int) (220 * alphaMul)), 6);
        int ink = contrastInk(bg);
        drawUiText(ctx, lbl, ctxX + (ctxW - uiWidth(lbl, true)) / 2, ctxY + 7,
                withAlpha(ink, (int) (255 * alphaMul)), true, isLightColor(ink));
    }

    private void renderFloatingTooltip(GuiGraphicsExtractor ctx, int mouseX, int mouseY,
                                       String tip, String sample, float alphaMul) {
        int maxTipW = Math.min(280, Math.max(150, this.width - 32));
        List<String> lines = wrapLines(tip, maxTipW, 3);
        List<String> sampleLines = (sample != null && !sample.isEmpty())
                ? wrapLines("Chat Sample: " + sample, maxTipW, 2)
                : Collections.emptyList();

        int textW = 0;
        for (String line : lines) textW = Math.max(textW, uiWidth(line, false));
        for (String sLine : sampleLines) textW = Math.max(textW, uiWidth(sLine, false) + 8);

        int tw = textW + 16;
        int th = 10 + lines.size() * 11 + (sampleLines.isEmpty() ? 0 : (8 + sampleLines.size() * 11));
        int tx = mouseX + 12;
        if (tx + tw > this.width - 8) tx = Math.max(8, mouseX - tw - 10);
        tx = Math.max(8, Math.min(this.width - tw - 8, tx));
        int ty = mouseY + 12;
        if (ty + th > this.height - 8) ty = Math.max(8, mouseY - th - 8);

        drawRoundedRect(ctx, tx - 1, ty - 1, tw + 2, th + 2, withAlpha(0xFF000000, (int) (170 * alphaMul)), 7);
        drawRoundedRect(ctx, tx, ty, tw, th, withAlpha(pModalSurface, (int) (250 * alphaMul)), 6);
        drawRoundedHollowRect(ctx, tx, ty, tw, th, withAlpha(pAccent, (int) (220 * alphaMul)), 6);

        int cy = ty + 6;
        for (String line : lines) {
            drawUiText(ctx, line, tx + 8, cy, withAlpha(pText, (int) (255 * alphaMul)), false, true);
            cy += 11;
        }
        if (!sampleLines.isEmpty()) {
            drawRoundedRect(ctx, tx + 6, cy + 2, tw - 12, sampleLines.size() * 11 + 4,
                    withAlpha(pSurface, (int) (235 * alphaMul)), 4);
            cy += 4;
            for (String sLine : sampleLines) {
                drawUiText(ctx, sLine, tx + 10, cy, withAlpha(pAccentHot, (int) (255 * alphaMul)), false, true);
                cy += 11;
            }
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

        // 0. Ctrl+K Command Palette capture
        if (paletteOpen) {
            int mw = Math.min(390, this.width - 40);
            int maxRows = 7;
            int rowH = 28;
            int visibleRows = Math.min(maxRows, Math.max(1, paletteResults.size()));
            int mh = 44 + visibleRows * rowH + 22;
            int px = (this.width - mw) / 2;
            int py = Math.max(18, (this.height - mh) / 2 - 10);

            if (!isIn(mx, my, px, py, mw, mh)) {
                closeCommandPalette();
                return true;
            }
            if (isIn(mx, my, px + mw - 38, py + 10, 26, 16)) {
                closeCommandPalette();
                return true;
            }
            if (isIn(mx, my, px + 8, py + 6, mw - 50, 26)) {
                setFocusedBox(paletteBox);
                return true;
            }
            int listY = py + 39;
            for (int i = 0; i < visibleRows; i++) {
                int idx = paletteScroll + i;
                if (idx >= paletteResults.size()) break;
                int ry = listY + i * rowH;
                if (isIn(mx, my, px + 6, ry, mw - 12, rowH - 2)) {
                    PaletteEntry e = paletteResults.get(idx);
                    String pillTxt = e.toggleGet != null ? (e.toggleGet.get() ? "ON" : "OFF") : "JUMP";
                    int pillW = Math.max(36, uiWidth(pillTxt, true) + 12);
                    int pillX = px + mw - pillW - 14;
                    boolean clickedTogglePill = e.toggleGet != null && isIn(mx, my, pillX - 2, ry + 3, pillW + 4, 20);
                    executePaletteSelection(e, clickedTogglePill);
                    return true;
                }
            }
            return true;
        }

        // 0b. First-Open Tour Coachmark buttons
        if (tourStep >= 0 && openDropdown == null && btn == 0) {
            int tw = 248, th = 76;
            int tx = winX + winW - tw - 14;
            int ty = winY + winH - th - 26;
            int btnY = ty + th - 22;
            if (isIn(mx, my, tx + tw - 106, btnY, 46, 16)) {
                tourStep = -1;
                markTourSeen();
                playUiClick(0.95f);
                return true;
            }
            if (isIn(mx, my, tx + tw - 54, btnY, 46, 16)) {
                if (tourStep >= 2) {
                    tourStep = -1;
                    markTourSeen();
                } else {
                    tourStep++;
                }
                playUiClick(1.22f);
                return true;
            }
        }

        // 1. Right-click context menu capture
        if (contextMenuCard != null) {
            if (btn == 0 && isIn(mx, my, ctxX, ctxY, ctxW, ctxH)) {
                if (contextMenuCard.resetAction != null) {
                    contextMenuCard.resetAction.run();
                    playUiClick(1.1f);
                    showToast("Restored default: " + contextMenuCard.title);
                }
            }
            contextMenuCard = null;
            return true;
        }

        // 2. Floating dropdown capture
        if (openDropdown != null) {
            if (btn == 0 && isIn(mx, my, ddDrawX, ddDrawY, ddW, ddH)) {
                int rowH = 22;
                int visibleRows = Math.min(6, openDropdown.options.length);
                int rel = (my - (ddDrawY + 5)) / rowH;
                if (rel >= 0 && rel < visibleRows) {
                    int idx = ddScroll + rel;
                    if (idx >= 0 && idx < openDropdown.options.length) {
                        openDropdown.setter.accept(idx);
                        playUiClick(1.18f);
                    }
                }
            }
            previewThemeIdx = -1;
            openDropdown = null;
            return true;
        }

        // 3. Header controls (Ctrl+K, Gear, Close, Search)
        int closeX = winX + winW - 33;
        int gearX = closeX - 26;
        int cmdKX = gearX - 58;
        int by = winY + 12;
        if (btn == 0 && isIn(mx, my, closeX, by, 22, 22)) {
            playUiClick(0.9f);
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
            triggerStagger();
            playUiClick(1.15f);
            return true;
        }
        if (btn == 0 && isIn(mx, my, cmdKX, by, 54, 22)) {
            openCommandPalette();
            return true;
        }

        if (!hubMode && btn == 0) {
            int rx = winX + sidebarW + 1;
            int sw = Math.min(200, Math.max(115, (cmdKX - rx) / 2));
            int sx = cmdKX - sw - 8;
            int sy = winY + (headerH - 22) / 2;
            if (sx > rx + 85 && isIn(mx, my, sx, sy, sw, 22)) {
                setFocusedBox(searchBox);
                searchBox.cursorToEnd();
                return true;
            }
        }

        // 4. Sidebar Collapse Toggle + Categories + Bottom Button
        boolean collapsed = sidebarW < 92;
        if (btn == 0) {
            if (!collapsed && isIn(mx, my, winX + sidebarW - 24, winY + 14, 18, 18)) {
                sidebarCollapsedPref = true;
                playUiClick(1.1f);
                return true;
            }
            if (collapsed && isIn(mx, my, winX + (sidebarW - 28) / 2, winY + 9, 28, 28)) {
                sidebarCollapsedPref = false;
                playUiClick(1.2f);
                return true;
            }

            String[] cats = hubMode ? HUB_CATEGORIES : MAIN_CATEGORIES;
            int px = winX + (collapsed ? 7 : 8);
            int pw = sidebarW - (collapsed ? 14 : 16);
            int catStartY = winY + headerH + 10;
            int catRowH = 26;
            for (int i = 0; i < cats.length; i++) {
                int ry = catStartY + i * (catRowH + 3);
                if (isIn(mx, my, px, ry, pw, catRowH - 2)) {
                    commitFocusedBox();
                    saveCurrentTabScroll();
                    if (hubMode) {
                        selectedHubCat = i;
                    } else {
                        selectedMainCat = i;
                        searchBox.text = "";
                        searchBox.cursor = 0;
                    }
                    restoreCurrentTabScroll();
                    triggerStagger();
                    playUiClick(1.16f);
                    return true;
                }
            }

            int btnY = winY + winH - 52;
            if (isIn(mx, my, px, btnY, pw, 24)) {
                commitFocusedBox();
                if (hubMode) {
                    long now = System.currentTimeMillis();
                    if (resetConfirmUntilMs > now) {
                        resetConfirmUntilMs = 0L;
                        LiveModClient.cardGuiTheme = 0;
                        LiveModClient.cardGuiOpacity = 0.88f;
                        LiveModClient.guiScale = 1.0f;
                        LiveModClient.cardAnimSpeed = 0.70f;
                        LiveModClient.cardOutlineShadow = true;
                        LiveModClient.cardGuiFont = 4;
                        LiveModClient.cardGuiBold = true;
                        sidebarCollapsedPref = false;
                        syncPalette();
                        computeLayout();
                        markConfigDirty();
                        showToast("Reset GUI Visual Settings to defaults");
                    } else {
                        resetConfirmUntilMs = now + 3000L;
                    }
                } else {
                    cosmeticsDirty = false;
                    CosmeticManager.saveAndSyncSelf();
                    showToast("Syncing Cosmetics to LiveVA Cloud...");
                }
                playUiClick(1.22f);
                return true;
            }
        }

        // 5. Horizontal Sub-Tab Filter Chips
        if (btn == 0 && !hubMode && searchBox.text.trim().isEmpty()) {
            String[] subs = CATEGORY_SUBTABS[selectedMainCat];
            int chipY = winY + headerH + 6;
            int cx = contentX;
            for (int i = 0; i < subs.length; i++) {
                int cw = uiWidth(subs[i], i == selectedSubTab[selectedMainCat]) + 20;
                if (cx + cw > winX + winW - 14) break;
                if (isIn(mx, my, cx, chipY, cw, 20)) {
                    selectedSubTab[selectedMainCat] = i;
                    scroll = 0f;
                    targetScroll = 0f;
                    saveCurrentTabScroll();
                    triggerStagger();
                    playUiClick(1.22f);
                    return true;
                }
                cx += cw + 6;
            }
        }

        // 6. Sticky Right-Side 3D Cosmetics Dock
        if (btn == 0 && handleStickyDockClick(mx, my)) {
            return true;
        }

        // 7. Scrollbar drag
        if (btn == 0 && maxScroll > 1f) {
            int sbX = showStickyCosmeticsDock ? (contentX + listPaneW + 1) : (winX + winW - 12);
            if (isIn(mx, my, sbX, contentY, 10, contentH)) {
                draggingScrollbar = true;
                int sbH = contentH - 4;
                int thumbH = Math.max(24, Math.round(sbH * (contentH / (contentH + maxScroll))));
                int thumbY = contentY + 2 + Math.round((sbH - thumbH) * (scroll / maxScroll));
                scrollbarGrabOffset = (my >= thumbY && my <= thumbY + thumbH) ? (my - thumbY) : (thumbH / 2);
                updateScrollbarFromMouse(my);
                return true;
            }
        }

        // 8. Bento Grid & Full-Width Cards (Left + Right click)
        if (isIn(mx, my, contentX, contentY, listPaneW, contentH)) {
            List<LayoutRow> rows = buildBentoRows(getFilteredItems(), listPaneW);
            int halfW = (listPaneW - 8) / 2;
            int curY = contentY - Math.round(scroll);
            for (LayoutRow row : rows) {
                int rh = row.height;
                if (my >= curY && my < curY + rh) {
                    if (row.right != null) {
                        int rx = contentX + halfW + 8;
                        CardItem hitItem = (mx >= rx) ? row.right : (mx < contentX + halfW ? row.left : null);
                        int hitX = (mx >= rx) ? rx : contentX;
                        if (hitItem != null) {
                            if (btn == 1 && hitItem.resetAction != null) {
                                contextMenuCard = hitItem;
                                ctxX = mx + 4; ctxY = my + 4;
                                return true;
                            } else if (btn == 0 && hitItem.mouseClickedBento(hitX, curY, halfW, rh, mx, my)) {
                                hitItem.markBadgeSeen();
                                return true;
                            }
                        }
                    } else {
                        if (btn == 1) {
                            CardItem target = row.left.findRightClickTarget(contentX, curY, listPaneW, mx, my);
                            if (target != null && target.resetAction != null) {
                                contextMenuCard = target;
                                ctxX = mx + 4; ctxY = my + 4;
                                return true;
                            }
                        } else if (row.left.mouseClicked(contentX, curY, listPaneW, mx, my, btn, 0)) {
                            row.left.markBadgeSeen();
                            return true;
                        }
                    }
                }
                curY += rh + 7;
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
        if (paletteOpen) {
            int maxSc = Math.max(0, paletteResults.size() - 7);
            paletteScroll = Math.max(0, Math.min(maxSc, paletteScroll - (verticalAmount > 0 ? 1 : -1)));
            return true;
        }
        if (openDropdown != null) {
            int maxDdScroll = Math.max(0, openDropdown.options.length - 6);
            ddScroll = Math.max(0, Math.min(maxDdScroll, ddScroll - (verticalAmount > 0 ? 1 : -1)));
            return true;
        }
        if (maxScroll > 0f && isIn((int) mouseX, (int) mouseY, contentX - 8, contentY, listPaneW + 20, contentH)) {
            targetScroll = clamp(targetScroll - (float) verticalAmount * 30f, 0f, maxScroll);
            saveCurrentTabScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void updateScrollbarFromMouse(int my) {
        int sbY = contentY + 2;
        int sbH = contentH - 4;
        int thumbH = Math.max(24, Math.round(sbH * (contentH / (contentH + maxScroll))));
        float pct = clamp((my - sbY - scrollbarGrabOffset) / (float) Math.max(1, sbH - thumbH), 0f, 1f);
        targetScroll = pct * maxScroll;
        scroll = targetScroll;
        saveCurrentTabScroll();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        boolean ctrl = event.hasControlDown();

        if (ctrl && key == InputConstants.KEY_K) {
            if (paletteOpen) closeCommandPalette();
            else openCommandPalette();
            return true;
        }

        if (paletteOpen) {
            if (key == InputConstants.KEY_ESCAPE) {
                closeCommandPalette();
                return true;
            }
            if (key == InputConstants.KEY_UP) {
                if (!paletteResults.isEmpty()) {
                    paletteSel = (paletteSel - 1 + paletteResults.size()) % paletteResults.size();
                }
                return true;
            }
            if (key == InputConstants.KEY_DOWN) {
                if (!paletteResults.isEmpty()) {
                    paletteSel = (paletteSel + 1) % paletteResults.size();
                }
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                if (paletteSel >= 0 && paletteSel < paletteResults.size()) {
                    executePaletteSelection(paletteResults.get(paletteSel), event.hasShiftDown());
                }
                return true;
            }
            if (paletteBox.handleKey(key, ctrl, this.minecraft)) {
                paletteSel = 0;
                paletteScroll = 0;
                rebuildPaletteResults();
                return true;
            }
            return true;
        }

        if (key == InputConstants.KEY_ESCAPE) {
            if (contextMenuCard != null) { contextMenuCard = null; return true; }
            if (openDropdown != null) { previewThemeIdx = -1; openDropdown = null; return true; }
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
            openCommandPalette();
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
            if (focusedBox == paletteBox) {
                paletteSel = 0;
                paletteScroll = 0;
                rebuildPaletteResults();
            } else if (focusedBox == searchBox) {
                scroll = 0f;
                targetScroll = 0f;
            }
            return true;
        }
        return super.charTyped(event);
    }

    public boolean capturesInput() {
        return focusedBox != null || paletteOpen;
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

    // ===================== CARD & BENTO WIDGET HIERARCHY =====================

    private abstract class CardItem {
        final String category, subTab, title, desc;
        float hoverAnim = 0f;
        Runnable resetAction = null;
        boolean isBentoHalf = false;
        String newBadgeKey = null;
        String sampleChatOutput = null;

        CardItem(String category, String subTab, String title, String desc) {
            this.category = category;
            this.subTab = subTab;
            this.title = title;
            this.desc = desc;
        }

        CardItem withReset(Runnable action) { this.resetAction = action; return this; }
        CardItem bentoHalf() { this.isBentoHalf = true; return this; }
        CardItem withNewBadge(String key) { this.newBadgeKey = key; return this; }
        CardItem withSample(String sample) { this.sampleChatOutput = sample; return this; }

        boolean showNewBadge() {
            return newBadgeKey != null && !SEEN_NEW_BADGES.contains(newBadgeKey);
        }

        void markBadgeSeen() {
            if (newBadgeKey != null) SEEN_NEW_BADGES.add(newBadgeKey);
        }

        CardItem findRightClickTarget(int x, int y, int w, int mx, int my) {
            return (resetAction != null && isIn(mx, my, x, y, w, getHeight(w))) ? this : null;
        }

        boolean matches(String q) {
            return title.toLowerCase(Locale.ROOT).contains(q)
                    || desc.toLowerCase(Locale.ROOT).contains(q)
                    || subTab.toLowerCase(Locale.ROOT).contains(q);
        }

        int getTotalHeight(int w) { return getHeight(w); }
        abstract int getHeight(int w);
        int getBentoHeight(int halfW) { return 58; }

        int textAreaWidth(int w, int rightControlW, int depth) {
            int leftPad = depth > 0 ? 15 : 14;
            return Math.max(80, w - leftPad - rightControlW - 22);
        }

        int dynamicHeightForText(int textW) {
            if (desc.isEmpty()) return 38;
            List<String> lines = wrapLines(desc, textW, 2);
            return lines.size() >= 2 ? 54 : 43;
        }

        void updateAnim(float dt, boolean hovered) {
            float tgt = hovered ? 1f : 0f;
            hoverAnim += (tgt - hoverAnim) * Math.min(1f, dt * 14f);
            if (hovered && sampleChatOutput != null) {
                hoverTooltip = desc;
                hoverSample = sampleChatOutput;
            }
        }

        abstract void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth);

        void renderBento(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int mouseX, int mouseY, float alphaMul, long now) {
            render(ctx, x, y, w, mouseX, mouseY, alphaMul, now, 0);
        }

        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) { return false; }

        boolean mouseClickedBento(int x, int y, int w, int h, int mx, int my) {
            return mouseClicked(x, y, w, mx, my, 0, 0);
        }

        void drawCardShell(GuiGraphicsExtractor ctx, int x, int y, int w, int h, float alphaMul, boolean accentBar) {
            int bg = lerpArgb(withAlpha(pSurface, (int) (202 * alphaMul)),
                    withAlpha(pBtnSurface, (int) (235 * alphaMul)), hoverAnim);
            int edge = lerpArgb(withAlpha(pBorder, (int) (110 * alphaMul)),
                    withAlpha(pAccent, (int) (205 * alphaMul)), hoverAnim);
            drawRoundedRect(ctx, x, y, w, h, bg, 7);
            drawRoundedHollowRect(ctx, x, y, w, h, edge, 7);
            if (accentBar || hoverAnim > 0.15f) {
                int barAlpha = accentBar ? (int) (245 * alphaMul) : (int) (hoverAnim * 215 * alphaMul);
                drawRoundedRect(ctx, x + 2, y + 7, 3, h - 14, withAlpha(pAccentHot, barAlpha), 2);
            }
        }

        void drawNewPillIfNeeded(GuiGraphicsExtractor ctx, int x, int y, float alphaMul, long now) {
            if (!showNewBadge()) return;
            float pulse = 0.72f + 0.28f * (float) Math.sin(now * 0.007);
            int bg = withAlpha(pAccentGlow, (int) (235 * pulse * alphaMul));
            int pw = uiWidth("NEW", true) + 8;
            drawRoundedRect(ctx, x, y, pw, 11, bg, 3);
            int ink = contrastInk(pAccentGlow);
            drawUiText(ctx, "NEW", x + 4, y + 2, withAlpha(ink, (int) (255 * alphaMul)), true, false);
        }

        void drawTitleAndDesc(GuiGraphicsExtractor ctx, int x, int y, int maxW, float alphaMul, int leftPad, long now) {
            String q = searchBox.text.trim();
            int badgeW = showNewBadge() ? (uiWidth("NEW", true) + 14) : 0;
            String safeTitle = ellipsize(title, Math.max(40, maxW - badgeW), true);
            if (!q.isEmpty()) {
                drawHighlightedText(ctx, safeTitle, q, x + leftPad, y + 8,
                        withAlpha(pText, (int) (255 * alphaMul)),
                        withAlpha(pAccentHot, (int) (255 * alphaMul)), true, true);
            } else {
                drawUiText(ctx, safeTitle, x + leftPad, y + 8, withAlpha(pText, (int) (255 * alphaMul)), true, true);
            }
            if (showNewBadge()) {
                drawNewPillIfNeeded(ctx, x + leftPad + uiWidth(safeTitle, true) + 6, y + 7, alphaMul, now);
            }
            if (!desc.isEmpty()) {
                List<String> lines = wrapLines(desc, maxW, 2);
                int dy = y + 22;
                for (String ln : lines) {
                    drawUiText(ctx, ln, x + leftPad, dy, withAlpha(pMuted, (int) (230 * alphaMul)), false, true);
                    dy += 11;
                }
            }
        }
    }

    private class SectionPill extends CardItem {
        SectionPill(String cat, String subTab, String title) { super(cat, subTab, title, ""); }
        @Override int getHeight(int w) { return 20; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            String lbl = title.toUpperCase(Locale.ROOT);
            int midY = y + 10;
            drawSmoothCircle(ctx, x + 4, midY - 2, 5, withAlpha(pAccentHot, (int) (235 * alphaMul)));
            String safe = ellipsize(lbl, w - 30, true);
            int sw = uiWidth(safe, true);
            drawUiText(ctx, safe, x + 14, y + 6, withAlpha(pAccentHot, (int) (235 * alphaMul)), true, true);
            int lineX = x + 22 + sw;
            if (lineX < x + w - 8) {
                ctx.fill(lineX, midY, x + w - 4, midY + 1, withAlpha(pBorder, (int) (115 * alphaMul)));
            }
        }
    }

    /** 1-Click Config Preset Profiles Hero Card (3 Bento Preset Tiles). */
    private class PresetProfilesCard extends CardItem {
        private static final String[] NAMES = { "Dungeon Grinder", "Chill SkyBlock", "Minimal Clean" };
        private static final String[] SUBS = {
                "!cata, !pb, PF Card, !dt & Local Chests",
                "!nw, !price, Auto-Party & Price Watch",
                "Zero chat spam, clean local HUDs only"
        };
        private static final int[] ACCS = { 0xFFF59E0B, 0xFF22D3EE, 0xFF34D399 };

        PresetProfilesCard(String cat, String subTab) {
            super(cat, subTab, "1-Click Preset Profiles", "Apply a curated SkyBlock configuration in one click");
        }

        @Override int getHeight(int w) { return 66; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int gap = 8;
            int tileW = (w - gap * 2) / 3;
            int h = getHeight(w);
            boolean allowHov = !paletteOpen && openDropdown == null && contextMenuCard == null;

            for (int i = 0; i < 3; i++) {
                int tx = x + i * (tileW + gap);
                int tw = (i == 2) ? (w - 2 * (tileW + gap)) : tileW;
                boolean act = (activePresetIndex == i);
                boolean hov = allowHov && isIn(mouseX, mouseY, tx, y, tw, h);
                int acc = ACCS[i];

                int bg = act ? lerpArgb(pSurface, acc, 0.28f)
                        : (hov ? lerpArgb(pSurface, acc, 0.16f) : pSurface);
                drawVerticalGradientRounded(ctx, tx, y, tw, h,
                        withAlpha(bg, (int) (235 * alphaMul)),
                        withAlpha(pModalSurface, (int) (240 * alphaMul)), 8);
                drawRoundedHollowRect(ctx, tx, y, tw, h,
                        withAlpha(act || hov ? acc : pBorder, (int) ((act ? 235 : 165) * alphaMul)), 8);

                // Top accent pill + active check
                drawSmoothCircle(ctx, tx + 9, y + 9, 6, withAlpha(acc, (int) (245 * alphaMul)));
                String hdr = ellipsize(NAMES[i], tw - 24, true);
                drawUiText(ctx, hdr, tx + 19, y + 8, withAlpha(pText, (int) (255 * alphaMul)), true, true);

                List<String> lines = wrapLines(SUBS[i], tw - 18, 2);
                for (int l = 0; l < lines.size(); l++) {
                    drawUiText(ctx, lines.get(l), tx + 9, y + 23 + l * 11,
                            withAlpha(pMuted, (int) (225 * alphaMul)), false, true);
                }

                String pill = act ? "\u2713 ACTIVE" : "APPLY";
                int pw = uiWidth(pill, true) + 12;
                drawRoundedRect(ctx, tx + tw - pw - 8, y + h - 18, pw, 13,
                        withAlpha(act ? acc : pBtnSurface, (int) (230 * alphaMul)), 4);
                int ink = act ? contrastInk(acc) : pAccentHot;
                drawUiText(ctx, pill, tx + tw - pw - 2, y + h - 15,
                        withAlpha(ink, (int) (255 * alphaMul)), true, false);
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int gap = 8;
            int tileW = (w - gap * 2) / 3;
            int h = getHeight(w);
            for (int i = 0; i < 3; i++) {
                int tx = x + i * (tileW + gap);
                int tw = (i == 2) ? (w - 2 * (tileW + gap)) : tileW;
                if (isIn(mx, my, tx, y, tw, h)) {
                    applyPresetProfile(i);
                    return true;
                }
            }
            return false;
        }
    }

    /** 8-Theme Live Hover Preview Swatch Strip in GUI & Visual Hub. */
    private class ThemeSwatchCard extends CardItem {
        ThemeSwatchCard(String cat) {
            super(cat, "All", "Instant Live Theme Preview", "Hover any swatch to preview the entire GUI live • Click to lock in");
        }

        @Override int getHeight(int w) { return 60; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, true);
            drawUiText(ctx, "LIVE THEME PALETTES (HOVER TO PREVIEW)", x + 14, y + 8,
                    withAlpha(pText, (int) (250 * alphaMul)), true, true);

            int n = CARD_THEMES.length;
            int gap = 6;
            int avail = w - 28;
            int swW = (avail - gap * (n - 1)) / n;
            int sy = y + 25;
            int sh = 26;
            boolean allowHov = !paletteOpen && openDropdown == null && contextMenuCard == null;

            for (int i = 0; i < n; i++) {
                int sx = x + 14 + i * (swW + gap);
                int acc = CARD_PALETTES[i][0];
                int bgDark = CARD_PALETTES[i][6];
                boolean sel = (LiveModClient.cardGuiTheme == i);
                boolean hov = allowHov && isIn(mouseX, mouseY, sx, sy, swW, sh);
                if (hov) {
                    previewThemeIdx = i;
                    hoverTooltip = CARD_THEMES[i] + (sel ? " (Active)" : " — Click to apply");
                }
                drawHGradientRounded(ctx, sx, sy, swW, sh,
                        withAlpha(bgDark, (int) (245 * alphaMul)),
                        withAlpha(acc, (int) (245 * alphaMul)), 6);
                drawRoundedHollowRect(ctx, sx, sy, swW, sh,
                        withAlpha(sel || hov ? 0xFFFFFFFF : pBorder, (int) ((sel || hov ? 245 : 165) * alphaMul)), 6);
                if (sel) {
                    drawUiText(ctx, "\u2713", sx + (swW - uiWidth("\u2713", true)) / 2, sy + 9,
                            withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)), true, true);
                }
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int n = CARD_THEMES.length;
            int gap = 6;
            int swW = (w - 28 - gap * (n - 1)) / n;
            int sy = y + 25;
            for (int i = 0; i < n; i++) {
                int sx = x + 14 + i * (swW + gap);
                if (isIn(mx, my, sx, sy, swW, 26)) {
                    LiveModClient.cardGuiTheme = i;
                    previewThemeIdx = -1;
                    syncPalette();
                    markConfigDirty();
                    playUiClick(1.22f);
                    showToast("Applied Theme: " + CARD_THEMES[i]);
                    return true;
                }
            }
            return false;
        }
    }

    /** Interactive Visual Friend Whitelist Manager Card (Add / View Chips / Remove with 1 click). */
    private class WhitelistManagerCard extends CardItem {
        final TextBoxState inputBox;

        WhitelistManagerCard(String cat, String subTab) {
            super(cat, subTab, "Friend Whitelist Studio", "Trusted friends for Auto-Accept Party & !warp / !pt / !m7 party commands");
            this.inputBox = new TextBoxState("Enter friend IGN...", 24, true,
                    () -> whitelistAddInput, v -> whitelistAddInput = v);
        }

        private List<String> sortedFriends() {
            List<String> list = new ArrayList<>(LiveModClient.whitelist);
            Collections.sort(list);
            return list;
        }

        @Override
        int getHeight(int w) {
            List<String> list = sortedFriends();
            if (list.isEmpty()) return 86;
            int rows = 1;
            int cx = 14;
            for (String f : list) {
                int cw = uiWidth(f, true) + 26;
                if (cx + cw > w - 14) { rows++; cx = 14; }
                cx += cw + 6;
            }
            return 68 + rows * 22;
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            boolean focused = (focusedBox == inputBox);
            if (!focused) inputBox.syncFromGetterIfIdle();
            drawCardShell(ctx, x, y, w, h, alphaMul, focused);

            drawUiText(ctx, "TRUSTED FRIENDS (" + LiveModClient.whitelist.size() + ")", x + 14, y + 8,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);
            drawUiText(ctx, ellipsize(desc, w - 28, false), x + 14, y + 20,
                    withAlpha(pMuted, (int) (225 * alphaMul)), false, true);

            int addW = 64;
            int bx = x + 14;
            int by = y + 34;
            int bw = w - 28 - addW - 8;
            drawRoundedRect(ctx, bx, by, bw, 20, withAlpha(pModalSurface, (int) (242 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, bx, by, bw, 20,
                    withAlpha(focused ? pAccentHot : pBorder, (int) ((focused ? 240 : 165) * alphaMul)), 5);
            inputBox.renderTextOnly(ctx, bx + 8, by + 6, bw - 16, focused, pText, pDisabled, pAccentHot, now);

            int ax = bx + bw + 8;
            boolean hovAdd = !paletteOpen && isIn(mouseX, mouseY, ax, by, addW, 20);
            int addBg = hovAdd ? pAccentHot : pAccent;
            drawRoundedRect(ctx, ax, by, addW, 20, withAlpha(addBg, (int) (242 * alphaMul)), 5);
            int addInk = contrastInk(addBg);
            drawUiText(ctx, "+ ADD", ax + (addW - uiWidth("+ ADD", true)) / 2, by + 6,
                    withAlpha(addInk, (int) (255 * alphaMul)), true, isLightColor(addInk));

            List<String> list = sortedFriends();
            if (list.isEmpty()) {
                drawUiText(ctx, "No whitelisted friends yet. Add an IGN above!", x + 14, y + 63,
                        withAlpha(pDisabled, (int) (225 * alphaMul)), false, false);
                return;
            }
            int cx = x + 14;
            int cy = y + 61;
            for (String f : list) {
                int cw = uiWidth(f, true) + 26;
                if (cx + cw > x + w - 14) {
                    cx = x + 14;
                    cy += 22;
                }
                boolean hovChip = !paletteOpen && isIn(mouseX, mouseY, cx, cy, cw, 18);
                drawRoundedRect(ctx, cx, cy, cw, 18,
                        withAlpha(hovChip ? lerpArgb(pModalSurface, 0xFFEF4444, 0.25f) : pModalSurface, (int) (235 * alphaMul)), 5);
                drawRoundedHollowRect(ctx, cx, cy, cw, 18,
                        withAlpha(hovChip ? 0xFFF87171 : pBorder, (int) (185 * alphaMul)), 5);
                drawUiText(ctx, f, cx + 7, cy + 5, withAlpha(pText, (int) (250 * alphaMul)), true, true);
                drawVectorCrossIcon(ctx, cx + cw - 15, cy + 3, 12, 12, 6,
                        withAlpha(hovChip ? 0xFFFF8A9B : pMuted, (int) (250 * alphaMul)));
                cx += cw + 6;
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int addW = 64;
            int bx = x + 14;
            int by = y + 34;
            int bw = w - 28 - addW - 8;
            if (isIn(mx, my, bx, by, bw, 20)) {
                setFocusedBox(inputBox);
                inputBox.cursorToEnd();
                return true;
            }
            if (isIn(mx, my, bx + bw + 8, by, addW, 20)) {
                commitFocusedBox();
                String ign = whitelistAddInput != null ? whitelistAddInput.trim().toLowerCase(Locale.ROOT) : "";
                if (ign.isEmpty()) {
                    showToast("Enter a player IGN first!");
                } else {
                    LiveModClient.whitelist.add(ign);
                    LiveModClient.saveWhitelist();
                    whitelistAddInput = "";
                    inputBox.syncFromGetterIfIdle();
                    showToast("Added " + ign + " to Friend Whitelist!");
                    playUiClick(1.25f);
                }
                return true;
            }
            List<String> list = sortedFriends();
            int cx = x + 14;
            int cy = y + 61;
            for (String f : list) {
                int cw = uiWidth(f, true) + 26;
                if (cx + cw > x + w - 14) { cx = x + 14; cy += 22; }
                if (isIn(mx, my, cx, cy, cw, 18)) {
                    LiveModClient.whitelist.remove(f);
                    LiveModClient.saveWhitelist();
                    showToast("Removed " + f + " from Whitelist");
                    playUiClick(0.92f);
                    return true;
                }
                cx += cw + 6;
            }
            return false;
        }
    }

    /** Interactive Visual Price Watchdog Builder & Active Watch Rules Card. */
    private class PriceWatchStudioCard extends CardItem {
        final TextBoxState itemBox;
        final TextBoxState priceBox;

        PriceWatchStudioCard(String cat, String subTab) {
            super(cat, subTab, "Price Watchdog Studio", "Add Bazaar or Lowest BIN alerts (e.g. Hyperion <= 750m)");
            this.itemBox = new TextBoxState("Item (e.g. Recombobulator)", 36, true,
                    () -> watchItemInput, v -> watchItemInput = v);
            this.priceBox = new TextBoxState("Target (250m)", 16, true,
                    () -> watchPriceInput, v -> watchPriceInput = v);
        }

        @Override
        int getHeight(int w) {
            int n = PriceWatchManager.getCount();
            return 68 + (n == 0 ? 22 : n * 24 + 6);
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            boolean foc = (focusedBox == itemBox || focusedBox == priceBox);
            if (focusedBox != itemBox) itemBox.syncFromGetterIfIdle();
            if (focusedBox != priceBox) priceBox.syncFromGetterIfIdle();
            drawCardShell(ctx, x, y, w, h, alphaMul, foc);

            drawUiText(ctx, "WATCH BUILDER  \u2022  ACTIVE ALERTS (" + PriceWatchManager.getCount() + ")",
                    x + 14, y + 8, withAlpha(pText, (int) (255 * alphaMul)), true, true);

            // Row: [Item Name...] [<= / >=] [Target...] [+ WATCH]
            int by = y + 24;
            int addW = 58;
            int dirW = 30;
            int prW = Math.min(78, Math.max(58, w / 5));
            int itW = Math.max(80, w - 28 - dirW - prW - addW - 18);

            int ix = x + 14;
            int dx = ix + itW + 6;
            int px = dx + dirW + 6;
            int ax = px + prW + 6;

            drawRoundedRect(ctx, ix, by, itW, 20, withAlpha(pModalSurface, (int) (242 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, ix, by, itW, 20,
                    withAlpha(focusedBox == itemBox ? pAccentHot : pBorder, (int) (195 * alphaMul)), 5);
            itemBox.renderTextOnly(ctx, ix + 7, by + 6, itW - 14, focusedBox == itemBox, pText, pDisabled, pAccentHot, now);

            String dirLbl = watchBelowInput ? "<=" : ">=";
            drawRoundedRect(ctx, dx, by, dirW, 20, withAlpha(pBtnSurface, (int) (235 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, dx, by, dirW, 20, withAlpha(pAccent, (int) (195 * alphaMul)), 5);
            drawUiText(ctx, dirLbl, dx + (dirW - uiWidth(dirLbl, true)) / 2, by + 6,
                    withAlpha(pAccentHot, (int) (255 * alphaMul)), true, false);

            drawRoundedRect(ctx, px, by, prW, 20, withAlpha(pModalSurface, (int) (242 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, px, by, prW, 20,
                    withAlpha(focusedBox == priceBox ? pAccentHot : pBorder, (int) (195 * alphaMul)), 5);
            priceBox.renderTextOnly(ctx, px + 6, by + 6, prW - 12, focusedBox == priceBox, pText, pDisabled, pAccentHot, now);

            boolean hovAdd = !paletteOpen && isIn(mouseX, mouseY, ax, by, addW, 20);
            int addBg = hovAdd ? pAccentHot : pAccent;
            drawRoundedRect(ctx, ax, by, addW, 20, withAlpha(addBg, (int) (242 * alphaMul)), 5);
            int addInk = contrastInk(addBg);
            drawUiText(ctx, "+ WATCH", ax + (addW - uiWidth("+ WATCH", true)) / 2, by + 6,
                    withAlpha(addInk, (int) (255 * alphaMul)), true, isLightColor(addInk));

            List<PriceWatchManager.WatchRule> rules = PriceWatchManager.getWatches();
            int ry = y + 52;
            if (rules.isEmpty()) {
                drawUiText(ctx, "No active price alerts. Add one above or use /va watch!",
                        x + 14, ry + 4, withAlpha(pDisabled, (int) (225 * alphaMul)), false, false);
                return;
            }
            for (PriceWatchManager.WatchRule r : rules) {
                drawRoundedRect(ctx, x + 14, ry, w - 28, 20, withAlpha(pModalSurface, (int) (230 * alphaMul)), 5);
                drawRoundedHollowRect(ctx, x + 14, ry, w - 28, 20, withAlpha(pBorder, (int) (155 * alphaMul)), 5);
                String name = (r.displayName != null && !r.displayName.isEmpty()) ? r.displayName : r.query;
                String cond = (r.alertBelow ? " <= " : " >= ") + PriceWatchManager.formatShort(r.targetPrice);
                drawUiText(ctx, ellipsize(name + cond, w - 70, true), x + 22, ry + 6,
                        withAlpha(pText, (int) (250 * alphaMul)), true, true);

                int delX = x + w - 36;
                boolean hovDel = !paletteOpen && isIn(mouseX, mouseY, delX, ry + 2, 18, 16);
                drawRoundedRect(ctx, delX, ry + 2, 18, 16,
                        withAlpha(hovDel ? 0xFFDC2626 : 0xFF7F1D1D, (int) (230 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, delX, ry + 2, 18, 16,
                        withAlpha(hovDel ? 0xFFFCA5A5 : 0xFFB91C1C, (int) (185 * alphaMul)), 4);
                drawVectorCrossIcon(ctx, delX, ry + 2, 18, 16, 6, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)));
                ry += 24;
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int by = y + 24;
            int addW = 58, dirW = 30;
            int prW = Math.min(78, Math.max(58, w / 5));
            int itW = Math.max(80, w - 28 - dirW - prW - addW - 18);
            int ix = x + 14;
            int dx = ix + itW + 6;
            int px = dx + dirW + 6;
            int ax = px + prW + 6;

            if (isIn(mx, my, ix, by, itW, 20)) { setFocusedBox(itemBox); itemBox.cursorToEnd(); return true; }
            if (isIn(mx, my, dx, by, dirW, 20)) { watchBelowInput = !watchBelowInput; playUiClick(1.18f); return true; }
            if (isIn(mx, my, px, by, prW, 20)) { setFocusedBox(priceBox); priceBox.cursorToEnd(); return true; }
            if (isIn(mx, my, ax, by, addW, 20)) {
                commitFocusedBox();
                String item = watchItemInput != null ? watchItemInput.trim() : "";
                long coins = PriceWatchManager.parseCoins(watchPriceInput);
                if (item.isEmpty()) {
                    showToast("Enter an item name first!");
                } else if (coins <= 0) {
                    showToast("Enter valid target coins (e.g. 250m or 8.5m)");
                } else {
                    PriceWatchManager.WatchRule added = PriceWatchManager.addWatch(item, item, watchBelowInput, coins);
                    if (added != null) {
                        watchItemInput = "";
                        watchPriceInput = "";
                        itemBox.syncFromGetterIfIdle();
                        priceBox.syncFromGetterIfIdle();
                        showToast("Watching " + item + (watchBelowInput ? " <= " : " >= ") + PriceWatchManager.formatShort(coins));
                        playUiClick(1.26f);
                    } else {
                        showToast("Maximum 25 price watches reached!");
                    }
                }
                return true;
            }
            List<PriceWatchManager.WatchRule> rules = PriceWatchManager.getWatches();
            int ry = y + 52;
            for (int i = 0; i < rules.size(); i++) {
                int delX = x + w - 36;
                if (isIn(mx, my, delX, ry + 2, 18, 16)) {
                    PriceWatchManager.removeByIndexOrName(String.valueOf(i + 1));
                    showToast("Removed price watch");
                    playUiClick(0.92f);
                    return true;
                }
                ry += 24;
            }
            return false;
        }
    }

    private class CommandRowCard extends CardItem {
        final Supplier<Boolean> masterGet, partyGet, guildGet, publicGet, dmGet;
        final Consumer<Boolean> masterSet, partySet, guildSet, publicSet, dmSet;

        CommandRowCard(String cat, String subTab, String title, String desc,
                Supplier<Boolean> masterGet, Consumer<Boolean> masterSet,
                Supplier<Boolean> partyGet, Consumer<Boolean> partySet,
                Supplier<Boolean> guildGet, Consumer<Boolean> guildSet,
                Supplier<Boolean> publicGet, Consumer<Boolean> publicSet,
                Supplier<Boolean> dmGet, Consumer<Boolean> dmSet) {
            super(cat, subTab, title, desc);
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
            drawRoundedRect(ctx, px, py, pw, ph, withAlpha(bg, (int) ((on ? 238 : 205) * alphaMul)), 5);
            drawRoundedHollowRect(ctx, px, py, pw, ph, withAlpha(border, (int) (185 * alphaMul)), 5);
            int ink = on ? contrastInk(onColor) : (hovered ? pText : pDisabled);
            drawUiText(ctx, lbl, px + (pw - uiWidth(lbl, true)) / 2, py + (ph - 8) / 2,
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
            int badgeW = showNewBadge() ? (uiWidth("NEW", true) + 12) : 0;
            String safeT = ellipsize(title, Math.max(36, textMaxW - badgeW), true);
            drawHighlightedText(ctx, safeT, searchBox.text.trim(), x + 13, y + 7,
                    withAlpha(masterOn ? pText : pDisabled, (int) (255 * alphaMul)),
                    withAlpha(pAccentHot, (int) (255 * alphaMul)), true, true);
            if (showNewBadge()) {
                drawNewPillIfNeeded(ctx, x + 13 + uiWidth(safeT, true) + 5, y + 6, alphaMul, now);
            }
            drawUiText(ctx, ellipsize(desc, textMaxW, false), x + 13, y + 21,
                    withAlpha(masterOn ? pMuted : pDisabled, (int) (220 * alphaMul)), false, true);

            boolean allowHov = !paletteOpen && openDropdown == null && contextMenuCard == null;
            if (masterGet != null) {
                drawPill(ctx, onX, py, onW, ph, masterOn ? "ON" : "OFF", masterOn,
                        allowHov && isIn(mouseX, mouseY, onX, py, onW, ph), pAccent, alphaMul);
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
                playUiClick(masterGet.get() ? 1.25f : 0.95f);
                return true;
            }
            if (isIn(mx, my, pX, py, pW, ph)) { partySet.accept(!partyGet.get()); playUiClick(1.18f); return true; }
            if (isIn(mx, my, gX, py, gW, ph)) { guildSet.accept(!guildGet.get()); playUiClick(1.18f); return true; }
            if (isIn(mx, my, pubX, py, pubW, ph)) { publicSet.accept(!publicGet.get()); playUiClick(1.18f); return true; }
            if (isIn(mx, my, dmX, py, dmW, ph)) { dmSet.accept(!dmGet.get()); playUiClick(1.18f); return true; }
            return false;
        }
    }

    /** ToggleCard supporting both full-width row and 2-Column Bento Mini-Tile mode + spring-overshoot knob! */
    private class ToggleCard extends CardItem {
        final Supplier<Boolean> getter;
        final Consumer<Boolean> setter;
        float switchAnim = -1f;
        float switchVel = 0f;

        ToggleCard(String cat, String subTab, String title, String desc, Supplier<Boolean> getter, Consumer<Boolean> setter) {
            super(cat, subTab, title, desc);
            this.getter = getter;
            this.setter = setter;
        }

        @Override int getHeight(int w) { return dynamicHeightForText(textAreaWidth(w, 42, 0)); }

        @Override
        int getBentoHeight(int halfW) {
            List<String> lines = wrapLines(desc, Math.max(70, halfW - 22), 2);
            return lines.size() >= 2 ? 60 : 50;
        }

        @Override
        void updateAnim(float dt, boolean hovered) {
            super.updateAnim(dt, hovered);
            float tgt = getter.get() ? 1f : 0f;
            if (switchAnim < 0f) {
                switchAnim = tgt;
                switchVel = 0f;
            } else {
                // Underdamped spring micro-overshoot for tactile switch feel
                float force = (tgt - switchAnim) * 240f;
                switchVel = (switchVel + force * dt) * (float) Math.exp(-15.5 * dt);
                switchAnim += switchVel * dt;
                if (Math.abs(tgt - switchAnim) < 0.004f && Math.abs(switchVel) < 0.02f) {
                    switchAnim = tgt;
                    switchVel = 0f;
                }
            }
        }

        private void drawSpringSwitch(GuiGraphicsExtractor ctx, int swX, int swY, int swW, int swH, float alphaMul) {
            float clamped = clamp(switchAnim, 0f, 1f);
            int trackCol = lerpArgb(withAlpha(pToggleOff, (int) (240 * alphaMul)),
                    withAlpha(pAccent, (int) (248 * alphaMul)), clamped);
            drawRoundedRect(ctx, swX, swY, swW, swH, trackCol, swH / 2);
            drawRoundedHollowRect(ctx, swX, swY, swW, swH,
                    lerpArgb(withAlpha(pBorder, (int) (160 * alphaMul)),
                            withAlpha(pAccentHot, (int) (235 * alphaMul)), clamped), swH / 2);

            int knobSize = swH - 4;
            float springPos = clamp(switchAnim, -0.10f, 1.10f);
            int knobX = swX + 2 + Math.round((swW - knobSize - 4) * springPos);
            int knobCol = clamped > 0.5f ? contrastInk(pAccent) : 0xFFF8FAFC;
            drawSmoothCircle(ctx, knobX, swY + 2, knobSize, withAlpha(knobCol, (int) (255 * alphaMul)));
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            boolean isOn = getter.get();
            drawCardShell(ctx, x, y, w, h, alphaMul, depth > 0 || isOn);
            int swW = 34, swH = 17;
            int swX = x + w - swW - 14;
            int swY = y + (h - swH) / 2;
            int leftPad = depth > 0 ? 15 : 14;
            drawTitleAndDesc(ctx, x, y, swX - x - leftPad - 12, (isOn ? 1f : 0.88f) * alphaMul, leftPad, now);
            drawSpringSwitch(ctx, swX, swY, swW, swH, alphaMul);
        }

        @Override
        void renderBento(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int mouseX, int mouseY, float alphaMul, long now) {
            boolean isOn = getter.get();
            drawCardShell(ctx, x, y, w, h, alphaMul, isOn);

            int swW = 30, swH = 15;
            int swX = x + w - swW - 10;
            int swY = y + 8;
            drawSpringSwitch(ctx, swX, swY, swW, swH, alphaMul);

            // Status dot + Title + optional NEW badge on top row
            drawSmoothCircle(ctx, x + 10, y + 11, 5,
                    withAlpha(isOn ? pAccentHot : pDisabled, (int) (235 * alphaMul)));
            int titleMax = Math.max(40, swX - (x + 19) - 6);
            int badgeW = showNewBadge() ? (uiWidth("NEW", true) + 12) : 0;
            String safeT = ellipsize(title, Math.max(30, titleMax - badgeW), true);
            drawHighlightedText(ctx, safeT, searchBox.text.trim(), x + 19, y + 9,
                    withAlpha(isOn ? pText : pMuted, (int) (255 * alphaMul)),
                    withAlpha(pAccentHot, (int) (255 * alphaMul)), true, true);
            if (showNewBadge()) {
                drawNewPillIfNeeded(ctx, x + 19 + uiWidth(safeT, true) + 4, y + 8, alphaMul, now);
            }

            List<String> lines = wrapLines(desc, Math.max(60, w - 20), 2);
            for (int i = 0; i < lines.size(); i++) {
                drawUiText(ctx, lines.get(i), x + 10, y + 27 + i * 11,
                        withAlpha(isOn ? pMuted : pDisabled, (int) (225 * alphaMul)), false, true);
            }
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button == 0 && isIn(mx, my, x, y, w, getHeight(w))) {
                boolean next = !getter.get();
                setter.accept(next);
                playUiClick(next ? 1.26f : 0.94f);
                return true;
            }
            return false;
        }

        @Override
        boolean mouseClickedBento(int x, int y, int w, int h, int mx, int my) {
            if (isIn(mx, my, x, y, w, h)) {
                boolean next = !getter.get();
                setter.accept(next);
                playUiClick(next ? 1.26f : 0.94f);
                return true;
            }
            return false;
        }
    }

    private class ButtonCard extends CardItem {
        final String btnLabel;
        final Runnable action;

        ButtonCard(String cat, String subTab, String title, String desc, String btnLabel, Runnable action) {
            super(cat, subTab, title, desc);
            this.btnLabel = btnLabel;
            this.action = action;
        }

        private int btnWidth() { return Math.max(62, uiWidth(btnLabel, true) + 22); }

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
            drawTitleAndDesc(ctx, x, y, bx - x - leftPad - 12, alphaMul, leftPad, now);

            boolean hov = !paletteOpen && openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, bx, by, bw, bh);
            int bg = hov ? lerpArgb(pBtnSurface, pAccent, 0.38f) : pBtnSurface;
            drawRoundedRect(ctx, bx, by, bw, bh, withAlpha(bg, (int) (230 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, bw, bh, withAlpha(hov ? pAccentHot : pAccent, (int) (215 * alphaMul)), 6);
            int ink = contrastInk(bg);
            drawUiText(ctx, btnLabel, bx + (bw - uiWidth(btnLabel, true)) / 2, by + 6,
                    withAlpha(ink, (int) (255 * alphaMul)), true, isLightColor(ink));
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int h = getHeight(w);
            int bw = btnWidth();
            int bh = 22;
            int bx = x + w - bw - 14;
            int by = y + (h - bh) / 2;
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

        SegmentCard(String cat, String subTab, String title, String desc, String leftLabel, String rightLabel,
                    Supplier<Boolean> isRightGetter, Consumer<Boolean> setter) {
            super(cat, subTab, title, desc);
            this.leftLabel = leftLabel;
            this.rightLabel = rightLabel;
            this.isRightGetter = isRightGetter;
            this.setter = setter;
        }

        private int segWidth() {
            return Math.max(52, Math.max(uiWidth(leftLabel, true), uiWidth(rightLabel, true)) + 14);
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
            drawTitleAndDesc(ctx, x, y, bx - x - leftPad - 12, alphaMul, leftPad, now);

            boolean right = isRightGetter.get();
            drawRoundedRect(ctx, bx, by, totalW, bh, withAlpha(pModalSurface, (int) (235 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, totalW, bh, withAlpha(pBorder, (int) (185 * alphaMul)), 6);

            int actX = right ? (bx + segW + 2) : (bx + 2);
            drawRoundedRect(ctx, actX, by + 2, segW, bh - 4, withAlpha(pAccent, (int) (240 * alphaMul)), 5);

            int actInk = contrastInk(pAccent);
            boolean actShadow = isLightColor(actInk);
            drawUiText(ctx, leftLabel, bx + 2 + (segW - uiWidth(leftLabel, !right)) / 2, by + 6,
                    withAlpha(!right ? actInk : pMuted, (int) (255 * alphaMul)), !right, !right ? actShadow : true);
            drawUiText(ctx, rightLabel, bx + segW + 2 + (segW - uiWidth(rightLabel, right)) / 2, by + 6,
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
            if (isIn(mx, my, bx, by, segW + 2, 22)) { setter.accept(false); playUiClick(1.12f); return true; }
            if (isIn(mx, my, bx + segW + 2, by, segW + 2, 22)) { setter.accept(true); playUiClick(1.24f); return true; }
            return false;
        }
    }

    private class DropdownCard extends CardItem {
        final String[] options;
        final IntSupplier getter;
        final IntConsumer setter;
        boolean liveThemeHoverPreview = false;

        DropdownCard(String cat, String subTab, String title, String desc,
                     String[] options, IntSupplier getter, IntConsumer setter) {
            super(cat, subTab, title, desc);
            this.options = options;
            this.getter = getter;
            this.setter = setter;
        }

        private int boxWidth(int w) { return Math.min(126, Math.max(88, w / 3)); }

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
            drawTitleAndDesc(ctx, x, y, bx - x - leftPad - 12, alphaMul, leftPad, now);

            boolean isOpen = (openDropdown == this);
            boolean hov = !paletteOpen && openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, bx, by, bw, bh);
            drawRoundedRect(ctx, bx, by, bw, bh, withAlpha(pModalSurface, (int) (240 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, bw, bh,
                    withAlpha((isOpen || hov) ? pAccentHot : pBorder, (int) (205 * alphaMul)), 6);

            int idx = getter.getAsInt();
            String rawLbl = (idx >= 0 && idx < options.length) ? options[idx].toUpperCase(Locale.ROOT) : "CUSTOM";
            drawUiText(ctx, ellipsize(rawLbl, bw - 22, true), bx + 9, by + 6,
                    withAlpha(idx < 0 ? pAccentHot : pText, (int) (255 * alphaMul)), true, true);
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
                playUiClick(1.15f);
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

        SliderCard(String cat, String subTab, String title, String desc, float min, float max, float step, String suffix,
                   Supplier<Float> getter, Consumer<Float> setter) {
            super(cat, subTab, title, desc);
            this.min = min; this.max = max; this.step = step; this.suffix = suffix;
            this.getter = getter; this.setter = setter;
        }

        @Override
        int getHeight(int w) {
            int ctrlW = Math.min(110, Math.max(70, w / 4)) + 54;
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
            trackW = Math.min(110, Math.max(70, w / 4));
            int valBoxX = x + w - valBoxW - 14;
            trackX = valBoxX - trackW - 10;
            int midY = y + h / 2;
            int leftPad = depth > 0 ? 15 : 14;

            drawTitleAndDesc(ctx, x, y, trackX - x - leftPad - 12, alphaMul, leftPad, now);

            drawRoundedRect(ctx, trackX, midY - 3, trackW, 6, withAlpha(pToggleOff, (int) (235 * alphaMul)), 3);
            int fillW = Math.max(6, Math.round(trackW * pct));
            drawRoundedRect(ctx, trackX, midY - 3, fillW, 6, withAlpha(pAccent, (int) (245 * alphaMul)), 3);

            int thumbX = trackX + Math.round((trackW - 6) * pct);
            drawRoundedRect(ctx, thumbX, midY - 7, 6, 14, withAlpha(0xFFF8FAFC, (int) (255 * alphaMul)), 3);

            drawRoundedRect(ctx, valBoxX, midY - 10, valBoxW, 20, withAlpha(pModalSurface, (int) (235 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, valBoxX, midY - 10, valBoxW, 20,
                    withAlpha(active ? pAccentHot : pBorder, (int) (195 * alphaMul)), 5);
            drawUiText(ctx, valStr, valBoxX + (valBoxW - uiWidth(valStr, true)) / 2, midY - 4,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button == 0 && isIn(mx, my, trackX - 6, y + 6, trackW + 12, getHeight(w) - 12)) {
                draggingSlider = this;
                updateFromMouse(mx);
                playUiClick(1.15f);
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

        TextCard(String cat, String subTab, String title, String desc, String placeholder, int maxLen,
                 boolean ampPreview, Supplier<String> getter, Consumer<String> setter) {
            super(cat, subTab, title, desc);
            this.ampPreview = ampPreview;
            this.box = new TextBoxState(placeholder, maxLen, true, getter, setter);
        }

        TextCard withSwatch(Supplier<Integer> swatch) { this.swatchSupplier = swatch; return this; }

        @Override int getHeight(int w) { return 64; }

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
                int maxPrevW = Math.max(50, w / 2 - 16);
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

            drawUiText(ctx, ellipsize(title, w - pad - rightReserve, true), x + pad, y + 7,
                    withAlpha(pText, (int) (255 * alphaMul)), true, true);
            if (!desc.isEmpty()) {
                drawUiText(ctx, ellipsize(desc, w - pad - 14, false), x + pad, y + 20,
                        withAlpha(pMuted, (int) (230 * alphaMul)), false, true);
            }

            int bx = x + pad;
            int by = y + 34;
            int bw = w - pad - 14;
            int bh = 21;
            drawRoundedRect(ctx, bx, by, bw, bh, withAlpha(pModalSurface, (int) (242 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, bx, by, bw, bh,
                    withAlpha(focused ? pAccentHot : pBorder, (int) ((focused ? 240 : 165) * alphaMul)), 6);
            box.renderTextOnly(ctx, bx + 8, by + 6, bw - 16, focused, pText, pDisabled, pAccentHot, now);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            int pad = depth > 0 ? 15 : 14;
            if (button == 0 && isIn(mx, my, x + pad, y + 34, w - pad - 14, 21)) {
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

        GroupCard(String cat, String subTab, String title, String desc) {
            super(cat, subTab, title, desc);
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
            boolean hdrHov = !paletteOpen && openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, x, y, w, hdrH);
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
                    boolean cHov = !paletteOpen && openDropdown == null && contextMenuCard == null && isIn(mouseX, mouseY, x + indent, cy, childW, ch);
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
                playUiClick(expanded ? 1.22f : 1.05f);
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

    /** Fallback inline 3D Cosmetics Banner only shown on ultra-narrow viewports where the sticky dock hides. */
    private class InlinePreviewBannerCard extends CardItem {
        InlinePreviewBannerCard(String cat, String subTab) { super(cat, subTab, "Live 3D Cosmetics Studio", ""); }
        @Override int getHeight(int w) { return 102; }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, true);
            CosmeticData d = CosmeticManager.selfCosmetics;

            int dollW = 70, dollH = h - 16;
            int dollX = x + 12, dollY = y + 8;
            drawRoundedRect(ctx, dollX, dollY, dollW, dollH, withAlpha(pModalSurface, (int) (235 * alphaMul)), 7);
            drawRoundedHollowRect(ctx, dollX, dollY, dollW, dollH, withAlpha(pBorder, (int) (185 * alphaMul)), 7);
            if (minecraft != null && minecraft.player != null) {
                InventoryScreen.extractEntityInInventoryFollowsMouse(
                        ctx, dollX + 2, dollY + 2, dollX + dollW - 2, dollY + dollH - 2,
                        26, 0.0625f, (float) mouseX, (float) mouseY, minecraft.player);
            }

            int infoX = dollX + dollW + 12;
            int infoW = Math.max(80, x + w - infoX - 12);
            int stripY = y + 10;
            drawRoundedRect(ctx, infoX, stripY, infoW, 22, withAlpha(pModalSurface, (int) (225 * alphaMul)), 6);
            int clipY1 = Math.max(contentY, stripY + 2);
            int clipY2 = Math.min(contentY + contentH, stripY + 20);
            if (clipY2 > clipY1) {
                ctx.enableScissor(infoX + 5, clipY1, infoX + infoW - 5, clipY2);
                ctx.text(font, CosmeticManager.buildStyledNamePreview(d), infoX + 8, stripY + 7,
                        withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)), true);
                ctx.disableScissor();
            }
            drawUiText(ctx, "Tip: Collapse sidebar (\u00AB) for sticky 3D dock!", infoX + 2, y + 40,
                    withAlpha(pMuted, (int) (230 * alphaMul)), false, true);

            int btnY = y + h - 28;
            int bw = (infoW - 12) / 3;
            drawDockActionBtn(ctx, infoX, btnY, bw, 20, "FLIP", d.isFlipped(), mouseX, mouseY, alphaMul);
            drawDockActionBtn(ctx, infoX + bw + 6, btnY, bw, 20, "COPY LV1", false, mouseX, mouseY, alphaMul);
            drawDockActionBtn(ctx, infoX + (bw + 6) * 2, btnY, infoW - (bw + 6) * 2, 20,
                    cosmeticsDirty ? "SYNC*" : "SYNC", cosmeticsDirty, mouseX, mouseY, alphaMul);
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int h = getHeight(w);
            int infoX = x + 12 + 70 + 12;
            int infoW = Math.max(80, x + w - infoX - 12);
            int btnY = y + h - 28;
            int bw = (infoW - 12) / 3;
            CosmeticData d = CosmeticManager.selfCosmetics;
            if (isIn(mx, my, infoX, btnY, bw, 20)) { d.sizeY = -d.sizeY; markCosmeticDirty(); playUiClick(1.2f); return true; }
            if (isIn(mx, my, infoX + bw + 6, btnY, bw, 20)) {
                String code = CosmeticManager.exportShareCode(d);
                if (minecraft != null && minecraft.keyboardHandler != null) minecraft.keyboardHandler.setClipboard(code);
                showToast("Copied LV1 Share Code!");
                playUiClick(1.25f);
                return true;
            }
            if (isIn(mx, my, infoX + (bw + 6) * 2, btnY, infoW - (bw + 6) * 2, 20)) {
                cosmeticsDirty = false;
                CosmeticManager.saveAndSyncSelf();
                showToast("Syncing Cosmetics...");
                playUiClick(1.26f);
                return true;
            }
            return false;
        }
    }

    /** Direct Player Report & Addon Request Card inside Addons -> Report (delivers to Flask Admin Panel with IST time). */
    private class AddonReportCard extends CardItem {
        final TextBoxState msgBox;

        AddonReportCard(String cat, String subTab) {
            super(cat, subTab, "Send Report / Addon Request",
                    "Write a bug report, addon idea, or issue (remote submission disabled in public build)");
            this.msgBox = new TextBoxState("Write your bug report, addon idea, or issue here...", 280, true,
                    () -> reportMessageInput, v -> reportMessageInput = v);
        }

        @Override
        int getHeight(int w) {
            return 146;
        }

        private void submitReport() {
            commitFocusedBox();
            if (reportSending) return;
            String msg = reportMessageInput != null ? reportMessageInput.trim() : "";
            if (msg.length() < 4) {
                reportStatusSuccess = false;
                reportStatusHint = "Please write at least a few words before sending!";
                reportStatusUntilMs = System.currentTimeMillis() + 3200L;
                playUiClick(0.85f);
                return;
            }
            long now = System.currentTimeMillis();
            long remMs = 10_000L - (now - lastReportSentAtMs);
            if (remMs > 0L) {
                reportStatusSuccess = false;
                reportStatusHint = "Cooldown: wait " + ((remMs + 999L) / 1000L) + "s before sending another report.";
                reportStatusUntilMs = now + 2600L;
                playUiClick(0.85f);
                return;
            }

            String ign = CosmeticManager.resolveSelfIgn();
            if (ign == null || ign.isEmpty()) {
                ign = (minecraft != null && minecraft.getUser() != null) ? minecraft.getUser().getName() : "Unknown";
            }
            String uuidStr = "";
            if (minecraft != null && minecraft.player != null) {
                uuidStr = minecraft.player.getUUID().toString();
            } else if (minecraft != null && minecraft.getUser() != null && minecraft.getUser().getProfileId() != null) {
                uuidStr = minecraft.getUser().getProfileId().toString();
            }
            String modVer = FabricLoader.getInstance()
                    .getModContainer("liveva")
                    .map(c -> c.getMetadata().getVersion().getFriendlyString())
                    .orElse("26.0.6");
            String mcVer = FabricLoader.getInstance()
                    .getModContainer("minecraft")
                    .map(c -> c.getMetadata().getVersion().getFriendlyString())
                    .orElse("26.x");
            String typeStr = REPORT_TYPES[Math.max(0, Math.min(REPORT_TYPES.length - 1, reportTypeIdx))];

            // Public build: remote report submission disabled
            reportSending = false;
            reportStatusSuccess = true;
            reportStatusHint = "Report saved locally (remote endpoint stripped in public build).";
            reportStatusUntilMs = now + 4500L;
            showToast("Public build: remote report disabled");
            playUiClick(1.18f);
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            boolean focused = (focusedBox == msgBox);
            if (!focused) msgBox.syncFromGetterIfIdle();
            drawCardShell(ctx, x, y, w, h, alphaMul, focused);

            int pad = 14;
            String selfIgn = CosmeticManager.resolveSelfIgn();
            if (selfIgn == null || selfIgn.isEmpty()) selfIgn = "Player";
            String countTag = msgBox.text.length() + "/280  •  as " + selfIgn;
            int tagW = uiWidth(countTag, false);

            int badgeW = showNewBadge() ? (uiWidth("NEW", true) + 12) : 0;
            String safeTitle = ellipsize(title, Math.max(60, w - pad * 2 - tagW - badgeW - 10), true);
            drawUiText(ctx, safeTitle, x + pad, y + 8, withAlpha(pText, (int) (255 * alphaMul)), true, true);
            if (showNewBadge()) {
                drawNewPillIfNeeded(ctx, x + pad + uiWidth(safeTitle, true) + 6, y + 7, alphaMul, now);
            }
            drawUiText(ctx, countTag, x + w - pad - tagW, y + 8, withAlpha(pMuted, (int) (225 * alphaMul)), false, true);

            // Row 2: 3 Category Type Pills [Bug Report] [Addon / Idea] [Issue / Other]
            int pillY = y + 24;
            int gap = 6;
            int innerW = w - pad * 2;
            int pillW = (innerW - gap * (REPORT_TYPES.length - 1)) / REPORT_TYPES.length;
            boolean allowHov = !paletteOpen && openDropdown == null && contextMenuCard == null;

            for (int i = 0; i < REPORT_TYPES.length; i++) {
                int px = x + pad + i * (pillW + gap);
                int pw = (i == REPORT_TYPES.length - 1) ? (x + w - pad - px) : pillW;
                boolean sel = (reportTypeIdx == i);
                boolean hov = allowHov && isIn(mouseX, mouseY, px, pillY, pw, 18);
                int bg = sel ? pAccent : (hov ? lerpArgb(pBtnSurface, pAccent, 0.28f) : pBtnSurface);
                drawRoundedRect(ctx, px, pillY, pw, 18, withAlpha(bg, (int) ((sel ? 240 : 215) * alphaMul)), 5);
                drawRoundedHollowRect(ctx, px, pillY, pw, 18,
                        withAlpha((sel || hov) ? pAccentHot : pBorder, (int) (195 * alphaMul)), 5);
                int ink = sel ? contrastInk(pAccent) : (hov ? pText : pMuted);
                String lbl = ellipsize(REPORT_TYPES[i], pw - 8, sel);
                drawUiText(ctx, lbl, px + (pw - uiWidth(lbl, sel)) / 2, pillY + 5,
                        withAlpha(ink, (int) (255 * alphaMul)), sel, !sel || isLightColor(ink));
            }

            // Row 3: Wrapped 3-Line Report Text Box
            int boxX = x + pad;
            int boxY = y + 48;
            int boxW = innerW;
            int boxH = 56;
            drawRoundedRect(ctx, boxX, boxY, boxW, boxH, withAlpha(pModalSurface, (int) (244 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, boxX, boxY, boxW, boxH,
                    withAlpha(focused ? pAccentHot : pBorder, (int) ((focused ? 240 : 170) * alphaMul)), 6);

            int textInnerW = Math.max(60, boxW - 16);
            if (msgBox.text.isEmpty() && !focused) {
                drawUiText(ctx, ellipsize(msgBox.placeholder, textInnerW, false),
                        boxX + 8, boxY + 8, withAlpha(pDisabled, (int) (230 * alphaMul)), false, false);
            } else {
                List<String> wrapped = wrapLines(msgBox.text, textInnerW, 24);
                if (wrapped.isEmpty()) wrapped = Collections.singletonList("");
                int startLine = Math.max(0, wrapped.size() - 4);
                int drawIdx = 0;
                int lastLineXEnd = boxX + 8;
                int lastLineY = boxY + 7;
                for (int li = startLine; li < wrapped.size() && drawIdx < 4; li++) {
                    String ln = wrapped.get(li);
                    int ly = boxY + 7 + drawIdx * 12;
                    drawUiText(ctx, ln, boxX + 8, ly, withAlpha(pText, (int) (255 * alphaMul)), false, true);
                    lastLineXEnd = boxX + 8 + uiWidth(ln, false);
                    lastLineY = ly;
                    drawIdx++;
                }
                if (!msgBox.text.isEmpty() && msgBox.text.charAt(msgBox.text.length() - 1) == ' ') {
                    lastLineXEnd += Math.max(3, uiWidth(" ", false));
                }
                if (focused && ((now / 480L) % 2L == 0L)) {
                    int cx = Math.min(boxX + boxW - 7, lastLineXEnd + 1);
                    ctx.fill(cx, lastLineY - 1, cx + 1, lastLineY + 9, withAlpha(pAccentHot, (int) (255 * alphaMul)));
                }
            }

            // Row 4: Status hint on left + [CLEAR] [SEND REPORT] buttons on right
            int btnY = y + 112;
            int sendW = 98;
            int clrW = 52;
            int sendX = x + w - pad - sendW;
            int clrX = sendX - 6 - clrW;

            if (now < reportStatusUntilMs && !reportStatusHint.isEmpty()) {
                int stCol = reportStatusSuccess ? 0xFF34D399 : 0xFFFB7185;
                drawUiText(ctx, ellipsize(reportStatusHint, Math.max(50, clrX - (x + pad) - 8), false),
                        x + pad, btnY + 7, withAlpha(stCol, (int) (250 * alphaMul)), false, true);
            } else {
                drawUiText(ctx, ellipsize("IST timestamped • Opens in Admin Panel", Math.max(50, clrX - (x + pad) - 8), false),
                        x + pad, btnY + 7, withAlpha(pDisabled, (int) (220 * alphaMul)), false, false);
            }

            boolean hovClr = allowHov && isIn(mouseX, mouseY, clrX, btnY, clrW, 22);
            int clrBg = hovClr ? lerpArgb(pBtnSurface, pAccent, 0.25f) : pBtnSurface;
            drawRoundedRect(ctx, clrX, btnY, clrW, 22, withAlpha(clrBg, (int) (230 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, clrX, btnY, clrW, 22, withAlpha(hovClr ? pAccentHot : pBorder, (int) (190 * alphaMul)), 6);
            drawUiText(ctx, "CLEAR", clrX + (clrW - uiWidth("CLEAR", true)) / 2, btnY + 7,
                    withAlpha(pMuted, (int) (245 * alphaMul)), true, false);

            boolean hovSend = allowHov && !reportSending && isIn(mouseX, mouseY, sendX, btnY, sendW, 22);
            int sendBg = reportSending ? pBtnSurface : (hovSend ? pAccentHot : pAccent);
            drawRoundedRect(ctx, sendX, btnY, sendW, 22, withAlpha(sendBg, (int) (245 * alphaMul)), 6);
            int sendInk = reportSending ? pMuted : contrastInk(sendBg);
            String sendLbl = reportSending ? "SENDING..." : "SEND REPORT";
            drawUiText(ctx, sendLbl, sendX + (sendW - uiWidth(sendLbl, true)) / 2, btnY + 7,
                    withAlpha(sendInk, (int) (255 * alphaMul)), true, isLightColor(sendInk));
        }

        @Override
        boolean mouseClicked(int x, int y, int w, int mx, int my, int button, int depth) {
            if (button != 0) return false;
            int pad = 14;
            int innerW = w - pad * 2;

            // Type pills
            int pillY = y + 24;
            int gap = 6;
            int pillW = (innerW - gap * (REPORT_TYPES.length - 1)) / REPORT_TYPES.length;
            for (int i = 0; i < REPORT_TYPES.length; i++) {
                int px = x + pad + i * (pillW + gap);
                int pw = (i == REPORT_TYPES.length - 1) ? (x + w - pad - px) : pillW;
                if (isIn(mx, my, px, pillY, pw, 18)) {
                    reportTypeIdx = i;
                    markBadgeSeen();
                    playUiClick(1.18f);
                    return true;
                }
            }

            // Editor box focus
            if (isIn(mx, my, x + pad, y + 48, innerW, 56)) {
                setFocusedBox(msgBox);
                msgBox.cursorToEnd();
                markBadgeSeen();
                return true;
            }

            // Clear & Send buttons
            int btnY = y + 112;
            int sendW = 98;
            int clrW = 52;
            int sendX = x + w - pad - sendW;
            int clrX = sendX - 6 - clrW;
            if (isIn(mx, my, clrX, btnY, clrW, 22)) {
                reportMessageInput = "";
                msgBox.text = "";
                msgBox.cursor = 0;
                reportStatusHint = "";
                playUiClick(0.95f);
                return true;
            }
            if (isIn(mx, my, sendX, btnY, sendW, 22)) {
                markBadgeSeen();
                submitReport();
                return true;
            }
            return false;
        }
    }

    // ===================== SOUND ALERT STUDIO CARDS =====================

    private class SoundBuilderCard extends CardItem {
        final TextBoxState triggerBox;
        final TextBoxState prefixBox;
        final TextBoxState suffixBox;
        static final int FILES_PER_PAGE = 5;

        SoundBuilderCard(String cat, String subTab) {
            super(cat, subTab, "Add Custom Sound Alert", "Match plain chat text (no colour codes) with .wav or .ogg from config/liveva_sounds");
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
            boolean allowHov = !paletteOpen && openDropdown == null && contextMenuCard == null;

            drawUiText(ctx, "TRIGGER TEXT (NO COLOUR)", lx, cy, withAlpha(pMuted, (int) (235 * alphaMul)), true, false);
            cy += 12;
            drawRoundedRect(ctx, lx, cy, leftW, 22, withAlpha(pModalSurface, (int) (242 * alphaMul)), 6);
            drawRoundedHollowRect(ctx, lx, cy, leftW, 22,
                    withAlpha(focusedBox == triggerBox ? pAccentHot : pBorder, (int) ((focusedBox == triggerBox ? 240 : 165) * alphaMul)), 6);
            triggerBox.renderTextOnly(ctx, lx + 8, cy + 6, leftW - 16, focusedBox == triggerBox, pText, pDisabled, pAccentHot, now);
            cy += 28;

            drawUiText(ctx, "CONDITION:", lx, cy + 6, withAlpha(pMuted, (int) (230 * alphaMul)), true, false);
            int modeLblW = uiWidth("CONDITION:", true) + 8;
            int modeBtnX = lx + modeLblW;
            int modeBtnW = Math.max(80, leftW - modeLblW);
            boolean hovMode = allowHov && isIn(mouseX, mouseY, modeBtnX, cy, modeBtnW, 20);
            int modeBg = hovMode ? lerpArgb(pBtnSurface, pAccent, 0.30f) : pBtnSurface;
            drawRoundedRect(ctx, modeBtnX, cy, modeBtnW, 20, withAlpha(modeBg, (int) (235 * alphaMul)), 5);
            drawRoundedHollowRect(ctx, modeBtnX, cy, modeBtnW, 20,
                    withAlpha(hovMode ? pAccentHot : pAccent, (int) (210 * alphaMul)), 5);
            String modeTxt = ellipsize(soundModeInput.label.toUpperCase(Locale.ROOT) + "  \u25BE", modeBtnW - 14, true);
            drawUiText(ctx, modeTxt, modeBtnX + 7, cy + 6,
                    withAlpha(contrastInk(modeBg), (int) (255 * alphaMul)), true, isLightColor(contrastInk(modeBg)));
            cy += 26;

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

            int volPct = Math.round(soundRuleVolumeInput * 100f);
            drawUiText(ctx, "VOLUME: " + volPct + "%", lx, cy + 5, withAlpha(pText, (int) (240 * alphaMul)), true, true);
            int plusX = lx + leftW - 22;
            int minusX = plusX - 26;
            boolean hovMinus = allowHov && isIn(mouseX, mouseY, minusX, cy, 22, 18);
            boolean hovPlus = allowHov && isIn(mouseX, mouseY, plusX, cy, 22, 18);
            drawRoundedRect(ctx, minusX, cy, 22, 18, withAlpha(hovMinus ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface, (int) (235 * alphaMul)), 4);
            drawRoundedHollowRect(ctx, minusX, cy, 22, 18, withAlpha(hovMinus ? pAccentHot : pBorder, (int) (195 * alphaMul)), 4);
            drawVectorMinusIcon(ctx, minusX, cy, 22, 18, withAlpha(pText, (int) (255 * alphaMul)));

            drawRoundedRect(ctx, plusX, cy, 22, 18, withAlpha(hovPlus ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface, (int) (235 * alphaMul)), 4);
            drawRoundedHollowRect(ctx, plusX, cy, 22, 18, withAlpha(hovPlus ? pAccentHot : pBorder, (int) (195 * alphaMul)), 4);
            drawVectorPlusIcon(ctx, plusX, cy, 22, 18, withAlpha(pText, (int) (255 * alphaMul)));
            cy += 24;

            int testW = 58;
            int addX = lx + testW + 8;
            int addW = Math.max(80, leftW - testW - 8);
            boolean hovTest = allowHov && isIn(mouseX, mouseY, lx, cy, testW, 22);
            boolean hovAdd = allowHov && isIn(mouseX, mouseY, addX, cy, addW, 22);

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

            // Right Column: Sound files list + pixel-centered 8x8 refresh icon
            int rTop = y + 10;
            int rH = h - 20;
            drawRoundedRect(ctx, rightX, rTop, rightW, rH, withAlpha(pModalSurface, (int) (225 * alphaMul)), 7);
            drawRoundedHollowRect(ctx, rightX, rTop, rightW, rH, withAlpha(pBorder, (int) (175 * alphaMul)), 7);

            drawUiText(ctx, "SOUNDS (" + cachedSoundFiles.size() + ")", rightX + 8, rTop + 7,
                    withAlpha(pAccentHot, (int) (245 * alphaMul)), true, true);

            int refX = rightX + rightW - 22;
            int openBtnW = 36;
            int openBtnX = refX - openBtnW - 4;
            boolean hovOpen = allowHov && isIn(mouseX, mouseY, openBtnX, rTop + 4, openBtnW, 16);
            boolean hovRef = allowHov && isIn(mouseX, mouseY, refX, rTop + 4, 18, 16);

            int openBg = hovOpen ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface;
            drawRoundedRect(ctx, openBtnX, rTop + 4, openBtnW, 16, withAlpha(openBg, (int) (230 * alphaMul)), 4);
            drawRoundedHollowRect(ctx, openBtnX, rTop + 4, openBtnW, 16, withAlpha(hovOpen ? pAccentHot : pBorder, (int) (185 * alphaMul)), 4);
            drawUiText(ctx, "OPEN", openBtnX + (openBtnW - uiWidth("OPEN", true)) / 2, rTop + 8,
                    withAlpha(contrastInk(openBg), (int) (255 * alphaMul)), true, isLightColor(contrastInk(openBg)));

            int refBg = hovRef ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface;
            drawRoundedRect(ctx, refX, rTop + 4, 18, 16, withAlpha(refBg, (int) (230 * alphaMul)), 4);
            drawRoundedHollowRect(ctx, refX, rTop + 4, 18, 16, withAlpha(hovRef ? pAccentHot : pBorder, (int) (185 * alphaMul)), 4);
            int ix = refX + 5;
            int iy = rTop + 8;
            int ic = withAlpha(contrastInk(refBg), (int) (255 * alphaMul));
            ctx.fill(ix + 2, iy, ix + 6, iy + 1, ic);
            ctx.fill(ix + 1, iy + 1, ix + 2, iy + 2, ic);
            ctx.fill(ix, iy + 2, ix + 1, iy + 6, ic);
            ctx.fill(ix + 1, iy + 6, ix + 2, iy + 7, ic);
            ctx.fill(ix + 2, iy + 7, ix + 6, iy + 8, ic);
            ctx.fill(ix + 6, iy + 6, ix + 7, iy + 7, ic);
            ctx.fill(ix + 7, iy + 4, ix + 8, iy + 6, ic);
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
                    boolean hov = allowHov && isIn(mouseX, mouseY, rightX + 5, ry, rightW - 10, rowH);
                    int rBg = sel ? lerpArgb(pSurface, pAccent, 0.42f) : (hov ? lerpArgb(pSurface, pAccent, 0.18f) : pSurface);
                    drawRoundedRect(ctx, rightX + 5, ry, rightW - 10, rowH, withAlpha(rBg, (int) (235 * alphaMul)), 5);
                    if (sel) drawRoundedHollowRect(ctx, rightX + 5, ry, rightW - 10, rowH, withAlpha(pAccentHot, (int) (230 * alphaMul)), 5);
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
            int pad = 12, gap = 10;
            int innerW = w - pad * 2;
            int leftW = Math.max(150, (int) (innerW * 0.58f));
            int rightX = x + pad + leftW + gap;
            int rightW = Math.max(100, innerW - leftW - gap);
            int lx = x + pad;
            int cy = y + 22;

            if (isIn(mx, my, lx, cy, leftW, 22)) { setFocusedBox(triggerBox); triggerBox.cursorToEnd(); return true; }
            cy += 28;

            int modeLblW = uiWidth("CONDITION:", true) + 8;
            if (isIn(mx, my, lx + modeLblW, cy, Math.max(80, leftW - modeLblW), 20)) {
                LiveModClient.SoundMatchMode[] vals = LiveModClient.SoundMatchMode.values();
                soundModeInput = vals[(soundModeInput.ordinal() + 1) % vals.length];
                playUiClick(1.18f);
                return true;
            }
            cy += 26;

            if (needsPrefix() || needsSuffix()) {
                cy += 11;
                if (needsPrefix() && needsSuffix()) {
                    int halfW = (leftW - 6) / 2;
                    if (isIn(mx, my, lx, cy, halfW, 20)) { setFocusedBox(prefixBox); prefixBox.cursorToEnd(); return true; }
                    if (isIn(mx, my, lx + halfW + 6, cy, halfW, 20)) { setFocusedBox(suffixBox); suffixBox.cursorToEnd(); return true; }
                } else if (needsPrefix()) {
                    if (isIn(mx, my, lx, cy, leftW, 20)) { setFocusedBox(prefixBox); prefixBox.cursorToEnd(); return true; }
                } else {
                    if (isIn(mx, my, lx, cy, leftW, 20)) { setFocusedBox(suffixBox); suffixBox.cursorToEnd(); return true; }
                }
                cy += 25;
            }

            int plusX = lx + leftW - 22;
            int minusX = plusX - 26;
            if (isIn(mx, my, minusX, cy, 22, 18)) {
                soundRuleVolumeInput = Math.max(0.05f, Math.round((soundRuleVolumeInput - 0.05f) * 20f) / 20f);
                playUiClick(1.05f);
                return true;
            }
            if (isIn(mx, my, plusX, cy, 22, 18)) {
                soundRuleVolumeInput = Math.min(1.50f, Math.round((soundRuleVolumeInput + 0.05f) * 20f) / 20f);
                playUiClick(1.25f);
                return true;
            }
            cy += 24;

            int testW = 58;
            int addX = lx + testW + 8;
            int addW = Math.max(80, leftW - testW - 8);
            if (isIn(mx, my, lx, cy, testW, 22)) {
                if (!soundSelectedFile.isEmpty()) {
                    LiveModClient.playSound(soundSelectedFile, soundRuleVolumeInput);
                    soundStatusHint = "Playing " + soundSelectedFile;
                } else {
                    soundStatusHint = "Select a sound file on the right first!";
                }
                soundStatusUntilMs = System.currentTimeMillis() + 2500L;
                return true;
            }
            if (isIn(mx, my, addX, cy, addW, 22)) {
                commitFocusedBox();
                String trig = LiveModClient.SoundRule.stripColorCodes(soundTriggerInput).trim();
                if (trig.isEmpty()) {
                    soundStatusHint = "Enter Trigger Text first!";
                } else if (soundSelectedFile.isEmpty()) {
                    soundStatusHint = "Select a sound file on the right!";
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
                    showToast("Added sound alert: " + trig);
                    playUiClick(1.28f);
                }
                soundStatusUntilMs = System.currentTimeMillis() + 3000L;
                return true;
            }

            int rTop = y + 10;
            int rH = h - 20;
            int refX = rightX + rightW - 22;
            int openBtnX = refX - 40;
            if (isIn(mx, my, openBtnX, rTop + 4, 36, 16)) {
                LiveModClient.openSoundsFolder();
                showToast("Opened config/liveva_sounds folder");
                return true;
            }
            if (isIn(mx, my, refX, rTop + 4, 18, 16)) {
                cachedSoundFiles = LiveModClient.listAvailableSoundFiles();
                if (!cachedSoundFiles.contains(soundSelectedFile)) {
                    soundSelectedFile = cachedSoundFiles.isEmpty() ? "" : cachedSoundFiles.get(0);
                }
                showToast("Found " + cachedSoundFiles.size() + " sound file(s)");
                playUiClick(1.2f);
                return true;
            }

            int listTop = rTop + 24;
            int totalFiles = cachedSoundFiles.size();
            int totalPages = Math.max(1, (totalFiles + FILES_PER_PAGE - 1) / FILES_PER_PAGE);
            int startIdx = soundFilePage * FILES_PER_PAGE;
            for (int i = 0; i < FILES_PER_PAGE && (startIdx + i) < totalFiles; i++) {
                int ry = listTop + i * 22;
                if (isIn(mx, my, rightX + 5, ry, rightW - 10, 20)) {
                    soundSelectedFile = cachedSoundFiles.get(startIdx + i);
                    LiveModClient.playSound(soundSelectedFile, soundRuleVolumeInput);
                    return true;
                }
            }
            if (totalPages > 1) {
                int navY = rTop + rH - 18;
                if (isIn(mx, my, rightX + 6, navY, 20, 14)) { soundFilePage = Math.max(0, soundFilePage - 1); return true; }
                if (isIn(mx, my, rightX + rightW - 26, navY, 20, 14)) { soundFilePage = Math.min(totalPages - 1, soundFilePage + 1); return true; }
            }
            return false;
        }
    }

    private class SoundRulesListCard extends CardItem {
        static final int ROW_H = 38;

        SoundRulesListCard(String cat, String subTab) {
            super(cat, subTab, "Active Sound Alerts", "Click play to test, +/- to adjust volume, or X to remove");
        }

        @Override
        int getHeight(int w) {
            int count = LiveModClient.customSoundRules.size();
            return count == 0 ? 44 : (16 + count * (ROW_H + 5));
        }

        @Override
        void render(GuiGraphicsExtractor ctx, int x, int y, int w, int mouseX, int mouseY, float alphaMul, long now, int depth) {
            int h = getHeight(w);
            drawCardShell(ctx, x, y, w, h, alphaMul, false);
            List<LiveModClient.SoundRule> rules = LiveModClient.customSoundRules;
            if (rules.isEmpty()) {
                drawUiText(ctx, "No custom sound alerts added yet. Create one in Sound Studio!",
                        x + 14, y + 17, withAlpha(pMuted, (int) (220 * alphaMul)), false, false);
                return;
            }

            int rx = x + 10;
            int rw = w - 20;
            int ry = y + 8;
            boolean allowHov = !paletteOpen && openDropdown == null && contextMenuCard == null;

            for (int i = 0; i < rules.size(); i++) {
                LiveModClient.SoundRule rule = rules.get(i);
                if (rule == null) continue;
                drawRoundedRect(ctx, rx, ry, rw, ROW_H, withAlpha(pModalSurface, (int) (230 * alphaMul)), 6);
                drawRoundedHollowRect(ctx, rx, ry, rw, ROW_H, withAlpha(pBorder, (int) (165 * alphaMul)), 6);

                int delX = rx + rw - 24;
                int plusX = delX - 22;
                int minusX = plusX - 22;
                int playX = minusX - 24;
                int btnY = ry + (ROW_H - 18) / 2;

                boolean hovPlay = allowHov && isIn(mouseX, mouseY, playX, btnY, 20, 18);
                boolean hovMinus = allowHov && isIn(mouseX, mouseY, minusX, btnY, 18, 18);
                boolean hovPlus = allowHov && isIn(mouseX, mouseY, plusX, btnY, 18, 18);
                boolean hovDel = allowHov && isIn(mouseX, mouseY, delX, btnY, 20, 18);

                drawRoundedRect(ctx, playX, btnY, 20, 18,
                        withAlpha(hovPlay ? lerpArgb(pBtnSurface, pAccent, 0.35f) : pBtnSurface, (int) (235 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, playX, btnY, 20, 18, withAlpha(hovPlay ? pAccentHot : pBorder, (int) (175 * alphaMul)), 4);
                drawVectorPlayIcon(ctx, playX, btnY, 20, 18, withAlpha(pAccentHot, (int) (255 * alphaMul)));

                drawRoundedRect(ctx, minusX, btnY, 18, 18,
                        withAlpha(hovMinus ? lerpArgb(pBtnSurface, pAccent, 0.30f) : pBtnSurface, (int) (235 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, minusX, btnY, 18, 18, withAlpha(hovMinus ? pAccentHot : pBorder, (int) (175 * alphaMul)), 4);
                drawVectorMinusIcon(ctx, minusX, btnY, 18, 18, withAlpha(pText, (int) (255 * alphaMul)));

                drawRoundedRect(ctx, plusX, btnY, 18, 18,
                        withAlpha(hovPlus ? lerpArgb(pBtnSurface, pAccent, 0.30f) : pBtnSurface, (int) (235 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, plusX, btnY, 18, 18, withAlpha(hovPlus ? pAccentHot : pBorder, (int) (175 * alphaMul)), 4);
                drawVectorPlusIcon(ctx, plusX, btnY, 18, 18, withAlpha(pText, (int) (255 * alphaMul)));

                drawRoundedRect(ctx, delX, btnY, 20, 18,
                        withAlpha(hovDel ? 0xFFDC2626 : 0xFF7F1D1D, (int) (235 * alphaMul)), 4);
                drawRoundedHollowRect(ctx, delX, btnY, 20, 18, withAlpha(hovDel ? 0xFFFCA5A5 : 0xFFB91C1C, (int) (185 * alphaMul)), 4);
                drawVectorCrossIcon(ctx, delX, btnY, 20, 18, 6, withAlpha(0xFFFFFFFF, (int) (255 * alphaMul)));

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
            int rx = x + 10, rw = w - 20, ry = y + 8;
            for (int i = 0; i < rules.size(); i++) {
                LiveModClient.SoundRule rule = rules.get(i);
                int delX = rx + rw - 24;
                int plusX = delX - 22;
                int minusX = plusX - 22;
                int playX = minusX - 24;
                int btnY = ry + (ROW_H - 18) / 2;

                if (isIn(mx, my, playX, btnY, 20, 18)) { LiveModClient.playSound(rule.fileName, rule.volume); return true; }
                if (isIn(mx, my, minusX, btnY, 18, 18)) { LiveModClient.updateCustomSoundRuleVolume(i, rule.volume - 0.05f); return true; }
                if (isIn(mx, my, plusX, btnY, 18, 18)) { LiveModClient.updateCustomSoundRuleVolume(i, rule.volume + 0.05f); return true; }
                if (isIn(mx, my, delX, btnY, 20, 18)) { LiveModClient.removeCustomSoundRule(i); playUiClick(0.9f); return true; }
                ry += ROW_H + 5;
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
                while (start < cursor && uiWidth(text.substring(start, cursor), false) > maxW - 8) start++;
                int end = text.length();
                while (end > start && uiWidth(text.substring(start, end), false) > maxW) end--;
                shown = text.substring(start, end);
                drawCurX = tx + uiWidth(text.substring(start, Math.min(cursor, end)), false);
            }
            drawUiText(ctx, shown, tx, ty, textCol, false, true);
            if (focused && ((now / 480L) % 2L == 0L)) {
                ctx.fill(drawCurX, ty - 1, drawCurX + 1, ty + 9, cursorCol);
            }
        }
    }

    // ===================== PRECOMPUTED SDF ANTI-ALIASED GEOMETRY =====================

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
        int s = Math.max(4, (size / 2) * 2);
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
