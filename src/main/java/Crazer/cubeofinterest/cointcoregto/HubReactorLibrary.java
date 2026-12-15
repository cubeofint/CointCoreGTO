package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import static Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork.*;

/** World-local, append-only geometry per id. A mounted blueprint can never be replaced in place. */
final class HubReactorLibrary {
    private static final int SCHEMA=1,MAX_TOTAL=200_000;
    private static final Pattern NAME=Pattern.compile("[А-Яа-яЁёA-Za-z0-9][А-Яа-яЁёA-Za-z0-9 _-]{0,39}");
    private static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger("CointCoreGTO:Architect");

    static final class Entry {
        final UUID id;
        final String name;
        final HubReactorChain project;
        final HubReactorTemplate template;
        final CompoundTag encoded;
        HubReactorMount mount;
        HubReactorEffects effects=HubReactorEffects.EMPTY;
        HubReactorMotion motion=HubReactorMotion.EMPTY;
        byte[] scene=HubReactorMotionCodec.encode(motion);
        long revision,started=-1;
        int phase;

        boolean advance(int next,long now) {
            if(next<0 && started<0 || next==phase && started>=0 && started<=now)return false;
            phase=Math.max(next,0);
            started=next<0?-1:now;
            return true;
        }

        java.util.BitSet animated(HubReactorMotion draft) {
            var indices=new java.util.BitSet();
            for(var part:draft.parts())for(int cell:part.cells()) {
                int index=template.indexOf(cell);
                if(index<0)throw new IllegalArgumentException("Деталь ссылается на отсутствующий блок.");
                indices.set(index);
            }
            return indices;
        }

        Entry(UUID id,String name,HubReactorChain project,HubReactorTemplate template) {
            this.id=id;
            this.name=name;
            this.project=project;
            this.template=template;
            this.encoded=template.save();
        }

        Card card() {
            var m=mount;
            return new Card(id,name,project,template.width(),template.height(),template.depth(),template.size(),m!=null,
                    m!=null && m.paused,m!=null && m.removing,m!=null?m.center:BlockPos.ZERO,m!=null?m.turns:0,
                    m!=null?m.status():"В библиотеке");
        }
    }

    private final Path file;
    private final List<Entry> library=new ArrayList<>();
    private boolean unavailable,dirty;
    private int index;
    private long nextFlush;

    static HubReactorLibrary open(ServerLevel level) {
        return new HubReactorLibrary(level.getServer().getWorldPath(LevelResource.ROOT)
                .resolve("data").resolve("coint_hub_architect.nbt"));
    }

    HubReactorLibrary(Path file) {
        this.file=file;
        if (Files.notExists(file)) return;
        try {
            var root=NbtIo.readCompressed(file.toFile());
            if (root.getInt("Schema")!=SCHEMA || !(root.get("Entries") instanceof ListTag entries)
                    || entries.size()>CAPACITY || (!entries.isEmpty() && entries.getElementType()!=Tag.TAG_COMPOUND))
                throw new IOException("Unknown architect format");
            for (int i=0;i<entries.size();i++) {
                var tag=entries.getCompound(i);
                UUID id=tag.getUUID("Id");
                if (find(id)!=null) throw new IOException("Duplicate blueprint id");
                var template=HubReactorTemplate.load(tag.getCompound("Template"));
                var name=checkName(tag.getString("Name"));
                checkCapacity(template.size());
                var entry=new Entry(id,name,HubReactorChain.valueOf(tag.getString("Project")),template);
                if (tag.contains("Effects"))
                    entry.effects=HubReactorEffects.load(tag.getCompound("Effects")).validate(template.layout());
                if(tag.contains("Animation")) {
                    entry.scene=tag.getByteArray("Animation");
                    entry.motion=HubReactorMotionCodec.decode(entry.scene);
                    entry.animated(entry.motion);
                    entry.revision=tag.getLong("AnimationRevision");
                    if(entry.revision<=0)throw new IOException("Invalid animation revision");
                }
                if (tag.contains("Mount")) {
                    entry.mount=HubReactorMount.load(template,tag.getCompound("Mount"));
                    entry.mount.animated=entry.animated(entry.motion);
                    if(entry.mount.animated.intersects(entry.mount.owned))throw new IOException("Solid block marked as moving");
                    if(tag.contains("AnimationTime"))entry.started=tag.getLong("AnimationTime");
                    entry.phase=tag.getInt("AnimationPhase");
                    if(!HubReactorSequence.first(entry.motion,entry.phase))entry.started=-1;
                    if (overlaps(entry.mount.box)) throw new IOException("Overlapping projects");
                }
                library.add(entry);
            }
        } catch (RuntimeException | IOException error) {
            unavailable=true;
            LOG.error("Cannot load blueprint library. Leaving original file untouched.",error);
        }
    }

