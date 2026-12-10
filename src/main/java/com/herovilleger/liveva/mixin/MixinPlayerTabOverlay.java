package com.herovilleger.liveva.mixin;

import com.herovilleger.liveva.cosmetics.CosmeticManager;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerTabOverlay.class)
public class MixinPlayerTabOverlay {

    @Inject(
            method = "getNameForDisplay(Lnet/minecraft/client/multiplayer/PlayerInfo;)Lnet/minecraft/network/chat/Component;",
            at = @At("RETURN"),
            cancellable = true
    )
    private void liveva$decorateTabName(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        if (info == null || info.getProfile() == null) return;
        Component orig = cir.getReturnValue();
        if (orig != null) {
            Component decorated = CosmeticManager.decorateNameTag(orig, info.getProfile().id());
            if (decorated != orig) {
                cir.setReturnValue(decorated);
            }
        }
    }
}
