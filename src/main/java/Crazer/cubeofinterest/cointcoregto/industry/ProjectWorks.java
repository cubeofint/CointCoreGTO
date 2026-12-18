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
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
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

    ProjectMaterial material(char code) {
        Block original = switch (code) {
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
        return ProjectMaterial.resolve(id, code, original);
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
        CustomWorks.registerTypes();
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
        CustomWorks.registerMachines(registry);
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
                    for (char code : layout.materials()) pattern.where(code, material(code).predicate());
                    return pattern.where('X', Predicates.controller(definition))
                            .where(' ', Predicates.any())
                            .where('#', Predicates.air())
                            .where('I', Predicates.abilities(PartAbility.IMPORT_ITEMS).setExactLimit(1))
                            .where('O', Predicates.abilities(PartAbility.EXPORT_ITEMS).setExactLimit(1))
                            .where('E', Predicates.abilities(PartAbility.INPUT_ENERGY).setExactLimit(1)).build();
                })
                .shapeInfo(this::preview)
                .renderer(() -> new ProjectWorksRenderer(this))
                .tooltips(Component.translatable("project.works." + id))
                .register();
        type.setIconSupplier(machine::asStack);
    }

    MultiblockShapeInfo preview(MultiblockMachineDefinition definition) {
        var shape = MultiblockShapeInfo.builder();
        for (String[] layer : layout.aisles()) shape.aisle(layer);
        for (char code : layout.materials()) shape.where(code, material(code).primary());
        return shape.where('X', definition, Direction.SOUTH)
                .where(' ', Blocks.AIR).where('#', Blocks.AIR)
                .where('I', GTMachines.ITEM_IMPORT_BUS[tier], Direction.SOUTH)
                .where('O', GTMachines.ITEM_EXPORT_BUS[tier], Direction.SOUTH)
                .where('E', GTMachines.ENERGY_INPUT_HATCH[tier], Direction.NORTH).build(definition);
    }

    public static final class Controller extends WorkableElectricMultiblockMachine {
        public final ProjectWorks works;
        private StructureForm displayed;
        private net.minecraft.core.BlockPos offset;
        private long nextSample;

        net.minecraft.core.BlockPos displayCenter() {
            if (displayForm()==null) return getPos().relative(getFrontFacing().getOpposite(),works.layout.depth()/2);
            return StructureForm.world(getPos(),getFrontFacing(),offset);
        }

        StructureForm displayForm() {
            long now=getLevel().getGameTime();
            if (now<nextSample) return displayed;
            nextSample=now+20;
            displayed=null;
            for (var form:StructureForms.forms(works.id)) {
                var offset=form.find('E').subtract(form.anchor());
                var pos=StructureForm.world(getPos(),getFrontFacing(),offset);
                if (getLevel().hasChunkAt(pos) && PartAbility.INPUT_ENERGY.isApplicable(getLevel().getBlockState(pos).getBlock())) {
                    displayed=form;
                    this.offset=new net.minecraft.core.BlockPos(form.width()/2,0,form.depth()/2).subtract(form.anchor());
                    break;
                }
            }
            return displayed;
        }
        public Controller(MetaMachineBlockEntity holder, ProjectWorks works) {
            super(holder);
            this.works = works;
        }

        @Override public boolean checkPattern() {
            return StructureForms.check(super::checkPattern);
        }

        @Override public Supplier<BlockPattern>[] getPattern() {
            return works==null ? super.getPattern() : StructureForms.matchers(works.id,super.getPattern());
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
