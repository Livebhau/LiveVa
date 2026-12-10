package com.herovilleger.liveva.mixin;

import com.herovilleger.liveva.cosmetics.TextReplacer;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Font.class)
public class MixinFont {

    @ModifyVariable(
            method = "prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;",
            at = @At("HEAD"),
            argsOnly = true
    )
    private FormattedCharSequence liveva$replacePreparedSequence(FormattedCharSequence text) {
        return TextReplacer.replaceSequence(text);
    }

    @ModifyVariable(
            method = "prepareText(Ljava/lang/String;FFIZI)Lnet/minecraft/client/gui/Font$PreparedText;",
            at = @At("HEAD"),
            argsOnly = true
    )
    private String liveva$replacePreparedString(String text) {
        return TextReplacer.replaceString(text);
    }

    @ModifyVariable(
            method = "width(Lnet/minecraft/util/FormattedCharSequence;)I",
            at = @At("HEAD"),
            argsOnly = true
    )
    private FormattedCharSequence liveva$replaceWidthSequence(FormattedCharSequence text) {
        return TextReplacer.replaceSequence(text);
    }

    @ModifyVariable(
            method = "width(Lnet/minecraft/network/chat/FormattedText;)I",
            at = @At("HEAD"),
            argsOnly = true
    )
    private FormattedText liveva$replaceWidthFormattedText(FormattedText text) {
        if (text instanceof Component c) {
            return TextReplacer.replaceComponent(c);
        }
        return text;
    }

    @ModifyVariable(
            method = "width(Ljava/lang/String;)I",
            at = @At("HEAD"),
            argsOnly = true
    )
    private String liveva$replaceWidthString(String text) {
        return TextReplacer.replaceString(text);
    }
}
