package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.predicates.PredicateBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Both ends derive the protected positions, default IDs and quantities from the real GT layouts. */
final class PaletteCatalog {
    static final String ZENITH = "project_zenith";
    private record Spec(String title, int tier, ProjectWorks works, ProjectWorksLayout layout,
                        Map<Character, ProjectMaterial> materials, Map<Character, Integer> counts) {}

    private static class Registry {
        static final Map<String, Spec> SPECS = build();
    }

    static String zenith(int stage) {
        return stage == 0 ? ZENITH : ZenithUpgrade.path(ZenithTier.at(stage));
    }

    private static Map<String, Spec> build() {
        var specs = new LinkedHashMap<String,Spec>();
        var tower = ZenithLayout.upgraded(ZenithMachine.layout(), stage -> "cointcoregto:" + zenith(stage));
        for (int stage = 0; stage <= ZenithLayout.STAGES; stage++) {
            for (var works : ProjectWorks.values()) {
                if (works.tier == stage + 6)
                    specs.put(works.id, describe(works.title, stage, works, works.layout));
            }
            var shape = stage == 0 ? ZenithMachine.layout() : ZenithLayout.module(tower, stage);
            specs.put(zenith(stage), describe(stage == 0 ? "Зенит · Основание" : "Зенит · Модуль " + stage,
                    stage, null, shape));
        }
        return Collections.unmodifiableMap(specs);
    }

    private static Spec describe(String title, int stage, ProjectWorks works, ProjectWorksLayout layout) {
        var counts = new TreeMap<Character,Integer>();
        for (var aisle : layout.aisles()) for (var row : aisle) for (int x = 0; x < row.length(); x++) {
            char code = row.charAt(x);
            // R is a grate on the production line and the mandatory receiver on Zenith.
            if (code >= 'A' && code <= 'Z' && "XIOE".indexOf(code) < 0 && (works != null || code != 'R')
                    && layout.materials().contains(code)) counts.merge(code, 1, Integer::sum);
        }
        var entries = new TreeMap<Character,ProjectMaterial>();
        for (char code : counts.keySet()) {
            entries.put(code, works != null ? works.material(code) :
                    ZenithMachine.panel(ZenithLayout.stageCode(stage, code), layout.panels().get(code)));
        }
        return new Spec(title, stage, works, layout, Collections.unmodifiableMap(entries), Map.copyOf(counts));
    }

    private static Spec spec(String machine) {
        var spec = Registry.SPECS.get(machine);
        if (spec == null) throw new IllegalArgumentException("Неизвестная схема");
        return spec;
    }

    static String title(String id) { return spec(id).title; }
    static ProjectWorksLayout layout(String id) { return spec(id).layout; }

    static MultiblockMachineDefinition definition(String id) {
        if (CustomWorks.ids().contains(id)) return CustomWorks.machine(id);
        var works = spec(id).works;
        return works == null ? ZenithMachine.machine() : works.machine();
    }

    static List<MultiblockShapeInfo> shapes(String id) {
        var forms=StructureForms.previews(id);
        if (forms!=null) return forms;
        if (CustomWorks.ids().contains(id)) return List.of(CustomWorks.preview(id));
        var def = definition(id);
        var works = spec(id).works;
        if (works != null) return List.of(works.preview(def));
        return List.of(ZenithMachine.preview(def, ZenithMachine.layout()),
                ZenithMachine.preview(def, ZenithMachine.upgradedLayout()));
    }

    static Block previewBlock(String id, char code) {
        var spec = spec(id);
        if (code == 'X') return Block.byItem(definition(id).asStack().getItem());
        if (spec.works == null) {
            var name = code == 'R' ? "cointcoregto:project_receiver" : spec.layout.panels().get(code);
            return name == null ? Blocks.AIR : lookup(name);
        }
        var tier = spec.works.tier;
        return switch (code) {
            case 'I' -> Block.byItem(GTMachines.ITEM_IMPORT_BUS[tier].asStack().getItem());
            case 'O' -> Block.byItem(GTMachines.ITEM_EXPORT_BUS[tier].asStack().getItem());
            case 'E' -> Block.byItem(GTMachines.ENERGY_INPUT_HATCH[tier].asStack().getItem());
            default -> spec.materials.containsKey(code) ? spec.materials.get(code).primary() : Blocks.AIR;
        };
    }

    private static String key(Block block) { return ForgeRegistries.BLOCKS.getKey(block).toString(); }

    private static Block lookup(String id) {
        var key = ResourceLocation.tryParse(id);
        var block = key == null ? null : ForgeRegistries.BLOCKS.getValue(key);
        if (block == null || block == Blocks.AIR || !key(block).equals(id))
            throw new IllegalArgumentException("Не найден блок " + id);
        return block;
    }

    // Reject inventories, machines, fluids, falling blocks, decoration requiring support and admin blocks.
    static boolean allowed(Block block) {
        if (block == null || block == Blocks.AIR || block instanceof FallingBlock || block instanceof ZenithUpgrade)
            return false;
        try {
            var state = block.defaultBlockState();
            var world = EmptyBlockGetter.INSTANCE;
            var at = BlockPos.ZERO;
            return !state.hasBlockEntity() && !state.canBeReplaced() && state.getFluidState().isEmpty()
                    && state.getRenderShape() == RenderShape.MODEL && state.getDestroySpeed(world, at) >= 0
                    && block.asItem() instanceof BlockItem item && item.getBlock() == block
                    && key(block).length() <= PaletteBook.ID_LENGTH
                    && state.isCollisionShapeFullBlock(world, at);
        } catch (RuntimeException | LinkageError incompatible) {
            // Some pack blocks require a real level to answer shape/placement questions.
            return false;
        }
    }

    static PaletteView view(long revision, String selected, String message) {
        var machines = new ArrayList<PaletteView.Machine>();
        Registry.SPECS.forEach((id, spec) -> {
            var rows = new ArrayList<PaletteView.Row>();
            spec.materials.forEach((code, m) -> rows.add(new PaletteView.Row(code, spec.counts.get(code),
                    key(m.original()), key(m.odyssey()), key(m.primary()))));
            machines.add(new PaletteView.Machine(id, spec.title, ZenithTier.at(spec.tier).label(),
                    spec.layout.width(), spec.layout.height(), spec.layout.depth(), List.copyOf(rows)));
        });
        return new PaletteView(revision, selected, message, List.copyOf(machines));
    }

    static Map<Character,String> defaults(String machine) {
        var defaults = new TreeMap<Character,String>();
        spec(machine).materials.forEach((code, m) -> defaults.put(code, key(m.defaults()[0])));
        return defaults;
    }

    static Map<String,PredicateBlocks> validate(PaletteBook book) {
        var result = new HashMap<String,PredicateBlocks>();
        book.machines().forEach((machine, rows) -> {
            var entries = spec(machine).materials;
            rows.forEach((code, ids) -> {
                var m = entries.get(code);
                if (m == null) throw new IllegalArgumentException("Защищённая позиция " + code);
                var blocks = new ArrayList<Block>();
                for (String id : ids) {
                    var block = lookup(id);
                    if (block != m.original() && block != m.odyssey() && !allowed(block))
                        throw new IllegalArgumentException("Блок нельзя использовать в схеме " + id);
                    blocks.add(block);
                }
                result.put(m.slot(), m.selection(blocks));
            });
        });
        return result;
    }
}
