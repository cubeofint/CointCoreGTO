package Crazer.cubeofinterest.cointcoregto.industry;

import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.handler.IO;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.fml.ModList;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/** GT and Forge freeze both registries before a world is opened. Each slot has a permanent
 * controller, recipe type and item ID, independently of the name and geometry in that world. */
public final class CustomWorks {
    private static final String MOD = "cointcoregto";
    private static final List<String> PANELS = List.of("press", "compactor", "laser", "field", "loom", "forge",
            "centrifuge", "collider", "heliosphere", "architect", "zenith", "parallax");
    private static final Map<String, Slot> SLOTS = new LinkedHashMap<>();
    static {
        for (int i = 0; i < PANELS.size(); i++) {
            String id = "project_custom_" + String.format(Locale.ROOT, "%02d", i + 1);
            SLOTS.put(id, new Slot(id, i));
        }
    }
    private static final List<String> IDS = List.copyOf(SLOTS.keySet());

    private CustomWorks() {}
    static List<String> ids() { return IDS; }
    static MultiblockMachineDefinition machine(String id) {
        var slot = SLOTS.get(id);
        if (slot == null) throw new IllegalArgumentException("Неизвестный контроллер " + id);
        return slot.machine;
    }

    static String title(String id) {
        String name = StructureForms.name(id);
        String number = id.substring(id.length() - 2);
        return name.isBlank() ? number + " · Новый мультиблок" : name;
    }

    private static MutableComponent display(String id) {
        String name = StructureForms.name(id);
        return name.isBlank() ? Component.translatable("block." + MOD + "." + id)
                : Component.literal(id.substring(id.length() - 2) + " · " + name);
    }

    public static boolean inactive(Item item) {
        return item instanceof ControllerItem controller && StructureForms.name(controller.getDefinition().getName()).isBlank();
    }

    public static boolean inactive(String id) {
        return SLOTS.containsKey(id) && StructureForms.active(id) == null;
    }

    /** Cache key for EMI's catalogue. Reusing the same slot with a different name keeps the same recipe objects. */
    public static int activeMask() {
        int mask = 0;
        var book = StructureForms.library();
        for (int i = 0; i < IDS.size(); i++) if (book.active(IDS.get(i)) != null) mask |= 1 << i;
        return mask;
    }

    /** A recipe can be authored against the controller before its first structure has formed. */
    public static ResourceLocation recipeType(Block block) {
        return block instanceof ControllerBlock controller ? controller.getDefinition().getId() : null;
    }

