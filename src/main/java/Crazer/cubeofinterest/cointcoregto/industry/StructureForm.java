package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;

/** Controller-local GT coordinates. No player, chunk, block entity, inventory or NBT in the snapshot. */
record StructureForm(String id, String name, int width, int height, int depth, String[][] aisles,
                     Map<Character,String> blocks, Map<Character,Direction> facing, Cabin cabin) {
    // Coordinates in the cropped, controller-local pattern, never absolute world coordinates.
    record Cabin(int x,int y,int z) {}

    StructureForm(String id,String name,int width,int height,int depth,String[][] aisles,
                  Map<Character,String> blocks,Map<Character,Direction> facing) {
        this(id,name,width,height,depth,aisles,blocks,facing,null);
    }

    BlockPos liftOrigin() {
        return cabin==null ? new BlockPos(width/2,0,depth/2) : new BlockPos(cabin.x,cabin.y,cabin.z);
    }

    static final int MAX_EDGE = 96, MAX_VOLUME = 262144;
    static final String CODES = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz!$%&()*+,-./:;<=>?@[]^_{}|~";
    static final String PORTS = "IOEio";
    static final String RESERVED = "XR" + PORTS + "12345678";
    static final String MATERIALS = CODES.replaceAll("[" + RESERVED + "]", "");

    StructureForm {
        dimensions(width,height,depth);
        if (cabin!=null && (!"project_zenith".equals(id) || cabin.x<0 || cabin.x>=width ||
                cabin.y<0 || cabin.y>=height || cabin.z<0 || cabin.z>=depth))
            throw new IllegalArgumentException("Отметь ось кабины внутри габаритов основания «Зенита» или сбрось отметку через Shift + ЛКМ.");
        if (id == null || !id.matches("project_[a-z0-9_]{1,39}") || name == null || name.isBlank()
                || name.length() > 40 || name.codePoints().anyMatch(c -> c == 167 || Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT))
            throw new IllegalArgumentException("Проверь название машины. Допустимо до 40 знаков без форматирования.");
        blocks = Map.copyOf(blocks);
        facing = Map.copyOf(facing);
        if (aisles.length != depth || !blocks.keySet().containsAll(facing.keySet()))
            throw new IllegalArgumentException("Повреждены данные схемы");
        var symbols = new HashSet<Character>();
        int anchors = 0;
        var copy = new String[depth][];
        for (int z=0;z<depth;z++) {
            if (aisles[z].length != height) throw new IllegalArgumentException("Неверная высота");
            copy[z] = aisles[z].clone();
            for (var row : copy[z]) {
                if (row.length() != width) throw new IllegalArgumentException("Неверная ширина");
                for (int x=0;x<width;x++) {
                    char c = row.charAt(x);
                    if (c == 'X') anchors++;
                    else if (c != ' ') symbols.add(c);
                }
            }
        }
        aisles = copy;
        if (anchors != 1) throw new IllegalArgumentException("В выделении нужен ровно один контроллер.");
        if (symbols.isEmpty() || !symbols.equals(blocks.keySet()))
            throw new IllegalArgumentException("Блоки и схема не совпадают");
        for (var entry : blocks.entrySet()) {
            char c = entry.getKey();
            if ((MATERIALS.indexOf(c)<0 && RESERVED.indexOf(c)<0) || entry.getValue().length()>PaletteBook.ID_LENGTH
                    || !entry.getValue().matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
                throw new IllegalArgumentException("Неверный материал в схеме");
        }
    }

    static void dimensions(int w,int h,int d) {
        if (w<1 || h<1 || d<1 || w>MAX_EDGE || h>MAX_EDGE || d>MAX_EDGE || w*h*d>MAX_VOLUME)
            throw new IllegalArgumentException("Выделено " + w+"×"+h+"×"+d+". Максимум "+MAX_EDGE+
                    " по каждой оси и "+MAX_VOLUME+" ячеек в объёме.");
    }

    BlockPos find(char c) {
        for (int z=0;z<depth;z++) for (int y=0;y<height;y++) {
            int x = aisles[z][y].indexOf(c);
            if (x>=0) return new BlockPos(x,y,z);
        }
        throw new IllegalArgumentException("В схеме отсутствует " + c);
    }

    BlockPos anchor() { return find('X'); }

    /** Compare occupied slots relative to the controller, independent of palette letters or cropping. */
    record Changes(int added,int removed,int replaced) {}
    Changes changesFrom(StructureForm previous) {
        int added=0,replaced=0,before=0,after=0;
        var delta=previous.anchor().subtract(anchor());
        for (var layer:previous.aisles) for (var row:layer)
            for (int i=0;i<row.length();i++) if (row.charAt(i)!=' ') before++;
        for (int z=0;z<depth;z++) for (int y=0;y<height;y++) for (int x=0;x<width;x++) {
            char code=aisles[z][y].charAt(x);
            if (code==' ') continue;
            after++;
            if (code=='X') continue;
            int px=x+delta.getX(), py=y+delta.getY(), pz=z+delta.getZ();
            char old=px>=0 && px<previous.width && py>=0 && py<previous.height && pz>=0 && pz<previous.depth
                    ? previous.aisles[pz][py].charAt(px) : ' ';
            if (old==' ') added++;
            else if (!blocks.get(code).equals(previous.blocks.get(old)) || facing.get(code)!=previous.facing.get(old))
                replaced++;
        }
        return new Changes(added,before-after+added,replaced);
    }

    static BlockPos world(BlockPos controller, Direction front, BlockPos offset) {
        return controller.relative(front.getCounterClockWise(),offset.getX())
                .above(offset.getY()).relative(front,offset.getZ());
    }

    static BlockPos local(BlockPos delta,Direction front) {
        var right=front.getCounterClockWise();
        return new BlockPos(delta.getX()*right.getStepX()+delta.getZ()*right.getStepZ(),delta.getY(),
                delta.getX()*front.getStepX()+delta.getZ()*front.getStepZ());
    }

    interface Visitor { void put(BlockPos offset,char code); }

    void visit(Visitor visitor) {
        var a = anchor();
        for (int z=0;z<depth;z++) for (int y=0;y<height;y++) for (int x=0;x<width;x++) {
            char c=aisles[z][y].charAt(x);
            if (c!=' ' && c!='X') visitor.put(new BlockPos(x-a.getX(), y-a.getY(), z-a.getZ()),c);
        }
    }

    StructureForm named(String label) { return new StructureForm(id,label.strip(),width,height,depth,aisles,blocks,facing,cabin); }

    @Override public boolean equals(Object obj) {
        return obj instanceof StructureForm other && id.equals(other.id) && name.equals(other.name)
                && blocks.equals(other.blocks) && facing.equals(other.facing) && Objects.equals(cabin,other.cabin)
                && Arrays.deepEquals(aisles,other.aisles);
    }

    @Override public int hashCode() { return Objects.hash(id,name,blocks,facing,cabin,Arrays.deepHashCode(aisles)); }
}
