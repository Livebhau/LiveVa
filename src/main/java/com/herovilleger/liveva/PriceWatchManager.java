package com.herovilleger.liveva;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live SkyBlock Price-Alert Watchdog (/va watch <item> <|<|above|below> <price>).
 * Periodically checks Bazaar + Smooth NEU AH prices and triggers an in-game title,
 * sound, and chat alert when an item hits the user's target threshold.
 */
public final class PriceWatchManager {

    private static final Path WATCH_FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("liveva_price_watches.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static volatile boolean enabled = true;
    private static final CopyOnWriteArrayList<WatchRule> WATCHES = new CopyOnWriteArrayList<>();

    public static final class WatchRule {
        public String query;
        public String displayName;
        public boolean alertBelow; // true: alert when price <= target; false: alert when price >= target
        public long targetPrice;
        public long lastAlertAtMs = 0L;

        public WatchRule() {}

        public WatchRule(String query, String displayName, boolean alertBelow, long targetPrice) {
            this.query = query;
            this.displayName = displayName;
            this.alertBelow = alertBelow;
            this.targetPrice = targetPrice;
        }
    }

    @FunctionalInterface
    public interface PriceResolver {
        ResolvedPrice resolve(String query);
    }

    public record ResolvedPrice(String displayName, long unitPrice) {}

    private PriceWatchManager() {}

    public static void init() {
        load();
    }

    public static List<WatchRule> getWatches() {
        return new ArrayList<>(WATCHES);
    }

    public static int getCount() {
        return WATCHES.size();
    }

    /**
     * Parses shorthand SkyBlock coin amounts like "260m", "14.5m", "850k", "1.2b", "5000000".
     */
    public static long parseCoins(String raw) {
        if (raw == null) return -1L;
        String s = raw.trim().toLowerCase(Locale.ROOT).replace(",", "").replace("_", "");
        if (s.isEmpty()) return -1L;
        double mult = 1.0;
        if (s.endsWith("b")) {
            mult = 1_000_000_000.0;
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("m")) {
            mult = 1_000_000.0;
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("k")) {
            mult = 1_000.0;
            s = s.substring(0, s.length() - 1);
        }
        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v) || Double.isInfinite(v) || v <= 0) return -1L;
            return Math.round(v * mult);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    public static String formatShort(long coins) {
        long abs = Math.abs(coins);
        String sign = coins < 0 ? "-" : "";
        if (abs >= 1_000_000_000L) return sign + String.format(Locale.US, "%.2fB", abs / 1_000_000_000.0);
        if (abs >= 1_000_000L) return sign + String.format(Locale.US, "%.2fM", abs / 1_000_000.0);
        if (abs >= 1_000L) return sign + String.format(Locale.US, "%.1fK", abs / 1_000.0);
        return sign + abs;
    }

    public static WatchRule addWatch(String query, String displayName, boolean alertBelow, long targetPrice) {
        if (WATCHES.size() >= 25) return null;
        WatchRule rule = new WatchRule(query.trim(), displayName, alertBelow, targetPrice);
        WATCHES.add(rule);
        save();
        return rule;
    }

    public static WatchRule removeByIndexOrName(String arg) {
        if (arg == null || arg.trim().isEmpty()) return null;
        String clean = arg.trim();
        try {
            int idx = Integer.parseInt(clean) - 1;
            if (idx >= 0 && idx < WATCHES.size()) {
                WatchRule removed = WATCHES.remove(idx);
                save();
                return removed;
            }
        } catch (NumberFormatException ignored) {}
        String lower = clean.toLowerCase(Locale.ROOT);
        for (int i = 0; i < WATCHES.size(); i++) {
            WatchRule r = WATCHES.get(i);
            if ((r.query != null && r.query.toLowerCase(Locale.ROOT).contains(lower))
                    || (r.displayName != null && r.displayName.toLowerCase(Locale.ROOT).contains(lower))) {
                WatchRule removed = WATCHES.remove(i);
                save();
                return removed;
            }
        }
        return null;
    }

