package com.herovilleger.liveva.cosmetics;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;

import java.util.*;

/**
 * Thread-safe, zero-lag Aho-Corasick text replacer for custom player name colors,
 * bold/italic styling, custom names, and optional Hypixel rank tag hiding.
 */
public class TextReplacer {

    public static volatile boolean suppress = false;
    private static volatile Snapshot activeSnapshot = Snapshot.EMPTY;

    private static final int CACHE_SIZE = 256;
    private static final long ANIM_BUCKET_MS = 40L;
    private static final long ANIM_PERIOD_MS = 2200L;
    private static final float ANIM_CHAR_STEP = 0.085f;
    private static final int[] RAINBOW_STOPS = {0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0xAA55FF};
    private static final Set<String> HYPIXEL_RANKS = Set.of(
            "VIP", "VIP+", "MVP", "MVP+", "MVP++",
            "YOUTUBE", "YT", "PIG+++",
            "HELPER", "JR HELPER", "MOD", "GM", "ADMIN", "OWNER",
            "BUILD TEAM", "EVENTS", "MOJANG", "SLOTH", "MINISTER", "MAYOR"
    );

    public static boolean isActive() {
        return !suppress
                && CosmeticManager.cosmeticsEnabled
                && (CosmeticManager.renderCustomNames || CosmeticManager.hideAllHypixelRanks)
                && (activeSnapshot.count > 0 || activeSnapshot.hideAllRanks);
    }

    public static void rebuild(Collection<CosmeticData> allData) {
        Map<String, ReplacementSpec> entries = new LinkedHashMap<>();
        if (allData != null && CosmeticManager.renderCustomNames) {
            for (CosmeticData data : allData) {
                if (data == null || data.ign == null || data.ign.isEmpty() || !data.hasNameStyle()) {
                    continue;
                }
                String displayText = (data.customName != null && !data.customName.isEmpty())
                        ? data.customName
                        : data.ign;
                StyledName styled = buildStyledName(displayText, data.nameColor, data.shadowColor, data.nameBold, data.nameItalic);
                AnimatedColorSpec fgAnim = null;
                if (!containsLegacyCode(displayText) && isAnimatedColor(data.nameColor)) {
                    ColorStop[] stops = parsePositionedStops(data.nameColor);
                    if (stops != null && stops.length > 0) {
                        fgAnim = new AnimatedColorSpec(stops);
                    }
                }
                AnimatedColorSpec shadowAnim = null;
                if (!isNoShadow(data.shadowColor) && isAnimatedColor(data.shadowColor)) {
                    ColorStop[] shStops = parsePositionedStops(data.shadowColor);
                    if (shStops != null && shStops.length > 0) {
                        shadowAnim = new AnimatedColorSpec(shStops);
                    }
                }
                CharAnimSpec animSpec = (fgAnim != null || shadowAnim != null)
                        ? new CharAnimSpec(fgAnim, shadowAnim)
                        : null;
                entries.put(data.ign, new ReplacementSpec(styled.component, styled.legacyString, styled.modifiesFormat, data.hideRank, animSpec));
            }
        }
        boolean hideAll = CosmeticManager.hideAllHypixelRanks;
        activeSnapshot = (entries.isEmpty() && !hideAll) ? Snapshot.EMPTY : new Snapshot(entries, hideAll);
    }

    public static Component buildNameComponent(String displayText, String nameColor, boolean bold, boolean italic) {
        return buildStyledName(displayText, nameColor, "", bold, italic).component;
    }

    public static Component buildNameComponent(String displayText, String nameColor, String shadowColor, boolean bold, boolean italic) {
        return buildStyledName(displayText, nameColor, shadowColor, bold, italic).component;
    }

    public static String replaceString(String input) {
        if (!isActive() || input == null || input.isEmpty()) return input;
        return activeSnapshot.replaceString(input);
    }

    public static Component replaceComponent(Component input) {
        if (!isActive() || input == null) return input;
        return activeSnapshot.replaceComponent(input);
    }

    public static FormattedCharSequence replaceSequence(FormattedCharSequence input) {
        if (!isActive() || input == null || input == FormattedCharSequence.EMPTY) return input;
        return activeSnapshot.replaceSequence(input);
    }

    // ==================== COLOR / GRADIENT / STYLE BUILDER ====================

    private record ReplacementSpec(Component component, String legacyString, boolean modifiesFormat, boolean hideRank, CharAnimSpec animSpec) {}

    private record StyledName(Component component, String legacyString, boolean modifiesFormat) {}

    public static boolean isNoShadow(String raw) {
        if (raw == null) return false;
        String base = stripAnimPrefix(raw).trim().toLowerCase(Locale.ROOT);
        return "none".equals(base) || "noshadow".equals(base) || "no_shadow".equals(base)
                || "no-shadow".equals(base) || "transparent".equals(base) || "flat".equals(base);
    }

    public static boolean isAutoShadow(String raw) {
        if (raw == null) return true;
        String base = stripAnimPrefix(raw).trim().toLowerCase(Locale.ROOT);
        return base.isEmpty() || "auto".equals(base) || "off".equals(base)
                || "default".equals(base) || "clear".equals(base) || "reset".equals(base);
    }

    public static String setAnimatedShadow(String raw, boolean animated) {
        if (!animated) {
            if (isNoShadow(raw)) return "none";
            if (isAutoShadow(raw)) return "";
            return stripAnimPrefix(raw);
        }
        if (isNoShadow(raw) || isAutoShadow(raw)) {
            return "anim:rainbow";
        }
        return setAnimatedColor(raw, true);
    }

    public static String toggleAnimatedShadow(String raw) {
        return setAnimatedShadow(raw, !isAnimatedColor(raw));
    }

    public static int samplePreviewSwatchArgb(String raw, int emptyFallbackArgb) {
        if (raw == null || raw.trim().isEmpty() || isNoShadow(raw) || isAutoShadow(raw)) {
            return emptyFallbackArgb;
        }
        ColorStop[] stops = parsePositionedStops(raw);
        if (stops == null || stops.length == 0) {
            return emptyFallbackArgb;
        }
        if (isAnimatedColor(raw)) {
            ColorStop[] loop = buildLoopStops(stops);
            return 0xFF000000 | (sampleGradient(loop, positiveMod(-currentAnimPhase(), 1.0f)) & 0xFFFFFF);
        }
        return 0xFF000000 | (stops[0].rgb & 0xFFFFFF);
    }

    public static boolean isAnimatedColor(String raw) {
        if (raw == null) return false;
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("anim:") || lower.startsWith("animate:") || lower.startsWith("animated:")
                || "anim".equals(lower) || "animate".equals(lower) || "animated".equals(lower);
    }

