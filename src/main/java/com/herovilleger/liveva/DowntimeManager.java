package com.herovilleger.liveva;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Party Finder !dt (Downtime) Tracker & End-of-Run Alert Manager.
 * Detects "!dt [reason]" / "!downtime" in Party Chat and alerts with Title + Sound + Chat Banner
 * as soon as the dungeon run finishes so the leader never accidentally requeues.
 */
public final class DowntimeManager {

    public static volatile boolean dtAlertEnabled = true;
    public static volatile boolean dtPartyRemind = true;
    public static volatile boolean dtPlaySound = true;

    private static final Pattern PARTY_DT_PATTERN = Pattern.compile(
            "^(?:(?:Party|P)\\s*>+\\s*|\\[P\\]\\s*)[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*[?!](?:dt|downtime)(?:\\s+(.*))?$",
            Pattern.CASE_INSENSITIVE);

    private static final Map<String, String> ACTIVE_REQUESTS = new LinkedHashMap<>();
    private static volatile long lastTriggerMs = 0L;
    private static volatile long lastRequestMs = 0L;

    private DowntimeManager() {}

    public static synchronized void onChatMessage(Minecraft client, String cleanText) {
        if (!dtAlertEnabled || cleanText == null || cleanText.isEmpty() || client == null || client.player == null) {
            return;
        }

        // Expire stale DT entries older than 12 minutes
        long now = System.currentTimeMillis();
        if (!ACTIVE_REQUESTS.isEmpty() && (now - lastRequestMs) > 12L * 60L * 1000L) {
            ACTIVE_REQUESTS.clear();
        }

        String lower = cleanText.toLowerCase(Locale.ROOT);

        // Clear queue on party leave / disband / kick
        if (lower.contains("you left the party")
                || lower.contains("has disbanded the party")
                || lower.contains("the party was disbanded")
                || lower.contains("you were kicked from the party")) {
            ACTIVE_REQUESTS.clear();
            return;
        }

        // 1. Detect Party > Player: !dt [optional reason]
        Matcher m = PARTY_DT_PATTERN.matcher(cleanText);
        if (m.find()) {
            String player = m.group(1);
            String reason = m.group(2) != null ? m.group(2).trim() : "";
            if (reason.length() > 40) reason = reason.substring(0, 40);
            addRequest(client, player, reason);
            return;
        }

        // 2. Detect Dungeon Run Completion (> EXTRA STATS < or boss defeated end summary)
        if (!ACTIVE_REQUESTS.isEmpty() && isDungeonEndLine(cleanText, lower)) {
            if (now - lastTriggerMs > 15_000L) {
                lastTriggerMs = now;
                fireDowntimeAlert(client);
            }
        }
    }

    private static boolean isDungeonEndLine(String cleanText, String lower) {
        return cleanText.contains("> EXTRA STATS <")
                || (lower.contains("defeated") && lower.contains(" in ") && (lower.contains("m ") || lower.contains("s")))
                || lower.contains("catacombs experience") && cleanText.contains("+");
    }

    public static synchronized void addRequest(Minecraft client, String player, String reason) {
        if (player == null || player.trim().isEmpty()) return;
        String cleanReason = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "";
        ACTIVE_REQUESTS.put(player.trim(), cleanReason);
        lastRequestMs = System.currentTimeMillis();

        if (client != null && client.player != null) {
            String suffix = cleanReason.isEmpty() ? "" : " §7(" + cleanReason + ")";
            client.player.sendSystemMessage(Component.literal(
                    "§6§l[LiveVA DT] §e⏸ Downtime queued by §b" + player.trim() + suffix + " §7— will alert at end of run!"));
        }
    }

    public static synchronized void clearRequests(Minecraft client, boolean notify) {
        int count = ACTIVE_REQUESTS.size();
        ACTIVE_REQUESTS.clear();
        if (notify && client != null && client.player != null) {
            client.player.sendSystemMessage(Component.literal(
                    count > 0 ? "§a[LiveVA DT] Cleared §e" + count + " §adowntime request(s)." : "§7[LiveVA DT] No active downtime requests."));
        }
    }

    public static synchronized boolean hasRequests() {
        return !ACTIVE_REQUESTS.isEmpty();
    }

    public static synchronized List<String> getFormattedSummaryList() {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : ACTIVE_REQUESTS.entrySet()) {
            if (e.getValue().isEmpty()) {
                out.add(e.getKey());
            } else {
                out.add(e.getKey() + " (" + e.getValue() + ")");
            }
        }
        return out;
    }

    private static void fireDowntimeAlert(Minecraft client) {
        List<String> entries = getFormattedSummaryList();
        if (entries.isEmpty()) return;
        String summary = String.join(", ", entries);
        ACTIVE_REQUESTS.clear();

        client.execute(() -> {
            if (client.player == null) return;
            try {
                client.gui.hud.setTimes(5, 85, 15);
                client.gui.hud.setTitle(Component.literal("§c§l⏸ DOWNTIME REQUESTED! ⏸"));
                client.gui.hud.setSubtitle(Component.literal("§e" + summary));
            } catch (Exception ignored) {
            }

            if (dtPlaySound) {
                try {
                    client.player.playSound(SoundEvents.PLAYER_LEVELUP, 1.0f, 1.2f);
                } catch (Exception ignored) {
                }
            }

            MutableComponent banner = Component.literal("§6§l[LiveVA DT] §e" + summary + " ----> §c§lDOWNTIME REQUESTED! ");
            MutableComponent clearBtn = Component.literal("§a§l[OK]")
                    .setStyle(Style.EMPTY
                            .withClickEvent(new ClickEvent.RunCommand("/va dt clear"))
                            .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Acknowledge downtime"))));
            client.player.sendSystemMessage(banner.append(clearBtn));

            if (dtPartyRemind && client.getConnection() != null) {
                client.getConnection().sendCommand("pc " + summary + " ----> DOWNTIME REQUESTED!");
            }
        });
    }
}
