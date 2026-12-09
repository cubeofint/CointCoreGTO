package Crazer.cubeofinterest.cointcoregto.bosssim;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

@Mod.EventBusSubscriber(modid = BossSimulationMode.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BossSimulationItems {
    private BossSimulationItems() {}

    @SubscribeEvent
    public static void registerItems(RegisterEvent event) {
        event.register(ForgeRegistries.Keys.ITEMS, helper -> {
            registerSelector(helper, "overworld_simulation");
            registerSelector(helper, "nether_simulation");
            registerSelector(helper, "end_simulation");
        });
    }

    private static void registerSelector(RegisterEvent.RegisterHelper<Item> helper, String id) {
        helper.register(new ResourceLocation(BossSimulationMode.MOD_ID, id), new NamedSelectorItem(
                new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON),
                "item." + BossSimulationMode.MOD_ID + "." + id
        ));
    }
}
