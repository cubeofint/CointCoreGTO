package Crazer.cubeofinterest.cointcoregto.industry;

import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.handler.IO;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Supplier;

/** A single shape description drives both the actual GT pattern and its construction preview. */
public enum ProjectWorks {
    PRESS("project_press", "Орбитальный пресс", 6, () -> GTBlocks.CASING_STEEL_SOLID.get(),
            ProjectWorksLayout.press()),
    LASER("project_laser", "Фотонный монтажный комплекс", 7, () -> GTBlocks.CASING_STAINLESS_CLEAN.get(),
            ProjectWorksLayout.laser()),
    FIELD("project_field", "Синтезатор сингулярностей", 8, () -> GTBlocks.CASING_TITANIUM_STABLE.get(),
            ProjectWorksLayout.field()),
    LOOM("project_loom", "Квантовый ткацкий стан", 9, () -> GTBlocks.CASING_TITANIUM_STABLE.get(),
            WeavingLayouts.loom()),
    FORGE("project_forge", "Звёздная кузница", 10, () -> GTBlocks.CASING_TITANIUM_STABLE.get(),
            WeavingLayouts.forge()),
    CENTRIFUGE("project_centrifuge", "Орбитальная центрифуга", 11, () -> GTBlocks.CASING_TITANIUM_STABLE.get(),
            OrbitalLayouts.centrifuge()),
    COLLIDER("project_collider", "Фазовый коллайдер", 12, () -> GTBlocks.CASING_TITANIUM_STABLE.get(),
            OrbitalLayouts.collider()),
    HELIOSPHERE("project_heliosphere", "Гелиосфера", 13, () -> GTBlocks.CASING_TITANIUM_STABLE.get(),
            HorizonLayouts.heliosphere()),
    ARCHITECT("project_architect", "Архитектор горизонта", 14, () -> GTBlocks.CASING_TITANIUM_STABLE.get(),
            HorizonLayouts.architect()),
    COMPACTOR("project_compactor", "Гравитационный уплотнитель", 6, () -> GTBlocks.CASING_STEEL_SOLID.get(),
            CompactorLayout.build());

    public final String id;
    public final String title;
    public final int tier;
    public final Supplier<Block> casing;
    final ProjectWorksLayout layout;
    private GTRecipeType type;
    private MultiblockMachineDefinition machine;

    ProjectWorks(String id, String title, int tier, Supplier<Block> casing, ProjectWorksLayout layout) {
        this.id = id;
        this.title = title;
        this.tier = tier;
        this.casing = casing;
        this.layout = layout;
    }

    private Block material(char code) {
        return switch (code) {
            case 'C' -> casing.get();
            case 'G' -> switch (this) {
                case PRESS, COMPACTOR -> GTBlocks.CASING_STEEL_GEARBOX.get();
                case LASER -> GTBlocks.CASING_STAINLESS_STEEL_GEARBOX.get();
                case FIELD, LOOM, FORGE, CENTRIFUGE, COLLIDER, HELIOSPHERE, ARCHITECT ->
                        GTBlocks.CASING_TITANIUM_GEARBOX.get();
            };
            case 'P' -> tier >= FIELD.tier ? GTBlocks.CASING_TITANIUM_PIPE.get() : GTBlocks.CASING_STEEL_PIPE.get();
            case 'R' -> GTBlocks.CASING_GRATE.get();
            default -> panel(code);
        };
    }

    // Defer pack lookups until GT builds its pattern/preview, after block registration.
    // Forge can return the default air block for an unknown name. Never accept that as a casing.
    private Block panel(char code) {
        var key = new ResourceLocation(layout.panels().get(code));
        var block = ForgeRegistries.BLOCKS.getValue(key);
        if (block == null || block == Blocks.AIR) {
            throw new IllegalStateException("Missing " + key + " for " + id + " (" + code + ")");
        }
        return block;
    }

    public ResourceLocation key() { return new ResourceLocation("cointcoregto", id); }
    public MultiblockMachineDefinition machine() { return machine; }
    public GTRecipeType type() { return type; }

