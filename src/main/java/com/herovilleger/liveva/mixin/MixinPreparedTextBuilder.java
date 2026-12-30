package com.herovilleger.liveva.mixin;

import com.herovilleger.liveva.cosmetics.CosmeticManager;
import net.minecraft.network.chat.Style;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Runs before global disable-text-shadow mixins (default priority 1000) so explicit
 * custom cosmetic shadow colors (Style.getShadowColor() != null && != 0) still render
 * on LiveVA styled names while all other text respects the user's shadow setting (ON/OFF).
 */
@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder", priority = 500)
public class MixinPreparedTextBuilder {

    @Inject(method = "getShadowColor", at = @At("HEAD"), cancellable = true)
    private void liveva$preserveCustomCosmeticShadow(Style style, int textColor, CallbackInfoReturnable<Integer> cir) {
        if (style == null || !CosmeticManager.cosmeticsEnabled) return;
        Integer shadow = style.getShadowColor();
        if (shadow != null && shadow != 0) {
            float textAlpha = ARGB.alphaFloat(textColor);
            float shadowAlpha = ARGB.alphaFloat(shadow);
            if (textAlpha != 1.0f) {
                cir.setReturnValue(ARGB.color(ARGB.as8BitChannel(textAlpha * shadowAlpha), shadow));
            } else {
                cir.setReturnValue(shadow);
            }
        }
    }
}
