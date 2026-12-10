package com.herovilleger.liveva.mixin;

import com.herovilleger.liveva.LiveModClient;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin {
    @Shadow @Final EditBox input;
    @Shadow private CompletableFuture<Suggestions> pendingSuggestions;
    @Shadow public abstract void showSuggestions(boolean narrateFirstSuggestion);

    @Inject(method = "updateCommandInfo", at = @At("RETURN"))
    private void onUpdateCommandInfo(CallbackInfo ci) {
        String text = this.input.getValue();
        if (text.startsWith("!price ") || text.startsWith("?price ")) {
            String prefix = text.startsWith("!price ") ? "!price " : "?price ";
            String typed = text.substring(prefix.length()).toLowerCase();
            
            List<Suggestion> list = new ArrayList<>();
            for (String item : LiveModClient.SKYBLOCK_ITEMS) {
                if (item.toLowerCase().contains(typed)) {
                    list.add(new Suggestion(StringRange.between(prefix.length(), text.length()), item));
                }
            }
            
            list.sort(Comparator.comparing(Suggestion::getText));
            if (list.size() > 15) {
                list = list.subList(0, 15);
            }
            
            this.pendingSuggestions = CompletableFuture.completedFuture(
                new Suggestions(StringRange.between(prefix.length(), text.length()), list)
            );
            this.showSuggestions(true);
        }
    }
}
