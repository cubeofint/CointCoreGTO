package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.*;
import java.util.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;

/** Reads local Blockbench projects into a strict subset. Never follows texture paths or evaluates expressions. */
public final class HubReactorBlockbench {
    public static final int FILE_LIMIT=8*1024*1024;
    private static final String[] FACES={"north","east","south","west","up","down"};
    private static final int[] COLORS={0xa9d2ec,0xffbc68,0x8094ac,0x6280a8,0x6ad2cd,0x8e88ce,0xbd6476,0xc0e2e8};
    public record Result(HubReactorMotion scene,int first,int clips,boolean unpainted) {}
    private final Map<String,JsonObject> groups=new HashMap<>(),elements=new LinkedHashMap<>();
    private final Map<String,Integer> ids=new HashMap<>();
    private final Set<String> seen=new HashSet<>(),animated=new HashSet<>();
    private final List<Part> parts=new ArrayList<>();
    private final List<Cube> cubes=new ArrayList<>();
    private final List<Skin> skins=new ArrayList<>();
    private final List<Clip> clips=new ArrayList<>();
    private final List<Float> widths=new ArrayList<>(),heights=new ArrayList<>();
    private Vec offset;
    private int first,skinBase;
    private boolean legacy,unpainted;
    private HubReactorBlockbench() {}

    public static Result read(String json,String name,Vec anchor,HubReactorMotion previous) {
        try {
            check(json.length()<=FILE_LIMIT,"Файл больше 8 МиБ.");
            int depth=0;boolean quoted=false;
            for(int i=0;i<json.length();i++) {
                char c=json.charAt(i);
                if(quoted && c=='\\')i++;
                else if(c=='"') quoted=!quoted;
                else if(!quoted && (c=='[' || c=='{')) check(++depth<=96,"Слишком глубокая вложенность JSON.");
                else if(!quoted && (c==']' || c=='}'))depth--;
            }
            return new HubReactorBlockbench().parse(JsonParser.parseString(json).getAsJsonObject(),name,anchor,previous);
        } catch(IllegalArgumentException ex) { throw ex; }
        catch(RuntimeException ex) { throw new IllegalArgumentException("Проверь структуру файла .bbmodel.",ex); }
    }

