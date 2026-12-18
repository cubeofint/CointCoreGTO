package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.mojang.datafixers.util.Either;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT)
public final class ProjectItemTooltip {
    private ProjectItemTooltip() {}

    // EMI adds the mod name after ItemTooltipEvent. Replace only its existing footer
    // so the user's setting, the cost hint and all registry IDs stay intact.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGather(RenderTooltipEvent.GatherComponents event) {
        var stack = event.getItemStack();
        if (stack.isEmpty()) return;
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null || !CointCoreGTO.MODID.equals(id.getNamespace())) return;
        String path = id.getPath();
        if (!path.startsWith("project/") && !path.startsWith("project_")
                && !path.startsWith("odyssey_") && !path.equals("umbra_crystal")) return;

        var lines = event.getTooltipElements();
        for (int i = lines.size() - 1; i > 0; i--) {
            if (lines.get(i).left().orElse(null) instanceof Component line
                    && line.getStyle().isItalic() && "CointCoreGTO".equals(line.getString())) {
                lines.set(i, Either.left(Component.translatable("itemGroup.cointcoregto.projects")
                        .setStyle(line.getStyle())));
                return;
            }
        }
    }
}
