package com.herovilleger.liveva;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scope-Aware Distributed Bot Coordinator for LiveVA.
 * Prevents multi-user chat spam across Same-Lobby Public, Party, and Guild channels
 * without blocking different lobbies/parties/guilds from receiving replies.
 */
public class BotCoordinator {

    // Reply sniffer patterns matching LiveModClient outgoing chat formats
    private static final Pattern SNIFF_CHAT_LINE = Pattern.compile(
            "^((?:Guild|G)\\s*>+\\s*|\\[G\\]\\s*|(?:Officer|O)\\s*>+\\s*|\\[O\\]\\s*|(?:Co-op|Coop|CC)\\s*>+\\s*|\\[CC\\]\\s*|(?:Party|P)\\s*>+\\s*|\\[P\\]\\s*|(?:From|To)\\s*(?:>+\\s*)?)?[^:]*?\\b([a-zA-Z0-9_]+)(?:\\s*(?:\\[[^\\]]*\\]|[^a-zA-Z0-9_:\\s]+))*\\s*:\\s*(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_PURSE = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?([a-zA-Z0-9_]+)\\s+-->\\s+Purse:",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_BANK = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?([a-zA-Z0-9_]+)\\s+-->\\s+(?:Co-op |Personal )?Bank:",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_POWER = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?([a-zA-Z0-9_]+)\\s+-->\\s+.*Stone:",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_RTCA = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?([a-zA-Z0-9_]+)\\s+\\u27A4\\s+\\d+\\s+M7s for CA50",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_CATA = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?([a-zA-Z0-9_]+)\\s+-->\\s+Cata\\s+[0-9.]+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_PB = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?([a-zA-Z0-9_]+)\\s+-->\\s+S\\+\\s+PB:",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_NW = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?([a-zA-Z0-9_]+)\\s+-->\\s+Networth:",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_PRICE = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?(.+?)\\s+-->\\s+Price:",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_HELP = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?(?:(?:Cmds|Commands)\\s+-->|Help\\s*\\(!?([a-zA-Z0-9_]+)\\)\\s+-->)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_MATH = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?([a-zA-Z0-9_]+),\\s+(.+?)\\s*=\\s*(?:Undefined|[-0-9.,E+x^<>\\s]+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_CLASS_LIST = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?(?:[a-zA-Z0-9_]+\\s+\\[[MHABT?]\\](?:\\s+|$)){1,6}$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_DEFAULT_BOOM = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?BOOM\\s+([a-zA-Z0-9_]+)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SNIFF_DEFAULT_WELCOME = Pattern.compile(
            "^(?:\\[LiveVA\\]\\s*)?Welcome\\s+([a-zA-Z0-9_]+)\\b",
            Pattern.CASE_INSENSITIVE);

    // Tab List "Info" widget & scoreboard server patterns (e.g. "Server: mini142A", "Area: Hub")
    private static final Pattern TAB_SERVER_PATTERN = Pattern.compile(
            "\\bServer:\\s*([a-zA-Z0-9_-]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TAB_AREA_PATTERN = Pattern.compile(
            "\\bArea:\\s*(.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LOBBY_ID_PATTERN = Pattern.compile(
            "\\b((?:mini|mega|limbo|m)\\d+[a-z]*)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final long ANSWER_COOLDOWN_MS = 5_000L;
    private static final long PEER_TTL_MS = 15L * 60L * 1000L; // 15 mins
    public static final long PUBLIC_PLAYER_COOLDOWN_MS = 10_000L;
    public static final long GUILD_PLAYER_COOLDOWN_MS = 5_000L;

    public static class PendingTask {
        public final String cmdKey;
        public final AtomicBoolean cancelled = new AtomicBoolean(false);
        public volatile ScheduledFuture<?> future;

        public PendingTask(String cmdKey) {
            this.cmdKey = cmdKey;
        }

        public void cancel() {
            cancelled.set(true);
            ScheduledFuture<?> f = future;
            if (f != null) {
                f.cancel(false);
            }
        }
    }

    // Active pending commands by cmdKey
    private static final Map<String, PendingTask> PENDING_TASKS = new ConcurrentHashMap<>();
    // Recently answered commands -> timestamp (prevents late API completions from sending)
    private static final Map<String, Long> RECENTLY_ANSWERED = new ConcurrentHashMap<>();
    // Per-(scope + commandType) active peer discovery: bucket -> (botNameLower -> lastSeenMs)
    private static final Map<String, Map<String, Long>> PEERS_BY_BUCKET = new ConcurrentHashMap<>();
    // Per-player anti-spam command cooldowns for Public (10s) and Guild (5s); exempts self
    private static final Map<String, Long> PLAYER_CHANNEL_COOLDOWNS = new ConcurrentHashMap<>();
    private static volatile String lastKnownLobbyId = "";
    private static volatile String cachedLobbyId = "unknown";
    private static volatile long cachedLobbyTimestamp = 0L;
    private static final long LOBBY_CACHE_TTL_MS = 1_000L;

    /**
     * Resolves canonical channel type ("public", "party", "guild", "officer", "coop", or "pm").
     * Handles both incoming ("From ...") and outgoing ("To ...") Hypixel private messages so DMs never leak to public chat!
     */
    public static String normalizeChannel(String rawChannel, String fullLine) {
        if (rawChannel != null && !rawChannel.trim().isEmpty()) {
            String ch = rawChannel.trim().toLowerCase(Locale.ROOT);
            if (ch.startsWith("party") || ch.startsWith("p ") || ch.startsWith("p>") || ch.startsWith("[p]")) return "party";
            if (ch.startsWith("guild") || ch.startsWith("g ") || ch.startsWith("g>") || ch.startsWith("[g]")) return "guild";
            if (ch.startsWith("officer") || ch.startsWith("o ") || ch.startsWith("o>") || ch.startsWith("[o]")) return "officer";
            if (ch.startsWith("co-op") || ch.startsWith("coop") || ch.startsWith("cc ") || ch.startsWith("cc>") || ch.startsWith("[cc]")) return "coop";
            if (ch.startsWith("from") || ch.startsWith("to")) return "pm";
        }
        if (fullLine != null) {
            String fl = fullLine.trim().toLowerCase(Locale.ROOT);
            if (fl.startsWith("party >") || fl.startsWith("party >>") || fl.startsWith("p >") || fl.startsWith("[p] ")) return "party";
            if (fl.startsWith("guild >") || fl.startsWith("guild >>") || fl.startsWith("g >") || fl.startsWith("[g] ")) return "guild";
            if (fl.startsWith("officer >") || fl.startsWith("officer >>") || fl.startsWith("o >") || fl.startsWith("[o] ")) return "officer";
            if (fl.startsWith("co-op >") || fl.startsWith("coop >") || fl.startsWith("cc >") || fl.startsWith("[cc] ")) return "coop";
            if (fl.startsWith("from ") || fl.startsWith("from>") || fl.startsWith("to ") || fl.startsWith("to>")) return "pm";
        }
        return "public";
    }

    public static boolean isOutgoingPm(String rawChannel, String fullLine) {
        if (rawChannel != null && rawChannel.trim().toLowerCase(Locale.ROOT).startsWith("to")) {
            return true;
        }
        if (fullLine != null) {
            String fl = fullLine.trim().toLowerCase(Locale.ROOT);
            return fl.startsWith("to ") || fl.startsWith("to>");
        }
        return false;
    }

    public static String resolveReplyCommandPrefix(String channelType, String sender) {
        if ("guild".equals(channelType)) return "gc ";
        if ("officer".equals(channelType)) return "oc ";
        if ("coop".equals(channelType)) return "cc ";
        if ("party".equals(channelType)) return "pc ";
        if ("pm".equals(channelType)) return "msg " + sender + " ";
        return "ac ";
    }

    /**
     * Clears transient state on world/server join so stale lobby entries never linger.
     */
    public static void onClientJoin() {
        for (PendingTask task : PENDING_TASKS.values()) {
            task.cancel();
        }
        PENDING_TASKS.clear();
        PEERS_BY_BUCKET.keySet().removeIf(k -> k.startsWith("public:"));
        lastKnownLobbyId = "";
        cachedLobbyId = "unknown";
        cachedLobbyTimestamp = 0L;
    }

    public static void clearPartyPeers() {
        PEERS_BY_BUCKET.keySet().removeIf(k -> k.startsWith("party:"));
        cancelAllPendingWelcomes();
    }

    /**
     * Immediately cancels any pending auto-welcome for a player who left or was kicked from the party.
     */
    public static void cancelPendingWelcome(String playerName) {
        if (playerName == null || playerName.trim().isEmpty()) return;
        String clean = sanitizeSegment(playerName);
        String exactKey = buildCmdKey("party", "system", "welcome", clean);
        String wildKey = wildcardKey("party", "welcome", clean);
        if (exactKey != null) {
            PendingTask t = PENDING_TASKS.remove(exactKey);
            if (t != null) t.cancel();
            RECENTLY_ANSWERED.put(exactKey, System.currentTimeMillis());
        }
        RECENTLY_ANSWERED.put(wildKey, System.currentTimeMillis());
        for (Map.Entry<String, PendingTask> e : PENDING_TASKS.entrySet()) {
            String k = e.getKey();
            if (k != null && k.startsWith("party:") && k.endsWith(":welcome:" + clean)) {
                e.getValue().cancel();
                PENDING_TASKS.remove(k);
            }
        }
    }

    /**
     * Cancels all pending auto-welcome tasks (e.g. when party is disbanded or local player leaves/gets kicked).
     */
    public static void cancelAllPendingWelcomes() {
        for (Map.Entry<String, PendingTask> e : PENDING_TASKS.entrySet()) {
            String k = e.getKey();
            if (k != null && k.contains(":welcome:")) {
                e.getValue().cancel();
                PENDING_TASKS.remove(k);
            }
        }
    }

    /**
     * Reads current Hypixel Server ID & Area primarily from Tab List "Info" widget:
     * e.g., "Server: mini142A" -> "mini142a" (canonical across Tab-enabled and Scoreboard-only players).
     * Falls back to Tab "Area:" + anchor or Scoreboard sidebar server tag if missing.
     */
    public static String getCurrentLobbyId(Minecraft client) {
        if (client == null || client.level == null) return "unknown";

        long now = System.currentTimeMillis();
        if (cachedLobbyTimestamp > 0 && (now - cachedLobbyTimestamp) < LOBBY_CACHE_TTL_MS && !"unknown".equals(cachedLobbyId)) {
            return cachedLobbyId;
        }

        String tabServer = "";
        String tabArea = "";
        String tabAnchor = "";

        // 1. Primary: Scan Tab List entries ("Server: ...", "Area: ...")
        if (client.getConnection() != null) {
            Scoreboard scoreboard = client.level.getScoreboard();
            for (PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
                String profileName = (entry.getProfile() != null && entry.getProfile().name() != null)
                        ? entry.getProfile().name() : "";

                if (!profileName.isEmpty() && !profileName.startsWith("!")) {
                    String lowerProf = profileName.toLowerCase(Locale.ROOT);
                    if (tabAnchor.isEmpty() || lowerProf.compareTo(tabAnchor) < 0) {
                        tabAnchor = lowerProf;
                    }
                }

                String rawDisplay = "";
                if (entry.getTabListDisplayName() != null) {
                    String s = ChatFormatting.stripFormatting(entry.getTabListDisplayName().getString());
                    if (s != null) rawDisplay = s.trim();
                }
                if (rawDisplay.isEmpty() && scoreboard != null && !profileName.isEmpty()) {
                    PlayerTeam team = scoreboard.getPlayersTeam(profileName);
                    if (team != null) {
                        String pre = ChatFormatting.stripFormatting(team.getPlayerPrefix().getString());
                        String suf = ChatFormatting.stripFormatting(team.getPlayerSuffix().getString());
                        rawDisplay = ((pre != null ? pre : "") + " " + profileName + " " + (suf != null ? suf : "")).trim();
                    }
                }

                String line = rawDisplay.replaceAll("\\s+", " ").trim();
                if (line.isEmpty()) continue;

                if (tabServer.isEmpty()) {
                    Matcher sm = TAB_SERVER_PATTERN.matcher(line);
                    if (sm.find()) {
                        tabServer = sm.group(1).toLowerCase(Locale.ROOT).replace(":", "").trim();
                    }
                }
                if (tabArea.isEmpty()) {
                    Matcher am = TAB_AREA_PATTERN.matcher(line);
                    if (am.find()) {
                        tabArea = am.group(1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
                    }
                }
            }
        }

        // 2. Fallback: Check Scoreboard sidebar if Tab "Server:" widget is hidden
        if (tabServer.isEmpty()) {
            try {
                Scoreboard scoreboard = client.level.getScoreboard();
                if (scoreboard != null) {
                    for (PlayerTeam team : scoreboard.getPlayerTeams()) {
                        String prefix = team.getPlayerPrefix().getString();
                        String suffix = team.getPlayerSuffix().getString();
                        StringBuilder players = new StringBuilder();
                        for (String p : team.getPlayers()) players.append(p);
                        String line = ChatFormatting.stripFormatting(prefix + players + suffix);
                        if (line != null && !line.isEmpty()) {
                            Matcher m = LOBBY_ID_PATTERN.matcher(line);
                            if (m.find()) {
                                tabServer = m.group(1).toLowerCase(Locale.ROOT).replace(":", "");
                                break;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        // Use server ID as canonical key when present (unique per server instance, matches Scoreboard & Tab-on/off clients)
        String lobbyId;
        if (!tabServer.isEmpty()) {
            lobbyId = tabServer;
        } else if (!tabArea.isEmpty()) {
            lobbyId = tabArea + "_" + tabAnchor;
        } else {
            String dim = client.level.dimension().identifier().getPath().replace(":", "_");
            lobbyId = dim + "_" + tabAnchor;
        }

        cachedLobbyId = lobbyId;
        cachedLobbyTimestamp = now;
        handleLobbySwitchIfNeeded(lobbyId);
        return lobbyId;
    }

    private static void handleLobbySwitchIfNeeded(String currentLobby) {
        if (!currentLobby.equals(lastKnownLobbyId)) {
            if (!lastKnownLobbyId.isEmpty()) {
                String oldPrefix = "public:" + lastKnownLobbyId + ":";
                PEERS_BY_BUCKET.keySet().removeIf(k -> k.startsWith(oldPrefix));
            }
            lastKnownLobbyId = currentLobby;
        }
    }

    /**
     * Scope ID: "public:<serverOrArea>", "party", "guild", "officer", "coop", or null for "pm".
     */
    public static String buildScopeId(Minecraft client, String channelType) {
        if ("public".equals(channelType)) return "public:" + getCurrentLobbyId(client);
        if ("party".equals(channelType)) return "party";
        if ("guild".equals(channelType)) return "guild";
        if ("officer".equals(channelType)) return "officer";
        if ("coop".equals(channelType)) return "coop";
        return null; // PMs are never shared and always reply
    }

    /**
     * Builds a globally deterministic key shared across all mod clients observing the same message.
     * Example: "public:mini142a:steve:purse:alex" or "party:steve:purse:alex"
     */
    public static String buildCmdKey(String scopeId, String sender, String cmdType, String normalizedTarget) {
        if (scopeId == null) return null;
        String s = sanitizeSegment((sender == null || sender.isEmpty()) ? "system" : sender);
        String c = sanitizeSegment(cmdType);
        String t = sanitizeSegment(normalizedTarget);
        return scopeId + ":" + s + ":" + c + ":" + t;
    }

    private static String sanitizeSegment(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT).trim().replace(":", "_");
    }

    private static String wildcardKey(String scopeId, String cmdType, String normalizedTarget) {
        return scopeId + ":*:" + sanitizeSegment(cmdType) + ":" + sanitizeSegment(normalizedTarget);
    }

    /**
     * Sniffs incoming chat replies to learn active peers per-(scope, command) and cancel redundant replies.
     * Call at the TOP of ClientReceiveMessageEvents.GAME before matching bot triggers.
     */
    public static void onChatReceived(Minecraft client, String cleanText, String boomTemplate, String welcomeTemplate) {
        if (cleanText == null || cleanText.isEmpty()) return;

        // Reset party peers on leave/disband/kick
        String lower = cleanText.toLowerCase(Locale.ROOT);
        if (lower.contains("left the party") || lower.contains("has disbanded the party")
                || lower.contains("the party was disbanded") || lower.contains("were kicked from the party")) {
            clearPartyPeers();
            return;
        }

        Matcher lineMatcher = SNIFF_CHAT_LINE.matcher(cleanText);
        if (!lineMatcher.find()) return;

        String rawChannel = lineMatcher.group(1);
        String replySender = lineMatcher.group(2);
        String body = lineMatcher.group(3).trim();

        String myName = client.player != null ? client.player.getName().getString() : "";
        String channelType = normalizeChannel(rawChannel, cleanText);
        if ("pm".equals(channelType)) return;

        // Parse reply body FIRST so normal Hub chat avoids scanning Tab List
        String matchedCmdType = null;
        String matchedTarget = null;
        boolean looseGreetingMatch = false;

        Matcher m;
        if ((m = SNIFF_PURSE.matcher(body)).find()) {
            matchedCmdType = "purse";
            matchedTarget = m.group(1);
        } else if ((m = SNIFF_BANK.matcher(body)).find()) {
            matchedCmdType = "bank";
            matchedTarget = m.group(1);
        } else if ((m = SNIFF_POWER.matcher(body)).find()) {
            matchedCmdType = "power";
            matchedTarget = m.group(1);
        } else if ((m = SNIFF_RTCA.matcher(body)).find()) {
            matchedCmdType = "rtca";
            matchedTarget = m.group(1);
        } else if ((m = SNIFF_CATA.matcher(body)).find()) {
            matchedCmdType = "cata";
            matchedTarget = m.group(1);
        } else if ((m = SNIFF_PB.matcher(body)).find()) {
            matchedCmdType = "pb";
            matchedTarget = m.group(1);
        } else if ((m = SNIFF_NW.matcher(body)).find()) {
            matchedCmdType = "nw";
            matchedTarget = m.group(1);
        } else if ((m = SNIFF_PRICE.matcher(body)).find()) {
            matchedCmdType = "price";
            matchedTarget = normalizePriceKey(m.group(1));
        } else if ((m = SNIFF_HELP.matcher(body)).find()) {
            matchedCmdType = "help";
            matchedTarget = (m.group(1) != null && !m.group(1).isEmpty())
                    ? m.group(1).toLowerCase(Locale.ROOT)
                    : "all";
        } else if ((m = SNIFF_MATH.matcher(body)).find()) {
            matchedCmdType = "math";
            matchedTarget = m.group(1) + "_" + m.group(2).replaceAll("\\s+", "");
        } else if (SNIFF_CLASS_LIST.matcher(body).matches()) {
            matchedCmdType = "class";
            matchedTarget = "party";
        } else if ((m = SNIFF_DEFAULT_BOOM.matcher(body)).find()) {
            matchedCmdType = "death";
            matchedTarget = m.group(1);
            looseGreetingMatch = !body.startsWith("[LiveVA]");
        } else if ((m = SNIFF_DEFAULT_WELCOME.matcher(body)).find()) {
            matchedCmdType = "welcome";
            matchedTarget = m.group(1);
            looseGreetingMatch = !body.startsWith("[LiveVA]");
        } else {
            String dynamicTarget = matchTemplateTarget(body, boomTemplate);
            if (dynamicTarget != null) {
                matchedCmdType = "death";
                matchedTarget = dynamicTarget;
                looseGreetingMatch = !body.startsWith("[LiveVA]");
            } else {
                dynamicTarget = matchTemplateTarget(body, welcomeTemplate);
                if (dynamicTarget != null) {
                    matchedCmdType = "welcome";
                    matchedTarget = dynamicTarget;
                    looseGreetingMatch = !body.startsWith("[LiveVA]");
                }
            }
        }

        if (matchedCmdType == null || matchedTarget == null) {
            return;
        }

        String scopeId = buildScopeId(client, channelType);
        if (scopeId == null) return;

        boolean hasActiveTask = hasPendingFor(scopeId, matchedCmdType, matchedTarget);

        // 1. Register this sender in the specific (scope + cmdType) peer bucket
        // (For loose death/welcome phrases, only learn peers when an actual join/death task was active or [LiveVA] tagged)
        if (replySender != null && !replySender.isEmpty() && (!looseGreetingMatch || hasActiveTask)) {
            registerPeer(scopeId + ":" + matchedCmdType, replySender);
        }

        // 2. If another player answered, cancel all matching pending tasks immediately
        if (replySender != null && !replySender.equalsIgnoreCase(myName)) {
            cancelMatchingPending(scopeId, matchedCmdType, matchedTarget);
        }
    }

    private static boolean hasPendingFor(String scopeId, String cmdType, String target) {
        if (scopeId == null || target == null) return false;
        String suffix = ":" + sanitizeSegment(cmdType) + ":" + sanitizeSegment(target);
        for (String key : PENDING_TASKS.keySet()) {
            if (key.startsWith(scopeId + ":") && key.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private static String matchTemplateTarget(String body, String template) {
        if (template == null || template.isEmpty() || !template.contains("{player}")) return null;
        try {
            String strippedTpl = ChatFormatting.stripFormatting(template);
            if (strippedTpl == null || strippedTpl.isEmpty()) return null;
            int idx = strippedTpl.indexOf("{player}");
            String before = strippedTpl.substring(0, idx);
            String after = strippedTpl.substring(idx + "{player}".length());
            String regex = "^(?:\\[LiveVA\\]\\s*)?" + Pattern.quote(before) + "([a-zA-Z0-9_]+)" + Pattern.quote(after) + "$";
            Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(body);
            if (m.find()) {
                return m.group(1);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static void registerPeer(String bucket, String playerName) {
        PEERS_BY_BUCKET.computeIfAbsent(bucket, k -> new ConcurrentHashMap<>())
                .put(playerName.toLowerCase(Locale.ROOT), System.currentTimeMillis());
    }

    public static String normalizePriceKey(String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
    }

    private static void cancelMatchingPending(String scopeId, String cmdType, String target) {
        if (scopeId == null || target == null) return;
        String suffix = ":" + sanitizeSegment(cmdType) + ":" + sanitizeSegment(target);
        String cmdSegment = ":" + sanitizeSegment(cmdType) + ":";
        long now = System.currentTimeMillis();
        boolean matchedExact = false;

        for (Map.Entry<String, PendingTask> entry : PENDING_TASKS.entrySet()) {
            String key = entry.getKey();
            if (key.startsWith(scopeId + ":") && key.endsWith(suffix)) {
                entry.getValue().cancel();
                PENDING_TASKS.remove(key);
                RECENTLY_ANSWERED.put(key, now);
                matchedExact = true;
            }
        }
        // Fallback for !price fuzzy/alias queries where raw query differed from resolved Display Name
        if (!matchedExact && "price".equalsIgnoreCase(cmdType)) {
            PendingTask singleMatch = null;
            String singleKey = null;
            int count = 0;
            for (Map.Entry<String, PendingTask> entry : PENDING_TASKS.entrySet()) {
                String key = entry.getKey();
                if (key.startsWith(scopeId + ":") && key.contains(cmdSegment)) {
                    singleMatch = entry.getValue();
                    singleKey = key;
                    count++;
                }
            }
            if (count == 1 && singleMatch != null && singleKey != null) {
                singleMatch.cancel();
                PENDING_TASKS.remove(singleKey);
                RECENTLY_ANSWERED.put(singleKey, now);
            }
        }
        RECENTLY_ANSWERED.put(wildcardKey(scopeId, cmdType, target), now);
    }

    public static boolean isRecentlyAnswered(String cmdKey) {
        if (cmdKey == null) return false;
        long now = System.currentTimeMillis();
        RECENTLY_ANSWERED.entrySet().removeIf(e -> now - e.getValue() > ANSWER_COOLDOWN_MS);

        if (RECENTLY_ANSWERED.containsKey(cmdKey)) return true;

        // Match wildcard key "<scope>:*:<cmdType>:<target>"
        // Key always ends with ":<sender>:<cmdType>:<target>" (last 3 segments)
        int lastColon = cmdKey.lastIndexOf(':');
        if (lastColon <= 0) return false;
        int secondLastColon = cmdKey.lastIndexOf(':', lastColon - 1);
        if (secondLastColon <= 0) return false;
        int thirdLastColon = cmdKey.lastIndexOf(':', secondLastColon - 1);
        if (thirdLastColon < 0) return false;

        String scopePart = cmdKey.substring(0, thirdLastColon);
        String tailPart = cmdKey.substring(secondLastColon + 1); // "<cmdType>:<target>"
        return RECENTLY_ANSWERED.containsKey(scopePart + ":*:" + tailPart);
    }

    public static void markAnswered(String cmdKey) {
        if (cmdKey != null) {
            RECENTLY_ANSWERED.put(cmdKey, System.currentTimeMillis());
            PENDING_TASKS.remove(cmdKey);
        }
    }

    /**
     * Computes fast, collision-safe staggered backoff delay in milliseconds:
     * - Self-sent command -> 0ms (Self-First Rule).
     * - Known active peers in (scope + cmdType) -> Rotated Leader (50ms / 950-1400ms / 2200ms / skip).
     * - Solo in public lobby (no other LiveVA user in Tab List) -> 40ms (near-instant).
     * - Unknown multi-user fallback -> Compact 4-slot deterministic stagger (60ms .. 1060ms, 320ms gap).
     * Returns -1L if this client should skip scheduling entirely.
     */
    public static long computeDelayMs(Minecraft client, String channelType, String scopeId, String sender, String cmdType, String cmdKey) {
        if ("pm".equals(channelType) || scopeId == null || cmdKey == null) return 0L;

        String myName = (client.player != null) ? client.player.getName().getString() : "";
        String myLower = myName.toLowerCase(Locale.ROOT);

        // 1. Self-First Rule: command author answers immediately (zero collision since author is unique)
        if (sender != null && !sender.equalsIgnoreCase("system") && sender.equalsIgnoreCase(myName)) {
            return 0L;
        }

        boolean isWelcomeCmd = "welcome".equalsIgnoreCase(cmdType);
        boolean isInstantLocalCmd = isWelcomeCmd
                || "death".equalsIgnoreCase(cmdType)
                || "math".equalsIgnoreCase(cmdType);
        // Welcome waits 1.4s first so insta-leavers and Auto-Kick removals cancel cleanly before any message is sent
        long welcomeGraceMs = isWelcomeCmd ? 1400L : 0L;

        // 2. Rotated Leader among active peers for this specific (scope + cmdType)
        List<String> roster = getValidPeersForBucket(client, channelType, scopeId + ":" + sanitizeSegment(cmdType), myLower);
        if (roster.size() >= 2) {
            int n = roster.size();
            int start = (cmdKey.hashCode() & 0x7fffffff) % n;
            int myIdx = roster.indexOf(myLower);
            if (myIdx >= 0) {
                int rank = (myIdx - start + n) % n;
                if (rank == 0) return welcomeGraceMs + 40L;                                  // Elected Leader
                if (rank == 1) return welcomeGraceMs + (isInstantLocalCmd ? 950L : 1400L);   // Backup #1
                if (rank == 2) return welcomeGraceMs + (isInstantLocalCmd ? 1850L : 2500L);  // Backup #2
                return -1L;                                                                   // 4th+ clients skip
            }
        }

        // 3. Fast solo path: if no other LiveVA peer is in this public lobby, reply immediately
        if ("public".equals(channelType) && !com.herovilleger.liveva.cosmetics.CosmeticManager.hasOtherLiveVaUserInTab(client)) {
            return welcomeGraceMs + 40L;
        }

        // 4. Compact unknown-peer stagger: 4 deterministic slots (60ms, 380ms, 700ms, 1020ms + 0..35ms jitter)
        // Fast (~0.06s - 1.05s) while 320ms gap + chat sniffer + backend claim_key still prevents duplicate spam.
        int slot = ((myLower + "|" + cmdKey).hashCode() & 0x7fffffff) % 4;
        int jitter = ThreadLocalRandom.current().nextInt(35);
        return welcomeGraceMs + 60L + (slot * 320L) + jitter;
    }

    private static List<String> getValidPeersForBucket(Minecraft client, String channelType, String bucket, String myLower) {
        long now = System.currentTimeMillis();
        Map<String, Long> map = PEERS_BY_BUCKET.computeIfAbsent(bucket, k -> new ConcurrentHashMap<>());
        map.entrySet().removeIf(e -> now - e.getValue() > PEER_TTL_MS);

        Set<String> validSet = new HashSet<>();
        if (!myLower.isEmpty()) validSet.add(myLower);

        if ("public".equals(channelType) && client.getConnection() != null) {
            // Only consider public peers currently online in this lobby's tab list
            Set<String> onlineHere = new HashSet<>();
            for (PlayerInfo info : client.getConnection().getOnlinePlayers()) {
                if (info.getProfile() != null && info.getProfile().name() != null) {
                    onlineHere.add(info.getProfile().name().toLowerCase(Locale.ROOT));
                }
            }
            for (String peer : map.keySet()) {
                if (onlineHere.contains(peer)) {
                    validSet.add(peer);
                }
            }
        } else {
            validSet.addAll(map.keySet());
        }

        List<String> sorted = new ArrayList<>(validSet);
        Collections.sort(sorted);
        return sorted;
    }

    /**
     * Returns true if sender has NO cooldown (mod user themselves or system events).
     */
    public static boolean isCooldownExempt(Minecraft client, String sender) {
        if (sender == null || sender.isEmpty() || "system".equalsIgnoreCase(sender)) return true;
        if (client != null) {
            if (client.player != null && sender.equalsIgnoreCase(client.player.getName().getString())) {
                return true;
            }
            try {
                if (client.getUser() != null && client.getUser().getName() != null
                        && sender.equalsIgnoreCase(client.getUser().getName())) {
                    return true;
                }
            } catch (Exception ignored) {}
        }
        return false;
    }

    /**
     * Enforces per-player command cooldowns:
     * - Public chat ("public"): 10s per player
     * - Guild / Officer chat ("guild", "officer"): 5s per player
     * - Party / Co-op / PM: no cooldown
     * - Mod user themselves: no cooldown
     * Returns true if allowed to execute, false if silently throttled.
     */
    public static boolean tryConsumePlayerCooldown(Minecraft client, String channelType, String sender) {
        long cooldownMs;
        String bucket;
        if ("public".equals(channelType)) {
            cooldownMs = PUBLIC_PLAYER_COOLDOWN_MS;
            bucket = "public";
        } else if ("guild".equals(channelType) || "officer".equals(channelType)) {
            cooldownMs = GUILD_PLAYER_COOLDOWN_MS;
            bucket = "guild";
        } else {
            return true;
        }
        if (isCooldownExempt(client, sender)) {
            return true;
        }

        long now = System.currentTimeMillis();
        if (PLAYER_CHANNEL_COOLDOWNS.size() > 256) {
            PLAYER_CHANNEL_COOLDOWNS.entrySet().removeIf(e -> now - e.getValue() > 60_000L);
        }
        String key = bucket + ":" + sender.trim().toLowerCase(Locale.ROOT);
        AtomicBoolean allowed = new AtomicBoolean(false);
        PLAYER_CHANNEL_COOLDOWNS.compute(key, (k, lastMs) -> {
            if (lastMs == null || (now - lastMs) >= cooldownMs) {
                allowed.set(true);
                return now;
            }
            return lastMs;
        });
        return allowed.get();
    }

    /**
     * Schedules coordinated command execution:
     * Per-Player Cooldown -> Compute Scope/Delay -> Wait -> Check #1 (Pre-API) -> Execute API/Work -> Final Check #2/3 -> Send.
     */
    public static void scheduleCoordinated(
            ScheduledExecutorService scheduler,
            Minecraft client,
            String channelType,
            String sender,
            String cmdType,
            String target,
            BiConsumer<PendingTask, String> workAfterDelay) {

        if (!tryConsumePlayerCooldown(client, channelType, sender)) {
            return;
        }

        String scopeId = buildScopeId(client, channelType);
        String cmdKey = buildCmdKey(scopeId, sender, cmdType, target);

        if (cmdKey != null && isRecentlyAnswered(cmdKey)) return;

        long delayMs = computeDelayMs(client, channelType, scopeId, sender, cmdType, cmdKey);
        if (delayMs < 0) return;

        if (cmdKey == null || delayMs == 0L) {
            // PM or Self-First command: execute immediately without extra delay
            PendingTask selfTask = (cmdKey != null) ? new PendingTask(cmdKey) : null;
            if (selfTask != null) {
                PENDING_TASKS.put(cmdKey, selfTask);
            }
            scheduler.execute(() -> {
                if (selfTask != null && (selfTask.cancelled.get() || isRecentlyAnswered(cmdKey))) {
                    PENDING_TASKS.remove(cmdKey);
                    return;
                }
                try {
                    workAfterDelay.accept(selfTask, cmdKey);
                } finally {
                    if (cmdKey != null) PENDING_TASKS.remove(cmdKey);
                }
            });
            return;
        }

        PendingTask existing = PENDING_TASKS.get(cmdKey);
        if (existing != null) existing.cancel();

        PendingTask task = new PendingTask(cmdKey);
        PENDING_TASKS.put(cmdKey, task);

        task.future = scheduler.schedule(() -> {
            // Check #1 (Pre-API Guard): Abort before making network requests if already answered!
            if (task.cancelled.get() || isRecentlyAnswered(cmdKey)) {
                PENDING_TASKS.remove(cmdKey);
                return;
            }
            try {
                workAfterDelay.accept(task, cmdKey);
            } finally {
                PENDING_TASKS.remove(cmdKey);
            }
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    /**
     * Performs Post-API and Main-Thread checks right before sending the chat command.
     */
    public static void sendIfUnclaimed(Minecraft client, PendingTask task, String cmdKey, String commandToSend) {
        if (task != null && task.cancelled.get()) return;
        if (cmdKey != null && isRecentlyAnswered(cmdKey)) return;

        client.execute(() -> {
            if (task != null && task.cancelled.get()) return;
            if (cmdKey != null && isRecentlyAnswered(cmdKey)) return;
            if (cmdKey != null) markAnswered(cmdKey);
            if (client.getConnection() != null) {
                client.getConnection().sendCommand(commandToSend);
            }
        });
    }
}
