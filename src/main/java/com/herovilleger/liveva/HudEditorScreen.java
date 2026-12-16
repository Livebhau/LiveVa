package com.herovilleger.liveva;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * Interactive Drag-and-Drop HUD Editor for LiveVA (/va hud).
 * - Left-Click + Drag: Move HUD widget with center snap guides
 * - Mouse Scroll: Scale hovered widget (0.60x .. 2.00x)
 * - Right-Click: Toggle widget ON / OFF
 * Full MC 26.2 (GLFW) & MC 26.3 (SDL3) input compatibility.
 */
public class HudEditorScreen extends Screen {

    private final Screen parent;
    private LiveHudManager.HudWidget dragging = null;
    private int dragOffsetX = 0;
    private int dragOffsetY = 0;
    private boolean snappedX = false;
    private boolean snappedY = false;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("LiveVA HUD Editor"));
        this.parent = parent;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float partialTick) {
        // Soft dim backdrop
        ctx.fill(0, 0, this.width, this.height, 0x77050A14);

        // Center snap guide lines while dragging
        if (dragging != null) {
            if (snappedX) {
                ctx.fill(this.width / 2, 0, this.width / 2 + 1, this.height, 0xAA38BDF8);
            }
            if (snappedY) {
                ctx.fill(0, this.height / 2, this.width, this.height / 2 + 1, 0xAA38BDF8);
            }
        }

        Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
        LiveHudManager.HudWidget hovered = findWidgetAt(mouseX, mouseY);

        for (LiveHudManager.HudWidget w : LiveHudManager.getWidgets()) {
            List<String> lines = LiveHudManager.buildLinesFor(w.id, mc, true);
            if (lines.isEmpty()) continue;
            boolean highlight = (w == dragging) || (dragging == null && w == hovered);
            LiveHudManager.renderWidgetCard(ctx, this.font, w, lines, true, highlight);

            // Small status tag right above each widget in editor
            String tag = (w.enabled ? "§aON" : "§cOFF") + " §7• " + w.displayName
                    + String.format(Locale.US, " §8(%.0f%%)", w.scale * 100f);
            ctx.text(this.font, tag, w.x, Math.max(2, w.y - 11), 0xFFE2E8F0, true);
        }

        // Bottom floating control bar
        int barW = 360;
        int barH = 44;
        int barX = (this.width - barW) / 2;
        int barY = this.height - barH - 12;

        ctx.fill(barX, barY, barX + barW, barY + barH, 0xE60B121E);
        ctx.fill(barX, barY, barX + barW, barY + 1, 0xFF38BDF8);
        ctx.fill(barX, barY + barH - 1, barX + barW, barY + barH, 0xFF1E293B);
        ctx.fill(barX, barY, barX + 1, barY + barH, 0xFF1E293B);
        ctx.fill(barX + barW - 1, barY, barX + barW, barY + barH, 0xFF1E293B);

        String help = "§bLeft-Drag§7: Move  •  §bScroll§7: Scale  •  §bRight-Click§7: ON/OFF";
        ctx.text(this.font, help, barX + (barW - this.font.width(help)) / 2, barY + 6, 0xFFFFFFFF, true);

        // Buttons: [RESET POSITIONS]  [SAVE & CLOSE]
        int btnY = barY + 20;
        int btnH = 18;
        int resetX = barX + 24;
        int resetW = 144;
        int doneX = barX + barW - 168;
        int doneW = 144;

        boolean hoverReset = isInside(mouseX, mouseY, resetX, btnY, resetW, btnH);
        boolean hoverDone = isInside(mouseX, mouseY, doneX, btnY, doneW, btnH);

        ctx.fill(resetX, btnY, resetX + resetW, btnY + btnH, hoverReset ? 0xFF334155 : 0xFF1E293B);
        ctx.text(this.font, "§eRESET POSITIONS", resetX + (resetW - this.font.width("RESET POSITIONS")) / 2, btnY + 5, 0xFFFFFFFF, true);

        ctx.fill(doneX, btnY, doneX + doneW, btnY + btnH, hoverDone ? 0xFF0284C7 : 0xFF0369A1);
        ctx.text(this.font, "§f§lSAVE & CLOSE", doneX + (doneW - this.font.width("SAVE & CLOSE")) / 2, btnY + 5, 0xFFFFFFFF, true);
    }

    private LiveHudManager.HudWidget findWidgetAt(double mx, double my) {
        List<LiveHudManager.HudWidget> list = LiveHudManager.getWidgets();
        for (int i = list.size() - 1; i >= 0; i--) {
            LiveHudManager.HudWidget w = list.get(i);
            float sw = w.lastW * w.scale;
            float sh = w.lastH * w.scale;
            if (mx >= w.x && mx <= w.x + sw && my >= w.y && my <= w.y + sh) {
                return w;
            }
        }
        return null;
    }

    private boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int btn = event.button();
        double mx = event.x();
        double my = event.y();

        int barW = 360;
        int barH = 44;
        int barX = (this.width - barW) / 2;
        int barY = this.height - barH - 12;
        int btnY = barY + 20;

        if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
            if (isInside(mx, my, barX + 24, btnY, 144, 18)) {
                LiveHudManager.resetAll();
                return true;
            }
            if (isInside(mx, my, barX + barW - 168, btnY, 144, 18)) {
                closeAndSave();
                return true;
            }
            LiveHudManager.HudWidget hit = findWidgetAt(mx, my);
            if (hit != null) {
                dragging = hit;
                dragOffsetX = (int) mx - hit.x;
                dragOffsetY = (int) my - hit.y;
                return true;
            }
        } else if (btn == InputConstants.MOUSE_BUTTON_RIGHT) {
            LiveHudManager.HudWidget hit = findWidgetAt(mx, my);
            if (hit != null) {
                hit.enabled = !hit.enabled;
                LiveHudManager.saveConfig();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int newX = (int) event.x() - dragOffsetX;
            int newY = (int) event.y() - dragOffsetY;

            int scaledW = Math.round(dragging.lastW * dragging.scale);
            int scaledH = Math.round(dragging.lastH * dragging.scale);

            // Snap to screen center within 6px
            int centerX = (this.width - scaledW) / 2;
            int centerY = (this.height - scaledH) / 2;
            snappedX = Math.abs(newX - centerX) <= 6;
            snappedY = Math.abs(newY - centerY) <= 6;
            if (snappedX) newX = centerX;
            if (snappedY) newY = centerY;

            dragging.x = Math.max(2, Math.min(this.width - Math.max(20, scaledW) - 2, newX));
            dragging.y = Math.max(2, Math.min(this.height - Math.max(12, scaledH) - 2, newY));
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = null;
            snappedX = false;
            snappedY = false;
            LiveHudManager.saveConfig();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        LiveHudManager.HudWidget target = dragging != null ? dragging : findWidgetAt(mouseX, mouseY);
        if (target != null) {
            float delta = scrollY > 0 ? 0.05f : -0.05f;
            target.scale = Math.round(Math.max(0.60f, Math.min(2.00f, target.scale + delta)) * 100.0f) / 100.0f;
            LiveHudManager.saveConfig();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            closeAndSave();
            return true;
        }
        return super.keyPressed(event);
    }

    private void closeAndSave() {
        LiveHudManager.saveConfig();
        Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
        if (mc != null) {
            mc.gui.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        closeAndSave();
    }
}