    boolean unavailable() { return unavailable; }
    boolean unfinished(UUID run,HubReactorChain project) {
        if (unavailable) return false;
        for (var entry:library) {
            var m=entry.mount;
            if (entry.project==project && m!=null && !m.removing && m.run.equals(run)
                    && m.owned.cardinality()+m.animated.cardinality()<m.template.size()) return true;
        }
        return false;
    }
    boolean hasMount(UUID run) {
        for (var entry:library) if (entry.mount!=null && entry.mount.run.equals(run)) return true;
        return false;
    }
    HubReactorMount freightMount(UUID run,HubReactorChain project) {
        for (var entry:library) {
            var m=entry.mount;
            if (entry.project==project && m!=null && !m.removing && m.run.equals(run)) return m;
        }
        return null;
    }

    HubReactorFreight.Anchor dock(UUID run,HubReactorChain project) {
        var m=freightMount(run,project);
        if (m==null) return null;
        int depth=m.template.depth();
        int front=m.turns==0 || m.turns==3 ? (depth-1)/2 : depth/2;
        return HubReactorFreight.Anchor.front(m.center,m.turns,front);
    }

    List<Card> cards() { return library.stream().map(Entry::card).toList(); }
    Entry find(UUID id) {
        for (var entry:library) if (entry.id.equals(id)) return entry;
        return null;
    }
    boolean contains(BlockPos pos,int padding) {
        for (var entry:library) if (entry.mount!=null && entry.mount.contains(pos,padding)) return true;
        return false;
    }
    boolean overlaps(AABB box) {
        for (var entry:library) if (entry.mount!=null && entry.mount.box.intersects(box)) return true;
        return false;
    }
    static String normalize(String text) {
        String name=text.strip().replaceAll(" +"," ");
        if (!NAME.matcher(name).matches()) throw new IllegalArgumentException("Имя от 1 до 40 знаков. Начни с буквы или цифры. Допустимы пробел, - и _.");
        return name;
    }
    String checkName(String text) {
        String name=normalize(text);
        if (library.stream().anyMatch(e->e.name.equalsIgnoreCase(name)))
            throw new IllegalArgumentException("Такое имя уже занято. Выбери другое.");
        return name;
    }
    private void checkCapacity(int count) {
        if (library.size()>=CAPACITY || library.stream().mapToInt(e->e.template.size()).sum()+count>MAX_TOTAL)
            throw new IllegalArgumentException("В библиотеке помещается 24 чертежа и 200 000 блоков.");
    }
    Entry add(String name,HubReactorChain project,HubReactorTemplate template) {
        checkCapacity(template.size());
        var entry=new Entry(UUID.randomUUID(),checkName(name),project,template);
        library.add(entry);
        if (!persist()) { library.remove(entry);throw writeError(); }
        return entry;
    }
    void delete(Entry e) {
        if (e.mount!=null) throw new IllegalArgumentException("Сначала разбери постройку на площадке.");
        int slot=library.indexOf(e);
        library.remove(slot);
        if (!persist()) {library.add(slot,e);throw writeError();}
    }
    void bind(Entry e,HubReactorMount mount) {
        if (e.mount!=null || overlaps(mount.box)) throw new IllegalArgumentException("Площадка занята.");
        mount.animated=e.animated(e.motion);
        e.started=-1;
        e.mount=mount;
        if (!persist()) {e.mount=null;throw writeError();}
    }
    void manage(Entry e,Action action) {
        var m=e.mount;
        if (m==null || m.removing) throw new IllegalArgumentException("Состояние площадки изменилось.");
        boolean was=m.paused;
        switch(action) {
            case REMOVE -> m.removing=true;
            case PAUSE -> m.paused=true;
            case RESUME -> m.paused=false;
            default -> throw new IllegalArgumentException("Неизвестное действие.");
        }
        m.reset();
        if (!persist()) {m.paused=was;m.removing=false;throw writeError();}
    }

    private static IllegalArgumentException writeError() {
        return new IllegalArgumentException("Ошибка записи библиотеки. Действие отменено.");
    }

