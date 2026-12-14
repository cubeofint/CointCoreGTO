package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import java.util.ArrayList;
import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;

/** One bounded binary representation for disk and wire. No file names, raw JSON or expressions. */
public final class HubReactorMotionCodec {
    private static void vec(FriendlyByteBuf b,Vec v) { b.writeFloat(v.x()).writeFloat(v.y()).writeFloat(v.z()); }
    private static Vec vec(FriendlyByteBuf b) { return new Vec(b.readFloat(),b.readFloat(),b.readFloat()); }
    public static byte[] encode(HubReactorMotion m) {
        var b=new FriendlyByteBuf(Unpooled.buffer(512,BYTES));
        try {
            boolean events=m.clips().stream().anyMatch(c->!c.events().isEmpty());
            b.writeByte(events?3:m.cues().isEmpty()?1:2).writeByte(m.start()).writeByte(m.active());b.writeVarInt(m.parts().size());
            for(var p:m.parts()) {
                b.writeUtf(p.name(),48);b.writeShort(p.parent());vec(b,p.pivot());vec(b,p.base());
                b.writeVarInt(p.cells().size());
                for(int v:p.cells())b.writeVarInt(v);
            }
            b.writeByte(m.skins().size());
            for(var skin:m.skins())b.writeByteArray(skin.png());
            b.writeVarInt(m.cubes().size());
            for(var c:m.cubes()) {
                b.writeByte(c.part());vec(b,c.from());vec(b,c.to());vec(b,c.pivot());vec(b,c.rotation());b.writeInt(c.color());
                for(var f:c.faces())b.writeByte(f.skin()).writeFloat(f.u()).writeFloat(f.v()).writeFloat(f.u2()).writeFloat(f.v2()).writeByte(f.turn());
            }
            b.writeByte(m.clips().size());
            for(var clip:m.clips()) {
                b.writeUtf(clip.name(),48);b.writeVarInt(clip.length());b.writeBoolean(clip.loop());b.writeVarInt(clip.keys().size());
                for(var k:clip.keys()) {
                    b.writeByte(k.part());b.writeEnum(k.track());b.writeVarInt(k.ms());vec(b,k.value());b.writeEnum(k.ease());
                }
                if(events){
                    b.writeVarInt(clip.events().size());
                    for(var e:clip.events()){
                        b.writeVarInt(e.ms());b.writeByte(e.part());vec(b,e.offset());b.writeEnum(e.style());
                        b.writeUtf(e.sound(),128);b.writeInt(e.rgb());b.writeVarInt(e.duration());
                        b.writeFloat(e.radius());b.writeByte(e.amount());b.writeFloat(e.pitch());
                    }
                }
            }
            if(events || !m.cues().isEmpty()) {
                b.writeByte(m.cues().size());
                for(var c:m.cues())b.writeByte(c.percent()).writeByte(c.clip()).writeShort(c.blendMs());
            }
            byte[] data=new byte[b.readableBytes()];b.readBytes(data);return data;
        } catch (IndexOutOfBoundsException e) {
            throw new IllegalArgumentException("Сцена больше 768 КиБ. Уменьши текстуры.");
        } finally { b.release(); }
    }
    private static int count(FriendlyByteBuf b,int max) {
        int n=b.readVarInt();
        check(n>=0 && n<=max,"Слишком много объектов сцены.");
        return n;
    }
    public static HubReactorMotion decode(byte[] bytes) {
        check(bytes.length>0 && bytes.length<=BYTES,"Проверь размер сцены.");
        var b=new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        try {
            int version=b.readUnsignedByte();
            check(version>=1 && version<=3,"Неизвестный формат сцены.");
            int start=b.readUnsignedByte(),active=b.readUnsignedByte();
            var parts=new ArrayList<Part>();var cubes=new ArrayList<Cube>();
            var skins=new ArrayList<Skin>();var clips=new ArrayList<Clip>();
            for(int i=count(b,PARTS);i>0;i--) {
                String name=b.readUtf(48);int parent=b.readShort();Vec pivot=vec(b),base=vec(b);
                var cells=new ArrayList<Integer>();
                for(int j=count(b,BLOCKS);j>0;j--)cells.add(b.readVarInt());
                parts.add(new Part(name,parent,pivot,base,cells));
            }
            for(int i=count(b,IMAGES);i>0;i--)skins.add(new Skin(b.readByteArray(BYTES)));
            for(int i=count(b,CUBES);i>0;i--) {
                int p=b.readUnsignedByte();Vec from=vec(b),to=vec(b),pivot=vec(b),rotation=vec(b);int color=b.readInt();
                var faces=new ArrayList<Face>();
                for(int j=0;j<6;j++)faces.add(new Face(b.readByte(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readUnsignedByte()));
                cubes.add(new Cube(p,from,to,pivot,rotation,color,faces));
            }
            int left=KEYS;
            for(int i=count(b,CLIPS);i>0;i--) {
                String name=b.readUtf(48);int length=b.readVarInt();boolean loop=b.readBoolean();
                var keys=new ArrayList<Key>();
                for(int j=count(b,left);j>0;j--)keys.add(new Key(b.readUnsignedByte(),b.readEnum(Track.class),b.readVarInt(),vec(b),b.readEnum(Ease.class)));
                left-=keys.size();
                var events=new ArrayList<HubReactorEvents.Mark>();
                if(version>=3)for(int j=count(b,HubReactorEvents.LIMIT);j>0;j--){
                    events.add(new HubReactorEvents.Mark(b.readVarInt(),b.readUnsignedByte(),vec(b),b.readEnum(HubReactorEvents.Style.class),
                            b.readUtf(128),b.readInt(),b.readVarInt(),b.readFloat(),b.readUnsignedByte(),b.readFloat()));
                }
                clips.add(new Clip(name,length,loop,keys,events));
            }
            var cues=new ArrayList<HubReactorSequence.Cue>();
            if(version>=2) {
                int n=b.readUnsignedByte();
                check((version>=3 || n>0) && n<=HubReactorSequence.LIMIT,"Неверное число шагов.");
                for(int i=0;i<n;i++)cues.add(new HubReactorSequence.Cue(b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedShort()));
            }
            check(!b.isReadable(),"Лишние данные сцены.");
            return new HubReactorMotion(parts,cubes,skins,clips,active,start,cues);
        } catch(IllegalArgumentException ex) {throw ex;}
        catch(RuntimeException ex) {throw new IllegalArgumentException("Не удалось прочитать сцену.",ex);}
        finally { b.release(); }
    }
}
