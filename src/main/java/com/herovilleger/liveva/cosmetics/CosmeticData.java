package com.herovilleger.liveva.cosmetics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class CosmeticData {
    public String ign = "";
    public float sizeX = 1.0f;
    public float sizeY = 1.0f;
    public float sizeZ = 1.0f;
    public boolean showHalo = false;
    public int haloColor = 0xFF00E5FF; // ARGB Cyan default
    public boolean showWings = false;
    public float wingsScale = 1.0f;
    public String auraType = "";
    public String badgeText = "";
    public String nameColor = "";
    public String shadowColor = "";
    public String customName = "";
    public boolean nameBold = false;
    public boolean nameItalic = false;
    public boolean hideRank = false;
    public long updatedAt = 0L;

    public boolean hasCustomSize() {
        return Math.abs(sizeX - 1.0f) > 0.01f
                || Math.abs(sizeY - 1.0f) > 0.01f
                || Math.abs(sizeZ - 1.0f) > 0.01f;
    }

    public boolean hasNameStyle() {
        return (nameColor != null && !nameColor.isEmpty())
                || (shadowColor != null && !shadowColor.isEmpty())
                || (customName != null && !customName.isEmpty())
                || nameBold
                || nameItalic
                || hideRank;
    }

    public boolean isFlipped() {
        return sizeY < 0f;
    }

    /** Prevents invalid or extreme scale values from distorting rendering for other players. */
    public void clampSafe() {
        sizeX = clampScale(sizeX, false);
        sizeY = clampScale(sizeY, true);
        sizeZ = clampScale(sizeZ, false);
        wingsScale = Float.isNaN(wingsScale) || Float.isInfinite(wingsScale)
                ? 1.0f
                : Math.round(Math.max(0.2f, Math.min(2.0f, wingsScale)) * 100.0f) / 100.0f;
        if (badgeText == null) {
            badgeText = "";
        } else {
            badgeText = badgeText.replace("\r", "").replace("\n", "")
                    .replace("â˜…", "\u2605")
                    .replace("âš¡", "\u26A1")
                    .replace("â¤", "\u2764");
            if (badgeText.length() > 24) {
                badgeText = badgeText.substring(0, 24);
            }
        }
        if (nameColor == null) {
            nameColor = "";
        } else {
            nameColor = nameColor.replaceAll("[\\r\\n\\s]+", "");
            if (nameColor.length() > 64) {
                nameColor = nameColor.substring(0, 64);
            }
        }
        if (shadowColor == null) {
            shadowColor = "";
        } else {
            shadowColor = shadowColor.replaceAll("[\\r\\n\\s]+", "");
            if (shadowColor.length() > 64) {
                shadowColor = shadowColor.substring(0, 64);
            }
        }
        if (auraType == null) {
            auraType = "";
        } else {
            auraType = auraType.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "");
            if (auraType.length() > 20) {
                auraType = auraType.substring(0, 20);
            }
        }
        if (customName == null) {
            customName = "";
        } else {
            customName = customName.replace('§', '&').replaceAll("[\\r\\n\\t]", "").trim();
            if (customName.length() > 48) {
                customName = customName.substring(0, 48);
            }
        }
        // Keep full alpha for solid halo tinting
        haloColor = (haloColor & 0x00FFFFFF) | 0xFF000000;
    }

    private static float clampScale(float v, boolean allowNegative) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 1.0f;
        float clamped;
        if (allowNegative && v < 0f) {
            clamped = Math.max(-2.2f, Math.min(-0.25f, v));
        } else {
            clamped = Math.max(0.25f, Math.min(2.2f, v));
        }
        return Math.round(clamped * 100.0f) / 100.0f;
    }

    public String describeSummary() {
        List<String> parts = new ArrayList<>();
        if (showHalo) {
            parts.add("Halo(#" + String.format(Locale.ROOT, "%06X", haloColor & 0xFFFFFF) + ")");
        }
        if (showWings) {
            parts.add("Wings(" + String.format(Locale.ROOT, "%.1fx", wingsScale) + ")");
        }
        if (auraType != null && !auraType.isEmpty()) {
            parts.add("Aura(" + auraType + ")");
        }
        if (hasCustomSize()) {
            String flipTag = isFlipped() ? " Flip" : "";
            parts.add("Size(" + String.format(Locale.ROOT, "%.1fx", Math.abs(sizeY)) + flipTag + ")");
        }
        if (badgeText != null && !badgeText.isEmpty()) {
            parts.add("Tag(" + badgeText.replaceAll("&[0-9a-fk-or]", "") + ")");
        }
        if (nameColor != null && !nameColor.isEmpty()) {
            parts.add("Color(" + nameColor + ")");
        }
        if (shadowColor != null && !shadowColor.isEmpty()) {
            parts.add("Shadow(" + shadowColor + ")");
        }
        if (customName != null && !customName.isEmpty()) {
            parts.add("SelfName(" + customName.replaceAll("&[0-9a-fk-orA-FK-OR]", "") + ")");
        }
        if (nameBold) parts.add("Bold");
        if (nameItalic) parts.add("Italic");
        if (hideRank) parts.add("NoRank");
        return parts.isEmpty() ? "Default (Cleared)" : String.join(", ", parts);
    }

    public CosmeticData copy() {
        CosmeticData d = new CosmeticData();
        d.ign = this.ign;
        d.sizeX = this.sizeX;
        d.sizeY = this.sizeY;
        d.sizeZ = this.sizeZ;
        d.showHalo = this.showHalo;
        d.haloColor = this.haloColor;
        d.showWings = this.showWings;
        d.wingsScale = this.wingsScale;
        d.auraType = this.auraType;
        d.badgeText = this.badgeText;
        d.nameColor = this.nameColor;
        d.shadowColor = this.shadowColor;
        d.customName = this.customName;
        d.nameBold = this.nameBold;
        d.nameItalic = this.nameItalic;
        d.hideRank = this.hideRank;
        d.updatedAt = this.updatedAt;
        return d;
    }
}