    void updateEffects(Entry e,HubReactorEffects draft) {
        var old=e.effects;
        e.effects=old.replace(e.template.layout(),draft);
        if (!persist()) { e.effects=old;throw writeError(); }
    }

    void updateMotion(Entry e,long revision,byte[] data) {
        if(e.revision!=revision)throw new IllegalArgumentException("Сцена изменена. Открой её заново.");
        var draft=HubReactorMotionCodec.decode(data);
        var mask=e.animated(draft);
        if(e.mount!=null && !mask.equals(e.mount.animated))
            throw new IllegalArgumentException("Состав подвижных блоков меняется до монтажа.");
        var old=e.motion;
        var bytes=e.scene;
        long epoch=e.started;
        e.scene=HubReactorMotionCodec.encode(draft);
        e.motion=draft;e.revision++;e.started=-1;
        if(!persist()) {
            e.scene=bytes;e.motion=old;e.revision--;e.started=epoch;
            throw writeError();
        }
    }

    List<Entry> animatedSites(HubReactorPlan plan,long now) {
        var visible=new ArrayList<Entry>();
        if(unavailable || plan==null)return visible;
        for(var e:library) {
            var m=e.mount;
            if(m==null || m.removing || e.motion.empty())continue;
            var stage=HubReactorMount.stage(plan,m.run,e.project);
            if(stage==null)continue;
            int next=HubReactorSequence.phase(e.motion,stage.overall());
            if(e.advance(next,now))dirty=true;
            if(next<0)continue;
            visible.add(e);
        }
        return visible;
    }

    List<HubReactorEffectNetwork.Site> scenes(HubReactorPlan current) {
        var sites=new ArrayList<HubReactorEffectNetwork.Site>();
        if (unavailable || current==null) return sites;
        for (var entry:library) {
            var m=entry.mount;
            if (m==null || m.removing || entry.effects.layers().isEmpty()) continue;
            var stage=HubReactorMount.stage(current,m.run,entry.project);
            if (stage==null) continue;
            int progress=stage.overall();
            var layers=entry.effects.layers().stream().filter(l->l.visible(progress)).toList();
            if (!layers.isEmpty()) sites.add(new HubReactorEffectNetwork.Site(entry.id,entry.template.layout(),m.center,m.turns,layers));
        }
        return sites;
    }

    private boolean persist() {
        if (unavailable) return false;
        try {
            var root=new CompoundTag();
            root.putInt("Schema",SCHEMA);
            var entries=new ListTag();
            for (var e:library) {
                var tag=new CompoundTag();
                tag.putUUID("Id",e.id);
                tag.putString("Name",e.name);
                tag.putString("Project",e.project.name());
                tag.put("Template",e.encoded);
                if (e.effects.revision()!=0) tag.put("Effects",e.effects.save());
                if (e.revision!=0) {
                    tag.putByteArray("Animation",e.scene);tag.putLong("AnimationRevision",e.revision);
                    if(e.mount!=null && e.started>=0){
                        tag.putLong("AnimationTime",e.started);
                        tag.putInt("AnimationPhase",e.phase);
                    }
                }
                if (e.mount!=null) tag.put("Mount",e.mount.save());
                entries.add(tag);
            }
            root.put("Entries",entries);
            Files.createDirectories(file.getParent());
            Path tmp=Files.createTempFile(file.getParent(),"coint-architect-",".tmp");
            try {
                NbtIo.writeCompressed(root,tmp.toFile());
                Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(tmp); }
            dirty=false;
            return true;
        } catch (IOException | RuntimeException error) {
            LOG.error("Blueprint library write failed",error);
            return false;
        }
    }
    void flush() { if (dirty) persist(); }

    void tick(HubReactor service,boolean changing) {
        if (library.isEmpty() || unavailable) return;
        long tick=service.clock();
        for (int n=0;n<library.size();n++) {
            if (index>=library.size()) index=0;
            var e=library.get(index++);
            var m=e.mount;
            if (m==null) continue;
            boolean edits=m.advance(service.server.overworld(),service.progress(),e.project,service.fresh() && !changing,tick);
            if (edits) dirty=true;
            if (m.removing && m.owned.isEmpty()) {
                e.mount=null;
                dirty=true;
                flush();
            }
            break;
        }
        if (dirty && tick>=nextFlush) {
            flush();
            nextFlush=tick+200;
        }
    }
}