    private Result parse(JsonObject root,String name,Vec anchor,HubReactorMotion previous) {
        var meta=root.getAsJsonObject("meta");
        String version=str(meta,"format_version","");
        legacy=version.startsWith("4.");
        check(legacy||version.startsWith("5."),"Поддерживаются обычные .bbmodel версий 4 и 5.");
        boolean block=str(meta,"model_format","").equals("java_block");
        offset=block?anchor.add(new Vec(-.5f,0,-.5f)):anchor;
        parts.addAll(previous.parts());skins.addAll(previous.skins());cubes.addAll(previous.cubes());
        first=parts.size();skinBase=skins.size();
        String title=label(name,"Модель");
        parts.add(new Part(title,-1,anchor,ZERO,List.of()));
        var res=root.getAsJsonObject("resolution");
        for(var t:array(root,"textures")) {
            check(skins.size()<IMAGES,"В сцене уже восемь текстур.");
            var tex=t.getAsJsonObject();
            String data=str(tex,"source","");
            String prefix="data:image/png;base64,";
            check(data.startsWith(prefix),"Встрой PNG в .bbmodel перед импортом. Внешние пути не открываются.");
            check(data.length()<BYTES*2,"Слишком большая текстура.");
            byte[] png;
            try {png=Base64.getDecoder().decode(data.substring(prefix.length()));}
            catch(IllegalArgumentException e){throw new IllegalArgumentException("Повреждён PNG в модели.");}
            skins.add(new Skin(png));
            float w=number(tex,"uv_width",number(res,"width",16)),h=number(tex,"uv_height",number(res,"height",16));
            check(w>0 && h>0,"Неверный размер UV.");
            widths.add(w);heights.add(h);
        }
        for(var g:array(root,"groups"))put(groups,g);
        for(var e:array(root,"elements"))put(elements,e);
        for(var a:array(root,"animations")){
            var animators=a.getAsJsonObject().getAsJsonObject("animators");
            if(animators!=null)animated.addAll(animators.keySet());
        }
        int before=cubes.size();
        for(var node:array(root,"outliner"))visit(node,first,1);
        for(var e:elements.entrySet())if(!seen.contains(e.getKey()))visit(new JsonPrimitive(e.getKey()),first,1);
        check(cubes.size()>before,"Нет доступных кубов. Включи экспорт геометрии.");
        for(var a:array(root,"animations"))animation(a.getAsJsonObject());
        int count=clips.size(),selected=previous.active();
        if(count==0)clips.addAll(previous.clips());
        else if(!previous.empty()){
            selected=previous.clips().size();
            clips.addAll(0,previous.clips());
        }
        var scene=new HubReactorMotion(parts,cubes,skins,clips,selected,previous.start(),previous.cues());
        HubReactorMotionCodec.encode(scene);
        return new Result(scene,first,count,unpainted);
    }
    private static void put(Map<String,JsonObject> map,JsonElement value) {
        JsonObject obj=value.getAsJsonObject();String id=str(obj,"uuid","");
        check(!id.isEmpty() && map.put(id,obj)==null,"Отсутствует или повторяется UUID в .bbmodel.");
    }
    private void visit(JsonElement node,int parent,int depth) {
        check(depth<=16,"Модель глубже 16 уровней.");
        boolean group=node.isJsonObject();
        String id=group?str(node.getAsJsonObject(),"uuid",""):node.getAsString();
        check(!id.isEmpty() && seen.add(id),"Повтор в дереве деталей.");
        JsonObject data=group?groups.getOrDefault(id,node.getAsJsonObject()):elements.get(id);
        check(data!=null,"Объект из outliner не найден.");
        if(data.has("export") && !data.get("export").getAsBoolean()){
            if(group)for(var child:array(node.getAsJsonObject(),"children"))skip(child);
            return;
        }
        Vec pivot=point(data,"origin"),rotation=vector(data,"rotation",ZERO);
        if(group || animated.contains(id)){
            check(parts.size()<PARTS,"Больше 128 деталей.");
            int p=parts.size();
            parts.add(new Part(label(str(data,"name",""),"Деталь "+p),parent,pivot,rotation,List.of()));
            ids.put(id,p);
            if(group) {
                for(var child:array(node.getAsJsonObject(),"children"))visit(child,p,depth+1);
                return;
            }
            parent=p;rotation=ZERO;
        }
        check(str(data,"type","cube").equals("cube"),"Поддерживаются кубы. Отключи экспорт mesh, локаторов и других объектов.");
        check(cubes.size()<CUBES && data.has("from") && data.has("to"),"Проверь кубы (до 1024).");
        float inflate=number(data,"inflate",0)/16;
        Vec from=point(data,"from").add(ONE.mul(-inflate)),to=point(data,"to").add(ONE.mul(inflate));
        var sides=data.getAsJsonObject("faces");
        var faces=new ArrayList<Face>();
        for(String side:FACES){
            JsonObject f=sides==null?null:sides.getAsJsonObject(side);
            if(sides!=null && (f==null || f.has("texture") && f.get("texture").isJsonNull())){
                faces.add(new Face(-2,0,0,0,0,0));continue;
            }
            if(widths.isEmpty()){unpainted=true;faces.add(new Face(-1,0,0,1,1,0));continue;}
            int tex=f!=null && f.has("texture")?f.get("texture").getAsInt():0;
            check(tex>=0 && tex<widths.size(),"Некорректная ссылка на текстуру.");
            check(f!=null && f.has("uv"),"Нужна UV-развёртка граней.");
            var uv=f.getAsJsonArray("uv");float w=widths.get(tex),h=heights.get(tex);
            int rot=(int)number(f,"rotation",0);
            check(rot%90==0,"Поддерживается поворот UV, кратный 90°.");
            faces.add(new Face(tex+skinBase,num(uv.get(0))/w,num(uv.get(1))/h,num(uv.get(2))/w,num(uv.get(3))/h,Math.floorMod(rot/90,4)));
        }
        cubes.add(new Cube(parent,from,to,pivot,rotation,COLORS[Math.floorMod((int)number(data,"color",0),COLORS.length)],faces));
    }
    private void skip(JsonElement node) {
        if(node.isJsonObject())for(var c:array(node.getAsJsonObject(),"children"))skip(c);
        else seen.add(node.getAsString());
    }
    private void animation(JsonObject a) {
        check(clips.size()<CLIPS,"В проекте больше 16 анимаций.");
        int length=Math.round(1000*number(a,"length",0));
        check(length>=0,"Отрицательная длина анимации.");
        var keys=new ArrayList<Key>();
        var animators=a.getAsJsonObject("animators");
        if(animators==null)return;
        for(var entry:animators.entrySet()) {
            var obj=entry.getValue().getAsJsonObject();
            var frames=array(obj,"keyframes");
            if(frames.size()==0)continue;
            Integer part=ids.get(entry.getKey());
            check(part!=null,"Анимация ссылается на отсутствующую кость или спецэффект.");
            check(!obj.has("rotation_global")||!obj.get("rotation_global").getAsBoolean(),"Нужен локальный поворот кости.");
            for(var k:frames) {
                var key=k.getAsJsonObject();
                Track track=switch(str(key,"channel","")) {
                    case "position"->Track.POSITION;
                    case "rotation"->Track.ROTATION;
                    case "scale"->Track.SCALE;
                    default->throw new IllegalArgumentException("Поддерживаются каналы position, rotation и scale.");
                };
                Ease ease=switch(str(key,"interpolation","linear")) {
                    case "linear"->Ease.LINEAR;
                    case "step"->Ease.STEP;
                    default->throw new IllegalArgumentException("Перед импортом переведи кривые Bezier и Catmull-Rom в линейные ключи.");
                };
                var points=array(key,"data_points");
                check(points.size()==1,"Нужна одна точка данных на ключ.");
                var dp=points.get(0).getAsJsonObject();
                float x=number(dp,"x",track.rest.x()),y=number(dp,"y",track==Track.SCALE?x:0),z=number(dp,"z",track==Track.SCALE?x:0);
                if(legacy && track!=Track.SCALE && x!=0)x=-x;
                if(legacy && track==Track.ROTATION && y!=0)y=-y;
                Vec value=new Vec(x,y,z);
                int ms=Math.round(number(key,"time",0)*1000);
                length=Math.max(ms,length);
                check(keys.size()<KEYS,"Больше 4096 ключей.");
                keys.add(new Key(part,track,ms,track==Track.POSITION?value.mul(1/16f):value,ease));
            }
        }
        if(!keys.isEmpty())clips.add(new Clip(label(str(a,"name",""),"Сцена "+(clips.size()+1)),length==0?5000:length,
                str(a,"loop","once").equals("loop"),keys));
    }
    private Vec point(JsonObject obj,String field) {return vector(obj,field,ZERO).mul(1/16f).add(offset);}
    private static Vec vector(JsonObject o,String key,Vec fallback) {
        if(!o.has(key))return fallback;
        var a=o.getAsJsonArray(key);return new Vec(num(a.get(0)),num(a.get(1)),num(a.get(2)));
    }
    private static float num(JsonElement el){
        try {
            float v=el.getAsFloat();
            if(Float.isFinite(v))return v;
        }catch(RuntimeException ignored){}
        throw new IllegalArgumentException("Поддерживаются числовые ключи без выражений Molang.");
    }
    private static float number(JsonObject o,String key,float def){return o!=null && o.has(key)?num(o.get(key)):def;}
    private static String str(JsonObject o,String key,String def){return o!=null && o.has(key)?o.get(key).getAsString():def;}
    private static String label(String s,String def){return s.isBlank()?def:s.substring(0,Math.min(48,s.length()));}
    private static JsonArray array(JsonObject o,String key){return o.has(key)?o.getAsJsonArray(key):new JsonArray();}
}
