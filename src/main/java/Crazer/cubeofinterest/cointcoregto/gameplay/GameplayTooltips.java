package Crazer.cubeofinterest.cointcoregto.gameplay;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class GameplayTooltips {
    private static final GameplayConfig CONFIG = ModList.get().isLoaded("kubejs") ? null : GameplayConfig.load();

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        if (CONFIG == null || event.getItemStack().isEmpty()) return;
        var id = ForgeRegistries.ITEMS.getKey(event.getItemStack().getItem());
        if (id == null) return;
        String key = id.toString();
        String warning = CONFIG.tooltips().get(key);
        if (warning != null) event.getToolTip().add(Component.literal(
                warning.replace("{limit}", Integer.toString(CONFIG.hoppersPerChunk()))));
        if (CONFIG.cleanup().fastItems().contains(key)) {
            int seconds = (int) Math.ceil(CONFIG.cleanup().fastAgeTicks() / 20.0);
            event.getToolTip().add(Component.literal("§cУдаляется через " + seconds + " сек."));
            event.getToolTip().add(Component.literal("§7Если лежит на земле"));
        }
    }
}
