package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;

/** Passive structural parts. A conduit is an illuminated casing, with no energy or fluid capability. */
final class OdysseyPanels {
    private OdysseyPanels() {}

    static List<RegistryObject<Item>> register(DeferredRegister<Block> blocks, DeferredRegister<Item> items) {
        var panels = new ArrayList<RegistryObject<Item>>();
        for (String name : List.of("casing", "reinforced", "frame", "glass", "pipe", "conduit_cyan",
                "conduit_amber", "vent", "service", "light_cyan", "light_amber")) {
            String id = "odyssey_" + name;
            var panel = blocks.register(id, () -> create(name));
            panels.add(items.register(id, () -> new BlockItem(panel.get(), new Item.Properties())));
        }
        return List.copyOf(panels);
    }

    private static Block create(String name) {
        var metal = BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                .strength(4, 8).sound(SoundType.METAL).requiresCorrectToolForDrops();
        return switch (name) {
            case "glass", "frame" -> new GlassBlock(BlockBehaviour.Properties.copy(Blocks.GLASS)
                    .strength(4, 8).requiresCorrectToolForDrops()
                    .sound(name.equals("glass") ? SoundType.GLASS : SoundType.METAL));
            case "pipe" -> new RotatedPillarBlock(metal);
            case "conduit_cyan", "conduit_amber" -> new RotatedPillarBlock(metal.lightLevel(s -> 7));
            case "light_cyan", "light_amber" -> new Block(metal.lightLevel(s -> 12));
            default -> new Block(metal);
        };
    }
}
