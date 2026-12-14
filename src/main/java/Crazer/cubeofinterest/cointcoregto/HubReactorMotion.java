package Crazer.cubeofinterest.cointcoregto;

import java.util.*;

/** Block-local, data-only animation. Parents precede children, pivots share the source frame. */
public record HubReactorMotion(List<Part> parts,List<Cube> cubes,List<Skin> skins,List<Clip> clips,int active,int start,
                               List<HubReactorSequence.Cue> cues) {
    public static final int PARTS=128,CUBES=1024,BLOCKS=512,CLIPS=16,KEYS=4096,IMAGES=8,BYTES=786432;
    public static final Vec ZERO=new Vec(0,0,0),ONE=new Vec(1,1,1);
    public static final HubReactorMotion EMPTY=new HubReactorMotion(List.of(),List.of(),List.of(),
            List.of(new Clip("Запуск",5000,true,List.of())),0,100);
    static void check(boolean ok,String message) { if (!ok) throw new IllegalArgumentException(message); }
    private static void title(String name) {
        check(!name.isBlank() && name.length()<=48 && name.chars().noneMatch(c->Character.isISOControl(c)||c=='§'),"Проверь название детали или анимации.");
    }

    public record Vec(float x,float y,float z) {
        public Vec { check(Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)))<=36000,"Некорректное число в модели."); }
        public float at(int axis) { return axis==0?x:axis==1?y:z; }
        public Vec set(int axis,float v) { return new Vec(axis==0?v:x,axis==1?v:y,axis==2?v:z); }
        public Vec add(Vec v) { return new Vec(x+v.x,y+v.y,z+v.z); }
        public Vec mul(float f) { return new Vec(x*f,y*f,z*f); }
        public Vec mix(Vec v,float f) { return new Vec(x+(v.x-x)*f,y+(v.y-y)*f,z+(v.z-z)*f); }
        public boolean within(float lo,float hi) { return x>=lo && y>=lo && z>=lo && x<=hi && y<=hi && z<=hi; }
    }
    public record Part(String name,int parent,Vec pivot,Vec base,List<Integer> cells) {
        public Part {
            title(name);
            check(pivot.within(-128,128) && base.within(-3600,3600),"Центр или угол детали вне диапазона.");
            cells=List.copyOf(cells);
        }
    }
    /** Texture indices -1 and -2 mean unpainted and omitted respectively. */
    public record Face(int skin,float u,float v,float u2,float v2,int turn) {
        public Face {
            check(skin>=-2 && skin<IMAGES && turn>=0 && turn<4 &&
                    Math.max(Math.max(Math.abs(u),Math.abs(v)),Math.max(Math.abs(u2),Math.abs(v2)))<=1024,"Неверная UV-развёртка.");
        }
    }
    public record Cube(int part,Vec from,Vec to,Vec pivot,Vec rotation,int color,List<Face> faces) {
        public Cube {
            faces=List.copyOf(faces);
            check(faces.size()==6 && from.within(-128,128) && to.within(-128,128)
                    && pivot.within(-128,128) && rotation.within(-3600,3600),"Некорректная геометрия куба.");
        }
    }
    public static final class Skin {
        private final byte[] png;
        final int pixels;
        public Skin(byte[] data) {
            check(data.length>=33 && data.length<=BYTES,"Проверь размер PNG.");
            var header=java.nio.ByteBuffer.wrap(data);
            check(header.getLong()==0x89504e470d0a1a0aL && header.getInt()==13 && header.getInt()==0x49484452,"Нужна текстура PNG.");
            int w=header.getInt(),h=header.getInt();
            check(w>0 && h>0 && w<=1024 && h<=1024,"Максимальная текстура — 1024 × 1024.");
            pixels=w*h;
            png=data.clone();
        }
        public byte[] png() { return png.clone(); }
    }
    public enum Track {
        POSITION("Сдвиг",ZERO,-128,128),ROTATION("Поворот",ZERO,-18000,18000),SCALE("Размер",ONE,0,16);
        public final String title;
        public final Vec rest;
        public final float min,max;
        Track(String title,Vec rest,float min,float max) { this.title=title;this.rest=rest;this.min=min;this.max=max; }
    }
    public enum Ease {
        LINEAR("Линейно"),SMOOTH("Плавно"),STEP("Ступень");
        public final String title;
        Ease(String title) { this.title=title; }
    }
    public record Key(int part,Track track,int ms,Vec value,Ease ease) {
        public Key {
            check(part>=0 && part<PARTS && ms>=0 && ms<=300000 && value.within(track.min,track.max),"Ключевой кадр вне допустимых границ.");
        }
    }
    public record Clip(String name,int length,boolean loop,List<Key> keys,List<HubReactorEvents.Mark> events) {
        public Clip(String name,int length,boolean loop,List<Key> keys){this(name,length,loop,keys,List.of());}
        public Clip {
            title(name);
            events=HubReactorEvents.ordered(events,length,loop);
            check(length>=1 && length<=300000 && keys.size()<=KEYS,"Анимация должна быть до 5 минут и 4096 ключей.");
            ArrayList<Key> sorted=new ArrayList<>(keys);
            sorted.sort(Comparator.comparingInt(Key::part).thenComparing(Key::track).thenComparingInt(Key::ms));
            Key last=null;
            for (var k:sorted) {
                check(k.ms<=length,"Ключ за концом анимации.");
                check(last==null || k.part!=last.part || k.track!=last.track || k.ms!=last.ms,"Два ключа в одной точке.");
                last=k;
            }
            keys=List.copyOf(sorted);
        }
        public int at(long elapsed) { return (int)(loop?Math.max(0,elapsed)%length:Math.min(length,Math.max(0,elapsed))); }
        public int index(int part,Track track,int ms) {
            int lo=0,hi=keys.size();
            while(lo<hi) {
                int i=(lo+hi)>>>1;
                Key k=keys.get(i);
                if(k.part<part || k.part==part && (k.track.ordinal()<track.ordinal() || k.track==track && k.ms<ms)) lo=i+1;
                else hi=i;
            }
            return lo;
        }
        private Key get(int i,int part,Track track) {
            if(i<0 || i>=keys.size()) return null;
            var k=keys.get(i);
            return k.part==part && k.track==track?k:null;
        }
        public Key exact(int part,Track track,int ms) {
            Key k=get(index(part,track,ms),part,track);
            return k!=null && k.ms==ms?k:null;
        }
        public Vec sample(int part,Track track,int ms) {
            int i=index(part,track,ms);
            var b=get(i,part,track);
            var a=get(i-1,part,track);
            if(b==null)return a==null?track.rest:a.value;
            if(a==null || b.ms==ms)return b.value;
            float f=(float)(ms-a.ms)/(b.ms-a.ms);
            return a.value.mix(b.value,switch(a.ease){case STEP->0;case SMOOTH->f*f*(3-2*f);case LINEAR->f;});
        }
        public Clip key(int p,Track track,int ms,Vec value,Ease ease) {
            var next=new ArrayList<>(keys);
            next.removeIf(k->k.part==p && k.track==track && k.ms==ms);
            if(value!=null) next.add(new Key(p,track,ms,value,ease));
            return new Clip(name,length,loop,next,events);
        }
        public Clip event(HubReactorEvents.Mark old,HubReactorEvents.Mark replacement) {
            var next=new ArrayList<>(events);
            if(old!=null)check(next.remove(old),"Событие уже удалено.");
            if(replacement!=null)next.add(replacement);
            return new Clip(name,length,loop,keys,next);
        }
    }
    public HubReactorMotion(List<Part> parts,List<Cube> cubes,List<Skin> skins,List<Clip> clips,int active,int start) {
        this(parts,cubes,skins,clips,active,start,List.of());
    }
    public HubReactorMotion {
        parts=List.copyOf(parts);cubes=List.copyOf(cubes);skins=List.copyOf(skins);clips=List.copyOf(clips);
        check(parts.size()<=PARTS && cubes.size()<=CUBES,"Максимум 128 деталей и 1024 куба модели.");
        check(skins.size()<=IMAGES && skins.stream().mapToInt(s->s.pixels).sum()<=2097152,"Максимум 8 текстур и 2 Мп в сумме.");
        check(start>=0 && start<=100 && active>=0 && active<clips.size() && clips.size()<=CLIPS,"Проверь порог и анимацию (до 16 сцен).");
        cues=List.copyOf(cues);
        HubReactorSequence.validate(cues,clips.size());
        Set<Integer> cells=new HashSet<>();
        for(int i=0;i<parts.size();i++) {
            var p=parts.get(i);
            check(p.parent>=-1 && p.parent<i,"Неверная иерархия.");
            int depth=0;
            for(int j=p.parent;j>=0;j=parts.get(j).parent) check(++depth<=16,"Больше 16 уровней вложенности.");
            for(int v:p.cells)check(v>=0 && v<HubReactorTemplate.MAX_VOLUME && cells.add(v),"Повторное выделение одного блока.");
        }
        check(cells.size()<=BLOCKS,"Не более 512 движущихся блоков чертежа.");
        for(var c:cubes) {
            check(c.part>=0 && c.part<parts.size(),"У куба нет детали.");
            for(var face:c.faces)check(face.skin<skins.size(),"Текстура не найдена.");
        }
        int total=0;
        for(var clip:clips) {
            total+=clip.keys.size();
            for(var key:clip.keys)check(key.part<parts.size(),"Деталь ключа не найдена.");
            for(var e:clip.events)check(e.part()<parts.size(),"Деталь события не найдена.");
        }
        check(total<=KEYS,"Максимум 4096 ключей во всех сценах.");
    }
    public Clip clip() { return clips.get(active); }
    public boolean empty() { return parts.isEmpty(); }
    public BitSet cells() {
        var mask=new BitSet();
        for(var p:parts)for(int cell:p.cells)mask.set(cell);
        return mask;
    }
    public HubReactorMotion update(Clip clip) {
        var list=new ArrayList<>(clips);list.set(active,clip);
        return new HubReactorMotion(parts,cubes,skins,list,active,start,cues);
    }
    public HubReactorMotion change(int i,Part part) {
        var list=new ArrayList<>(parts);
        if (i==list.size())list.add(part);else list.set(i,part);
        return new HubReactorMotion(list,cubes,skins,clips,active,start,cues);
    }
    public HubReactorMotion choose(int selected,int threshold) {
        return new HubReactorMotion(parts,cubes,skins,clips,selected,threshold,cues);
    }
    public HubReactorMotion schedule(List<HubReactorSequence.Cue> next) {
        return new HubReactorMotion(parts,cubes,skins,clips,active,start,next);
    }

    /** Remove a whole branch, remapping the remaining parent, cube, texture and key references. */
    public HubReactorMotion without(int root) {
        check(root>=0 && root<parts.size(),"Деталь не выбрана.");
        var kept=new ArrayList<Part>();
        int[] remap=new int[parts.size()];
        Arrays.fill(remap,-1);
        for(int i=0;i<parts.size();i++){
            var part=parts.get(i);
            if(i==root || part.parent>=0 && remap[part.parent]<0)continue;
            remap[i]=kept.size();
            kept.add(new Part(part.name,part.parent<0?-1:remap[part.parent],part.pivot,part.base,part.cells));
        }
        if(kept.isEmpty())return EMPTY;
        var boxes=new ArrayList<Cube>();
        var textures=new ArrayList<Skin>();
        for(var c:cubes)if(remap[c.part]>=0){
            var sides=new ArrayList<Face>();
            for(var f:c.faces) {
                if(f.skin<0){sides.add(f);continue;}
                var skin=skins.get(f.skin);
                if(!textures.contains(skin))textures.add(skin);
                sides.add(new Face(textures.indexOf(skin),f.u,f.v,f.u2,f.v2,f.turn));
            }
            boxes.add(new Cube(remap[c.part],c.from,c.to,c.pivot,c.rotation,c.color,sides));
        }
        var animations=clips.stream().map(clip->new Clip(clip.name,clip.length,clip.loop,
                clip.keys.stream().filter(k->remap[k.part]>=0).map(k->new Key(remap[k.part],k.track,k.ms,k.value,k.ease)).toList(),
                clip.events.stream().filter(e->remap[e.part()]>=0).map(e->e.move(e.ms(),remap[e.part()])).toList())).toList();
        return new HubReactorMotion(kept,boxes,textures,animations,active,start,cues);
    }
}
