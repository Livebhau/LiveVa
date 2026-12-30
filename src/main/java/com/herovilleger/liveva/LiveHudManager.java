package com.herovilleger.liveva;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Modular HUD overlay manager for LiveVA with persistent positions, scales, and toggles.
 * Editable visually via /va hud (HudEditorScreen).
 */
public final class LiveHudManager {

    private static final Path HUD_CONFIG_FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("liveva_hud.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long RNG_HUD_DURATION_MS = 5_000L;
    private static final long PRICE_WATCH_HUD_DURATION_MS = 7_500L;

    public static final class HudWidget {
        public final String id;
        public final String displayName;
        public final int defaultX;
        public final int defaultY;
        public final boolean defaultEnabled;

        public int x;
        public int y;
        public float scale = 1.0f;
        public boolean enabled;

        // Last rendered unscaled dimensions (used by HudEditorScreen for hit testing)
        public int lastW = 140;
        public int lastH = 26;

        public HudWidget(String id, String displayName, int defaultX, int defaultY, boolean defaultEnabled) {
            this.id = id;
            this.displayName = displayName;
            this.defaultX = defaultX;
            this.defaultY = defaultY;
            this.defaultEnabled = defaultEnabled;
            this.x = defaultX;
            this.y = defaultY;
            this.enabled = defaultEnabled;
        }

        public void reset() {
            this.x = defaultX;
            this.y = defaultY;
            this.scale = 1.0f;
            this.enabled = defaultEnabled;
        }
    }

    private static final Map<String, HudWidget> WIDGETS = new LinkedHashMap<>();
    private static boolean registered = false;

    // Live RNG Drop & Dungeon Profit HUD state
    private static volatile String activeRngTitle = "";
    private static volatile String activeRngItem = "";
    private static volatile String activeRngProfit = "";
    private static volatile long activeRngExpiresAtMs = 0L;

    // Live Price Watchdog Alert HUD state
    private static volatile String activeWatchTitle = "";
    private static volatile String activeWatchItem = "";
    private static volatile String activeWatchTarget = "";
    private static volatile long activeWatchExpiresAtMs = 0L;

    static {
        WIDGETS.put("downtime", new HudWidget("downtime", "Downtime (!dt) Queue", 8, 8, true));
        WIDGETS.put("rng_profit", new HudWidget("rng_profit", "Dungeon RNG & Profit Alert", 8, 44, true));
        WIDGETS.put("price_watch", new HudWidget("price_watch", "Price Watchdog Alert", 8, 104, true));
    }

    private LiveHudManager() {}

    public static List<HudWidget> getWidgets() {
        return new ArrayList<>(WIDGETS.values());
    }

    public static HudWidget getWidget(String id) {
        return WIDGETS.get(id);
    }

    public static void triggerRngHud(String titleLine, String itemLine, String profitLine) {
        activeRngTitle = titleLine != null ? titleLine : "";
        activeRngItem = itemLine != null ? itemLine : "";
        activeRngProfit = profitLine != null ? profitLine : "";
        activeRngExpiresAtMs = System.currentTimeMillis() + RNG_HUD_DURATION_MS;
    }

    public static void triggerPriceWatchHud(String itemName, String currentPriceStr, String operator, String targetPriceStr) {
        activeWatchTitle = "§6§l★ PRICE ALERT ★";
        activeWatchItem = "§b" + (itemName != null ? itemName : "Item") + " §7➔ §a§l" + (currentPriceStr != null ? currentPriceStr : "?");
        activeWatchTarget = "§7Target: §e" + (operator != null ? operator : "<=") + " " + (targetPriceStr != null ? targetPriceStr : "");
        activeWatchExpiresAtMs = System.currentTimeMillis() + PRICE_WATCH_HUD_DURATION_MS;
    }

    public static void init() {
        if (registered) return;
        registered = true;
        loadConfig();

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.MISC_OVERLAYS,
                Identifier.fromNamespaceAndPath("liveva", "custom_hud_overlays"),
                (ctx, tickCounter) -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc == null || mc.player == null) return;
                    if (mc.gui.screen() instanceof HudEditorScreen) return;
                    renderAll(ctx, mc, false);
                }
        );
    }

    public static void renderAll(GuiGraphicsExtractor ctx, Minecraft mc, boolean editorPreview) {
        Font font = mc.font;
        for (HudWidget w : WIDGETS.values()) {
            if (!editorPreview && !w.enabled) continue;
            List<String> lines = buildLinesFor(w.id, mc, editorPreview);
            if (lines.isEmpty()) continue;
            renderWidgetCard(ctx, font, w, lines, editorPreview, false);
        }
    }

    public static void renderWidgetCard(GuiGraphicsExtractor ctx, Font font, HudWidget w,
            List<String> lines, boolean editorPreview, boolean highlighted) {
        int maxW = 0;
        for (String line : lines) {
            maxW = Math.max(maxW, font.width(line));
        }
        int padX = 8;
        int padY = 6;
        int lineH = 11;
        int boxW = Math.max(90, maxW + padX * 2 + 2);
        int boxH = lines.size() * lineH + padY * 2 - 2;
        w.lastW = boxW;
        w.lastH = boxH;

        float s = Math.max(0.60f, Math.min(2.00f, w.scale));
        ctx.pose().pushMatrix();
        ctx.pose().translate(w.x, w.y);
        ctx.pose().scale(s, s);

        if (editorPreview) {
            boolean isRng = "rng_profit".equals(w.id);
            boolean isWatch = "price_watch".equals(w.id);
            int bg = highlighted ? 0x3300FFAA : (w.enabled ? 0x22000000 : 0x44331018);
            int border = highlighted ? 0xFF00FFAA : (w.enabled ? (isRng ? 0x88FACC15 : (isWatch ? 0x8834D399 : 0x8838BDF8)) : 0xAAEF4444);
            ctx.fill(0, 0, boxW, boxH, bg);
            ctx.fill(0, 0, boxW, 1, border);
            ctx.fill(0, boxH - 1, boxW, boxH, border);
            ctx.fill(0, 0, 1, boxH, border);
            ctx.fill(boxW - 1, 0, boxW, boxH, border);
        } else if ("price_watch".equals(w.id)) {
            // Clean compact glass backdrop + accent bar when Price Watch Alert fires live
            ctx.fill(0, 0, boxW, boxH, 0xB807131B);
            ctx.fill(0, 0, 2, boxH, 0xFFFBBF24);
            ctx.fill(2, 0, boxW, 1, 0x5534D399);
            ctx.fill(2, boxH - 1, boxW, boxH, 0x551E5A6E);
        }

        int ty = padY;
        for (String line : lines) {
            ctx.text(font, line, padX + 2, ty, 0xFFFFFFFF, true);
            ty += lineH;
        }
        ctx.pose().popMatrix();
    }

    public static List<String> buildLinesFor(String id, Minecraft mc, boolean editorPreview) {
        List<String> lines = new ArrayList<>();
        switch (id) {
            case "downtime" -> {
                List<String> reqs = DowntimeManager.getFormattedSummaryList();
                if (!reqs.isEmpty()) {
                    lines.add("§6§l⏸ DT Queued (" + reqs.size() + "):");
                    for (String r : reqs) {
                        lines.add("§e• §f" + r);
                    }
                } else if (editorPreview) {
                    lines.add("§6§l⏸ DT Queued (Preview)");
                    lines.add("§e• §fPlayer (2m)");
                }
            }
            case "rng_profit" -> {
                long now = System.currentTimeMillis();
                if (now < activeRngExpiresAtMs && !activeRngTitle.isEmpty()) {
                    lines.add(activeRngTitle);
                    if (!activeRngItem.isEmpty()) lines.add(activeRngItem);
                    if (!activeRngProfit.isEmpty()) lines.add(activeRngProfit);
                } else if (editorPreview) {
                    lines.add("§6§l★ RNG DROP! ★ §7[Bedrock Chest]");
                    lines.add("§bNecron's Handle (750M)");
                    lines.add("§7Profit: §a+715M coins");
                }
            }
            case "price_watch" -> {
                long now = System.currentTimeMillis();
                if (now < activeWatchExpiresAtMs && !activeWatchTitle.isEmpty()) {
                    lines.add(activeWatchTitle);
                    if (!activeWatchItem.isEmpty()) lines.add(activeWatchItem);
                    if (!activeWatchTarget.isEmpty()) lines.add(activeWatchTarget);
                } else if (editorPreview) {
                    lines.add("§6§l★ PRICE ALERT ★ §8(Preview)");
                    lines.add("§bRecombobulator 3000 §7➔ §a§l8.15M");
                    lines.add("§7Target: §e<= 8.20M");
                }
            }
        }
        return lines;
    }

    public static void resetAll() {
        for (HudWidget w : WIDGETS.values()) {
            w.reset();
        }
        saveConfig();
    }

    public static void loadConfig() {
        try {
            if (!Files.exists(HUD_CONFIG_FILE)) return;
            String raw = Files.readString(HUD_CONFIG_FILE);
            JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                HudWidget w = WIDGETS.get(entry.getKey());
                if (w == null || !entry.getValue().isJsonObject()) continue;
                JsonObject obj = entry.getValue().getAsJsonObject();
                if (obj.has("x")) w.x = obj.get("x").getAsInt();
                if (obj.has("y")) w.y = obj.get("y").getAsInt();
                if (obj.has("scale")) w.scale = Math.max(0.60f, Math.min(2.00f, obj.get("scale").getAsFloat()));
                if (obj.has("enabled")) w.enabled = obj.get("enabled").getAsBoolean();
            }
        } catch (Exception ignored) {
        }
    }

    public static void saveConfig() {
        try {
            JsonObject root = new JsonObject();
            for (HudWidget w : WIDGETS.values()) {
                JsonObject obj = new JsonObject();
                obj.addProperty("x", w.x);
                obj.addProperty("y", w.y);
                obj.addProperty("scale", Math.round(w.scale * 100.0f) / 100.0f);
                obj.addProperty("enabled", w.enabled);
                root.add(w.id, obj);
            }
            Files.writeString(HUD_CONFIG_FILE, GSON.toJson(root));
        } catch (Exception ignored) {
        }
    }
}
