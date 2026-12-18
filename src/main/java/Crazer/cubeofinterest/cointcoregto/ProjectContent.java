package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.industry.ZenithUpgrade;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Registered only by the game mod. The lightweight hub needs no ME or custom item registries. */
public final class ProjectContent {
    public static final String MOD = CointCoreGTO.MODID;
    private static final String RECEIVER="project_receiver";
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,MOD);
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,MOD);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,MOD);
    private static final DeferredRegister<CreativeModeTab> TABS=DeferredRegister.create(
            net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB,MOD);
    static final RegistryObject<Block> BLOCK=BLOCKS.register(RECEIVER,ProjectReceiver::new);
    static final RegistryObject<Item> ITEM=ITEMS.register(RECEIVER,()->new BlockItem(BLOCK.get(),new Item.Properties()));
    private static final RegistryObject<Item> STRUCTURE_WAND=ITEMS.register("structure_wand",
            Crazer.cubeofinterest.cointcoregto.industry.StructureWand::new);
    static final RegistryObject<Block> UMBRA_ORE=BLOCKS.register("umbra_ore",UmbraTransit::oreBlock);
    static final RegistryObject<Block> UMBRA_RETURN=BLOCKS.register("umbra_return",UmbraTransit::returnBlock);
    static final RegistryObject<Item> UMBRA_CRYSTAL=ITEMS.register("umbra_crystal",()->new Item(new Item.Properties()) {
        @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("project.umbra.harvest").withStyle(net.minecraft.ChatFormatting.AQUA));
            lines.add(Component.translatable("project.umbra.purpose").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    });
    static final RegistryObject<BlockEntityType<ProjectReceiver.Device>> TYPE=ENTITIES.register(RECEIVER,
            ()->BlockEntityType.Builder.of(ProjectReceiver.Device::new,BLOCK.get()).build(null));

    private static List<ProjectItemDefinition> definitions=List.of();
    public static List<ProjectItemDefinition> definitions() { return definitions; }

    public static void register(IEventBus bus) {
        try {
            definitions=ProjectItemDefinition.read(FMLPaths.CONFIGDIR.get().resolve("cointcoregto/project_items"));
        } catch (IOException bad) {
            // Missing IDs on a server that has already saved these stacks must not go unnoticed.
            throw new IllegalStateException("Check config/cointcoregto/project_items",bad);
        }
        var upgrades=new ArrayList<RegistryObject<Item>>();
        for (var tier:ZenithTier.values()) {
            if (tier==ZenithTier.LUV) continue;
            String id=ZenithUpgrade.path(tier);
            var panel=BLOCKS.register(id,()->new ZenithUpgrade(tier));
            upgrades.add(ITEMS.register(id,()->new BlockItem(panel.get(),new Item.Properties())));
        }
        var entries=new ArrayList<RegistryObject<Item>>();
        for (var part : ProjectParts.ALL) {
            if (definitions.stream().anyMatch(d -> d.id().equals(part.id())))
                throw new IllegalStateException("Custom project item conflicts with built-in " + part.key()
                        + " in config/cointcoregto/project_items");
            entries.add(ITEMS.register("project/" + part.id(), () -> new Item(new Item.Properties()) {
                @Override public Component getName(ItemStack stack) { return Component.literal(part.name()); }
                @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
                    lines.add(Component.literal(part.title()).withStyle(net.minecraft.ChatFormatting.AQUA));
                    lines.add(Component.literal(part.description()).withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            }));
        }
        for (var d:definitions) entries.add(ITEMS.register(d.path(),()->new Item(new Item.Properties()) {
            @Override public Component getName(ItemStack stack) { return Component.literal(d.name()); }
            @Override public void appendHoverText(ItemStack s, Level level, List<Component> lines, TooltipFlag flag) {
                if (!d.description().isBlank()) lines.add(Component.literal(d.description()).withStyle(net.minecraft.ChatFormatting.GRAY));
            }
        }));
        var panels=OdysseyPanels.register(BLOCKS,ITEMS);
        OdysseyPreviewCache.refresh(FMLPaths.GAMEDIR.get());
        TABS.register("world_projects",()->CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.cointcoregto.projects"))
                .icon(()->new ItemStack(ITEM.get()))
                .displayItems((ctx,out)->{
                    out.accept(ITEM.get());
                    out.accept(Crazer.cubeofinterest.cointcoregto.industry.ZenithMachine.machine().asStack());
                    for (var upgrade:upgrades) out.accept(upgrade.get());
                    for (var works : Crazer.cubeofinterest.cointcoregto.industry.ProjectWorks.values())
                        out.accept(works.machine().asStack());
                    for (var panel:panels) out.accept(panel.get());
                    for (var item:entries) out.accept(item.get());
                }).build());
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        TABS.register(bus);
        bus.addListener(ProjectReceiverNetwork::setup);
        Crazer.cubeofinterest.cointcoregto.industry.PaletteNetwork.install(bus);
        Crazer.cubeofinterest.cointcoregto.industry.StructureNetwork.install(bus);
    }
}
