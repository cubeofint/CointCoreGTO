package Crazer.cubeofinterest.cointcoregto.industry;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import net.minecraft.core.BlockPos;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class StructureForms {
    private static final String Z=PaletteCatalog.ZENITH;
    private static final ThreadLocal<Boolean> MATCHING=new ThreadLocal<>();
    private static volatile StructureLibrary live=StructureLibrary.EMPTY;
    private static volatile Set<BlockPos> portOffsets=Set.of(new BlockPos(-1,0,0));
    static Set<BlockPos> portOffsets() { return portOffsets; }
    private static volatile Map<String,Plan> plans=Map.of();
    private static final Map<String,Supplier<BlockPattern>[]> defaults=new HashMap<>();
    private static Supplier<BlockPattern>[] stockModules;

    private static class Index {
        static final List<String> IDS=list();
        private static List<String> list() {
            var ids=new ArrayList<String>();
            for (var works:ProjectWorks.values()) ids.add(works.id);
            for (int i=0;i<=8;i++) ids.add(PaletteCatalog.zenith(i));
            ids.addAll(CustomWorks.ids());
            return List.copyOf(ids);
        }
    }

    static List<String> ids() { return Index.IDS; }
    static int stage(String id) {
        if (id.equals(Z)) return 0;
        if (id.startsWith(Z+"_")) for (int i=1;i<=8;i++) if (id.equals(PaletteCatalog.zenith(i))) return i;
        return -1;
    }
    static MultiblockMachineDefinition definition(String id) {
        if (CustomWorks.ids().contains(id)) return CustomWorks.machine(id);
        if (stage(id)>=0) return ZenithMachine.machine();
        for (var works:ProjectWorks.values()) if (works.id.equals(id)) return works.machine();
        throw new IllegalArgumentException("Неизвестный контроллер "+id);
    }

    static String title(String id) {
        return CustomWorks.ids().contains(id) ? CustomWorks.title(id) : PaletteCatalog.title(id);
    }
    static StructureForm active(String id) { return live.active(id); }
    static String name(String id) { var f=active(id); return f==null ? "" : f.name(); }
    static StructureLibrary library() { return live; }
    static List<StructureForm> forms(String id) { return live.history().getOrDefault(id,List.of()); }

    static boolean check(BooleanSupplier check) {
        var before=MATCHING.get();
        MATCHING.set(true);
        try { return check.getAsBoolean(); }
        finally { if (before==null) MATCHING.remove(); else MATCHING.set(before); }
    }

    static Supplier<BlockPattern>[] matchers(String id,Supplier<BlockPattern>[] primary) {
        // Advanced Terminal calls getPattern() too. Never advertise old designs as additional build pages.
        if (MATCHING.get()==null) return primary;
        var plan=plans.get(id);
        if (plan!=null) return plan.matchers;
        if (!Z.equals(id)) return primary;
        var stock=Arrays.copyOf(primary,primary.length+1);
        stock[primary.length]=ZenithMachine::legacyPattern;
        return stock;
    }

    private record Plan(List<StructurePattern> pages,Supplier<BlockPattern>[] main,
                        Supplier<BlockPattern>[] modules,Supplier<BlockPattern>[] matchers,
                        Map<BlockPattern,StructureForm> matched, List<List<List<StructurePattern.Cell>>> upgrades) {}

    static StructureForm matched(String id,BlockPattern pattern) {
        var plan=plans.get(id);
        return plan==null || pattern==null ? null : plan.matched.get(pattern);
    }

    static List<List<List<StructurePattern.Cell>>> modules() {
        var p=plans.get(Z);
        return p==null ? List.of() : p.upgrades;
    }

    static List<MultiblockShapeInfo> previews(String id) {
        var p=plans.get(id);
        if (p==null || p.pages.isEmpty()) return null;
        var info=new ArrayList<MultiblockShapeInfo>();
        for (int i=0;i<p.pages.size();i++) info.add(p.pages.get(i).preview(definition(id),i));
        return List.copyOf(info);
    }

    static Map<BlockPos,ProjectMaterial> lowerParts(int stage) {
        var cells=new HashMap<BlockPos,ProjectMaterial>();
        for (int i=0;i<stage;i++) {
            var form=active(PaletteCatalog.zenith(i));
            var pattern=form==null ? StructurePattern.stock(i) : StructurePattern.from(form);
            for (var cell:pattern.cells()) cells.put(cell.offset(),cell.material());
        }
        return cells;
    }

    static Set<String> changed(StructureLibrary before,StructureLibrary after) {
        var ids=new HashSet<>(before.history().keySet());
        ids.addAll(after.history().keySet());
        ids.removeIf(id -> Objects.equals(before.history().get(id),after.history().get(id))
                && before.stock().contains(id)==after.stock().contains(id));
        if (ids.removeIf(id -> stage(id)>=0)) ids.add(Z);
        return ids;
    }

    private static Supplier<BlockPattern> build(String id, StructurePattern pattern, StructureForm form,
                                                Map<BlockPattern,StructureForm> shapes) {
        BlockPattern result=pattern.build(definition(id));
        if (form!=null) shapes.put(result,form);
        return () -> result;
    }

    private static Plan compile(String id, StructureLibrary book) {
        var def=definition(id);
        var original=defaults.computeIfAbsent(id,key->def.getPatternFactory().clone());
        var main=original.clone();
        var legacy=new ArrayList<Supplier<BlockPattern>>();
        var matched=new IdentityHashMap<BlockPattern,StructureForm>();
        var pages=new ArrayList<StructurePattern>();
        var active=book.active(id);
        var upgrades=new ArrayList<List<List<StructurePattern.Cell>>>();
        Supplier<BlockPattern>[] modules=null;
        if (id.equals(Z)) {
            if (stockModules==null) stockModules=def.getSubPatternFactory().clone();
            modules=stockModules.clone();
            var parts=new ArrayList<StructurePattern>();
            for (int i=0;i<=8;i++) {
                String module=PaletteCatalog.zenith(i);
                var shape=book.active(module);
                var part=shape==null ? StructurePattern.stock(i) : StructurePattern.from(shape);
                parts.add(part);
                if (i==0) continue;
                if (shape!=null) modules[i-1]=build(Z,part,null,matched);
                var options=new ArrayList<List<StructurePattern.Cell>>();
                options.add(part.cells());
                for (var prev:book.history().getOrDefault(module,List.of()))
                    if (prev!=shape) options.add(StructurePattern.from(prev).cells());
                if (shape!=null) options.add(StructurePattern.stock(i).cells());
                upgrades.add(List.copyOf(options));
            }
            if (book.history().keySet().stream().anyMatch(key->stage(key)>=0 && book.active(key)!=null)) {
                var originalBase=parts.get(0);
                if (active==null) parts.set(0,StructurePattern.fitModules(parts));
                boolean cutouts=parts.get(0)!=originalBase;
                var full=StructurePattern.combine(parts);
                pages.add(parts.get(0));
                pages.add(full);
                main[1]=build(id,full,active,matched);
                if (active!=null || cutouts) main[0]=build(id,parts.get(0),active,matched);
            }
        } else if (active!=null) {
            var pattern=StructurePattern.from(active);
            pages.add(pattern);
            main[0]=build(id,pattern,active,matched);
        }
        // Never use the one-block inactive placeholder as a legacy matcher for a real custom machine.
        if (active!=null && !CustomWorks.ids().contains(id)) legacy.add(original[0]);
        for (var prev:book.history().getOrDefault(id,List.of())) {
            if (prev!=active) legacy.add(build(id,StructurePattern.from(prev),prev,matched));
        }
        if (id.equals(Z)) legacy.add(ZenithMachine::legacyPattern);
        var all=Arrays.copyOf(main,main.length+legacy.size());
        for (int i=0;i<legacy.size();i++) all[main.length+i]=legacy.get(i);
        return new Plan(List.copyOf(pages),main,modules,all,matched,List.copyOf(upgrades));
    }

    // Prepare everything (including compound Zenith patterns) before writing any file or swapping a live definition.
    static Runnable prepare(StructureLibrary next) {
        for (var e:next.history().entrySet()) {
            if (!ids().contains(e.getKey())) throw new IllegalArgumentException("Неизвестная схема "+e.getKey());
            if (e.getKey().startsWith("project_custom_") && next.stock().contains(e.getKey()))
                throw new IllegalArgumentException("Нет такой штатной схемы");
            e.getValue().forEach(StructureScanner::validate);
        }
        var changes=changed(live,next);
        var ports=new HashSet<BlockPos>();
        ports.add(new BlockPos(-1,0,0));
        for (var f:next.history().getOrDefault(Z,List.of())) ports.add(f.anchor().subtract(f.find('R')));
        var compiled=new HashMap<>(plans);
        for (String id:changes) compiled.put(id,compile(id,next));
        return () -> {
            for (String id:changes) {
                var def=definition(id);
                var plan=compiled.get(id);
                System.arraycopy(plan.main,0,def.getPatternFactory(),0,plan.main.length);
                if (plan.modules!=null) System.arraycopy(plan.modules,0,def.getSubPatternFactory(),0,plan.modules.length);
                if (!next.history().containsKey(id) && (!id.equals(Z) || next.history().keySet().stream().noneMatch(k->stage(k)>0)))
                    compiled.remove(id);
            }
            plans=Map.copyOf(compiled);
            portOffsets=Set.copyOf(ports);
            live=next;
        };
    }

    static void publish(StructureLibrary next) { prepare(next).run(); }
    static String[][] baseAisles() {
        var plan=plans.get(Z);
        return plan==null || plan.pages.isEmpty() ? ZenithLayout.build().aisles() : plan.pages.get(0).aisles();
    }
    static void replace(String id,StructureForm form) { publish(live.change(live.revision(),id,form)); }
}
