package com.herovilleger.liveva;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import com.herovilleger.liveva.cosmetics.CosmeticData;
import com.herovilleger.liveva.cosmetics.CosmeticManager;
import com.herovilleger.liveva.cosmetics.TextReplacer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class SbaGuiScreen extends Screen {

    private String currentCategory = "General";

    // ===================== THEME PALETTES =====================
    // Each theme: { accent, accentHot, accentGlow, border, panelStart, panelEnd,
    // surface, btnSurface, modal, toggleOff }
    private static final int[][] THEME_PALETTES = {
            // 0 = Magenta (original LiveVA)
            { 0xFFD94FA8, 0xFFE86BBE, 0xFFF298D4, 0xFF6B3466, 0xFF0F0918, 0xFF040208,
                    0xFF130E1E, 0xFF170B18, 0xFF08050C, 0xFF271C30 },
            // 1 = Ocean
            { 0xFF4FAAD9, 0xFF6BBBE8, 0xFF98D4F2, 0xFF34536B, 0xFF090F18, 0xFF020408,
                    0xFF0E1520, 0xFF0B1218, 0xFF050810, 0xFF1C2630 },
            // 2 = Emerald
            { 0xFF4FD98A, 0xFF6BE8A5, 0xFF98F2C4, 0xFF346B4F, 0xFF091809, 0xFF020804,
                    0xFF0E1E14, 0xFF0B1810, 0xFF050C08, 0xFF1C3024 },
            // 3 = Gold
            { 0xFFD9A84F, 0xFFE8BE6B, 0xFFF2D498, 0xFF6B5334, 0xFF181209, 0xFF080604,
                    0xFF1E170E, 0xFF18130B, 0xFF0C0905, 0xFF302A1C },
    };

    // Theme-dependent colors (resolved each frame via themeIdx)
    private int LV_ACCENT, LV_ACCENT_HOT, LV_ACCENT_GLOW, LV_BORDER;
    private int LV_PANEL_START, LV_PANEL_END, LV_SURFACE, LV_BTN_SURFACE;
    private int LV_MODAL, LV_TOGGLE_OFF;
    // Theme-independent constants
    private static final int LV_KNOB = 0xFFF5EEF8;
    private static final int LV_TEXT = 0xFFF5EFF8;
    private static final int LV_MUTED = 0xFFBDA8C8;
    private static final int LV_DISABLED = 0xFF6E5B72;
    private static final int LV_SUCCESS = 0xFF63E6A3;

    private static final String[] THEME_NAMES = { "Magenta", "Ocean", "Emerald", "Gold" };

    private void applyTheme(int idx) {
        int t = Math.max(0, Math.min(THEME_PALETTES.length - 1, idx));
        int[] p = THEME_PALETTES[t];
        LV_ACCENT = p[0];
        LV_ACCENT_HOT = p[1];
        LV_ACCENT_GLOW = p[2];
        LV_BORDER = p[3];
        LV_PANEL_START = p[4];
        LV_PANEL_END = p[5];
        LV_SURFACE = p[6];
        LV_BTN_SURFACE = p[7];
        LV_MODAL = p[8];
        LV_TOGGLE_OFF = p[9];
    }

    // --- Layout ---
    private int baseGuiWidth = 480;
    private int baseGuiHeight = 300;
    private int sidebarWidth = 130;

    // --- Time-based Animation Tracking ---
    private long openTime;
    private long closeTime;
    private boolean isClosing = false;
    private long lastRenderTime;
    private long categorySwitchTime;
    private long lastScrollTime;

    private float catPillY = -1f;
    private float scrollTarget = 0f;
    private float scrollCurrent = 0f;

    // --- Particle System ---
    private static final int MAX_PARTICLES = 14;
    private final float[] particleX = new float[MAX_PARTICLES];
    private final float[] particleY = new float[MAX_PARTICLES];
    private final float[] particleAlpha = new float[MAX_PARTICLES];
    private final float[] particleSpeed = new float[MAX_PARTICLES];
    private final float[] particleSize = new float[MAX_PARTICLES];
    private boolean particlesInit = false;

    // ---- Config Entry with Animation States ----
    private class ConfigEntry {
        final String label;
        final Supplier<Boolean> getter;
        final Consumer<Boolean> setter;
        boolean isChild = false;
        boolean isHeader = false;
        boolean isSpecial = false; // for non-toggle entries (scale, theme)
        String specialType = null;
        ConfigEntry parent = null;
        final List<ConfigEntry> children = new ArrayList<>();

        int index;
        float hoverAlpha = 0f;
        float toggleAnim = -1f;
        float expandAnim = -1f;
        float liftAnim = 0f;
        float glowPulse = 0f;

        ConfigEntry(String label, Supplier<Boolean> getter, Consumer<Boolean> setter) {
            this.label = label;
            this.getter = getter;
            this.setter = setter;
        }

        ConfigEntry(String label) {
            this.label = label;
            this.isHeader = true;
            this.getter = () -> false;
            this.setter = v -> {
            };
        }

        // Special entry (non-toggle)
        ConfigEntry(String label, String specialType) {
            this.label = label;
            this.isSpecial = true;
            this.specialType = specialType;
            this.getter = () -> false;
            this.setter = v -> {
            };
        }

        ConfigEntry addChild(ConfigEntry child) {
            child.isChild = true;
            child.parent = this;
            this.children.add(child);
            return child;
        }
    }

    private final List<String> categories = List.of("General", "Party", "Dungeons", "Slayer & Boss", "Cosmetics", "Appearance");
    private final List<ConfigEntry> activeEntries = new ArrayList<>();
    private boolean cosmeticsDirty = false;

    public SbaGuiScreen() {
        super(Component.literal("LiveVA Premium"));
    }

    @Override
    protected void init() {
        this.openTime = System.currentTimeMillis();
        this.lastRenderTime = this.openTime;
        this.isClosing = false;

        applyTheme(LiveModClient.guiTheme);
        // Compensate for Minecraft's GUI scale so our GUI stays the same visual size
        // regardless of MC's Video Settings > GUI Scale. Reference baseline = MC scale
        // 2.
        double mcGuiScale = this.minecraft != null && this.minecraft.getWindow() != null
                ? this.minecraft.getWindow().getGuiScale()
                : 2.0;
        float compensation = (float) (2.0 / mcGuiScale);
        float scale = LiveModClient.guiScale * compensation;
        this.baseGuiWidth = Math.max(200, Math.min((int) (480 * scale), this.width - 40));
        this.baseGuiHeight = Math.max(140, Math.min((int) (300 * scale), this.height - 40));
        this.sidebarWidth = Math.max(80, Math.min((int) (130 * scale), this.baseGuiWidth * 27 / 100));

        this.clearWidgets();
        buildEntries();
        catPillY = -1f;
        particlesInit = false;
        cosmeticsDirty = false;
    }

    @Override
    public void onClose() {
        if (cosmeticsDirty) {
            cosmeticsDirty = false;
            CosmeticManager.saveAndSyncSelf();
        }
        if (!isClosing) {
            isClosing = true;
            closeTime = System.currentTimeMillis();
        }
    }

    private ConfigEntry ent(String label, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        return new ConfigEntry(label, getter, setter);
    }

    private void buildEntries() {
        activeEntries.clear();
        categorySwitchTime = System.currentTimeMillis();

        switch (currentCategory) {
            case "General": {
                activeEntries.add(ent("AFK Mode", () -> LiveModClient.isAfk, v -> LiveModClient.isAfk = v));

                ConfigEntry math = ent("Math Bot", () -> LiveModClient.mathBot, v -> LiveModClient.mathBot = v);
                ConfigEntry mathPub = ent("!math Public", () -> LiveModClient.mathPublic,
                        v -> LiveModClient.mathPublic = v);
                math.addChild(mathPub);
                activeEntries.add(math);
                activeEntries.add(mathPub);

                activeEntries.add(ent("!who Bot", () -> LiveModClient.whoCommand, v -> LiveModClient.whoCommand = v));

                ConfigEntry power = ent("?power Command", () -> LiveModClient.powerCommand,
                        v -> LiveModClient.powerCommand = v);
                power.addChild(ent("?power Guild", () -> LiveModClient.powerGuild, v -> LiveModClient.powerGuild = v));
                power.addChild(ent("?power Party", () -> LiveModClient.powerParty, v -> LiveModClient.powerParty = v));
                power.addChild(
                        ent("?power Public", () -> LiveModClient.powerPublic, v -> LiveModClient.powerPublic = v));
                activeEntries.add(power);
                activeEntries.addAll(power.children);

                ConfigEntry coins = ent("!coins", () -> LiveModClient.coinsCommand,
                        v -> LiveModClient.coinsCommand = v);
                coins.addChild(ent("!coins Guild", () -> LiveModClient.coinsGuild, v -> LiveModClient.coinsGuild = v));
                coins.addChild(ent("!coins Party", () -> LiveModClient.coinsParty, v -> LiveModClient.coinsParty = v));
                coins.addChild(
                        ent("!coins Public", () -> LiveModClient.coinsPublic, v -> LiveModClient.coinsPublic = v));
                activeEntries.add(coins);
                activeEntries.addAll(coins.children);

                ConfigEntry bank = ent("!bank", () -> LiveModClient.bankCommand,
                        v -> LiveModClient.bankCommand = v);
                bank.addChild(ent("!bank Guild", () -> LiveModClient.bankGuild, v -> LiveModClient.bankGuild = v));
                bank.addChild(ent("!bank Party", () -> LiveModClient.bankParty, v -> LiveModClient.bankParty = v));
                bank.addChild(
                        ent("!bank Public", () -> LiveModClient.bankPublic, v -> LiveModClient.bankPublic = v));
                activeEntries.add(bank);
                activeEntries.addAll(bank.children);
                break;
            }
            case "Party": {
                activeEntries
                        .add(ent("Auto-Accept", () -> LiveModClient.autoAccept, v -> LiveModClient.autoAccept = v));
                activeEntries
                        .add(ent("Auto Welcome", () -> LiveModClient.autoWelcome, v -> LiveModClient.autoWelcome = v));
                activeEntries.add(new ConfigEntry("INVITE CHANNELS"));
                activeEntries.add(ent("Guild !p", () -> LiveModClient.guildP, v -> LiveModClient.guildP = v));
                activeEntries.add(ent("Private !p", () -> LiveModClient.privateP, v -> LiveModClient.privateP = v));
                activeEntries.add(ent("Public !p", () -> LiveModClient.publicP, v -> LiveModClient.publicP = v));
                break;
            }
            case "Dungeons": {
                activeEntries.add(ent("Boom Message", () -> LiveModClient.deathBot, v -> LiveModClient.deathBot = v));
                activeEntries.add(new ConfigEntry("CHEST PROFIT (LOCAL)"));
                activeEntries.add(ent("Chest Profit/Loss (Chat)", () -> LiveModClient.showChestProfit,
                        v -> LiveModClient.showChestProfit = v));
                activeEntries.add(new ConfigEntry("CHEST FLEX CHANNELS"));
                activeEntries
                        .add(ent("Chest Flex (Public)", () -> LiveModClient.chestAll, v -> LiveModClient.chestAll = v));
                activeEntries.add(
                        ent("Chest Flex (Party)", () -> LiveModClient.chestParty, v -> LiveModClient.chestParty = v));
                activeEntries.add(
                        ent("Chest Flex (Guild)", () -> LiveModClient.chestGuild, v -> LiveModClient.chestGuild = v));
                activeEntries.add(ent("!maxclass / !rtca Command", () -> LiveModClient.maxclassCommand,
                        v -> LiveModClient.maxclassCommand = v));
                break;
            }
            case "Slayer & Boss": {
                activeEntries.add(new ConfigEntry("SLAYER FLEX CHANNELS"));
                activeEntries
                        .add(ent("Slayer Flex (Public)", () -> LiveModClient.chatAll, v -> LiveModClient.chatAll = v));
                activeEntries.add(
                        ent("Slayer Flex (Party)", () -> LiveModClient.chatParty, v -> LiveModClient.chatParty = v));
                activeEntries.add(
                        ent("Slayer Flex (Guild)", () -> LiveModClient.chatGuild, v -> LiveModClient.chatGuild = v));
                break;
            }
            case "Cosmetics": {
                activeEntries.add(new ConfigEntry("FREE COSMETICS EDITOR"));
                activeEntries.add(new ConfigEntry("Player Size & Flip", "cosmeticScale"));
                activeEntries.add(new ConfigEntry("3D Halo & Color", "cosmeticHalo"));
                activeEntries.add(new ConfigEntry("Dragon Wings", "cosmeticWings"));
                activeEntries.add(new ConfigEntry("Name Color & Text", "cosmeticNameColor"));
                activeEntries.add(new ConfigEntry("Text Style & Rank", "cosmeticTextStyle"));
                activeEntries.add(new ConfigEntry("NameTag Badge", "cosmeticBadge"));
                activeEntries.add(new ConfigEntry("Save & Live Sync", "cosmeticSync"));
                activeEntries.add(new ConfigEntry("VISIBILITY & ALERTS"));
                activeEntries.add(ent("Enable All Cosmetics", () -> CosmeticManager.cosmeticsEnabled, v -> {
                    CosmeticManager.cosmeticsEnabled = v;
                    CosmeticManager.rebuildTextReplacer();
                }));
                activeEntries.add(ent("Show Player Sizes", () -> CosmeticManager.renderSizes, v -> CosmeticManager.renderSizes = v));
                activeEntries.add(ent("Show 3D Halos", () -> CosmeticManager.renderHalos, v -> CosmeticManager.renderHalos = v));
                activeEntries.add(ent("Show Dragon Wings", () -> CosmeticManager.renderWings, v -> CosmeticManager.renderWings = v));
                activeEntries.add(ent("Show Custom Badges", () -> CosmeticManager.renderBadges, v -> CosmeticManager.renderBadges = v));
                activeEntries.add(ent("Show Name Colors & Text", () -> CosmeticManager.renderCustomNames, v -> {
                    CosmeticManager.renderCustomNames = v;
                    CosmeticManager.rebuildTextReplacer();
                }));
                activeEntries.add(ent("Show Own NameTag (F5)", () -> CosmeticManager.showOwnNameTag, v -> CosmeticManager.showOwnNameTag = v));
                activeEntries.add(ent("Hide All Hypixel Ranks", () -> CosmeticManager.hideAllHypixelRanks, v -> {
                    CosmeticManager.hideAllHypixelRanks = v;
                    CosmeticManager.rebuildTextReplacer();
                }));
                activeEntries.add(ent("Notify Lobby Edits", () -> CosmeticManager.notifyChanges, v -> CosmeticManager.notifyChanges = v));
                break;
            }
            case "Appearance": {
                activeEntries.add(new ConfigEntry("GUI SIZE"));
                activeEntries.add(new ConfigEntry("GUI Scale", "scale"));
                activeEntries.add(new ConfigEntry("TEXT SIZE"));
                activeEntries.add(new ConfigEntry("Text Scale", "textScale"));
                activeEntries.add(new ConfigEntry("COLOR THEME"));
                activeEntries.add(new ConfigEntry("Theme", "theme"));
                break;
            }
        }

        for (int i = 0; i < activeEntries.size(); i++) {
            activeEntries.get(i).index = i;
        }

        scrollTarget = 0f;
        scrollCurrent = 0f;
    }

    private int totalContentHeight() {
        int total = 0;
        for (ConfigEntry e : activeEntries) {
            if (e.isHeader)
                total += 22;
            else if (e.isSpecial)
                total += 44;
            else if (e.isChild) {
                if (e.expandAnim < 0)
                    e.expandAnim = e.parent.getter.get() ? 1f : 0f;
                total += (int) (34 * e.expandAnim);
            } else
                total += 38;
        }
        return total;
    }

    private int countEnabled(String cat) {
        int n = 0;
        if (cat.equals("General")) {
            if (LiveModClient.isAfk)
                n++;
            if (LiveModClient.mathBot)
                n++;
            if (LiveModClient.whoCommand)
                n++;
            if (LiveModClient.powerCommand)
                n++;
            if (LiveModClient.coinsCommand)
                n++;
            if (LiveModClient.bankCommand)
                n++;
        } else if (cat.equals("Party")) {
            if (LiveModClient.autoAccept)
                n++;
            if (LiveModClient.autoWelcome)
                n++;
            if (LiveModClient.guildP || LiveModClient.privateP || LiveModClient.publicP)
                n++;
        } else if (cat.equals("Dungeons")) {
            if (LiveModClient.deathBot)
                n++;
            if (LiveModClient.maxclassCommand)
                n++;
            if (LiveModClient.chestAll || LiveModClient.chestParty || LiveModClient.chestGuild)
                n++;
        } else if (cat.equals("Slayer & Boss")) {
            if (LiveModClient.chatAll || LiveModClient.chatParty || LiveModClient.chatGuild)
                n++;
        } else if (cat.equals("Cosmetics")) {
            CosmeticData d = CosmeticManager.selfCosmetics;
            if (d.showHalo) n++;
            if (d.showWings) n++;
            if (d.hasCustomSize()) n++;
            if (d.hasNameStyle()) n++;
            if (d.badgeText != null && !d.badgeText.isEmpty()) n++;
        }
        return n;
    }

    // ==================== TIME & MATH UTILITIES ====================

    private float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private float easeOutBack(float t) {
        float s = 1.70158f;
        return (t -= 1f) * t * ((s + 1f) * t + s) + 1f;
    }

    private float easeInCubic(float t) {
        return t * t * t;
    }

    private float easeOutQuart(float t) {
        return 1f - (--t) * t * t * t;
    }

    private float easeOut(float t) {
        return 1f - (1f - t) * (1f - t);
    }

    private float moveTowards(float current, float target, float maxDelta) {
        if (Math.abs(target - current) <= maxDelta)
            return target;
        return current + Math.signum(target - current) * maxDelta;
    }

    // ==================== GRADIENT & VFX UTILITIES ====================

    private void drawVerticalGradient(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
            int colorTop, int colorBot) {
        if (h <= 0 || w <= 0)
            return;
        for (int row = 0; row < h; row++) {
            float t = (float) row / Math.max(1, h - 1);
            ctx.fill(x, y + row, x + w, y + row + 1, lerpArgb(colorTop, colorBot, t));
        }
    }

    private void drawHorizontalGradient(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
            int colorL, int colorR) {
        if (h <= 0 || w <= 0)
            return;
        for (int col = 0; col < w; col++) {
            float t = (float) col / Math.max(1, w - 1);
            ctx.fill(x + col, y, x + col + 1, y + h, lerpArgb(colorL, colorR, t));
        }
    }

    private void drawGradientRoundedRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
            int colorTop, int colorBot, int radius) {
        if (w <= 0 || h <= 0)
            return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        for (int row = 0; row < h; row++) {
            float t = (float) row / Math.max(1, h - 1);
            int c = lerpArgb(colorTop, colorBot, t);
            int ins = 0;
            if (row < r)
                ins = cornerInset(row, r);
            else if (row >= h - r)
                ins = cornerInset(h - 1 - row, r);
            if (x + ins < x + w - ins) {
                ctx.fill(x + ins, y + row, x + w - ins, y + row + 1, c);
            }
        }
    }

    // --- Scaled Text Utility ---
    private void drawScaledText(GuiGraphicsExtractor ctx, Component text, float x, float y, int color) {
        drawScaledText(ctx, text, x, y, color, LiveModClient.textScale);
    }

    private void drawScaledText(GuiGraphicsExtractor ctx, Component text, float x, float y, int color, float scale) {
        if (Math.abs(scale - 1.0f) < 0.01f) {
            ctx.text(this.font, text, Math.round(x), Math.round(y), color);
            return;
        }
        float yAdj = y + (9.0f * (1.0f - scale)) / 2.0f;
        ctx.pose().pushMatrix();
        ctx.pose().translate(x, yAdj);
        ctx.pose().scale(scale, scale);
        ctx.text(this.font, text, 0, 0, color);
        ctx.pose().popMatrix();
    }

    // --- Particles ---
    private void initParticles(int sX, int sY, int sW, int sH) {
        for (int i = 0; i < MAX_PARTICLES; i++)
            resetParticle(i, sX, sY, sW, sH, true);
        particlesInit = true;
    }

    private void resetParticle(int i, int sX, int sY, int sW, int sH, boolean randomY) {
        particleX[i] = sX + 4 + (float) (Math.random() * (sW - 8));
        particleY[i] = randomY ? (sY + (float) (Math.random() * sH)) : (sY + sH + 2);
        particleAlpha[i] = 0.08f + (float) (Math.random() * 0.22f);
        particleSpeed[i] = 0.1f + (float) (Math.random() * 0.25f);
        particleSize[i] = 1f + (float) (Math.random() * 1f);
    }

    private void renderParticles(GuiGraphicsExtractor ctx, float dt, int sX, int sY, int sW, int sH, long now) {
        if (!particlesInit)
            initParticles(sX, sY, sW, sH);
        for (int i = 0; i < MAX_PARTICLES; i++) {
            particleY[i] -= particleSpeed[i] * (dt / 16f);
            particleX[i] += (float) Math.sin(now / 2500.0 + i * 1.7) * 0.05f;
            float lifeRatio = 1f - (sY + sH - particleY[i]) / (float) sH;
            float alpha = particleAlpha[i] * clamp(lifeRatio, 0f, 1f);
            if (particleY[i] < sY - 4 || alpha < 0.01f) {
                resetParticle(i, sX, sY, sW, sH, false);
                continue;
            }
            int pColor = withAlpha(LV_ACCENT_GLOW, (int) (alpha * 140));
            int px = Math.round(particleX[i]);
            int py = Math.round(particleY[i]);
            int ps = Math.max(1, Math.round(particleSize[i]));
            ctx.fill(px, py, px + ps, py + ps, pColor);
        }
    }

    // ==================== RENDER ====================

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        boolean prevSuppress = TextReplacer.suppress;
        TextReplacer.suppress = true;
        try {
            renderSbaScreenContents(ctx, mouseX, mouseY, delta);
        } finally {
            TextReplacer.suppress = prevSuppress;
        }
    }

    private void renderSbaScreenContents(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        applyTheme(LiveModClient.guiTheme);
        long now = System.currentTimeMillis();
        float dtMillis = (now - lastRenderTime);
        float timeSec = (now % 1_000_000L) / 1000f;
        lastRenderTime = now;

        // --- Panel State Animation (260ms EaseOutExpo style) ---
        float panelProgress = 1f;
        float scaleVal = 1f;
        float yOffset = 0f;

        if (isClosing) {
            float closeT = clamp((now - closeTime) / 160f, 0f, 1f);
            panelProgress = 1f - easeInCubic(closeT);
            scaleVal = 1f - (0.025f * closeT);
            if (closeT >= 1f) {
                super.onClose();
                return;
            }
        } else {
            float openT = clamp((now - openTime) / 260f, 0f, 1f);
            panelProgress = easeOutBack(openT);
            scaleVal = 0.965f + (0.035f * panelProgress);
            yOffset = (1f - easeOutQuart(openT)) * 12f;
        }

        int guiWidth = (int) (this.baseGuiWidth * scaleVal);
        int guiHeight = (int) (this.baseGuiHeight * scaleVal);
        int startX = (this.width - guiWidth) / 2;
        int startY = (this.height - guiHeight) / 2 - (int) yOffset;

        // ======= SCRIM (62% black scrim) =======
        int scrimA = (int) (158 * (isClosing ? panelProgress : clamp((now - openTime) / 180f, 0f, 1f)));
        ctx.fill(0, 0, this.width, this.height, (scrimA << 24));

        int panelX = startX + sidebarWidth;
        int panelW = guiWidth - sidebarWidth;
        int headerH = 46;

        // ======= SHADOW (boxShadow blur=18, spread=-3) =======
        drawRoundedRect(ctx, startX + 3, startY + 5, guiWidth, guiHeight, 0x30000000, 12);
        drawRoundedRect(ctx, startX + 1, startY + 3, guiWidth, guiHeight, 0x18000000, 11);

        // ======= PANEL (LinearGradient panelStart -> panelEnd, 92% opacity) =======
        drawGradientRoundedRect(ctx, startX, startY, guiWidth, guiHeight,
                withAlpha(LV_PANEL_START, 0xEB), withAlpha(LV_PANEL_END, 0xFA), 10);

        // Sidebar divider line (1px white 10%)
        ctx.fill(panelX, startY + 1, panelX + 1, startY + guiHeight - 1, withAlpha(0xFFFFFFFF, 0x1A));

        // Header bottom accent line (accent at 60%)
        ctx.fill(panelX + 1, startY + headerH, panelX + panelW, startY + headerH + 1,
                withAlpha(LV_ACCENT, 0x99));
        // Sidebar bottom line (white 10%)
        ctx.fill(startX + 1, startY + headerH, panelX, startY + headerH + 1,
                withAlpha(0xFFFFFFFF, 0x1A));

        // ======= PARTICLES (subtle in sidebar) =======
        ctx.enableScissor(startX, startY + headerH + 1, panelX, startY + guiHeight);
        renderParticles(ctx, dtMillis, startX, startY + headerH, sidebarWidth,
                guiHeight - headerH, now);
        ctx.disableScissor();

        // ======= BRAND TITLE (multi-layered glow text) =======
        int logoX = startX + 14;
        int logoY = startY + 12;
        float brandAnim = (float) ((Math.sin(timeSec * 0.75) + 1f) * 0.5f);
        float glowPulseVal = 0.86f + brandAnim * 0.44f;
        ctx.text(this.font, Component.literal("LiveVA"), logoX + 1, logoY + 1,
                withAlpha(LV_ACCENT, (int) (0.34f * glowPulseVal * 255)));
        ctx.text(this.font, Component.literal("LiveVA"), logoX - 1, logoY,
                withAlpha(LV_ACCENT, (int) ((0.20f + 0.12f * brandAnim) * 255)));
        ctx.text(this.font, Component.literal("LiveVA"), logoX, logoY - 1,
                withAlpha(LV_ACCENT_GLOW, (int) ((0.12f + 0.16f * brandAnim) * 255)));
        ctx.text(this.font, Component.literal("LiveVA"), logoX, logoY,
                withAlpha(0xFFFFFFFF, (int) ((0.12f + 0.12f * brandAnim) * 255)));
        int brandFace = lerpArgb(LV_TEXT, 0xFFFFFFFF, 0.16f + brandAnim * 0.18f);
        ctx.text(this.font, Component.literal("LiveVA"), logoX, logoY, brandFace);

        // "CONFIG" subtitle
        ctx.text(this.font, Component.literal("CONFIG"), logoX, logoY + this.font.lineHeight + 3,
                LV_MUTED);

        // Version at sidebar bottom
        int versionY = startY + guiHeight - 14;
        ctx.text(this.font, Component.literal("v26.0.4"), startX + sidebarWidth / 2 - 12,
                versionY, withAlpha(0xFFFFFFFF, 0x24));

        // Status dot + "Active"
        int statusY = startY + guiHeight - 28;
        float dotPulse = 0.6f + 0.4f * (float) Math.sin(timeSec * 2.0);
        ctx.fill(startX + 14, statusY + 4, startX + 18, statusY + 8,
                withAlpha(LV_SUCCESS, (int) (dotPulse * 255)));
        ctx.text(this.font, Component.literal("Active"), startX + 23, statusY + 2, LV_MUTED);

        // ======= SIDEBAR CATEGORIES =======
        int catBaseY = startY + headerH + 12;
        int targetPillY = catBaseY;
        for (int i = 0; i < categories.size(); i++) {
            if (categories.get(i).equals(currentCategory)) {
                targetPillY = catBaseY + i * 24;
                break;
            }
        }

        if (catPillY < 0)
            catPillY = targetPillY;
        else
            catPillY = moveTowards(catPillY, targetPillY, dtMillis * 0.4f);

        int pillY = Math.round(catPillY);
        drawRoundedRect(ctx, startX + 10, pillY, sidebarWidth - 20, 21,
                withAlpha(LV_ACCENT, 0x66), 4);
        drawRoundedRect(ctx, startX + 10, pillY, 5, 21,
                withAlpha(LV_ACCENT, 0xD9), 2);
        drawRoundedHollowRect(ctx, startX + 10, pillY, sidebarWidth - 20, 21,
                withAlpha(LV_ACCENT, 0x6B), 4);

        int catY = catBaseY;
        for (String cat : categories) {
            boolean active = cat.equals(currentCategory);
            boolean hov = isIn(mouseX, mouseY, startX + 10, catY, sidebarWidth - 20, 21);

            if (!active && hov) {
                drawRoundedRect(ctx, startX + 10, catY, sidebarWidth - 20, 21,
                        withAlpha(LV_ACCENT, 0x10), 4);
            }

            int textOff = active ? 2 : 0;
            drawScaledText(ctx, Component.literal(cat), startX + 20 + textOff, catY + 7,
                    active ? LV_TEXT : LV_MUTED);

            if (!cat.equals("Appearance")) {
                int enabled = countEnabled(cat);
                if (enabled > 0) {
                    String bs = String.valueOf(enabled);
                    int bw = this.font.width(bs) + 6;
                    int bx = startX + sidebarWidth - 10 - bw;
                    int by = catY + 5;
                    drawRoundedRect(ctx, bx, by, bw, 12,
                            withAlpha(active ? LV_ACCENT : LV_MUTED, active ? 0x50 : 0x33), 6);
                    ctx.text(this.font, Component.literal(bs), bx + 3, by + 2,
                            active ? LV_TEXT : LV_MUTED);
                }
            }
            catY += 24;
        }

        // ======= SMOOTH SCROLL =======
        if (Math.abs(scrollTarget - scrollCurrent) > 0.1f) {
            scrollCurrent += (scrollTarget - scrollCurrent) * (dtMillis / 60f);
            lastScrollTime = now;
        }

        ctx.enableScissor(panelX + 1, startY + headerH + 1, panelX + panelW, startY + guiHeight - 2);
        int entryY = startY + headerH + 10 + Math.round(scrollCurrent);

        for (ConfigEntry entry : activeEntries) {

            long entryAliveTime = now - (categorySwitchTime + (entry.index * 20L));
            if (entryAliveTime < 0)
                continue;

            float entranceProg = easeOut(clamp(entryAliveTime / 180f, 0f, 1f));
            int yEntranceOffset = (int) ((1f - entranceProg) * 10f);
            int eOpac = (int) (255 * entranceProg * panelProgress);

            float dtHover = dtMillis / 150f;
            float dtExpand = dtMillis / 220f;

            if (entry.expandAnim < 0)
                entry.expandAnim = (entry.parent != null && entry.parent.getter.get()) ? 1f : 0f;
            if (entry.parent != null) {
                float targetExp = entry.parent.getter.get() ? 1f : 0f;
                entry.expandAnim = moveTowards(entry.expandAnim, targetExp, dtExpand);
            }

            // --- SPECIAL ENTRY (Scale / Theme) ---
            if (entry.isSpecial) {
                if (entryY + 44 > startY + headerH && entryY < startY + guiHeight) {
                    int ex = panelX + 12;
                    int ew = panelW - 22;
                    int drawY = entryY + yEntranceOffset;

                    // card bg
                    drawRoundedRect(ctx, ex, drawY, ew, 38, withAlpha(LV_SURFACE, (int) (0.66f * eOpac / 255f * 255)),
                            5);
                    drawRoundedHollowRect(ctx, ex, drawY, ew, 38,
                            withAlpha(LV_BORDER, (int) (0.13f * eOpac / 255f * 255)), 5);

                    if ("scale".equals(entry.specialType)) {
                        // Label
                        ctx.text(this.font, Component.literal("GUI Scale"), ex + 12, drawY + 6,
                                withAlpha(LV_TEXT, eOpac));
                        // Current value
                        String scaleStr = String.format("%.0f%%", LiveModClient.guiScale * 100);
                        int valW = this.font.width(scaleStr);
                        int centerX = ex + ew / 2;
                        ctx.text(this.font, Component.literal(scaleStr), centerX - valW / 2, drawY + 22,
                                withAlpha(LV_ACCENT, eOpac));

                        // [-] button
                        int btnW = 22, btnH = 16;
                        int minBtnX = centerX - valW / 2 - btnW - 8;
                        int btnY = drawY + 19;
                        boolean minHov = isIn(mouseX, mouseY, minBtnX, btnY, btnW, btnH);
                        drawRoundedRect(ctx, minBtnX, btnY, btnW, btnH,
                                withAlpha(LV_BTN_SURFACE, minHov ? 0xCC : 0x88), 4);
                        drawRoundedHollowRect(ctx, minBtnX, btnY, btnW, btnH,
                                withAlpha(minHov ? LV_ACCENT : LV_BORDER, minHov ? 0xAA : 0x55), 4);
                        ctx.text(this.font, Component.literal("-"), minBtnX + 8, btnY + 4,
                                withAlpha(minHov ? LV_TEXT : LV_MUTED, eOpac));

                        // [+] button
                        int plusBtnX = centerX + valW / 2 + 8;
                        boolean plusHov = isIn(mouseX, mouseY, plusBtnX, btnY, btnW, btnH);
                        drawRoundedRect(ctx, plusBtnX, btnY, btnW, btnH,
                                withAlpha(LV_BTN_SURFACE, plusHov ? 0xCC : 0x88), 4);
                        drawRoundedHollowRect(ctx, plusBtnX, btnY, btnW, btnH,
                                withAlpha(plusHov ? LV_ACCENT : LV_BORDER, plusHov ? 0xAA : 0x55), 4);
                        ctx.text(this.font, Component.literal("+"), plusBtnX + 7, btnY + 4,
                                withAlpha(plusHov ? LV_TEXT : LV_MUTED, eOpac));

                        // Slider bar
                        int sliderX = minBtnX;
                        int sliderW = plusBtnX + btnW - minBtnX;
                        int sliderY = drawY + 6;
                        int sliderH = 4;
                        // track bg
                        drawRoundedRect(ctx, ex + ew - 10 - sliderW, sliderY, sliderW, sliderH,
                                withAlpha(LV_TOGGLE_OFF, eOpac), 2);
                        // filled portion
                        float sliderFrac = (LiveModClient.guiScale - 0.6f) / (2.0f - 0.6f);
                        int filledW = (int) (sliderW * sliderFrac);
                        drawRoundedRect(ctx, ex + ew - 10 - sliderW, sliderY, filledW, sliderH,
                                withAlpha(LV_ACCENT, eOpac), 2);

                    } else if ("textScale".equals(entry.specialType)) {
                        // Label
                        ctx.text(this.font, Component.literal("Text Scale"), ex + 12, drawY + 6,
                                withAlpha(LV_TEXT, eOpac));
                        // Current value
                        String scaleStr = String.format("%.0f%%", LiveModClient.textScale * 100);
                        int valW = this.font.width(scaleStr);
                        int centerX = ex + ew / 2;
                        ctx.text(this.font, Component.literal(scaleStr), centerX - valW / 2, drawY + 22,
                                withAlpha(LV_ACCENT, eOpac));

                        // [-] button
                        int btnW = 22, btnH = 16;
                        int minBtnX = centerX - valW / 2 - btnW - 8;
                        int btnY = drawY + 19;
                        boolean minHov = isIn(mouseX, mouseY, minBtnX, btnY, btnW, btnH);
                        drawRoundedRect(ctx, minBtnX, btnY, btnW, btnH,
                                withAlpha(LV_BTN_SURFACE, minHov ? 0xCC : 0x88), 4);
                        drawRoundedHollowRect(ctx, minBtnX, btnY, btnW, btnH,
                                withAlpha(minHov ? LV_ACCENT : LV_BORDER, minHov ? 0xAA : 0x55), 4);
                        ctx.text(this.font, Component.literal("-"), minBtnX + 8, btnY + 4,
                                withAlpha(minHov ? LV_TEXT : LV_MUTED, eOpac));

                        // [+] button
                        int plusBtnX = centerX + valW / 2 + 8;
                        boolean plusHov = isIn(mouseX, mouseY, plusBtnX, btnY, btnW, btnH);
                        drawRoundedRect(ctx, plusBtnX, btnY, btnW, btnH,
                                withAlpha(LV_BTN_SURFACE, plusHov ? 0xCC : 0x88), 4);
                        drawRoundedHollowRect(ctx, plusBtnX, btnY, btnW, btnH,
                                withAlpha(plusHov ? LV_ACCENT : LV_BORDER, plusHov ? 0xAA : 0x55), 4);
                        ctx.text(this.font, Component.literal("+"), plusBtnX + 7, btnY + 4,
                                withAlpha(plusHov ? LV_TEXT : LV_MUTED, eOpac));

                        // Slider bar
                        int sliderX = minBtnX;
                        int sliderW = plusBtnX + btnW - minBtnX;
                        int sliderY = drawY + 6;
                        int sliderH = 4;
                        drawRoundedRect(ctx, ex + ew - 10 - sliderW, sliderY, sliderW, sliderH,
                                withAlpha(LV_TOGGLE_OFF, eOpac), 2);
                        float sliderFrac = (LiveModClient.textScale - 0.6f) / (2.0f - 0.6f);
                        int filledW = (int) (sliderW * clamp(sliderFrac, 0f, 1f));
                        drawRoundedRect(ctx, ex + ew - 10 - sliderW, sliderY, filledW, sliderH,
                                withAlpha(LV_ACCENT, eOpac), 2);

                    } else if ("theme".equals(entry.specialType)) {
                        ctx.text(this.font, Component.literal("Color Theme"), ex + 12, drawY + 6,
                                withAlpha(LV_TEXT, eOpac));

                        // theme preset buttons
                        int tBtnW = (ew - 40) / THEME_NAMES.length;
                        int tBtnY = drawY + 18;
                        for (int t = 0; t < THEME_NAMES.length; t++) {
                            int tBtnX = ex + 12 + t * (tBtnW + 4);
                            boolean isActive = (LiveModClient.guiTheme == t);
                            boolean tHov = isIn(mouseX, mouseY, tBtnX, tBtnY, tBtnW, 16);

                            // use that theme's accent for the button color
                            int themeAccent = THEME_PALETTES[t][0];
                            drawRoundedRect(ctx, tBtnX, tBtnY, tBtnW, 16,
                                    withAlpha(themeAccent, isActive ? 0x88 : (tHov ? 0x55 : 0x22)), 4);
                            drawRoundedHollowRect(ctx, tBtnX, tBtnY, tBtnW, 16,
                                    withAlpha(themeAccent, isActive ? 0xDD : (tHov ? 0x88 : 0x33)), 4);

                            String tn = THEME_NAMES[t];
                            int tw = this.font.width(tn);
                            ctx.text(this.font, Component.literal(tn), tBtnX + (tBtnW - tw) / 2, tBtnY + 4,
                                    withAlpha(isActive ? 0xFFFFFFFF : LV_MUTED, eOpac));
                        }
                    } else if (entry.specialType != null && entry.specialType.startsWith("cosmetic")) {
                        renderCosmeticSpecialCard(ctx, entry.specialType, ex, drawY, ew, mouseX, mouseY, eOpac);
                    }
                }
                entryY += 44;
                continue;
            }

            // --- HEADER / SEPARATOR ---
            if (entry.isHeader) {
                if (entryY + 22 > startY + headerH && entryY < startY + guiHeight) {
                    int sepY = entryY + 11 + yEntranceOffset;
                    String label = entry.label;
                    int labelW = this.font.width(label) + 14;
                    int pillX = panelX + (panelW - labelW) / 2;
                    int sideW = (panelW - labelW) / 2 - 20;

                    if (sideW > 1) {
                        drawHorizontalGradient(ctx, panelX + 14, sepY, sideW, 1,
                                withAlpha(0xFFFFFFFF, 0x05),
                                withAlpha(LV_ACCENT, (int) (0.18f * eOpac / 255f * 255)));
                        drawHorizontalGradient(ctx, pillX + labelW + 6, sepY, sideW, 1,
                                withAlpha(LV_ACCENT, (int) (0.18f * eOpac / 255f * 255)),
                                withAlpha(0xFFFFFFFF, 0x05));
                    }

                    drawRoundedRect(ctx, pillX, entryY + 5 + yEntranceOffset, labelW, 13,
                            withAlpha(LV_BTN_SURFACE, (int) (0.76f * eOpac / 255f * 255)), 3);
                    drawRoundedHollowRect(ctx, pillX, entryY + 5 + yEntranceOffset, labelW, 13,
                            withAlpha(LV_ACCENT, (int) (0.24f * eOpac / 255f * 255)), 3);
                    ctx.text(this.font, Component.literal(label),
                            pillX + 7, entryY + 7 + yEntranceOffset,
                            withAlpha(LV_DISABLED, eOpac));
                }
                entryY += 22;
                continue;
            }

            // --- CHILD ENTRY ---
            if (entry.isChild) {
                float col = easeOutQuart(entry.expandAnim);
                int allocH = (int) (34 * col);

                if (col > 0.01f && entryY + allocH > startY + headerH && entryY < startY + guiHeight) {
                    boolean parentOn = entry.parent != null && entry.parent.getter.get();
                    int ex = panelX + 24 - (int) ((1f - col) * 10);
                    int ew = panelW - 36;

                    boolean hov = parentOn && isIn(mouseX, mouseY, ex, entryY, ew, 30)
                            && mouseY > startY + headerH;
                    entry.hoverAlpha = moveTowards(entry.hoverAlpha, hov ? 1f : 0f, dtHover);

                    int childAlpha = (int) (eOpac * Math.min(1f, entryAliveTime / 150f));

                    int bg = parentOn
                            ? lerpArgb(withAlpha(LV_SURFACE, 0x9E), withAlpha(LV_BTN_SURFACE, 0xAA), entry.hoverAlpha)
                            : withAlpha(LV_SURFACE, 0x44);
                    drawRoundedRect(ctx, ex, entryY + yEntranceOffset, ew, 30,
                            withAlpha(bg, childAlpha), 5);

                    if (entry.hoverAlpha > 0.01f && parentOn) {
                        float glow = entry.hoverAlpha * entry.hoverAlpha;
                        int sweepW = Math.min(ew, 180);
                        drawHorizontalGradient(ctx, ex, entryY + yEntranceOffset, sweepW, 30,
                                withAlpha(LV_ACCENT, (int) (0.14f * glow * childAlpha / 255f * 255)),
                                withAlpha(LV_ACCENT, 0));
                        drawVerticalGradient(ctx, ex, entryY + 5 + yEntranceOffset, 2, 20,
                                withAlpha(LV_ACCENT, (int) (0.5f * glow * 255)),
                                withAlpha(LV_ACCENT, (int) (0.2f * glow * 255)));
                    }

                    drawRoundedHollowRect(ctx, ex, entryY + yEntranceOffset, ew, 30,
                            withAlpha(LV_BORDER, (int) ((0.13f + 0.22f * entry.hoverAlpha) * childAlpha / 255f * 255)),
                            5);

                    drawScaledText(ctx, Component.literal(entry.label),
                            ex + 12, entryY + 11 + yEntranceOffset,
                            withAlpha(parentOn ? lerpArgb(LV_MUTED, LV_TEXT, entry.hoverAlpha)
                                    : LV_DISABLED, childAlpha));

                    renderToggle(ctx, entry, entry.getter.get(), ex + ew - 44,
                            entryY + 7 + yEntranceOffset, !parentOn, dtMillis, timeSec);
                }
                entryY += allocH;

                // --- PARENT/STANDALONE ENTRY ---
            } else {
                if (entryY + 38 > startY + headerH && entryY < startY + guiHeight) {
                    int ex = panelX + 12;
                    int ew = panelW - 22;
                    boolean hov = isIn(mouseX, mouseY, ex, entryY, ew, 34)
                            && mouseY > startY + headerH;

                    entry.hoverAlpha = moveTowards(entry.hoverAlpha, hov ? 1f : 0f, dtHover);

                    entry.liftAnim = moveTowards(entry.liftAnim, hov ? 1f : 0f, dtMillis / 150f);
                    int liftY = -(int) (entry.liftAnim * 1f);
                    int drawY = entryY + yEntranceOffset + liftY;

                    int bg = withAlpha(LV_SURFACE, (int) (0.66f * eOpac / 255f * 255));
                    drawRoundedRect(ctx, ex, drawY, ew, 34, bg, 5);

                    if (entry.hoverAlpha > 0.01f) {
                        float glow = entry.hoverAlpha * entry.hoverAlpha;
                        int sweepW = Math.min(ew, 210);
                        drawHorizontalGradient(ctx, ex, drawY, sweepW, 34,
                                withAlpha(LV_ACCENT, (int) (0.16f * glow * eOpac / 255f * 255)),
                                withAlpha(LV_ACCENT, 0));

                        int barW = (int) (2.2f + 1.2f * glow);
                        ctx.fill(ex, drawY + 5, ex + barW, drawY + 29,
                                withAlpha(LV_ACCENT, (int) ((0.36f + 0.42f * glow) * eOpac / 255f * 255)));
                    }

                    drawRoundedHollowRect(ctx, ex, drawY, ew, 34,
                            withAlpha(LV_BORDER, (int) ((0.13f + 0.22f * entry.hoverAlpha) * eOpac / 255f * 255)), 5);

                    if (entry.hoverAlpha > 0.01f) {
                        drawRoundedHollowRect(ctx, ex - 1, drawY - 1, ew + 2, 36,
                                withAlpha(LV_ACCENT_GLOW, (int) (0.055f * entry.hoverAlpha * eOpac / 255f * 255)), 6);
                    }

                    if (!entry.children.isEmpty()) {
                        ctx.fill(ex, drawY + 4, ex + 3, drawY + 30,
                                withAlpha(LV_ACCENT, (int) (0.72f * eOpac / 255f * 255)));
                    }

                    if (!entry.children.isEmpty()) {
                        float ecol = entry.expandAnim;
                        String arrow = ecol > 0.5f ? "v" : ">";
                        ctx.text(this.font, Component.literal(arrow), ex + 8, drawY + 13,
                                withAlpha(LV_MUTED, eOpac));
                        drawScaledText(ctx, Component.literal(entry.label), ex + 20, drawY + 13,
                                withAlpha(LV_TEXT, eOpac));
                    } else {
                        drawScaledText(ctx, Component.literal(entry.label), ex + 12, drawY + 13,
                                withAlpha(LV_TEXT, eOpac));
                    }

                    renderToggle(ctx, entry, entry.getter.get(), ex + ew - 44, drawY + 9,
                            false, dtMillis, timeSec);
                }
                entryY += 38;
            }
        }
        ctx.disableScissor();

        // ======= SCROLLBAR =======
        int totalH = totalContentHeight();
        int visH = guiHeight - headerH - 10;
        if (totalH > visH + 4) {
            float frac = Math.abs(scrollCurrent) / Math.max(1f, totalH - visH);
            int sbH = Math.max(24, (int) ((float) visH / totalH * (visH - 8)));
            int sbY = startY + headerH + 4 + (int) (frac * (visH - sbH - 8));
            int sbX = startX + guiWidth - 7;

            long idleTime = now - lastScrollTime;
            float sbAlpha = idleTime < 400 ? 1.0f : clamp(1f - ((idleTime - 400) / 300f), 0.25f, 1.0f);

            ctx.fill(sbX, startY + headerH + 4, sbX + 3, startY + guiHeight - 4,
                    withAlpha(0xFFFFFFFF, (int) (0.06f * sbAlpha * 255)));
            drawRoundedRect(ctx, sbX, sbY, 3, sbH,
                    withAlpha(LV_ACCENT, (int) (0.92f * sbAlpha * 255)), 2);
        }

        // ======= HEADER =======
        drawScaledText(ctx, Component.literal(currentCategory),
                panelX + 16, startY + 14, LV_TEXT, 1.0f + (LiveModClient.textScale - 1.0f) * 0.4f);
        drawScaledText(ctx, Component.literal(getSub(currentCategory)),
                panelX + 16, startY + 26, LV_MUTED, 1.0f + (LiveModClient.textScale - 1.0f) * 0.4f);

        // ======= ANIMATED PANEL BORDER =======
        drawRoundedHollowRect(ctx, startX, startY, guiWidth, guiHeight,
                withAlpha(LV_BORDER, 0xD1), 10);
        drawRoundedHollowRect(ctx, startX + 1, startY + 1, guiWidth - 2, guiHeight - 2,
                withAlpha(0xFFFFFFFF, 0x0B), 9);

        float borderPulse = (float) ((Math.sin(timeSec * 1.8 * Math.PI) + 1f) * 0.5f);
        float hotAlpha = 0.14f + borderPulse * 0.10f;
        drawRoundedHollowRect(ctx, startX, startY, guiWidth, guiHeight,
                withAlpha(LV_ACCENT_HOT, (int) (hotAlpha * 255)), 10);
        float glowAlpha = 0.24f + borderPulse * 0.20f;
        drawRoundedHollowRect(ctx, startX + 1, startY + 1, guiWidth - 2, guiHeight - 2,
                withAlpha(LV_ACCENT_GLOW, (int) (glowAlpha * 255 * 0.8f)), 9);

        // ======= CLOSE BUTTON =======
        int cw = 20, ch = 20;
        int cx = startX + guiWidth - cw - 10, cy = startY + 13;
        boolean cHov = isIn(mouseX, mouseY, cx, cy, cw, ch);
        if (cHov) {
            drawRoundedRect(ctx, cx - 2, cy - 2, cw + 4, ch + 4,
                    withAlpha(0xFFF05A68, 0x18), 6);
        }
        drawRoundedRect(ctx, cx, cy, cw, ch,
                withAlpha(LV_BTN_SURFACE, cHov ? 0xBB : 0x60), 5);
        drawRoundedHollowRect(ctx, cx, cy, cw, ch,
                withAlpha(cHov ? 0xFFF05A68 : LV_BORDER, cHov ? 0x80 : 0x33), 5);
        ctx.text(this.font, Component.literal("x"), cx + 6, cy + 6,
                cHov ? 0xFFFFFFFF : LV_MUTED);

        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private String getSub(String cat) {
        if (cat.equals("General"))
            return "Automation & core module controls";
        if (cat.equals("Party"))
            return "Management for party interactions";
        if (cat.equals("Dungeons"))
            return "Floor tracking and flex channels";
        if (cat.equals("Cosmetics"))
            return "Free size, halo, wings & live sync";
        if (cat.equals("Appearance"))
            return "GUI scale, theme & color settings";
        return "Combat alerts and auto-swaps";
    }

    // ======= TOGGLE =======
    private void renderToggle(GuiGraphicsExtractor ctx, ConfigEntry entry, boolean val,
            int x, int y, boolean disabled, float dtMillis, float timeSec) {
        int w = 30, h = 14;
        float tgt = val ? 1f : 0f;

        if (entry.toggleAnim < 0)
            entry.toggleAnim = tgt;
        if (Math.abs(tgt - entry.toggleAnim) > 0.001f) {
            entry.toggleAnim = moveTowards(entry.toggleAnim, tgt, dtMillis / 180f);
        }

        if (val && !disabled) {
            entry.glowPulse = clamp(entry.glowPulse + dtMillis / 400f, 0f, 1f);
        } else {
            entry.glowPulse = clamp(entry.glowPulse - dtMillis / 300f, 0f, 1f);
        }

        float easedToggle = easeOutBack(entry.toggleAnim);

        if (entry.glowPulse > 0.01f) {
            float gP = (float) (0.5 + Math.sin(timeSec * Math.PI) * 0.3) * entry.glowPulse;
            drawRoundedRect(ctx, x - 2, y - 2, w + 4, h + 4,
                    withAlpha(LV_ACCENT, (int) (gP * 30)), (h + 4) / 2);
        }

        int trackColor = disabled ? withAlpha(LV_TOGGLE_OFF, 0x44)
                : lerpArgb(LV_TOGGLE_OFF, LV_ACCENT, clamp(entry.toggleAnim, 0f, 1f));
        drawRoundedRect(ctx, x, y, w, h, trackColor, h / 2);

        drawRoundedHollowRect(ctx, x, y, w, h,
                withAlpha(LV_BORDER, disabled ? 0x33 : 0x8C), h / 2);

        int hs = h - 3;
        int hx = Math.round((x + 2) + (w - hs - 3) * clamp(easedToggle, 0f, 1f));

        int expand = 0;
        if (entry.toggleAnim > 0 && entry.toggleAnim < 1) {
            expand = (int) (Math.sin(entry.toggleAnim * Math.PI) * 2);
        }

        drawRoundedRect(ctx, hx - expand / 2, y + 2 - expand / 2, hs + expand, hs + expand,
                disabled ? LV_DISABLED : LV_KNOB, (hs + expand) / 2);
    }

    // ==================== INTERACTION ====================

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (isClosing)
            return false;

        int mx = (int) click.x();
        int my = (int) click.y();

        if (click.button() == 0) {
            int cx = (this.width - baseGuiWidth) / 2 + baseGuiWidth - 30;
            int cy = (this.height - baseGuiHeight) / 2 + 13;
            if (isIn(mx, my, cx, cy, 20, 20)) {
                this.onClose();
                return true;
            }

            int headerH = 46;
            int startX = (this.width - baseGuiWidth) / 2;
            int startY = (this.height - baseGuiHeight) / 2;
            int catY = startY + headerH + 12;

            for (String cat : categories) {
                if (isIn(mx, my, startX + 10, catY, sidebarWidth - 20, 21)) {
                    if (!cat.equals(currentCategory)) {
                        currentCategory = cat;
                        buildEntries();
                    }
                    return true;
                }
                catY += 24;
            }

            int panelX = startX + sidebarWidth;
            int panelW = baseGuiWidth - sidebarWidth;
            if (my > startY + headerH && my < startY + baseGuiHeight - 4) {
                int ey = startY + headerH + 10 + Math.round(scrollCurrent);

                for (ConfigEntry e : activeEntries) {
                    if (e.isHeader) {
                        ey += 22;
                        continue;
                    }
                    if (e.isSpecial) {
                        // Handle special entry clicks
                        if ("scale".equals(e.specialType)) {
                            int ex = panelX + 12;
                            int ew = panelW - 22;
                            int centerXPos = ex + ew / 2;
                            String scaleStr = String.format("%.0f%%", LiveModClient.guiScale * 100);
                            int valW = this.font.width(scaleStr);
                            int btnW = 22, btnH = 16;
                            int minBtnX = centerXPos - valW / 2 - btnW - 8;
                            int btnY = ey + 19;
                            int plusBtnX = centerXPos + valW / 2 + 8;

                            // [-] button
                            if (isIn(mx, my, minBtnX, btnY, btnW, btnH)) {
                                LiveModClient.guiScale = Math
                                        .round(Math.max(0.6f, LiveModClient.guiScale - 0.1f) * 10.0f) / 10.0f;
                                LiveModClient.saveConfig();
                                this.init();
                                return true;
                            }
                            // [+] button
                            if (isIn(mx, my, plusBtnX, btnY, btnW, btnH)) {
                                LiveModClient.guiScale = Math
                                        .round(Math.min(2.0f, LiveModClient.guiScale + 0.1f) * 10.0f) / 10.0f;
                                LiveModClient.saveConfig();
                                this.init();
                                return true;
                            }
                        } else if ("textScale".equals(e.specialType)) {
                            int ex = panelX + 12;
                            int ew = panelW - 22;
                            int centerXPos = ex + ew / 2;
                            String scaleStr = String.format("%.0f%%", LiveModClient.textScale * 100);
                            int valW = this.font.width(scaleStr);
                            int btnW = 22, btnH = 16;
                            int minBtnX = centerXPos - valW / 2 - btnW - 8;
                            int btnY = ey + 19;
                            int plusBtnX = centerXPos + valW / 2 + 8;

                            // [-] button
                            if (isIn(mx, my, minBtnX, btnY, btnW, btnH)) {
                                LiveModClient.textScale = Math
                                        .round(Math.max(0.6f, LiveModClient.textScale - 0.1f) * 10.0f) / 10.0f;
                                LiveModClient.saveConfig();
                                return true;
                            }
                            // [+] button
                            if (isIn(mx, my, plusBtnX, btnY, btnW, btnH)) {
                                LiveModClient.textScale = Math
                                        .round(Math.min(2.0f, LiveModClient.textScale + 0.1f) * 10.0f) / 10.0f;
                                LiveModClient.saveConfig();
                                return true;
                            }
                        } else if ("theme".equals(e.specialType)) {
                            int ex = panelX + 12;
                            int ew = panelW - 22;
                            int tBtnW = (ew - 40) / THEME_NAMES.length;
                            int tBtnY = ey + 18;
                            for (int t = 0; t < THEME_NAMES.length; t++) {
                                int tBtnX = ex + 12 + t * (tBtnW + 4);
                                if (isIn(mx, my, tBtnX, tBtnY, tBtnW, 16)) {
                                    LiveModClient.guiTheme = t;
                                    applyTheme(t);
                                    LiveModClient.saveConfig();
                                    return true;
                                }
                            }
                        } else if (e.specialType != null && e.specialType.startsWith("cosmetic")) {
                            int ex = panelX + 12;
                            int ew = panelW - 22;
                            if (handleCosmeticSpecialClick(e.specialType, ex, ey, ew, mx, my)) {
                                return true;
                            }
                        }
                        ey += 44;
                        continue;
                    }
                    if (e.isChild) {
                        float col = e.expandAnim;
                        int allocH = (int) (34 * col);
                        if (col > 0.05f && e.parent != null && e.parent.getter.get()) {
                            if (isIn(mx, my, panelX + 24, ey, panelW - 36, 30)) {
                                e.setter.accept(!e.getter.get());
                                LiveModClient.saveConfig();
                                return true;
                            }
                        }
                        ey += allocH;
                    } else {
                        if (isIn(mx, my, panelX + 12, ey, panelW - 22, 34)) {
                            e.setter.accept(!e.getter.get());
                            LiveModClient.saveConfig();
                            return true;
                        }
                        ey += 38;
                    }
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isClosing)
            return false;
        int startX = (this.width - baseGuiWidth) / 2;
        int startY = (this.height - baseGuiHeight) / 2;
        int panelX = startX + sidebarWidth;

        if (mouseX >= panelX && mouseX <= startX + baseGuiWidth && mouseY >= startY + 46
                && mouseY <= startY + baseGuiHeight) {
            int maxScroll = Math.max(0, totalContentHeight() - (baseGuiHeight - 46 - 10));
            if (maxScroll > 0) {
                scrollTarget += (float) (scrollY * 40.0);
                if (scrollTarget > 0)
                    scrollTarget = 0;
                if (scrollTarget < -maxScroll)
                    scrollTarget = -maxScroll;
                lastScrollTime = System.currentTimeMillis();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final String[] SCALE_BTNS = {"-", "0.5x", "1.0x", "1.5x", "Flip", "+"};
    private static final String[] BADGE_LABELS = {"Off", "LiveVA", "VIP", "PRO", "Heart"};

    private void drawMiniPillBtn(GuiGraphicsExtractor ctx, int x, int y, int w, int h, String label, boolean active, int mouseX, int mouseY, int eOpac) {
        boolean hov = isIn(mouseX, mouseY, x, y, w, h);
        drawRoundedRect(ctx, x, y, w, h, withAlpha(active ? LV_ACCENT : LV_BTN_SURFACE, active ? 0x66 : (hov ? 0xCC : 0x88)), 4);
        drawRoundedHollowRect(ctx, x, y, w, h, withAlpha(active ? LV_ACCENT : LV_BORDER, (active || hov) ? 0xCC : 0x55), 4);
        int tw = this.font.width(label);
        ctx.text(this.font, Component.literal(label), x + (w - tw) / 2, y + (h - 8) / 2,
                withAlpha(active ? 0xFFFFFFFF : (hov ? LV_TEXT : LV_MUTED), eOpac));
    }

    private void renderCosmeticSpecialCard(GuiGraphicsExtractor ctx, String type, int ex, int drawY, int ew, int mouseX, int mouseY, int eOpac) {
        CosmeticData d = CosmeticManager.selfCosmetics;
        if ("cosmeticScale".equals(type)) {
            String val = String.format(Locale.ROOT, "%.1fx%s", Math.abs(d.sizeY), d.isFlipped() ? " (FLIP)" : "");
            ctx.text(this.font, Component.literal("Body Scale: "), ex + 12, drawY + 6, withAlpha(LV_TEXT, eOpac));
            ctx.text(this.font, Component.literal(val), ex + 12 + this.font.width("Body Scale: "), drawY + 6, withAlpha(LV_ACCENT, eOpac));

            int gap = 4;
            int btnW = (ew - 20 - gap * (SCALE_BTNS.length - 1)) / SCALE_BTNS.length;
            int btnY = drawY + 18;
            for (int i = 0; i < SCALE_BTNS.length; i++) {
                int bx = ex + 10 + i * (btnW + gap);
                boolean active = ("0.5x".equals(SCALE_BTNS[i]) && Math.abs(Math.abs(d.sizeY) - 0.5f) < 0.05f && !d.isFlipped())
                        || ("1.0x".equals(SCALE_BTNS[i]) && !d.hasCustomSize())
                        || ("1.5x".equals(SCALE_BTNS[i]) && Math.abs(Math.abs(d.sizeY) - 1.5f) < 0.05f && !d.isFlipped())
                        || ("Flip".equals(SCALE_BTNS[i]) && d.isFlipped());
                drawMiniPillBtn(ctx, bx, btnY, btnW, 15, SCALE_BTNS[i], active, mouseX, mouseY, eOpac);
            }
        } else if ("cosmeticHalo".equals(type)) {
            ctx.text(this.font, Component.literal("3D Halo"), ex + 12, drawY + 6, withAlpha(LV_TEXT, eOpac));
            drawMiniPillBtn(ctx, ex + ew - 46, drawY + 4, 36, 13, d.showHalo ? "ON" : "OFF", d.showHalo, mouseX, mouseY, eOpac);

            int count = CosmeticManager.HALO_COLOR_VALUES.length;
            int gap = 5;
            int swW = (ew - 20 - gap * (count - 1)) / count;
            int swY = drawY + 20;
            for (int i = 0; i < count; i++) {
                int sx = ex + 10 + i * (swW + gap);
                int col = CosmeticManager.HALO_COLOR_VALUES[i];
                boolean active = (d.haloColor & 0xFFFFFF) == (col & 0xFFFFFF);
                boolean hov = isIn(mouseX, mouseY, sx, swY, swW, 13);
                drawRoundedRect(ctx, sx, swY, swW, 13, withAlpha(col, (active || hov) ? 235 : 155), 3);
                if (active) {
                    drawRoundedHollowRect(ctx, sx - 1, swY - 1, swW + 2, 15, withAlpha(0xFFFFFFFF, eOpac), 4);
                }
            }
        } else if ("cosmeticWings".equals(type)) {
            ctx.text(this.font, Component.literal("Dragon Wings"), ex + 12, drawY + 6, withAlpha(LV_TEXT, eOpac));
            drawMiniPillBtn(ctx, ex + ew - 46, drawY + 4, 36, 13, d.showWings ? "ON" : "OFF", d.showWings, mouseX, mouseY, eOpac);

            String wStr = String.format(Locale.ROOT, "%.1fx", d.wingsScale);
            int valW = this.font.width(wStr);
            int center = ex + ew / 2;
            ctx.text(this.font, Component.literal(wStr), center - valW / 2, drawY + 22, withAlpha(LV_ACCENT, eOpac));
            drawMiniPillBtn(ctx, center - valW / 2 - 30, drawY + 19, 22, 15, "-", false, mouseX, mouseY, eOpac);
            drawMiniPillBtn(ctx, center + valW / 2 + 8, drawY + 19, 22, 15, "+", false, mouseX, mouseY, eOpac);
        } else if ("cosmeticNameColor".equals(type)) {
            boolean isAnim = TextReplacer.isAnimatedColor(d.nameColor);
            ctx.enableScissor(ex + 10, drawY + 2, ex + ew - 60, drawY + 18);
            ctx.text(this.font, Component.literal("Name Color: "), ex + 12, drawY + 6, withAlpha(LV_TEXT, eOpac));
            ctx.text(this.font, CosmeticManager.buildStyledNamePreview(d),
                    ex + 12 + this.font.width("Name Color: "), drawY + 6, withAlpha(0xFFFFFFFF, eOpac));
            ctx.disableScissor();
            drawMiniPillBtn(ctx, ex + ew - 56, drawY + 4, 46, 13, isAnim ? "Anim ON" : "Anim", isAnim, mouseX, mouseY, eOpac);

            int count = CosmeticManager.NAME_COLOR_VALUES.length;
            int gap = 5;
            int swW = (ew - 20 - gap * (count - 1)) / count;
            int swY = drawY + 20;
            String curBase = TextReplacer.stripAnimPrefix(d.nameColor != null ? d.nameColor : "");
            for (int i = 0; i < count; i++) {
                int sx = ex + 10 + i * (swW + gap);
                String val = CosmeticManager.NAME_COLOR_VALUES[i];
                boolean active = (i == 0) ? curBase.isEmpty() : val.equalsIgnoreCase(curBase);
                boolean hov = isIn(mouseX, mouseY, sx, swY, swW, 13);
                if (i == 0) {
                    drawMiniPillBtn(ctx, sx, swY, swW, 13, "Off", active, mouseX, mouseY, eOpac);
                } else {
                    int col = CosmeticManager.NAME_COLOR_SWATCH[i];
                    if ("rainbow".equals(val)) {
                        drawHorizontalGradient(ctx, sx, swY, swW / 2, 13,
                                withAlpha(0xFFFF5555, (active || hov) ? 235 : 165),
                                withAlpha(0xFF55FF55, (active || hov) ? 235 : 165));
                        drawHorizontalGradient(ctx, sx + swW / 2, swY, swW - swW / 2, 13,
                                withAlpha(0xFF55FF55, (active || hov) ? 235 : 165),
                                withAlpha(0xFFAA55FF, (active || hov) ? 235 : 165));
                    } else {
                        drawRoundedRect(ctx, sx, swY, swW, 13, withAlpha(col, (active || hov) ? 235 : 155), 3);
                    }
                    if (active) {
                        drawRoundedHollowRect(ctx, sx - 1, swY - 1, swW + 2, 15, withAlpha(0xFFFFFFFF, eOpac), 4);
                    }
                }
            }
        } else if ("cosmeticTextStyle".equals(type)) {
            ctx.text(this.font, Component.literal("Style: "), ex + 12, drawY + 6, withAlpha(LV_TEXT, eOpac));
            int px = ex + 12 + this.font.width("Style: ");
            Component prev = CosmeticManager.buildStyledNamePreview(d);
            ctx.text(this.font, prev, px, drawY + 6, withAlpha(0xFFFFFFFF, eOpac));
            if (d.hideRank || CosmeticManager.hideAllHypixelRanks) {
                String tag = CosmeticManager.hideAllHypixelRanks ? " (No All Ranks)" : " (No My Rank)";
                ctx.text(this.font, Component.literal(tag), px + this.font.width(prev), drawY + 6, withAlpha(LV_MUTED, eOpac));
            }

            String[] styleBtns = {"Bold", "Italic", "No My Rank", "No All Ranks"};
            boolean[] styleStates = {d.nameBold, d.nameItalic, d.hideRank, CosmeticManager.hideAllHypixelRanks};
            int gap = 4;
            int totalW = ew - 20 - gap * 3;
            int w0 = totalW * 18 / 100;
            int w1 = totalW * 18 / 100;
            int w2 = totalW * 32 / 100;
            int w3 = totalW - w0 - w1 - w2;
            int[] ws = {w0, w1, w2, w3};
            int bx = ex + 10;
            int by = drawY + 18;
            for (int i = 0; i < 4; i++) {
                drawMiniPillBtn(ctx, bx, by, ws[i], 15, styleBtns[i], styleStates[i], mouseX, mouseY, eOpac);
                bx += ws[i] + gap;
            }
        } else if ("cosmeticBadge".equals(type)) {
            String cur = (d.badgeText == null || d.badgeText.isEmpty()) ? "None" : d.badgeText.replace("&", "§");
            ctx.text(this.font, Component.literal("NameTag: "), ex + 12, drawY + 6, withAlpha(LV_TEXT, eOpac));
            ctx.text(this.font, Component.literal(cur), ex + 12 + this.font.width("NameTag: "), drawY + 6, withAlpha(LV_ACCENT, eOpac));

            int gap = 4;
            int btnW = (ew - 20 - gap * (BADGE_LABELS.length - 1)) / BADGE_LABELS.length;
            int btnY = drawY + 18;
            for (int i = 0; i < BADGE_LABELS.length; i++) {
                int bx = ex + 10 + i * (btnW + gap);
                boolean active = CosmeticManager.BADGE_PRESETS[i].equals(d.badgeText);
                drawMiniPillBtn(ctx, bx, btnY, btnW, 15, BADGE_LABELS[i], active, mouseX, mouseY, eOpac);
            }
        } else if ("cosmeticSync".equals(type)) {
            ctx.text(this.font, Component.literal("Cloud Sync: "), ex + 12, drawY + 6, withAlpha(LV_TEXT, eOpac));
            ctx.text(this.font, Component.literal(CosmeticManager.lastSyncStatus), ex + 12 + this.font.width("Cloud Sync: "), drawY + 6, withAlpha(LV_SUCCESS, eOpac));

            int halfW = (ew - 26) / 2;
            drawMiniPillBtn(ctx, ex + 10, drawY + 19, halfW, 15, "Save & Sync Live", true, mouseX, mouseY, eOpac);
            drawMiniPillBtn(ctx, ex + 16 + halfW, drawY + 19, halfW, 15, "Refresh Players", false, mouseX, mouseY, eOpac);
        }
    }

    private boolean handleCosmeticSpecialClick(String type, int ex, int ey, int ew, int mx, int my) {
        CosmeticData d = CosmeticManager.selfCosmetics;
        if ("cosmeticScale".equals(type)) {
            int gap = 4;
            int btnW = (ew - 20 - gap * (SCALE_BTNS.length - 1)) / SCALE_BTNS.length;
            int btnY = ey + 18;
            for (int i = 0; i < SCALE_BTNS.length; i++) {
                int bx = ex + 10 + i * (btnW + gap);
                if (isIn(mx, my, bx, btnY, btnW, 15)) {
                    float sign = d.isFlipped() ? -1f : 1f;
                    switch (SCALE_BTNS[i]) {
                        case "-" -> {
                            float mag = Math.max(0.3f, Math.abs(d.sizeY) - 0.1f);
                            d.sizeX = mag; d.sizeZ = mag; d.sizeY = mag * sign;
                        }
                        case "+" -> {
                            float mag = Math.min(2.2f, Math.abs(d.sizeY) + 0.1f);
                            d.sizeX = mag; d.sizeZ = mag; d.sizeY = mag * sign;
                        }
                        case "0.5x" -> { d.sizeX = 0.5f; d.sizeY = 0.5f; d.sizeZ = 0.5f; }
                        case "1.0x" -> { d.sizeX = 1.0f; d.sizeY = 1.0f; d.sizeZ = 1.0f; }
                        case "1.5x" -> { d.sizeX = 1.5f; d.sizeY = 1.5f; d.sizeZ = 1.5f; }
                        case "Flip" -> d.sizeY = -d.sizeY;
                    }
                    d.clampSafe();
                    CosmeticManager.saveLocalOnly();
                    cosmeticsDirty = true;
                    return true;
                }
            }
        } else if ("cosmeticHalo".equals(type)) {
            if (isIn(mx, my, ex + ew - 46, ey + 4, 36, 13)) {
                d.showHalo = !d.showHalo;
                CosmeticManager.saveLocalOnly();
                cosmeticsDirty = true;
                return true;
            }
            int count = CosmeticManager.HALO_COLOR_VALUES.length;
            int gap = 5;
            int swW = (ew - 20 - gap * (count - 1)) / count;
            int swY = ey + 20;
            for (int i = 0; i < count; i++) {
                int sx = ex + 10 + i * (swW + gap);
                if (isIn(mx, my, sx, swY, swW, 13)) {
                    d.haloColor = CosmeticManager.HALO_COLOR_VALUES[i];
                    d.showHalo = true;
                    CosmeticManager.saveLocalOnly();
                    cosmeticsDirty = true;
                    return true;
                }
            }
        } else if ("cosmeticWings".equals(type)) {
            if (isIn(mx, my, ex + ew - 46, ey + 4, 36, 13)) {
                d.showWings = !d.showWings;
                CosmeticManager.saveLocalOnly();
                cosmeticsDirty = true;
                return true;
            }
            String wStr = String.format(Locale.ROOT, "%.1fx", d.wingsScale);
            int valW = this.font.width(wStr);
            int center = ex + ew / 2;
            if (isIn(mx, my, center - valW / 2 - 30, ey + 19, 22, 15)) {
                d.wingsScale = Math.max(0.4f, d.wingsScale - 0.1f);
                d.showWings = true;
                d.clampSafe();
                CosmeticManager.saveLocalOnly();
                cosmeticsDirty = true;
                return true;
            }
            if (isIn(mx, my, center + valW / 2 + 8, ey + 19, 22, 15)) {
                d.wingsScale = Math.min(2.0f, d.wingsScale + 0.1f);
                d.showWings = true;
                d.clampSafe();
                CosmeticManager.saveLocalOnly();
                cosmeticsDirty = true;
                return true;
            }
        } else if ("cosmeticNameColor".equals(type)) {
            if (isIn(mx, my, ex + ew - 56, ey + 4, 46, 13)) {
                d.nameColor = TextReplacer.toggleAnimatedColor(d.nameColor);
                d.clampSafe();
                CosmeticManager.saveLocalOnly();
                cosmeticsDirty = true;
                return true;
            }
            int count = CosmeticManager.NAME_COLOR_VALUES.length;
            int gap = 5;
            int swW = (ew - 20 - gap * (count - 1)) / count;
            int swY = ey + 20;
            for (int i = 0; i < count; i++) {
                int sx = ex + 10 + i * (swW + gap);
                if (isIn(mx, my, sx, swY, swW, 13)) {
                    d.nameColor = (i == 0) ? ""
                            : TextReplacer.setAnimatedColor(CosmeticManager.NAME_COLOR_VALUES[i], TextReplacer.isAnimatedColor(d.nameColor));
                    d.clampSafe();
                    CosmeticManager.saveLocalOnly();
                    cosmeticsDirty = true;
                    return true;
                }
            }
        } else if ("cosmeticTextStyle".equals(type)) {
            int gap = 4;
            int totalW = ew - 20 - gap * 3;
            int w0 = totalW * 18 / 100;
            int w1 = totalW * 18 / 100;
            int w2 = totalW * 32 / 100;
            int w3 = totalW - w0 - w1 - w2;
            int[] ws = {w0, w1, w2, w3};
            int bx = ex + 10;
            int by = ey + 18;
            for (int i = 0; i < 4; i++) {
                if (isIn(mx, my, bx, by, ws[i], 15)) {
                    if (i == 0) {
                        d.nameBold = !d.nameBold;
                        d.clampSafe();
                        CosmeticManager.saveLocalOnly();
                        cosmeticsDirty = true;
                    } else if (i == 1) {
                        d.nameItalic = !d.nameItalic;
                        d.clampSafe();
                        CosmeticManager.saveLocalOnly();
                        cosmeticsDirty = true;
                    } else if (i == 2) {
                        d.hideRank = !d.hideRank;
                        d.clampSafe();
                        CosmeticManager.saveLocalOnly();
                        cosmeticsDirty = true;
                    } else {
                        CosmeticManager.hideAllHypixelRanks = !CosmeticManager.hideAllHypixelRanks;
                        LiveModClient.saveConfig();
                        CosmeticManager.rebuildTextReplacer();
                    }
                    return true;
                }
                bx += ws[i] + gap;
            }
        } else if ("cosmeticBadge".equals(type)) {
            int gap = 4;
            int btnW = (ew - 20 - gap * (BADGE_LABELS.length - 1)) / BADGE_LABELS.length;
            int btnY = ey + 18;
            for (int i = 0; i < BADGE_LABELS.length; i++) {
                int bx = ex + 10 + i * (btnW + gap);
                if (isIn(mx, my, bx, btnY, btnW, 15)) {
                    d.badgeText = CosmeticManager.BADGE_PRESETS[i];
                    CosmeticManager.saveLocalOnly();
                    cosmeticsDirty = true;
                    return true;
                }
            }
        } else if ("cosmeticSync".equals(type)) {
            int halfW = (ew - 26) / 2;
            if (isIn(mx, my, ex + 10, ey + 19, halfW, 15)) {
                cosmeticsDirty = false;
                CosmeticManager.saveAndSyncSelf();
                return true;
            }
            if (isIn(mx, my, ex + 16 + halfW, ey + 19, halfW, 15)) {
                CosmeticManager.fetchAllAsync(true);
                return true;
            }
        }
        return false;
    }

    // ==================== STATIC UTILITIES ====================

    private static boolean isIn(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Math.max(0, Math.min(255, alpha))) << 24);
    }

    private static int lerpArgb(int c0, int c1, float t) {
        float f = Math.max(0f, Math.min(1f, t));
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

    private static void drawRoundedRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
            int color, int radius) {
        if (w <= 0 || h <= 0)
            return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        ctx.fill(x + r, y, x + w - r, y + h, color);
        ctx.fill(x, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int ins = cornerInset(i, r);
            ctx.fill(x + ins, y + i, x + w - ins, y + i + 1, color);
            ctx.fill(x + ins, y + h - i - 1, x + w - ins, y + h - i, color);
        }
    }

    private static void drawRoundedHollowRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
            int color, int radius) {
        if (w <= 1 || h <= 1)
            return;
        if (radius <= 0) {
            drawHollowRect(ctx, x, y, w, h, color);
            return;
        }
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
