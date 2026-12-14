package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.BitSet;
import java.util.UUID;

/** One instance per blueprint. An inactive project reserves space, never force-loads or clears it. */
final class HubReactorMount {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    final UUID run;
    final BlockPos center, min, max;
    final int turns;
    final HubReactorTemplate template;
    final AABB box;
    final BitSet owned=new BitSet();
    BitSet animated=new BitSet();
    boolean paused,removing;
    private int cursor, normal=-1, expert=-1;
    private long next;
    private String issue="",obstruction="";

    HubReactorMount(HubReactorTemplate template,UUID run,BlockPos center,int turns) {
        this.template=template;
        this.run=run;
        this.center=center.immutable();
        this.turns=turns;
        if (!validLocation(center,turns)) throw new IllegalArgumentException("Проверь координаты и поворот.");
        min=template.min(center,turns);
        max=template.max(center,turns);
        box=new AABB(min,max.offset(1,1,1));
    }

    static boolean validLocation(BlockPos p,int turns) {
        return Math.abs((long)p.getX())<30_000_000 && Math.abs((long)p.getZ())<30_000_000
                && p.getY()>=-2048 && p.getY()<2048 && turns>=0 && turns<4;
    }

    static HubReactorMount load(HubReactorTemplate template,CompoundTag tag) {
        if (!tag.hasUUID("Run") || !tag.contains("Center",4) || !tag.contains("Turns",3)
                || !tag.contains("Owned",12)) throw new IllegalArgumentException("Corrupt blueprint placement");
        var m=new HubReactorMount(template,tag.getUUID("Run"),BlockPos.of(tag.getLong("Center")),tag.getInt("Turns"));
        m.paused=tag.getBoolean("Paused");
        m.removing=tag.getBoolean("Removing");
        m.owned.or(BitSet.valueOf(tag.getLongArray("Owned")));
        if (m.owned.length()>template.size()) throw new IllegalArgumentException("Bad blueprint mask");
        return m;
    }

    CompoundTag save() {
        var tag=new CompoundTag();
        tag.putUUID("Run",run);
        tag.putLong("Center",center.asLong());
        tag.putInt("Turns",turns);
        tag.putBoolean("Paused",paused);
        tag.putBoolean("Removing",removing);
        tag.putLongArray("Owned",owned.toLongArray());
        return tag;
    }

    boolean contains(BlockPos p,int padding) {
        return p.getX()>=min.getX()-padding && p.getX()<=max.getX()+padding
                && p.getY()>=min.getY()-padding && p.getY()<=max.getY()+padding
                && p.getZ()>=min.getZ()-padding && p.getZ()<=max.getZ()+padding;
    }

    String bounds(ServerLevel level) {
        if (min.getY()<level.getMinBuildHeight() || max.getY()>=level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(min) || !level.getWorldBorder().isWithinBounds(max))
            return "Площадка выходит за границы мира.";
        for (int x=min.getX()>>4;x<=max.getX()>>4;x++)
            for (int z=min.getZ()>>4;z<=max.getZ()>>4;z++)
                if (level.getChunkSource().getChunkNow(x,z)==null) return "Подойди ближе. Нужны все чанки площадки.";
        return "";
    }

    String inspect(ServerLevel level) {
        String problem=bounds(level);
        if (!problem.isEmpty()) return problem;
        var spawn=level.getSharedSpawnPos();
        if (contains(spawn,0) || contains(spawn.above(),0)) return "Здесь точка появления игроков.";
        for (var p:BlockPos.betweenClosed(min,max))
            if (!level.isEmptyBlock(p) || level.getBlockEntity(p)!=null) return "Занято на "+p.toShortString()+". Нужен воздух.";
        return "";
    }

    String status() {
        int solid=template.size()-animated.cardinality();
        String label=removing?"Разборка":paused?"Пауза":owned.cardinality()==solid?"Готово":"Монтаж";
        return label+" · "+owned.cardinality()+"/"+solid+(animated.isEmpty()?"":" · 3D "+animated.cardinality())+(issue.isEmpty()?"":" · "+issue);
    }

    void reset() {
        next=0;
        cursor=0;
        issue=obstruction="";
    }

    static HubReactorPlan stage(HubReactorPlan plan,UUID run,HubReactorChain project) {
        if (plan==null || !plan.site.gui() || !plan.run.equals(run)) return null;
        while (plan!=null && plan.project!=project) plan=plan.previous;
        return plan;
    }

    // Only one mount per tick uses the edit budget, even with multiple concurrent projects.
    boolean advance(ServerLevel level,HubReactorPlan current,HubReactorChain project,boolean fresh,long tick) {
        if (!removing) {
            if (paused) return false;
            if (!fresh || current==null) { issue="Ждём базу"; return false; }
            if (!current.site.gui() || !run.equals(current.run)) { issue="Другой сезон";return false; }
            if (current.site.paused()) { issue="Сбор на паузе";return false; }
            var plan=stage(current,run,project);
            if (plan==null) { issue="Ждём открытия проекта";return false; }
            int a=plan.progress(0),b=plan.progress(1);
            if (a!=normal || b!=expert) { normal=a; expert=b;next=0; }
            if (normal+expert==0) { issue="Ждём поставок";return false; }
        }
        if (tick<next) return false;
        String error=bounds(level);
        if (!error.isEmpty()) { issue=error;next=tick+60;return false; }
        int edits=0;
        boolean checked=false;
        for (int scan=0;scan<512 && edits<48;scan++) {
            if (cursor==template.size()) {
                cursor=0;
                issue=obstruction;
                obstruction="";
                next=tick+(issue.isEmpty()?100:30);
                break;
            }
            int i=removing ? template.size()-1-cursor++ : cursor++;
            if (animated.get(i)) continue;
            boolean ours=owned.get(i);
            if (!ours && (removing || !template.earned(i,normal,expert))) continue;
            var p=template.position(center,turns,i);
            var expected=template.state(turns,i);
            var actual=level.getBlockState(p);
            if (ours && actual==expected && !actual.hasBlockEntity()) {
                if (removing) {
                    if (level.setBlock(p,Blocks.AIR.defaultBlockState(),FLAGS)) { owned.clear(i); edits++; }
                    else obstruction="Не удалось убрать "+p.toShortString();
                }
                continue;
            }
            if (ours) { owned.clear(i);edits++; }
            if (removing || !template.earned(i,normal,expert)) continue;
            if (!actual.isAir() || level.getBlockEntity(p)!=null) {obstruction="Занято "+p.toShortString();continue;}
            if (!checked) {
                if (!level.getEntitiesOfClass(LivingEntity.class,box,e->e.isAlive() && !e.isSpectator()).isEmpty()) {
                    issue="Освободи площадку от игроков и мобов";
                    cursor--;next=tick+20;break;
                }
                checked=true;
                issue="";
            }
            if (!level.getEntities((Entity)null,new AABB(p),e->e.isAlive() && !e.isSpectator()).isEmpty()) {
                obstruction="Занято "+p.toShortString();continue;
            }
            if (level.setBlock(p,expected,FLAGS)) { owned.set(i);edits++; }
            else obstruction="Не удалось поставить "+p.toShortString();
        }
        return edits>0;
    }
}
