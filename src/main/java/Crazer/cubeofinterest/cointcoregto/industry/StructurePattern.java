package Crazer.cubeofinterest.cointcoregto.industry;

import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

import static Crazer.cubeofinterest.cointcoregto.industry.StructureScanner.*;

/** Single coordinates and symbols for GT formation, terminal placement, EMI and the ME port. */
record StructurePattern(String[][] aisles, Map<Character,ProjectMaterial> parts, Map<Character,Direction> facing,
                        BlockPos anchor) {
    static StructurePattern from(StructureForm f) {
        var parts=new HashMap<Character,ProjectMaterial>();
        f.blocks().forEach((c,id)->parts.put(c,ProjectMaterial.fixed(block(id))));
        return new StructurePattern(f.aisles(),parts,f.facing(),f.anchor());
    }

    static StructurePattern stock(int stage) {
        var l = stage==0 ? ZenithMachine.layout() : ZenithLayout.module(ZenithMachine.upgradedLayout(),stage);
        var parts=new HashMap<Character,ProjectMaterial>();
        l.panels().forEach((c,id)->parts.put(c,ZenithMachine.panel(c,id)));
        if (stage==0) parts.put('R',ProjectMaterial.fixed(block(RECEIVER)));
        return new StructurePattern(l.aisles(),parts,Map.of(),new BlockPos(ZenithLayout.EDGE,0,2*ZenithLayout.EDGE));
    }

    record Cell(BlockPos offset,char code,ProjectMaterial material) {}
    List<Cell> cells() {
        var cells=new ArrayList<Cell>();
        for (int z=0;z<aisles.length;z++) for (int y=0;y<aisles[z].length;y++) {
            var row=aisles[z][y];
            for (int x=0;x<row.length();x++) {
                char c=row.charAt(x);
                if (c!=' ' && c!='X' && c!='#')
                    cells.add(new Cell(new BlockPos(x-anchor.getX(), y-anchor.getY(), z-anchor.getZ()),c,parts.get(c)));
            }
        }
        return List.copyOf(cells);
    }

    // The stock elevator reserves air for its moving parts. A redesigned module can occupy part of
    // that space even if the remaining seven modules have not been built yet.
    static StructurePattern fitModules(List<StructurePattern> stages) {
        var base=stages.get(0);
        var a=base.anchor;
        var rows=base.aisles.clone();
        for (int z=0;z<rows.length;z++) rows[z]=rows[z].clone();
        boolean changed=false;
        for (int i=1;i<stages.size();i++) for (var cell:stages.get(i).cells()) {
            var p=a.offset(cell.offset);
            int x=p.getX(), y=p.getY(), z=p.getZ();
            if (z<0 || z>=rows.length || y<0 || y>=rows[z].length || x<0 || x>=rows[z][y].length()) continue;
            if (rows[z][y].charAt(x)!='#') continue;
            var line=new StringBuilder(rows[z][y]);
            line.setCharAt(x,' ');
            rows[z][y]=line.toString();
            changed=true;
        }
        return changed ? new StructurePattern(rows,base.parts,base.facing,a) : base;
    }

    // Merge the nine independent coordinate frames by controller, preserving all GT subpattern indices.
    static StructurePattern combine(List<StructurePattern> stages) {
        int left=0,down=0,back=0,right=0,up=0,front=0;
        for (var stage:stages) {
            var a=stage.anchor;
            left=Math.max(left,a.getX()); down=Math.max(down,a.getY()); back=Math.max(back,a.getZ());
            right=Math.max(right,stage.aisles[0][0].length()-a.getX());
            up=Math.max(up,stage.aisles[0].length-a.getY()); front=Math.max(front,stage.aisles.length-a.getZ());
        }
        if ((left+right)*(down+up)*(back+front)>1048576)
            throw new IllegalArgumentException("Общая форма «Зенита» слишком велика. Расположи ярусы ближе друг к другу.");
        var rows=new char[back+front][down+up][left+right];
        for (var aisle:rows) for (var row:aisle) Arrays.fill(row,' ');
        rows[back][down][left]='X';
        var base=stages.get(0);
        for (int z=0;z<base.aisles.length;z++) for (int y=0;y<base.aisles[z].length;y++) {
            String line=base.aisles[z][y];
            for (int x=0;x<line.length();x++) if (line.charAt(x)=='#')
                rows[back+z-base.anchor.getZ()][down+y-base.anchor.getY()][left+x-base.anchor.getX()]='#';
        }
        var parts=new HashMap<Character,ProjectMaterial>();
        for (int i=0;i<stages.size();i++) {
            var stage=stages.get(i);
            for (var cell:stage.cells()) {
                var off=cell.offset();
                var row=rows[back+off.getZ()][down+off.getY()];
                int x=left+off.getX();
                if (row[x]!=' ') throw new IllegalArgumentException("Пересечение с модулем "+i+
                        " относительно контроллера: "+off.toShortString()+". Разнеси ярусы.");
                char code=(char)(128*i+cell.code()%128);
                parts.put(code,cell.material());
                row[x]=code;
            }
        }
        var result=new String[rows.length][rows[0].length];
        for (int z=0;z<rows.length;z++) for (int y=0;y<rows[z].length;y++) result[z][y]=new String(rows[z][y]);
        return new StructurePattern(result,parts,Map.of(),new BlockPos(left,down,back));
    }

    BlockPattern build(MultiblockMachineDefinition def) {
        var builder=FactoryBlockPattern.start();
        for (var aisle:aisles) builder.aisle(aisle);
        parts.forEach((code,part)->{
            if (PORTS.containsKey(code)) {
                // Same GT ability, but put the captured hatch ahead of the registry's arbitrary first tier.
                var candidates=new LinkedHashSet<Block>();
                candidates.add(part.primary());
                candidates.addAll(PORTS.get(code).getAllBlocks());
                builder.where(code,Predicates.blocks(candidates.toArray(Block[]::new)));
            } else builder.where(code,part.predicate());
        });
        return builder.where('X',Predicates.controller(def)).where(' ',Predicates.any()).where('#',Predicates.air()).build();
    }

    MultiblockShapeInfo preview(MultiblockMachineDefinition def, int index) {
        var builder=MultiblockShapeInfo.builder();
        for (var aisle:aisles) builder.aisle(aisle);
        parts.forEach((code,part)->{
            if (PORTS.containsKey(code)) builder.where(code,((MetaMachineBlock)part.primary()).getDefinition(),
                    facing.getOrDefault(code,Direction.SOUTH));
            else builder.where(code,part.primary());
        });
        return builder.where('X',def,Direction.SOUTH).where(' ',Blocks.AIR).where('#',Blocks.AIR).build(def,index);
    }
}
