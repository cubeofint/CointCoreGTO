package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Positions are measured in half blocks from the centre of the first source cell.
 * Rendering, selection and server validation all use the same local coordinates. */
public record HubReactorEffects(long revision, List<Layer> layers) {
    public static final int LIMIT=8;
    public static final HubReactorEffects EMPTY=new HubReactorEffects(0,List.of());

    public enum Style {
        STAR("Звезда",0xff9a42), GATE("Портал",0x38dfff), BEAM("Луч",0x67ffb1),
        PLANET("Планета",0x55adff), HOLE("Чёрная дыра",0xff7048);
        public final String title;
        public final int color;
        Style(String title,int color) { this.title=title;this.color=color; }
    }

    /** Radius in quarters of a block, signed speed in tenths, start in whole percent. */
    public record Layer(Style style,int x2,int y2,int z2,int size4,int speed,int start,int color) {
        public Layer {
            Objects.requireNonNull(style);
            if (size4<1 || size4>64 || speed< -30 || speed>30 || start<0 || start>100 || (color&0xff000000)!=0)
                throw new IllegalArgumentException("Проверь размер, скорость, процент и цвет.");
            if (!inside(x2,64) || !inside(y2,64) || !inside(z2,64))
                throw new IllegalArgumentException("Координаты вне диапазона.");
        }
        private static boolean inside(int x,int span) { return x>=-32 && x<=(span-1)*2+32; }
        public boolean fits(HubReactorTemplate.Layout layout) {
            return inside(x2,layout.width()) && inside(y2,layout.height()) && inside(z2,layout.depth());
        }
        public boolean visible(int progress) { return progress>=100*start; }
        public float radius() { return size4*.25f; }
        public Vec3 world(HubReactorTemplate.Layout layout,BlockPos center,int turns) {
            var min=Vec3.atCenterOf(layout.min(center,turns));
            double x=x2*.5,y=y2*.5,z=z2*.5;
            return switch (turns) {
                case 0 -> min.add(x,y,z);
                case 1 -> min.add(layout.depth()-1-z,y,x);
                case 2 -> min.add(layout.width()-1-x,y,layout.depth()-1-z);
                case 3 -> min.add(z,y,layout.width()-1-x);
                default -> throw new IllegalArgumentException("Поворот");
            };
        }
        public Layer at(HubReactorTemplate.Layout layout,BlockPos center,int turns,BlockPos target) {
            var d=target.subtract(layout.min(center,turns));
            int x=d.getX(),z=d.getZ();
            int u=switch(turns) { case 0 -> x; case 1 -> z; case 2 -> layout.width()-1-x; default -> layout.width()-1-z; };
            int v=switch(turns) { case 0 -> z; case 1 -> layout.depth()-1-x; case 2 -> layout.depth()-1-z; default -> x; };
            return new Layer(style,2*u,2*d.getY(),2*v,size4,speed,start,color);
        }
    }

    public HubReactorEffects {
        if (revision<0 || layers.size()>LIMIT) throw new IllegalArgumentException("Допустимо до 8 эффектов.");
        layers=List.copyOf(layers);
    }

    HubReactorEffects validate(HubReactorTemplate.Layout layout) {
        if (layers.stream().anyMatch(l->!l.fits(layout)))
            throw new IllegalArgumentException("За границы чертежа можно выйти на 16 блоков.");
        return this;
    }

    HubReactorEffects replace(HubReactorTemplate.Layout layout,HubReactorEffects draft) {
        if (revision!=draft.revision || revision==Long.MAX_VALUE)
            throw new IllegalArgumentException("Другой редактор уже сохранил изменения. Открой эффекты заново.");
        return new HubReactorEffects(revision+1,draft.layers).validate(layout);
    }

    CompoundTag save() {
        var tag=new CompoundTag();
        tag.putLong("Revision",revision);
        var list=new ListTag();
        for (var layer:layers) {
            var element=new CompoundTag();
            element.putString("Style",layer.style.name());
            element.putIntArray("Settings",new int[]{layer.x2,layer.y2,layer.z2,layer.size4,layer.speed,layer.start,layer.color});
            list.add(element);
        }
        tag.put("Layers",list);
        return tag;
    }

    static HubReactorEffects load(CompoundTag tag) {
        if (!tag.contains("Revision",Tag.TAG_LONG) || !(tag.get("Layers") instanceof ListTag list)
                || list.size()>LIMIT || !list.isEmpty() && list.getElementType()!=Tag.TAG_COMPOUND)
            throw new IllegalArgumentException("Неверная запись эффектов");
        var layers=new ArrayList<Layer>();
        for (int i=0;i<list.size();i++) {
            var t=list.getCompound(i);
            int[] p=t.getIntArray("Settings");
            if (p.length!=7) throw new IllegalArgumentException("Неверные параметры эффекта");
            layers.add(new Layer(Style.valueOf(t.getString("Style")),p[0],p[1],p[2],p[3],p[4],p[5],p[6]));
        }
        return new HubReactorEffects(tag.getLong("Revision"),layers);
    }
}