    public static String stripAnimPrefix(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("animated:")) return trimmed.substring(9).trim();
        if (lower.startsWith("animate:")) return trimmed.substring(8).trim();
        if (lower.startsWith("anim:")) return trimmed.substring(5).trim();
        if ("anim".equals(lower) || "animate".equals(lower) || "animated".equals(lower)) return "";
        return trimmed;
    }

    public static String setAnimatedColor(String raw, boolean animated) {
        String base = stripAnimPrefix(raw);
        String lower = base.toLowerCase(Locale.ROOT);
        if (!animated) {
            return base;
        }
        if (base.isEmpty() || "off".equals(lower) || "none".equals(lower) || "default".equals(lower)) {
            return "anim:rainbow";
        }
        return "anim:" + base;
    }

    public static String toggleAnimatedColor(String raw) {
        return setAnimatedColor(raw, !isAnimatedColor(raw));
    }

    private record ColorStop(int rgb, float pos) {}

    private static StyledName buildStyledName(String text, String rawColor, String rawShadow, boolean bold, boolean italic) {
        if (text == null || text.isEmpty()) {
            return new StyledName(Component.empty(), "", false);
        }
        if (containsLegacyCode(text)) {
            return parseAmpersandStyledName(text, rawShadow, bold, italic);
        }
        boolean noShadow = isNoShadow(rawShadow);
        ColorStop[] shadowStops = (noShadow || isAutoShadow(rawShadow)) ? null : parsePositionedStops(rawShadow);
        boolean hasShadowStops = shadowStops != null && shadowStops.length > 0;
        boolean shadowAnimated = hasShadowStops && isAnimatedColor(rawShadow);

        Style fmtStyle = Style.EMPTY
                .withBold(bold ? Boolean.TRUE : null)
                .withItalic(italic ? Boolean.TRUE : null);
        if (noShadow) {
            fmtStyle = fmtStyle.withoutShadow();
        }
        String legacyFmt = (bold ? "§l" : "") + (italic ? "§o" : "");
        boolean hasFmt = bold || italic;

        ColorStop[] stops = parsePositionedStops(rawColor);
        boolean hasFgStops = stops != null && stops.length > 0;
        boolean fgAnimated = hasFgStops && isAnimatedColor(rawColor);

        boolean fgUniform = !hasFgStops || (!fgAnimated && stops.length == 1);
        boolean shUniform = !hasShadowStops || (!shadowAnimated && shadowStops.length == 1);

        if (fgUniform && shUniform) {
            Style s = fmtStyle;
            String legacyPrefix = "";
            boolean modFmt = hasFmt;
            if (hasFgStops) {
                int rgb = stops[0].rgb & 0xFFFFFF;
                s = s.withColor(rgb);
                legacyPrefix = legacyCodeForRgb(rgb);
                modFmt = true;
            }
            if (hasShadowStops) {
                s = s.withShadowColor(0xFF000000 | (shadowStops[0].rgb & 0xFFFFFF));
            }
            Component comp = Component.literal(text).withStyle(s);
            String legacy = legacyPrefix + legacyFmt + text;
            return new StyledName(comp, legacy, modFmt);
        }

        ColorStop[] activeFgStops = hasFgStops ? (fgAnimated ? buildLoopStops(stops) : stops) : null;
        ColorStop[] activeShStops = hasShadowStops ? (shadowAnimated ? buildLoopStops(shadowStops) : shadowStops) : null;
        float animPhase = (fgAnimated || shadowAnimated) ? currentAnimPhase() : 0f;
        int[] cps = text.codePoints().toArray();
        MutableComponent comp = Component.empty();
        int len = Math.max(1, cps.length - 1);
        for (int i = 0; i < cps.length; i++) {
            Style charStyle = fmtStyle;
            if (activeFgStops != null) {
                int rgb;
                if (!fgAnimated && activeFgStops.length == 1) {
                    rgb = activeFgStops[0].rgb & 0xFFFFFF;
                } else {
                    float t = fgAnimated
                            ? positiveMod(i * ANIM_CHAR_STEP - animPhase, 1.0f)
                            : ((cps.length == 1) ? 0f : (float) i / len);
                    rgb = sampleGradient(activeFgStops, t);
                }
                charStyle = charStyle.withColor(rgb);
            }
            if (activeShStops != null) {
                int shRgb;
                if (!shadowAnimated && activeShStops.length == 1) {
                    shRgb = activeShStops[0].rgb & 0xFFFFFF;
                } else {
                    float shT = shadowAnimated
                            ? positiveMod(i * ANIM_CHAR_STEP - animPhase, 1.0f)
                            : ((cps.length == 1) ? 0f : (float) i / len);
                    shRgb = sampleGradient(activeShStops, shT);
                }
                charStyle = charStyle.withShadowColor(0xFF000000 | (shRgb & 0xFFFFFF));
            }
            String ch = new String(Character.toChars(cps[i]));
            comp.append(Component.literal(ch).withStyle(charStyle));
        }
        String legacy = (hasFgStops ? legacyCodeForRgb(stops[0].rgb) : "") + legacyFmt + text;
        return new StyledName(comp, legacy, hasFgStops || hasFmt);
    }

    public static int[] parseColorStops(String raw) {
        ColorStop[] stops = parsePositionedStops(raw);
        if (stops == null || stops.length == 0) return null;
        int[] out = new int[stops.length];
        for (int i = 0; i < stops.length; i++) out[i] = stops[i].rgb;
        return out;
    }

    private static ColorStop[] makeEvenStops(int... rgbs) {
        int n = rgbs.length;
        ColorStop[] out = new ColorStop[n];
        for (int i = 0; i < n; i++) {
            out[i] = new ColorStop(rgbs[i] & 0xFFFFFF, n == 1 ? 0f : (float) i / (n - 1));
        }
        return out;
    }

    private static ColorStop[] parsePositionedStops(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String stripped = stripAnimPrefix(raw);
        String lower = stripped.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty() || "off".equals(lower) || "none".equals(lower) || "default".equals(lower)
                || "auto".equals(lower) || "noshadow".equals(lower) || "no_shadow".equals(lower)
                || "no-shadow".equals(lower) || "transparent".equals(lower) || "flat".equals(lower)) {
            return null;
        }
        if ("rainbow".equals(lower)) return makeEvenStops(RAINBOW_STOPS);
        if ("ocean".equals(lower)) return makeEvenStops(0x00E5FF, 0x3B82F6);
        if ("fire".equals(lower)) return makeEvenStops(0xFF5252, 0xFFAB00);
        if ("neon".equals(lower)) return makeEvenStops(0xE040FB, 0xFF4081);
        if ("cyber".equals(lower)) return makeEvenStops(0x00E5FF, 0xFF007F);
        if ("gold".equals(lower)) return makeEvenStops(0xFFD700, 0xFFF176);
        if ("mint".equals(lower)) return makeEvenStops(0x00E676, 0x00BFA5);

        String[] tokens = lower.split("[:\\-,]");
        List<Integer> rgbs = new ArrayList<>(tokens.length);
        List<Float> positions = new ArrayList<>(tokens.length);
        for (String tok : tokens) {
            String s = tok.trim();
            if (s.isEmpty()) continue;
            String colorPart = s;
            Float pos = null;
            int atIdx = s.indexOf('@');
            if (atIdx > 0) {
                colorPart = s.substring(0, atIdx).trim();
                String posPart = s.substring(atIdx + 1).replace("%", "").trim();
                try {
                    float pct = Float.parseFloat(posPart);
                    if (!Float.isNaN(pct) && !Float.isInfinite(pct)) {
                        pos = Math.max(0f, Math.min(100f, pct)) / 100f;
                    }
                } catch (NumberFormatException ignored) {}
            }
            Integer rgb = parseSingleHexOrName(colorPart);
            if (rgb != null) {
                rgbs.add(rgb & 0xFFFFFF);
                positions.add(pos);
            }
        }
        int n = rgbs.size();
        if (n == 0) return null;
        ColorStop[] out = new ColorStop[n];
        for (int i = 0; i < n; i++) {
            Float p = positions.get(i);
            float resolvedPos = (p != null) ? p : (n == 1 ? 0f : (float) i / (n - 1));
            out[i] = new ColorStop(rgbs.get(i), resolvedPos);
        }
        Arrays.sort(out, Comparator.comparingDouble(cs -> cs.pos));
        return out;
    }

    private static ColorStop[] buildLoopStops(ColorStop[] stops) {
        if (stops == null || stops.length == 0) return stops;
        if (stops.length == 1) {
            int c = stops[0].rgb & 0xFFFFFF;
            int r = Math.min(255, ((c >> 16) & 0xFF) + 95);
            int g = Math.min(255, ((c >> 8) & 0xFF) + 95);
            int b = Math.min(255, (c & 0xFF) + 95);
            int hi = (r << 16) | (g << 8) | b;
            if (hi == c) hi = 0x999999;
            return new ColorStop[]{new ColorStop(c, 0f), new ColorStop(hi, 0.5f), new ColorStop(c, 1f)};
        }
        ColorStop first = stops[0];
        ColorStop last = stops[stops.length - 1];
        if (first.rgb == last.rgb && first.pos <= 0.01f && last.pos >= 0.99f) {
            return stops;
        }
        List<ColorStop> loop = new ArrayList<>(stops.length + 2);
        float scale = last.pos >= 0.94f ? 0.85f : 1.0f;
        if (first.pos > 0.01f) {
            loop.add(new ColorStop(first.rgb, 0f));
        }
        for (ColorStop s : stops) {
            loop.add(new ColorStop(s.rgb, s.pos * scale));
        }
        loop.add(new ColorStop(first.rgb, 1.0f));
        return loop.toArray(new ColorStop[0]);
    }

    private static float positiveMod(float val, float mod) {
        float r = val % mod;
        return r < 0f ? r + mod : r;
    }

    private static float currentAnimPhase() {
        long bucketTime = (System.currentTimeMillis() / ANIM_BUCKET_MS) * ANIM_BUCKET_MS;
        return (float) (bucketTime % ANIM_PERIOD_MS) / (float) ANIM_PERIOD_MS;
    }

    private static Integer parseSingleHexOrName(String s) {
        if (s.isEmpty()) return null;
        int preset = CosmeticManager.parseColorInput(s);
        if (preset != -1) return preset & 0xFFFFFF;
        String hex = s.startsWith("#") ? s.substring(1) : s;
        if (hex.matches("[0-9a-f]{6}")) {
            return Integer.parseInt(hex, 16);
        }
        return null;
    }

    private static int sampleGradient(ColorStop[] stops, float t) {
        if (stops == null || stops.length == 0) return 0xFFFFFF;
        if (stops.length == 1) return stops[0].rgb;
        float clamped = Math.max(0f, Math.min(1f, t));
        if (clamped <= stops[0].pos) return stops[0].rgb;
        ColorStop last = stops[stops.length - 1];
        if (clamped >= last.pos) return last.rgb;
        for (int i = 0; i < stops.length - 1; i++) {
            ColorStop a = stops[i];
            ColorStop b = stops[i + 1];
            if (clamped >= a.pos && clamped <= b.pos) {
                float span = b.pos - a.pos;
                float frac = (span <= 0.0001f) ? 0f : (clamped - a.pos) / span;
                int c0 = a.rgb;
                int c1 = b.rgb;
                int r = Math.round(((c0 >> 16) & 0xFF) + (((c1 >> 16) & 0xFF) - ((c0 >> 16) & 0xFF)) * frac);
                int g = Math.round(((c0 >> 8) & 0xFF) + (((c1 >> 8) & 0xFF) - ((c0 >> 8) & 0xFF)) * frac);
                int bl = Math.round((c0 & 0xFF) + ((c1 & 0xFF) - (c0 & 0xFF)) * frac);
                return ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (bl & 0xFF);
            }
        }
        return last.rgb;
    }

    private static final int[] LEGACY_COLOR_RGB = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };
    private static final char[] LEGACY_COLOR_CHARS = {
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    };

    private static String legacyCodeForRgb(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        char bestChar = 'f';
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < LEGACY_COLOR_RGB.length; i++) {
            int col = LEGACY_COLOR_RGB[i];
            int dr = r - ((col >> 16) & 0xFF);
            int dg = g - ((col >> 8) & 0xFF);
            int db = b - (col & 0xFF);
            int dist = dr * dr + dg * dg + db * db;
            if (dist < bestDist) {
                bestDist = dist;
                bestChar = LEGACY_COLOR_CHARS[i];
            }
        }
        return "§" + bestChar;
    }

    private static boolean containsLegacyCode(String text) {
        for (int i = 0; i + 1 < text.length(); i++) {
            char c = text.charAt(i);
            if ((c == '&' || c == '§') && isLegacyCodeChar(text.charAt(i + 1))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLegacyCodeChar(char c) {
        char lc = Character.toLowerCase(c);
        return (lc >= '0' && lc <= '9')
                || (lc >= 'a' && lc <= 'f')
                || lc == 'k' || lc == 'l' || lc == 'm' || lc == 'n' || lc == 'o' || lc == 'r';
    }

    private static Integer rgbForLegacyChar(char lc) {
        for (int i = 0; i < LEGACY_COLOR_CHARS.length; i++) {
            if (LEGACY_COLOR_CHARS[i] == lc) return LEGACY_COLOR_RGB[i];
        }
        return null;
    }

    private static Style makeLegacyStyle(Integer colorRgb, boolean b, boolean it, boolean ul, boolean st, boolean obf) {
        Style s = Style.EMPTY;
        if (colorRgb != null) s = s.withColor(colorRgb & 0xFFFFFF);
        if (b) s = s.withBold(Boolean.TRUE);
        if (it) s = s.withItalic(Boolean.TRUE);
        if (ul) s = s.withUnderlined(Boolean.TRUE);
        if (st) s = s.withStrikethrough(Boolean.TRUE);
        if (obf) s = s.withObfuscated(Boolean.TRUE);
        return s;
    }

    private static StyledName parseAmpersandStyledName(String text, String rawShadow, boolean globalBold, boolean globalItalic) {
        boolean noShadow = isNoShadow(rawShadow);
        ColorStop[] shadowStops = (noShadow || isAutoShadow(rawShadow)) ? null : parsePositionedStops(rawShadow);
        boolean hasShadowStops = shadowStops != null && shadowStops.length > 0;
        boolean shadowAnimated = hasShadowStops && isAnimatedColor(rawShadow);
        boolean perCharShadow = hasShadowStops && (shadowAnimated || shadowStops.length > 1);
        Integer uniformShadowArgb = noShadow
                ? Integer.valueOf(0)
                : (hasShadowStops && !perCharShadow ? Integer.valueOf(0xFF000000 | (shadowStops[0].rgb & 0xFFFFFF)) : null);

        MutableComponent comp = Component.empty();
        List<Integer> visCps = perCharShadow ? new ArrayList<>(text.length()) : null;
        List<Style> visStyles = perCharShadow ? new ArrayList<>(text.length()) : null;
        StringBuilder seg = new StringBuilder();
        StringBuilder legacySb = new StringBuilder();
        if (globalBold) legacySb.append("§l");
        if (globalItalic) legacySb.append("§o");

        Integer curColor = null;
        boolean b = globalBold;
        boolean it = globalItalic;
        boolean ul = false;
        boolean st = false;
        boolean obf = false;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < text.length() && isLegacyCodeChar(text.charAt(i + 1))) {
                if (seg.length() > 0 && !perCharShadow) {
                    Style segStyle = makeLegacyStyle(curColor, b, it, ul, st, obf);
                    if (uniformShadowArgb != null) {
                        segStyle = (uniformShadowArgb == 0) ? segStyle.withoutShadow() : segStyle.withShadowColor(uniformShadowArgb);
                    }
                    comp.append(Component.literal(seg.toString()).withStyle(segStyle));
                    seg.setLength(0);
                }
                char code = Character.toLowerCase(text.charAt(++i));
                legacySb.append('§').append(code);
                Integer col = rgbForLegacyChar(code);
                if (col != null) {
                    curColor = col;
                    b = globalBold;
                    it = globalItalic;
                    ul = false;
                    st = false;
                    obf = false;
                    if (globalBold) legacySb.append("§l");
                    if (globalItalic) legacySb.append("§o");
                } else if (code == 'l') {
                    b = true;
                } else if (code == 'o') {
                    it = true;
                } else if (code == 'n') {
                    ul = true;
                } else if (code == 'm') {
                    st = true;
                } else if (code == 'k') {
                    obf = true;
                } else if (code == 'r') {
                    curColor = null;
                    b = globalBold;
                    it = globalItalic;
                    ul = false;
                    st = false;
                    obf = false;
                    if (globalBold) legacySb.append("§l");
                    if (globalItalic) legacySb.append("§o");
                }
            } else {
                legacySb.append(c);
                if (perCharShadow) {
                    int cp = c;
                    if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                        char low = text.charAt(++i);
                        legacySb.append(low);
                        cp = Character.toCodePoint(c, low);
                    }
                    visCps.add(cp);
                    visStyles.add(makeLegacyStyle(curColor, b, it, ul, st, obf));
                } else {
                    seg.append(c);
                }
            }
        }
        if (perCharShadow && visCps != null && !visCps.isEmpty()) {
            ColorStop[] activeShStops = shadowAnimated ? buildLoopStops(shadowStops) : shadowStops;
            float animPhase = shadowAnimated ? currentAnimPhase() : 0f;
            int n = visCps.size();
            int len = Math.max(1, n - 1);
            for (int k = 0; k < n; k++) {
                float shT = shadowAnimated
                        ? positiveMod(k * ANIM_CHAR_STEP - animPhase, 1.0f)
                        : ((n == 1) ? 0f : (float) k / len);
                int shRgb = sampleGradient(activeShStops, shT);
                Style chStyle = visStyles.get(k).withShadowColor(0xFF000000 | (shRgb & 0xFFFFFF));
                comp.append(Component.literal(new String(Character.toChars(visCps.get(k)))).withStyle(chStyle));
            }
        } else if (seg.length() > 0) {
            Style segStyle = makeLegacyStyle(curColor, b, it, ul, st, obf);
            if (uniformShadowArgb != null) {
                segStyle = (uniformShadowArgb == 0) ? segStyle.withoutShadow() : segStyle.withShadowColor(uniformShadowArgb);
            }
            comp.append(Component.literal(seg.toString()).withStyle(segStyle));
        }
        return new StyledName(comp, legacySb.toString(), true);
    }

    // ==================== AHO-CORASICK SNAPSHOT ====================

    private static final class Snapshot {
        static final Snapshot EMPTY = new Snapshot(Collections.emptyMap(), false);

        private final Node root = new Node();
        private final int count;
        private final boolean hideAllRanks;
        private final int[][] ia;
        private final String[] r0;
        private final boolean[] r0ModifiesFormat;
        private final boolean[] rHideRank;
        private final boolean hasAnimatedSpecs;
        private final List<List<CharStyle>> r1Parts;
        private final IntOpenHashSet firstChars = new IntOpenHashSet();

        private final Map<String, String> stringCache = Collections.synchronizedMap(new LruCache<>(CACHE_SIZE));
        private final Map<Component, Component> componentCache = Collections.synchronizedMap(new LruCache<>(CACHE_SIZE));
        private final Map<FormattedCharSequence, FormattedCharSequence> sequenceCache = Collections.synchronizedMap(new LruCache<>(CACHE_SIZE));

        Snapshot(Map<String, ReplacementSpec> map, boolean hideAllRanks) {
            this.hideAllRanks = hideAllRanks;
            List<String> keys = new ArrayList<>(map.keySet());
            keys.sort((a, b) -> Integer.compare(b.length(), a.length()));
            this.count = keys.size();
            this.ia = new int[count][];
            this.r0 = new String[count];
            this.r0ModifiesFormat = new boolean[count];
            this.rHideRank = new boolean[count];
            this.r1Parts = new ArrayList<>(count);
            boolean anyAnim = false;

            for (int i = 0; i < count; i++) {
                String k = keys.get(i);
                ReplacementSpec spec = map.get(k);
                ia[i] = k.codePoints().toArray();
                r0[i] = spec.legacyString;
                r0ModifiesFormat[i] = spec.modifiesFormat;
                rHideRank[i] = spec.hideRank;
                if (spec.animSpec != null) anyAnim = true;
                r1Parts.add(flattenSequence(spec.component.getVisualOrderText(), spec.animSpec));
                if (ia[i].length > 0) {
                    firstChars.add(ia[i][0]);
                }
            }
            this.hasAnimatedSpecs = anyAnim;

            for (int i = 0; i < count; i++) {
                Node cur = root;
                for (int cp : ia[i]) {
                    Node child = cur.next.get(cp);
                    if (child == null) {
                        child = new Node();
                        cur.next.put(cp, child);
                    }
                    cur = child;
                }
                cur.output = i;
            }

            root.fail = root;
            ArrayDeque<Node> queue = new ArrayDeque<>(Math.max(4, count * 4));
            for (Node child : root.next.values()) {
                child.fail = root;
                queue.addLast(child);
            }
            while (!queue.isEmpty()) {
                Node cur = queue.removeFirst();
                Node fail = cur.fail;
                for (var entry : cur.next.int2ObjectEntrySet()) {
                    Node child = entry.getValue();
                    Node f = fail.next.get(entry.getIntKey());
                    child.fail = (f != null) ? f : root;
                    if (child.output == -1) child.output = child.fail.output;
                    queue.addLast(child);
                }
                for (var entry : fail.next.int2ObjectEntrySet()) {
                    cur.next.putIfAbsent(entry.getIntKey(), entry.getValue());
                }
            }
        }

        private static List<CharStyle> flattenSequence(FormattedCharSequence seq, CharAnimSpec animSpec) {
            List<CharStyle> list = new ArrayList<>();
            seq.accept((idx, style, cp) -> {
                list.add(new CharStyle(cp, style, animSpec, list.size()));
                return true;
            });
            return list;
        }

        String replaceString(String input) {
            String cached = stringCache.get(input);
            if (cached != null) return cached;
            String out = computeReplaceString(input);
            stringCache.put(input, out);
            return out;
        }

        private String computeReplaceString(String input) {
            String working = hideAllRanks ? stripGlobalRanksFromString(input) : input;
            boolean rankChanged = !working.equals(input);

            if (count == 0) return working;
            int[] chars = working.codePoints().toArray();
            int size = chars.length;
            if (size == 0) return working;

            boolean anyFirst = false;
            for (int c : chars) {
                if (firstChars.contains(c)) {
                    anyFirst = true;
                    break;
                }
            }
            if (!anyFirst) return working;

            StringBuilder sb = new StringBuilder(size + 32);
            int[] buf = new int[size];
            int bl = 0;
            int i = 0;
            Node state = root;
            boolean matched = rankChanged;

            int pendingOut = -1;
            int pendingStartAbs = -1;
            int pendingEndAbs = -1;
            int pendingBl = -1;

            while (i < size) {
                Node next = state.next.get(chars[i]);
                state = (next != null) ? next : root;
                buf[bl++] = chars[i];

                if (state.output >= 0) {
                    int len = ia[state.output].length;
                    int startAbs = i - len + 1;
                    int effPrev = findBeforeColor(chars, startAbs);
                    boolean validBefore = effPrev < 0 || !isNameChar(chars[effPrev]);
                    boolean validAfter = i == size - 1 || !isNameChar(chars[i + 1]);
                    if (validBefore && validAfter) {
                        if (pendingOut == -1 || startAbs == pendingStartAbs) {
                            pendingOut = state.output;
                            pendingStartAbs = startAbs;
                            pendingEndAbs = i;
                            pendingBl = bl;
                        } else {
                            int matchLen = ia[pendingOut].length;
                            int keep = pendingBl - matchLen;
                            int flushEnd = rHideRank[pendingOut] ? findHypixelRankTrimStart(buf, null, keep) : keep;
                            for (int j = 0; j < flushEnd; j++) sb.appendCodePoint(buf[j]);
                            sb.append(r0[pendingOut]);
                            if (r0ModifiesFormat[pendingOut]) {
                                int prevColor = findActiveLegacyColor(chars, pendingStartAbs);
                                sb.append('§').append(prevColor != 0 ? (char) prevColor : 'r');
                            }
                            matched = true;
                            i = pendingEndAbs + 1;
                            bl = 0;
                            state = root;
                            pendingOut = -1;
                            continue;
                        }
                    }
                }
                i++;
            }

            if (pendingOut != -1) {
                int matchLen = ia[pendingOut].length;
                int trailingLen = bl - pendingBl;
                int keep = pendingBl - matchLen;
                int flushEnd = rHideRank[pendingOut] ? findHypixelRankTrimStart(buf, null, keep) : keep;
                for (int j = 0; j < flushEnd; j++) sb.appendCodePoint(buf[j]);
                sb.append(r0[pendingOut]);
                if (r0ModifiesFormat[pendingOut]) {
                    int prevColor = findActiveLegacyColor(chars, pendingStartAbs);
                    sb.append('§').append(prevColor != 0 ? (char) prevColor : 'r');
                }
                matched = true;
                for (int k = 0; k < trailingLen; k++) sb.appendCodePoint(buf[pendingBl + k]);
                bl = 0;
            }

            if (!matched) return input;
            for (int j = 0; j < bl; j++) sb.appendCodePoint(buf[j]);
            return sb.toString();
        }

        Component replaceComponent(Component input) {
            Component cached = componentCache.get(input);
            if (cached != null) return cached;
            Component out = computeReplaceComponent(input);
            componentCache.put(input, out);
            return out;
        }

        private Component computeReplaceComponent(Component input) {
            List<Integer> charList = new ArrayList<>(64);
            List<Style> styleList = new ArrayList<>(64);
            input.visit((style, str) -> {
                str.codePoints().forEach(cp -> {
                    charList.add(cp);
                    styleList.add(style);
                });
                return Optional.empty();
            }, Style.EMPTY);

            int size = charList.size();
            if (size == 0) return input;

            int[] chars = new int[size];
            Style[] inStyles = new Style[size];
            for (int k = 0; k < size; k++) {
                chars[k] = charList.get(k);
                inStyles[k] = styleList.get(k);
            }

            boolean globalStripped = false;
            if (hideAllRanks) {
                StrippedResult sr = stripGlobalRanks(chars, inStyles);
                if (sr.changed) {
                    chars = sr.chars;
                    inStyles = sr.styles;
                    size = chars.length;
                    globalStripped = true;
                    if (size == 0) return Component.empty();
                }
            }

            boolean anyFirst = false;
            if (count > 0) {
                for (int k = 0; k < size; k++) {
                    if (firstChars.contains(chars[k])) {
                        anyFirst = true;
                        break;
                    }
                }
            }
            if (!anyFirst) {
                if (!globalStripped) return input;
                MutableComponent rebuilt = Component.empty();
                flushComponentRun(rebuilt, chars, inStyles, size);
                return rebuilt;
            }

            MutableComponent result = Component.empty();
            int[] b = new int[size];
            Style[] bs = new Style[size];
            int bl = 0;
            int i = 0;
            Node state = root;
            boolean matched = globalStripped;

            int pendingOut = -1;
            int pendingStartAbs = -1;
            int pendingEndAbs = -1;
            int pendingBl = -1;

            while (i < size) {
                Node next = state.next.get(chars[i]);
                state = (next != null) ? next : root;
                b[bl] = chars[i];
                bs[bl] = inStyles[i];
                bl++;

                if (state.output >= 0) {
                    int len = ia[state.output].length;
                    int startAbs = i - len + 1;
                    int effPrev = findBeforeColor(chars, startAbs);
                    boolean validBefore = effPrev < 0 || !isNameChar(chars[effPrev]);
                    boolean validAfter = i == size - 1 || !isNameChar(chars[i + 1]);
                    if (validBefore && validAfter) {
                        if (pendingOut == -1 || startAbs == pendingStartAbs) {
                            pendingOut = state.output;
                            pendingStartAbs = startAbs;
                            pendingEndAbs = i;
                            pendingBl = bl;
                        } else {
                            int matchLen = ia[pendingOut].length;
                            int keep = pendingBl - matchLen;
                            int flushEnd = rHideRank[pendingOut] ? findHypixelRankTrimStart(b, bs, keep) : keep;
                            flushComponentRun(result, b, bs, flushEnd);
                            Style baseStyle = bs[keep];
                            appendStyledReplacement(result, r1Parts.get(pendingOut), baseStyle);
                            matched = true;
                            i = pendingEndAbs + 1;
                            bl = 0;
                            state = root;
                            pendingOut = -1;
                            continue;
                        }
                    }
                }
                i++;
            }

            if (pendingOut != -1) {
                int matchLen = ia[pendingOut].length;
                int trailingLen = bl - pendingBl;
                int keep = pendingBl - matchLen;
                int flushEnd = rHideRank[pendingOut] ? findHypixelRankTrimStart(b, bs, keep) : keep;
                flushComponentRun(result, b, bs, flushEnd);
                Style baseStyle = bs[keep];
                appendStyledReplacement(result, r1Parts.get(pendingOut), baseStyle);
                matched = true;
                for (int k = 0; k < trailingLen; k++) {
                    b[k] = b[pendingBl + k];
                    bs[k] = bs[pendingBl + k];
                }
                bl = trailingLen;
            }

            if (!matched) return input;
            flushComponentRun(result, b, bs, bl);
            return result;
        }

        FormattedCharSequence replaceSequence(FormattedCharSequence input) {
            FormattedCharSequence cached = sequenceCache.get(input);
            if (cached != null) return cached;
            FormattedCharSequence out = computeReplaceSequence(input);
            if (out != input) {
                sequenceCache.put(input, out);
            }
            return out;
        }

        private FormattedCharSequence computeReplaceSequence(FormattedCharSequence input) {
            final boolean[] needsWork = {false};
            input.accept((idx, style, cp) -> {
                if ((count > 0 && firstChars.contains(cp)) || (hideAllRanks && cp == '[')) {
                    needsWork[0] = true;
                    return false;
                }
                return true;
            });
            if (!needsWork[0]) return input;

            List<Integer> charList = new ArrayList<>(64);
            List<Style> styleList = new ArrayList<>(64);
            input.accept((idx, style, cp) -> {
                charList.add(cp);
                styleList.add(style);
                return true;
            });

            int size = charList.size();
            if (size == 0) return input;
            int[] chars = new int[size];
            Style[] inStyles = new Style[size];
            for (int k = 0; k < size; k++) {
                chars[k] = charList.get(k);
                inStyles[k] = styleList.get(k);
            }

            boolean globalStripped = false;
            if (hideAllRanks) {
                StrippedResult sr = stripGlobalRanks(chars, inStyles);
                if (sr.changed) {
                    chars = sr.chars;
                    inStyles = sr.styles;
                    size = chars.length;
                    globalStripped = true;
                    if (size == 0) return FormattedCharSequence.EMPTY;
                }
            }

            boolean anyFirst = false;
            if (count > 0) {
                for (int k = 0; k < size; k++) {
                    if (firstChars.contains(chars[k])) {
                        anyFirst = true;
                        break;
                    }
                }
            }
            if (!anyFirst) {
                if (!globalStripped) return input;
                final int[] finalChars = chars;
                final Style[] finalStyles = inStyles;
                return sink -> {
                    for (int j = 0; j < finalStyles.length; j++) {
                        if (!sink.accept(j, finalStyles[j], finalChars[j])) return false;
                    }
                    return true;
                };
            }

            List<Integer> outChars = new ArrayList<>(size + 16);
            List<Style> outStyles = new ArrayList<>(size + 16);
            List<CharAnimSpec> outAnims = hasAnimatedSpecs ? new ArrayList<>(size + 16) : null;
            List<Integer> outAnimIdx = hasAnimatedSpecs ? new ArrayList<>(size + 16) : null;
            boolean anyAnimUsed = false;

            int[] b = new int[size];
            Style[] bs = new Style[size];
            int bl = 0;
            int i = 0;
            Node state = root;
            boolean matched = globalStripped;

            int pendingOut = -1;
            int pendingStartAbs = -1;
            int pendingEndAbs = -1;
            int pendingBl = -1;

            while (i < size) {
                Node next = state.next.get(chars[i]);
                state = (next != null) ? next : root;
                b[bl] = chars[i];
                bs[bl] = inStyles[i];
                bl++;

                if (state.output >= 0) {
                    int len = ia[state.output].length;
                    int startAbs = i - len + 1;
                    int effPrev = findBeforeColor(chars, startAbs);
                    boolean validBefore = effPrev < 0 || !isNameChar(chars[effPrev]);
                    boolean validAfter = i == size - 1 || !isNameChar(chars[i + 1]);
                    if (validBefore && validAfter) {
                        if (pendingOut == -1 || startAbs == pendingStartAbs) {
                            pendingOut = state.output;
                            pendingStartAbs = startAbs;
                            pendingEndAbs = i;
                            pendingBl = bl;
                        } else {
                            int matchLen = ia[pendingOut].length;
                            int keep = pendingBl - matchLen;
                            int flushEnd = rHideRank[pendingOut] ? findHypixelRankTrimStart(b, bs, keep) : keep;
                            for (int j = 0; j < flushEnd; j++) {
                                outChars.add(b[j]);
                                outStyles.add(bs[j]);
                                if (outAnims != null) {
                                    outAnims.add(null);
                                    outAnimIdx.add(0);
                                }
                            }
                            Style baseStyle = bs[keep];
                            for (CharStyle cs : r1Parts.get(pendingOut)) {
                                outChars.add(cs.cp);
                                outStyles.add(cs.style.applyTo(baseStyle));
                                if (outAnims != null) {
                                    outAnims.add(cs.anim);
                                    outAnimIdx.add(cs.animIdx);
                                    if (cs.anim != null) anyAnimUsed = true;
                                }
                            }
                            matched = true;
                            i = pendingEndAbs + 1;
                            bl = 0;
                            state = root;
                            pendingOut = -1;
                            continue;
                        }
                    }
                }
                i++;
            }

            if (pendingOut != -1) {
                int matchLen = ia[pendingOut].length;
                int trailingLen = bl - pendingBl;
                int keep = pendingBl - matchLen;
                int flushEnd = rHideRank[pendingOut] ? findHypixelRankTrimStart(b, bs, keep) : keep;
                for (int j = 0; j < flushEnd; j++) {
                    outChars.add(b[j]);
                    outStyles.add(bs[j]);
                    if (outAnims != null) {
                        outAnims.add(null);
                        outAnimIdx.add(0);
                    }
                }
                Style baseStyle = bs[keep];
                for (CharStyle cs : r1Parts.get(pendingOut)) {
                    outChars.add(cs.cp);
                    outStyles.add(cs.style.applyTo(baseStyle));
                    if (outAnims != null) {
                        outAnims.add(cs.anim);
                        outAnimIdx.add(cs.animIdx);
                        if (cs.anim != null) anyAnimUsed = true;
                    }
                }
                matched = true;
                for (int k = 0; k < trailingLen; k++) {
                    b[k] = b[pendingBl + k];
                    bs[k] = bs[pendingBl + k];
                }
                bl = trailingLen;
            }

            if (!matched) return input;
            for (int j = 0; j < bl; j++) {
                outChars.add(b[j]);
                outStyles.add(bs[j]);
                if (outAnims != null) {
                    outAnims.add(null);
                    outAnimIdx.add(0);
                }
            }

            final int[] finalChars = new int[outChars.size()];
            final Style[] finalStyles = outStyles.toArray(new Style[0]);
            for (int k = 0; k < finalChars.length; k++) finalChars[k] = outChars.get(k);

            if (anyAnimUsed && outAnims != null) {
                final CharAnimSpec[] finalAnims = outAnims.toArray(new CharAnimSpec[0]);
                final int[] finalAnimIdx = new int[outAnimIdx.size()];
                for (int k = 0; k < finalAnimIdx.length; k++) finalAnimIdx[k] = outAnimIdx.get(k);
                return new AnimatedSequence(finalChars, finalStyles, finalAnims, finalAnimIdx);
            }

            return sink -> {
                for (int j = 0; j < finalStyles.length; j++) {
                    if (!sink.accept(j, finalStyles[j], finalChars[j])) return false;
                }
                return true;
            };
        }

        // ==================== HYPIXEL RANK TAG HELPERS ====================

        /**
         * If b[0..keep-1] ends with a Hypixel rank tag such as "[MVP+] " (possibly split by § codes),
         * returns the index of '[' so the rank prefix is trimmed before the player's IGN.
         * Never removes LiveVA's own badge (tagged with Style.insertion == "liveva_badge").
         */
        private static int findHypixelRankTrimStart(int[] b, Style[] bs, int keep) {
            if (keep <= 3) return keep;
            int idx = findBeforeColor(b, keep);
            boolean hasSpace = false;
            while (idx >= 0 && (b[idx] == ' ' || b[idx] == '\u00A0')) {
                hasSpace = true;
                idx = findBeforeColor(b, idx);
            }
            if (!hasSpace || idx < 0 || b[idx] != ']') {
                return keep;
            }
            if (bs != null && bs[idx] != null && "liveva_badge".equals(bs[idx].getInsertion())) {
                return keep;
            }

            int closeIdx = idx;
            idx--;
            int scanned = 0;
            int openIdx = -1;
            while (idx >= 0 && scanned < 22) {
                if (bs != null && bs[idx] != null && "liveva_badge".equals(bs[idx].getInsertion())) {
                    return keep;
                }
                if (b[idx] == '[') {
                    openIdx = idx;
                    break;
                }
                idx--;
                scanned++;
            }
            if (openIdx < 0) return keep;

            String rankText = extractPlainUpper(b, openIdx + 1, closeIdx);
            if (!HYPIXEL_RANKS.contains(rankText)) {
                return keep;
            }
            return openIdx;
        }

        private record StrippedResult(int[] chars, Style[] styles, boolean changed) {}

        private static StrippedResult stripGlobalRanks(int[] chars, Style[] styles) {
            boolean hasBracket = false;
            for (int cp : chars) {
                if (cp == '[') {
                    hasBracket = true;
                    break;
                }
            }
            if (!hasBracket) return new StrippedResult(chars, styles, false);

            int n = chars.length;
            List<Integer> outC = new ArrayList<>(n);
            List<Style> outS = new ArrayList<>(n);
            boolean changed = false;
            int i = 0;
            while (i < n) {
                if (chars[i] == '[' && (styles[i] == null || !"liveva_badge".equals(styles[i].getInsertion()))) {
                    int close = -1;
                    for (int j = i + 1; j < n && (j - i) <= 22; j++) {
                        if (styles[j] != null && "liveva_badge".equals(styles[j].getInsertion())) {
                            close = -1;
                            break;
                        }
                        if (chars[j] == '[') break;
                        if (chars[j] == ']') {
                            close = j;
                            break;
                        }
                    }
                    if (close > i + 1) {
                        String rankText = extractPlainUpper(chars, i + 1, close);
                        if (HYPIXEL_RANKS.contains(rankText)) {
                            int after = close + 1;
                            while (after + 1 < n && chars[after] == 0x00A7) after += 2;
                            boolean hadSpace = false;
                            while (after < n && (chars[after] == ' ' || chars[after] == '\u00A0')) {
                                hadSpace = true;
                                after++;
                            }
                            int afterColors = after;
                            while (afterColors + 1 < n && chars[afterColors] == 0x00A7) afterColors += 2;
                            if (hadSpace && afterColors < n && isNameChar(chars[afterColors])) {
                                changed = true;
                                i = after;
                                continue;
                            }
                        }
                    }
                }
                outC.add(chars[i]);
                outS.add(styles[i]);
                i++;
            }
            if (!changed) return new StrippedResult(chars, styles, false);
            int[] rc = new int[outC.size()];
            for (int k = 0; k < rc.length; k++) rc[k] = outC.get(k);
            return new StrippedResult(rc, outS.toArray(new Style[0]), true);
        }

        private static String stripGlobalRanksFromString(String input) {
            if (input.indexOf('[') < 0) return input;
            int[] chars = input.codePoints().toArray();
            Style[] dummy = new Style[chars.length];
            StrippedResult sr = stripGlobalRanks(chars, dummy);
            if (!sr.changed) return input;
            StringBuilder sb = new StringBuilder(sr.chars.length);
            for (int cp : sr.chars) sb.appendCodePoint(cp);
            return sb.toString();
        }

        private static String extractPlainUpper(int[] arr, int from, int to) {
            StringBuilder sb = new StringBuilder();
            for (int k = from; k < to; k++) {
                if (arr[k] == 0x00A7) {
                    k++;
                    continue;
                }
                sb.appendCodePoint(Character.toUpperCase(arr[k]));
            }
            return sb.toString();
        }

        private static void flushComponentRun(MutableComponent out, int[] b, Style[] bs, int len) {
            int j = 0;
            while (j < len) {
                Style s = bs[j];
                StringBuilder seg = new StringBuilder();
                while (j < len && bs[j].equals(s)) {
                    seg.appendCodePoint(b[j]);
                    j++;
                }
                out.append(Component.literal(seg.toString()).withStyle(s));
            }
        }

        private static void appendStyledReplacement(MutableComponent out, List<CharStyle> parts, Style baseStyle) {
            for (CharStyle cs : parts) {
                out.append(Component.literal(new String(Character.toChars(cs.cp))).withStyle(cs.style.applyTo(baseStyle)));
            }
        }

        private static boolean isNameChar(int cp) {
            return (cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z') || (cp >= '0' && cp <= '9') || cp == '_';
        }

        private static int findBeforeColor(int[] chars, int startAbs) {
            int idx = startAbs - 1;
            while (idx >= 1 && chars[idx - 1] == 0x00A7) {
                idx -= 2;
            }
            return idx;
        }

        private static int findActiveLegacyColor(int[] chars, int beforeIdx) {
            int color = 0;
            for (int i = 0; i + 1 < beforeIdx; i++) {
                if (chars[i] == 0x00A7) {
                    char code = Character.toLowerCase((char) chars[i + 1]);
                    if ((code >= '0' && code <= '9') || (code >= 'a' && code <= 'f')) {
                        color = code;
                    } else if (code == 'r') {
                        color = 0;
                    }
                    i++;
                }
            }
            return color;
        }
    }

    private record CharAnimSpec(AnimatedColorSpec fg, AnimatedColorSpec shadow) {}

    private record CharStyle(int cp, Style style, CharAnimSpec anim, int animIdx) {}

    private static final class AnimatedColorSpec {
        private record FrameColors(long bucket, TextColor[] colors, int[] shadowArgbs) {}

        private final ColorStop[] loopStops;
        private volatile FrameColors frameCache;

        AnimatedColorSpec(ColorStop[] rawStops) {
            this.loopStops = buildLoopStops(rawStops);
        }

        TextColor colorAt(int charIdx, long bucket) {
            FrameColors fc = this.frameCache;
            if (fc == null || fc.bucket != bucket) {
                fc = computeFrame(bucket);
                this.frameCache = fc;
            }
            int idx = Math.max(0, Math.min(fc.colors.length - 1, charIdx));
            return fc.colors[idx];
        }

        int shadowArgbAt(int charIdx, long bucket) {
            FrameColors fc = this.frameCache;
            if (fc == null || fc.bucket != bucket) {
                fc = computeFrame(bucket);
                this.frameCache = fc;
            }
            int idx = Math.max(0, Math.min(fc.shadowArgbs.length - 1, charIdx));
            return fc.shadowArgbs[idx];
        }

        private FrameColors computeFrame(long bucket) {
            int slots = 48;
            TextColor[] arr = new TextColor[slots];
            int[] argbArr = new int[slots];
            long timeMs = bucket * ANIM_BUCKET_MS;
            float phase = (float) (timeMs % ANIM_PERIOD_MS) / (float) ANIM_PERIOD_MS;
            for (int i = 0; i < slots; i++) {
                float t = positiveMod(i * ANIM_CHAR_STEP - phase, 1.0f);
                int rgb = sampleGradient(loopStops, t) & 0xFFFFFF;
                arr[i] = TextColor.fromRgb(rgb);
                argbArr[i] = 0xFF000000 | rgb;
            }
            return new FrameColors(bucket, arr, argbArr);
        }
    }

    private static final class AnimatedSequence implements FormattedCharSequence {
        private record ResolvedStyles(long bucket, Style[] styles) {}

        private final int[] chars;
        private final Style[] baseStyles;
        private final CharAnimSpec[] anims;
        private final int[] animIdx;
        private volatile ResolvedStyles resolvedCache;

        AnimatedSequence(int[] chars, Style[] baseStyles, CharAnimSpec[] anims, int[] animIdx) {
            this.chars = chars;
            this.baseStyles = baseStyles;
            this.anims = anims;
            this.animIdx = animIdx;
        }

        @Override
        public boolean accept(net.minecraft.util.FormattedCharSink sink) {
            long bucket = System.currentTimeMillis() / ANIM_BUCKET_MS;
            ResolvedStyles rc = this.resolvedCache;
            if (rc == null || rc.bucket != bucket) {
                Style[] arr = new Style[chars.length];
                for (int j = 0; j < chars.length; j++) {
                    Style s = baseStyles[j];
                    CharAnimSpec a = anims[j];
                    if (a != null) {
                        int cIdx = animIdx[j];
                        if (a.fg != null) {
                            s = s.withColor(a.fg.colorAt(cIdx, bucket));
                        }
                        if (a.shadow != null) {
                            s = s.withShadowColor(a.shadow.shadowArgbAt(cIdx, bucket));
                        }
                    }
                    arr[j] = s;
                }
                rc = new ResolvedStyles(bucket, arr);
                this.resolvedCache = rc;
            }
            Style[] resolved = rc.styles;
            for (int j = 0; j < chars.length; j++) {
                if (!sink.accept(j, resolved[j], chars[j])) return false;
            }
            return true;
        }
    }

    private static final class Node {
        final Int2ObjectOpenHashMap<Node> next = new Int2ObjectOpenHashMap<>(4);
        Node fail;
        int output = -1;
    }

    private static final class LruCache<K, V> extends LinkedHashMap<K, V> {
        private static final long serialVersionUID = 1L;
        private final int maxSize;

        LruCache(int maxSize) {
            super(16, 0.75f, true);
            this.maxSize = maxSize;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
            return size() > maxSize;
        }
    }
}
