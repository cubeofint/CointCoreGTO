package Crazer.cubeofinterest.cointcoregto;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/** Common decorative cubes. No machine registries, block entities or server tickers. */
final class HubOrbitDecor {
    private static final String MOD = CointCoreGTO.MODID;
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD);
    private static final Map<String, RegistryObject<Item>> PANELS = new LinkedHashMap<>();

    private HubOrbitDecor() {}

    static void register(IEventBus bus) {
        panel("hull", 0);
        panel("rib", 0);
        panel("keel", 0);
        panel("deck", 0);
        panel("service", 0);
        panel("vent", 0);
        panel("shutter", 0);
        panel("solar", 0);
        panel("plasma", 12);
        panel("cyan", 11);
        panel("amber", 11);
        panel("white", 13);
        panel("coolant", 6);
        panel("energy", 6);
        panel("normal", 9);
        panel("expert", 9);
        panel("crate", 0);
        panel("signal", 11);
        TABS.register("horizon", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.cointcoregto.horizon"))
                .icon(() -> new ItemStack(PANELS.get("orbit_plasma").get()))
                .displayItems((ctx, out) -> PANELS.values().forEach(item -> out.accept(item.get())))
                .build());
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
    }

    private static void panel(String name, int light) {
        String id = "orbit_" + name;
        var block = BLOCKS.register(id, () -> new Block(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL).strength(2.5F, 6.0F).sound(SoundType.METAL)
                .requiresCorrectToolForDrops().lightLevel(state -> light)));
        PANELS.put(id, ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties())));
    }

    static boolean contains(String path) {
        return PANELS.containsKey(path);
    }
}