    /** Called at the head of GTRecipeTypes.init, while GT's registry is still writable. */
    public static synchronized void registerTypes() {
        try {
            // GTO requires its concrete recipe type. The compile classpath contains only the GTCEu API.
            var constructor = Class.forName("com.gtolib.api.recipe.RecipeType").asSubclass(GTRecipeType.class)
                    .getConstructor(ResourceLocation.class, String.class, RecipeType[].class);
            for (var works : values()) {
                if (works.type != null) continue;
                var type = constructor.newInstance(works.key(), GTRecipeTypes.MULTIBLOCK, new RecipeType<?>[0]);
                type.setMaxIOSize(9, 1, 0, 0).setMaxTooltips(9).setEUIO(IO.IN)
                        .setSlotOverlay(false, false, GuiTextures.SLOT)
                        .setProgressBar(GuiTextures.PROGRESS_BAR_ASSEMBLER, ProgressTexture.FillDirection.LEFT_TO_RIGHT)
                        .setSound(GTSoundEntries.ASSEMBLER);
                GTRegistries.RECIPE_TYPES.register(works.key(), type);
                works.type = type;
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("GTO recipe types unavailable for project machines", error);
        }
    }

    public static void registerMachines(GTRegistrate registry) {
        for (var works : values()) works.register(registry);
        ZenithMachine.register(registry);
        ParallaxMachine.register(registry);
    }

    private void register(GTRegistrate registry) {
        if (machine != null) return;
        if (type == null) throw new IllegalStateException("Missing early project type " + id);
        machine = registry.multiblock(id, holder -> new Controller(holder, this),
                        MetaMachineBlock::new, MetaMachineItem::new, MetaMachineBlockEntity::createBlockEntity)
                .langValue(title).rotationState(RotationState.NON_Y_AXIS).recipeType(type)
                .appearanceBlock(casing)
                .pattern(definition -> {
                    var pattern = FactoryBlockPattern.start();
                    for (String[] layer : layout.aisles()) pattern.aisle(layer);
                    for (char code : layout.materials()) pattern.where(code, Predicates.blocks(material(code)));
                    return pattern.where('X', Predicates.controller(definition))
                            .where(' ', Predicates.any())
                            .where('#', Predicates.air())
                            .where('I', Predicates.abilities(PartAbility.IMPORT_ITEMS).setExactLimit(1))
                            .where('O', Predicates.abilities(PartAbility.EXPORT_ITEMS).setExactLimit(1))
                            .where('E', Predicates.abilities(PartAbility.INPUT_ENERGY).setExactLimit(1)).build();
                })
                .shapeInfo(definition -> {
                    var shape = MultiblockShapeInfo.builder();
                    for (String[] layer : layout.aisles()) shape.aisle(layer);
                    for (char code : layout.materials()) shape.where(code, material(code));
                    return shape.where('X', definition, Direction.SOUTH)
                            .where(' ', Blocks.AIR).where('#', Blocks.AIR)
                            .where('I', GTMachines.ITEM_IMPORT_BUS[tier], Direction.SOUTH)
                            .where('O', GTMachines.ITEM_EXPORT_BUS[tier], Direction.SOUTH)
                            .where('E', GTMachines.ENERGY_INPUT_HATCH[tier], Direction.NORTH).build(definition);
                })
                .renderer(() -> new ProjectWorksRenderer(this))
                .tooltips(Component.translatable("project.works." + id))
                .register();
        type.setIconSupplier(machine::asStack);
    }

    public static final class Controller extends WorkableElectricMultiblockMachine {
        public final ProjectWorks works;
        public Controller(MetaMachineBlockEntity holder, ProjectWorks works) {
            super(holder);
            this.works = works;
        }

        @Override public void onLoad() {
            super.onLoad();
            if (isRemote()) ProjectWorksRenderer.track(this);
        }

        @Override public void onUnload() {
            if (isRemote()) ProjectWorksRenderer.untrack(this);
            super.onUnload();
        }
    }
}
