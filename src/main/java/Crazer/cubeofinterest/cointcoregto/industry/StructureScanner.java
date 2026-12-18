package Crazer.cubeofinterest.cointcoregto.industry;

import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

final class StructureScanner {
    static final String RECEIVER="cointcoregto:project_receiver";
    static final Map<Character,PartAbility> PORTS=Map.of('I',PartAbility.IMPORT_ITEMS,'O',PartAbility.EXPORT_ITEMS,
            'E',PartAbility.INPUT_ENERGY,'i',PartAbility.IMPORT_FLUIDS,'o',PartAbility.EXPORT_FLUIDS);

    static Block block(String id) {
        Block block=ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block==null || block==Blocks.AIR || !id.equals(key(block)))
            throw new IllegalArgumentException("Не найден блок "+id);
        return block;
    }
    static String key(Block b) { return ForgeRegistries.BLOCKS.getKey(b).toString(); }

    // Ordinary structural parts may be open trusses or pipes. Never copy a machine, its inventory or block data.
    private static boolean decorative(Block b) {
        var state=b.defaultBlockState();
        return !(b instanceof MetaMachineBlock || b instanceof ZenithUpgrade || b instanceof FallingBlock)
                && !state.hasBlockEntity() && !state.isAir() && state.getFluidState().isEmpty()
                && b.asItem() instanceof BlockItem item && item.getBlock()==b && !state.canBeReplaced()
                && b.defaultDestroyTime()>=0;
    }

    private static IllegalArgumentException issue(String msg, BlockPos p) {
        return new IllegalArgumentException(msg+" · "+p.toShortString());
    }

    static StructureForm capture(ServerLevel level,BlockPos a,BlockPos b) {
        return capture(level,a,b,null);
    }

    static StructureForm capture(ServerLevel level,BlockPos a,BlockPos b,BlockPos cabin) {
        var min= new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
        var max= new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));
        int w=max.getX()-min.getX()+1,h=max.getY()-min.getY()+1,d=max.getZ()-min.getZ()+1;
        StructureForm.dimensions(w,h,d);
        if (!level.isInWorldBounds(min) || !level.isInWorldBounds(max) || !level.getWorldBorder().isWithinBounds(min)
                || !level.getWorldBorder().isWithinBounds(max) || !level.hasChunksAt(min,max))
            throw new IllegalArgumentException("Выделение за границей мира или не все чанки загружены.");
        String id=null;
        BlockPos at=null;
        int stage=0;
        var controllers = new IdentityHashMap<Block,String>();
        for (String machine : StructureForms.ids()) if (StructureForms.stage(machine)<=0)
            controllers.put(StructureForms.definition(machine).get(), machine);
        // Keep only non-air cells, in traversal order. The server reads its own world, never a client diagram.
        var solids=new LinkedHashMap<BlockPos,Block>();
        for (var p:BlockPos.betweenClosed(min,max)) {
            var state=level.getBlockState(p);
            if (state.isAir()) continue;
            var block=state.getBlock();
            var machine=controllers.get(block);
            if (machine!=null) {
                if (id!=null) throw issue("Лишний контроллер",p);
                id=machine;
                at=p.immutable();
            } else {
                if (block instanceof ZenithUpgrade core) stage=Math.max(stage,core.tier().ordinal());
                if (!state.getFluidState().isEmpty()) throw issue("Убери жидкость из выделения",p);
                solids.put(p.immutable(),block);
            }
        }
        if (at==null) throw new IllegalArgumentException("Включи в выделение один контроллер проекта или новой машины.");
        var machine=MetaMachine.getMachine(level.getBlockEntity(at));
        if (machine==null || machine.getFrontFacing().getAxis().isVertical())
            throw issue("Проверь ориентацию контроллера",at);
        Direction front=machine.getFrontFacing();
        if (stage>0 && !id.equals(PaletteCatalog.ZENITH))
            throw new IllegalArgumentException("Ядра улучшений подходят только для «Зенита».");
        if (stage>0) id=PaletteCatalog.zenith(stage);
        var earlier=stage==0 ? Map.<BlockPos,ProjectMaterial>of() : StructureForms.lowerParts(stage);
        var inv=new TreeMap<String,Character>();
        var blocks=new TreeMap<Character,String>();
        var facing=new TreeMap<Character,Direction>();
        var cells=new LinkedHashMap<BlockPos,Character>();
        cells.put(BlockPos.ZERO,'X');
        int x0=0,y0=0,z0=0,x1=0,y1=0,z1=0;
        for (var e:solids.entrySet()) {
            var p=e.getKey();
            var local=StructureForm.local(p.subtract(at),front);
            var prior=earlier.get(local);
            Block block=e.getValue();
            if (prior!=null) {
                if (prior.matches(level.getBlockState(p))) continue;
                throw issue("Пересечение с предыдущим ярусом «Зенита»",p);
            }
            String key=key(block);
            char c;
            if (key.equals(RECEIVER)) c='R';
            else if (block instanceof ZenithUpgrade core) c=(char)('0'+core.tier().ordinal());
            else if (block instanceof MetaMachineBlock) {
                char ability=0;
                for (var role:PORTS.entrySet()) if (role.getValue().isApplicable(block)) {
                    if (ability!=0) throw issue("Используй отдельные шины и люки",p);
                    ability=role.getKey();
                }
                if (ability==0) throw issue("Эта машина не может быть частью схемы: "+key,p);
                c=ability;
                var hatch=MetaMachine.getMachine(level.getBlockEntity(p));
                if (hatch==null) throw issue("Не загружен люк",p);
                var dir=hatch.getFrontFacing();
                if (dir.getAxis().isHorizontal()) dir=Direction.fromDelta(
                        dir.getStepX()*front.getStepZ()-dir.getStepZ()*front.getStepX(),0,
                        dir.getStepX()*front.getStepX()+dir.getStepZ()*front.getStepZ());
                facing.putIfAbsent(c,dir);
            } else {
                if (!decorative(block) || level.getBlockState(p).hasBlockEntity())
                    throw issue("Недопустимый блок "+key,p);
                if (!inv.containsKey(key)) {
                    if (inv.size()>=StructureForm.MATERIALS.length())
                        throw new IllegalArgumentException("Слишком много разных блоков. Лимит "+StructureForm.MATERIALS.length());
                    inv.put(key, StructureForm.MATERIALS.charAt(inv.size()));
                }
                c=inv.get(key);
            }
            if (!key.equals(blocks.computeIfAbsent(c,ignored->key)))
                throw issue("У люков одной роли должны совпадать тип и тир",p);
            cells.put(local,c);
            x0=Math.min(x0,local.getX()); y0=Math.min(y0,local.getY()); z0=Math.min(z0,local.getZ());
            x1=Math.max(x1,local.getX()); y1=Math.max(y1,local.getY()); z1=Math.max(z1,local.getZ());
        }
        // Trim air around the object. Empty space is intentionally unconstrained, like the stock outer shell.
        var rows=new char[z1-z0+1][y1-y0+1][x1-x0+1];
        for (var aisle:rows) for (var row:aisle) Arrays.fill(row,' ');
        for (var e:cells.entrySet()) {
            var p=e.getKey();
            rows[p.getZ()-z0][p.getY()-y0][p.getX()-x0]=e.getValue();
        }
        var strings=new String[rows.length][rows[0].length];
        for (int z=0;z<strings.length;z++) for (int y=0;y<strings[z].length;y++) strings[z][y]=new String(rows[z][y]);
        String title=StructureForms.name(id);
        if (title.isBlank()) title=StructureForms.title(id);
        StructureForm.Cabin origin=null;
        if (cabin!=null) {
            if (!id.equals(PaletteCatalog.ZENITH))
                throw new IllegalArgumentException("Ось кабины задаётся только для основания «Зенита». Shift + ЛКМ снимает отметку.");
            var local=StructureForm.local(cabin.subtract(at),front);
            origin=new StructureForm.Cabin(local.getX()-x0,local.getY()-y0,local.getZ()-z0);
        }
        var form=new StructureForm(id,title,x1-x0+1,y1-y0+1,z1-z0+1,strings,blocks,facing,origin);
        validate(form);
        return form;
    }

    static void validate(StructureForm f) {
        int stage=StructureForms.stage(f.id());
        boolean custom=CustomWorks.ids().contains(f.id());
        int[] counts=new int[128];
        for (var aisle:f.aisles()) for (var row:aisle) for (int x=0;x<row.length();x++) counts[row.charAt(x)]++;
        f.blocks().forEach((c,id)->{
            Block b=block(id);
            if (PORTS.containsKey(c)) {
                if (stage>=0 || !PORTS.get(c).isApplicable(b) || !(b instanceof MetaMachineBlock)
                        || (!custom && (Character.isLowerCase(c) || counts[c]>1)))
                    throw new IllegalArgumentException("Недопустимый люк для этой схемы: "+id);
            } else if (c=='R') {
                if (stage!=0 || !id.equals(RECEIVER))
                    throw new IllegalArgumentException("МЭ-приёмник должен быть в основании «Зенита».");
            } else if (Character.isDigit(c)) {
                if (stage!=c-'0' || !(b instanceof ZenithUpgrade u) || u.tier().ordinal()!=stage)
                    throw new IllegalArgumentException("В выделение попало постороннее ядро. Проверь порядок улучшений.");
            } else if (!decorative(b)) throw new IllegalArgumentException("Не подходит для корпуса: "+id);
        });
        if (stage==0 && counts['R']!=1) throw new IllegalArgumentException("Для основания нужен ровно один МЭ-приёмник.");
        if (stage>0 && counts['0'+stage]==0) throw new IllegalArgumentException("Не найдено ядро яруса.");
        if (stage<0 && (counts['I']+counts['i']==0 || counts['O']+counts['o']==0 || counts['E']==0))
            throw new IllegalArgumentException("Нужны вход, выход и люк ввода энергии GT. Проверь выделение.");
    }
}
