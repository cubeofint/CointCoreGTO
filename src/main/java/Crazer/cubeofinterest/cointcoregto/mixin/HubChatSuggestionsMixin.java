package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubTab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

@Mixin(ClientSuggestionProvider.class)
public abstract class HubChatSuggestionsMixin {
    // Both vanilla chat completion paths use this list. Keep local-only commands and other screens intact.
    @Inject(method = {"getOnlinePlayerNames", "m_5982_"}, at = @At("RETURN"), cancellable = true,
            remap = false, require = 1)
    private void coint$chatNames(CallbackInfoReturnable<Collection<String>> callback) {
        if (!(Minecraft.getInstance().screen instanceof ChatScreen chat)) return;
        // The first suggestions for an empty line are requested before setInitialFocus.
        for (var child : chat.children()) {
            if (!(child instanceof EditBox input)) continue;
            var original = callback.getReturnValue();
            var names = ClientHubTab.suggestions(original, input.getValue().substring(0, input.getCursorPosition()));
            if (names != original) callback.setReturnValue(names);
            return;
        }
    }
}