    public static int clearAll() {
        int n = WATCHES.size();
        WATCHES.clear();
        save();
        return n;
    }

    public static void checkWatches(Minecraft mc, PriceResolver resolver) {
        if (!enabled || WATCHES.isEmpty() || mc == null || mc.player == null || resolver == null) return;
        boolean changed = false;

        for (WatchRule rule : WATCHES) {
            if (rule == null || rule.query == null || rule.targetPrice <= 0) continue;

            ResolvedPrice rp = resolver.resolve(rule.query);
            if (rp == null || rp.unitPrice() <= 0) continue;

            boolean hit = rule.alertBelow
                    ? (rp.unitPrice() <= rule.targetPrice)
                    : (rp.unitPrice() >= rule.targetPrice);

            if (hit) {
                // One-shot alert: atomically remove rule on first hit so it never repeats
                if (!WATCHES.remove(rule)) continue;
                changed = true;
                String name = (rp.displayName() != null && !rp.displayName().isEmpty())
                        ? rp.displayName()
                        : ((rule.displayName != null && !rule.displayName.isEmpty()) ? rule.displayName : rule.query);
                String op = rule.alertBelow ? "<=" : ">=";
                String curStr = formatShort(rp.unitPrice());
                String tgtStr = formatShort(rule.targetPrice);
                mc.execute(() -> {
                    if (mc.player == null) return;
                    mc.player.sendSystemMessage(Component.literal(
                            "§6§l★ [LiveVA Price Alert] §b" + name + " §7is now §a" + curStr
                                    + " §8(Target " + op + " " + tgtStr + " • Auto-Removed)"));
                    LiveHudManager.triggerPriceWatchHud(name, curStr, op, tgtStr);
                    try {
                        mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 1.0f, 1.35f);
                    } catch (Throwable ignored) {}
                });
            }
        }
        if (changed) save();
    }

    public static void printListToChat(Minecraft mc, PriceResolver resolver) {
        if (mc == null || mc.player == null) return;
        if (WATCHES.isEmpty()) {
            mc.player.sendSystemMessage(Component.literal(
                    "§7[LiveVA] No price watches active. Add one with: §e/va watch <item> < <price> §7(e.g. §e/va watch recomb < 8.2m§7)"));
            return;
        }
        mc.player.sendSystemMessage(Component.literal("§6§l━━━ LiveVA Price Watchdog (" + WATCHES.size() + ") ━━━"));
        for (int i = 0; i < WATCHES.size(); i++) {
            WatchRule r = WATCHES.get(i);
            String op = r.alertBelow ? "<=" : ">=";
            String name = (r.displayName != null && !r.displayName.isEmpty()) ? r.displayName : r.query;
            ResolvedPrice cur = resolver != null ? resolver.resolve(r.query) : null;
            String curTxt = (cur != null && cur.unitPrice() > 0) ? (" §8| §7Now: §e" + formatShort(cur.unitPrice())) : "";
            mc.player.sendSystemMessage(Component.literal(
                    "§e#" + (i + 1) + " §b" + name + " §f" + op + " §a" + formatShort(r.targetPrice) + curTxt));
        }
    }

    private static void load() {
        try {
            if (!Files.exists(WATCH_FILE)) return;
            String raw = Files.readString(WATCH_FILE, StandardCharsets.UTF_8);
            Type listType = new TypeToken<List<WatchRule>>() {}.getType();
            List<WatchRule> loaded = GSON.fromJson(raw, listType);
            if (loaded != null) {
                WATCHES.clear();
                for (WatchRule r : loaded) {
                    if (r != null && r.query != null && !r.query.isEmpty() && r.targetPrice > 0) {
                        WATCHES.add(r);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void save() {
        try {
            Files.writeString(WATCH_FILE, GSON.toJson(new ArrayList<>(WATCHES)), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {}
    }
}
