package Crazer.cubeofinterest.cointcoregto.client;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class GuiText {
    private GuiText() {}

    public static MutableComponent label(String key, Object... args) {
        return Component.translatable("gui.cointcoregto." + key, args);
    }

    public static String text(String key, Object... args) {
        return label(key, args).getString();
    }
}