    static synchronized void registerTypes() {
        try {
            var constructor = Class.forName("com.gtolib.api.recipe.RecipeType").asSubclass(GTRecipeType.class)
                    .getConstructor(ResourceLocation.class, String.class, RecipeType[].class);
            for (var slot : SLOTS.values()) {
                if (slot.type != null) continue;
                var type = constructor.newInstance(slot.key, GTRecipeTypes.MULTIBLOCK, new RecipeType<?>[0]);
                // Match the item and fluid grids of Coint's existing GT recipe editor.
                type.setMaxIOSize(16, 16, 9, 9).setMaxTooltips(16).setEUIO(IO.IN)
                        .setSlotOverlay(false, false, GuiTextures.SLOT)
                        .setProgressBar(GuiTextures.PROGRESS_BAR_ASSEMBLER, ProgressTexture.FillDirection.LEFT_TO_RIGHT)
                        .setSound(GTSoundEntries.ASSEMBLER);
                GTRegistries.RECIPE_TYPES.register(slot.key, type);
                slot.type = type;
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("GTO recipe types unavailable for custom controllers", error);
        }
    }

    static void registerMachines(GTRegistrate registry) {
        for (var slot : SLOTS.values()) slot.register(registry);
    }

    /** Server thread, after publishing a reset. GT detaches the buses and stops the recipe logic. */
    static void deactivated(String id) {
        var slot = SLOTS.get(id);
        if (slot == null) return;
        // requestCheck() removes entries synchronously through onStructureInvalid.
        for (var controller : List.copyOf(slot.formed)) {
            if (!controller.holder.isRemoved() && controller.isFormed()) controller.requestCheck();
        }
    }

    // At bootstrap GTO caches a preview even for a controller without a registered shape.
    // A one-cell placeholder lets the terminal place no blocks. It must never be recognized.
    static MultiblockShapeInfo preview(String id) { return placeholder(machine(id)); }
    private static MultiblockShapeInfo placeholder(MultiblockMachineDefinition def) {
        return MultiblockShapeInfo.builder().aisle("X").where('X', def, Direction.SOUTH).build(def);
    }

    private static final class Slot {
        final ResourceLocation key;
        final int index;
        final Set<Controller> formed = Collections.newSetFromMap(new WeakHashMap<>());
        GTRecipeType type;
        MultiblockMachineDefinition machine;

        Slot(String id, int index) {
            key = new ResourceLocation(MOD, id);
            this.index = index;
        }

        void register(GTRegistrate registry) {
            if (machine != null) return;
            if (type == null) throw new IllegalStateException("Missing recipe type " + key);
            String id = key.getPath();
            // Reuse workshop art, pairing each face with a different case than on the factory machines.
            var casing = new ResourceLocation(MOD, "block/workshop/project_" + PANELS.get((index + 1) % PANELS.size()));
            var overlay = new ResourceLocation(MOD, "block/machines/project_" + PANELS.get(index));
            machine = registry.multiblock(id, holder -> new Controller(holder, id),
                            ControllerBlock::new, ControllerItem::new, MetaMachineBlockEntity::createBlockEntity)
                    .langValue("Project controller " + id.substring(id.length() - 2))
                    .rotationState(RotationState.NON_Y_AXIS).recipeType(type)
                    .appearanceBlock(() -> GTBlocks.CASING_STEEL_SOLID.get())
                    .pattern(def -> FactoryBlockPattern.start().aisle("X")
                            .where('X', Predicates.controller(def)).build())
                    .shapeInfo(CustomWorks::placeholder)
                    .renderer(() -> new WorkableCasingMachineRenderer(casing, overlay, false))
                    .tooltips(Component.literal(key.toString()))
                    .register();
            type.setIconSupplier(machine::asStack);
        }
    }

    private static final class ControllerBlock extends MetaMachineBlock {
        ControllerBlock(BlockBehaviour.Properties properties, MultiblockMachineDefinition definition) {
            super(properties, definition);
        }
        @Override public MutableComponent getName() { return display(getDefinition().getName()); }
    }

    private static final class ControllerItem extends MetaMachineItem {
        ControllerItem(MetaMachineBlock block, Item.Properties properties) { super(block, properties); }
        @Override public Component getName(ItemStack stack) { return display(getDefinition().getName()); }
    }

    public static final class Controller extends WorkableElectricMultiblockMachine {
        private final String id;

        Controller(MetaMachineBlockEntity holder, String id) {
            super(holder);
            this.id = id;
        }

        @Override public boolean checkPattern() {
            if (StructureForms.name(id).isBlank()) return false;
            return StructureForms.check(super::checkPattern);
        }

        // Recheck successful asynchronous matches before GT commits them on the server thread.
        // A shape can be withdrawn between the worker matching and the arrival of its task.
        @Override public boolean requiresServerCheck() { return true; }

        @Override public void onStructureFormed() {
            super.onStructureFormed();
            if (getLevel() instanceof ServerLevel) SLOTS.get(id).formed.add(this);
        }

        @Override public void onStructureInvalid() {
            if (getLevel() instanceof ServerLevel) SLOTS.get(id).formed.remove(this);
            super.onStructureInvalid();
        }

        @Override public void onUnload() {
            if (getLevel() instanceof ServerLevel) SLOTS.get(id).formed.remove(this);
            super.onUnload();
        }

        @Override public Supplier<BlockPattern>[] getPattern() {
            return StructureForms.matchers(id, super.getPattern());
        }
    }

    /** Called on the client after receiving a new library. Keep optional EMI classes out of common paths. */
    static void refreshIndex() {
        if (ModList.get().isLoaded("emi")) ClientIndex.refresh();
    }

    private static final class ClientIndex {
        static void refresh() {
            if (!dev.emi.emi.runtime.EmiReloadManager.isLoaded()) return;
            dev.emi.emi.registry.EmiStackList.bakeFiltered();
            dev.emi.emi.search.EmiSearch.update();
        }
    }
}
