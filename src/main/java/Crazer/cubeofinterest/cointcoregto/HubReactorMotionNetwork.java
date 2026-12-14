package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubReactorLibrary.Entry;
import Crazer.cubeofinterest.cointcoregto.HubReactorTemplate.Layout;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.*;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;

/** Small heartbeat, one asset transfer per nearby scene revision. Only a designer receives the full template. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorMotionNetwork {
    private static final SimpleChannel NET=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_motion_v3"),()->"3",
            HubReactorMotionNetwork::accepts,HubReactorMotionNetwork::accepts);
    private static boolean accepts(String v){return "3".equals(v)|| NetworkRegistry.ABSENT.version().equals(v);}
    public static boolean supported(Connection c){return c!=null && NET.isRemotePresent(c);}
    private static final int CHUNK=24000;
    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            NET.registerMessage(0,Request.class,Request::write,Request::read,HubReactorMotionNetwork::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
            NET.registerMessage(1,Asset.class,Asset::write,Asset::read,HubReactorMotionNetwork::display,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            NET.registerMessage(2,Nearby.class,Nearby::write,Nearby::read,HubReactorMotionNetwork::display,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }
    public record Request(UUID id,long revision,int length,int offset,byte[] chunk) {
        void write(FriendlyByteBuf b) {
            b.writeUUID(id);b.writeLong(revision).writeInt(length).writeInt(offset);b.writeByteArray(chunk);
        }
        static Request read(FriendlyByteBuf b) {
            return new Request(b.readUUID(),b.readLong(),b.readInt(),b.readInt(),b.readByteArray(CHUNK));
        }
    }
    public record Live(UUID id,long revision,BlockPos center,int turns,long epoch,int phase,boolean starting) {}
    public record Nearby(List<Live> sites) {
        void write(FriendlyByteBuf b) {
            b.writeByte(sites.size());
            for(var s:sites) {
                b.writeUUID(s.id);b.writeLong(s.revision);b.writeBlockPos(s.center);b.writeByte(s.turns);b.writeLong(s.epoch);b.writeByte(s.phase);
                b.writeBoolean(s.starting);
            }
        }
        static Nearby read(FriendlyByteBuf b) {
            int n=b.readUnsignedByte();
            check(n<=HubReactorArchitectNetwork.CAPACITY,"Слишком много сцен.");
            var list=new ArrayList<Live>();
            while(n-->0)list.add(new Live(b.readUUID(),b.readLong(),b.readBlockPos(),b.readUnsignedByte(),b.readLong(),b.readUnsignedByte(),b.readBoolean()));
            return new Nearby(List.copyOf(list));
        }
    }
    public record Asset(UUID id,long revision,boolean editing,boolean mounted,String message,Layout layout,int[] cells,int[] states,byte[] bytes) {
        static Asset error(UUID id,String message) {
            return new Asset(id,-1,true,false,message,null,null,null,null);
        }
        void write(FriendlyByteBuf b) {
            b.writeUUID(id);b.writeLong(revision).writeBoolean(editing).writeBoolean(mounted);b.writeUtf(message,200);
            if(layout==null)return;
            b.writeByte(layout.width()).writeByte(layout.height()).writeByte(layout.depth());
            b.writeVarIntArray(cells);b.writeVarIntArray(states);b.writeByteArray(bytes);
        }
        static Asset read(FriendlyByteBuf b) {
            var id=b.readUUID();long revision=b.readLong();boolean editing=b.readBoolean(),mounted=b.readBoolean();String msg=b.readUtf(200);
            if(revision<0)return error(id,msg);
            var layout=new Layout(b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte());
            int[] cells=b.readVarIntArray(HubReactorTemplate.MAX_BLOCKS),states=b.readVarIntArray(cells.length);
            check(cells.length==states.length,"Палитра не совпадает.");
            return new Asset(id,revision,editing,mounted,msg,layout,cells,states,b.readByteArray(BYTES));
        }
    }
    public static void load(UUID id){NET.sendToServer(new Request(id,0,0,0,new byte[0]));}
    public static void upload(UUID id,long revision,byte[] data){
        for(int i=0;i<data.length;i+=CHUNK)
            NET.sendToServer(new Request(id,revision,data.length,i,Arrays.copyOfRange(data,i,Math.min(data.length,i+CHUNK))));
    }
    private static void send(ServerPlayer p,Object packet) {
        NET.send(PacketDistributor.PLAYER.with(()->p),packet);
    }
    private static void handle(Request request,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();var p=ctx.getSender();
        if(p!=null)ctx.enqueueWork(()->{
            if(p.connection.connection!=ctx.getNetworkManager() || p.server.getPlayerList().getPlayer(p.getUUID())!=p)return;
            var service=HubReactor.get(p.server);
            if(service!=null && service.architect!=null && HubReactorCommands.admin(p.createCommandSourceStack()))
                service.architect.motion(p,request);
            else if(request.offset==0)send(p,Asset.error(request.id,"Нужен OP 3 в основном мире хаба."));
        });
        ctx.setPacketHandled(true);
    }
    private static void display(Object packet,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();var c=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ClientHubReactorMotion.receive(c,packet)));
        ctx.setPacketHandled(true);
    }

    static final class Upload {
        final UUID id;
        final long revision;
        final byte[] buffer;
        int offset;
        Upload(Request r) {
            check(r.length>0 && r.length<=BYTES,"Проверь размер сцены.");
            id=r.id;revision=r.revision;buffer=new byte[r.length];
        }
        boolean append(Request r) {
            check(id.equals(r.id) && revision==r.revision && offset==r.offset && r.length==buffer.length
                    && r.chunk.length==Math.min(CHUNK,buffer.length-offset) && r.chunk.length>0,"Нарушен порядок загрузки.");
            System.arraycopy(r.chunk,0,buffer,offset,r.chunk.length);offset+=r.chunk.length;
            return offset==buffer.length;
        }
    }
    static final class Server {
        private static final class State {
            Upload upload;
            long deadline,nextRequest;
            boolean watching;
            final Map<UUID,Long> sent=new HashMap<>();
        }
        private final Map<ServerPlayer,State> players=new HashMap<>();
        void receive(HubReactor service,HubReactorLibrary library,ServerPlayer p,Request r) {
            State s=players.computeIfAbsent(p,k->new State());
            long now=service.clock();
            try {
                if(r.offset==0){
                    s.upload=null;
                    check(now>=s.nextRequest,"Подожди секунду.");s.nextRequest=now+5;
                }else if(s.upload==null)return;
                Entry e=library.find(r.id);
                check(e!=null && !library.unavailable() && (e.mount==null || !e.mount.removing),"Чертёж недоступен.");
                if(r.length!=0) {
                    check(e.revision==r.revision,"Сцена изменена. Открой её заново.");
                    if(r.offset==0){s.upload=new Upload(r);s.deadline=now+400;}
                    check(now<=s.deadline,"Истекло время загрузки.");
                    if(!s.upload.append(r))return;
                    library.updateMotion(e,r.revision,s.upload.buffer);
                    s.upload=null;
                }
                send(p,asset(e,true,r.length==0?"":"Анимация сохранена."));
            }catch(IllegalArgumentException ex){
                s.upload=null;
                send(p,Asset.error(r.id,ex.getMessage()));
            }
        }

        static Asset asset(Entry e,boolean edit,String msg) {
            var template=e.template;
            int[] cells=edit?new int[template.size()]:e.motion.cells().stream().toArray();
            int[] states=new int[cells.length];
            for(int i=0;i<cells.length;i++) {
                if(edit)cells[i]=template.cell(i);
                states[i]=Block.getId(template.state(0,edit?i:template.indexOf(cells[i])));
            }
            return new Asset(e.id,e.revision,edit,e.mount!=null,msg,template.layout(),cells,states,e.scene);
        }
        void tick(HubReactor service,HubReactorLibrary library) {
            if(service.clock()%20!=0)return;
            var level=service.server.overworld();
            players.entrySet().removeIf(e->e.getKey().hasDisconnected() || !level.players().contains(e.getKey()));
            var sites=library.animatedSites(service.progress(),level.getGameTime());
            for(var p:level.players()){
                if(!supported(p.connection.connection))continue;
                State state=players.computeIfAbsent(p,k->new State());
                boolean watching=state.watching;
                state.watching=true;
                if(state.upload!=null && state.deadline<service.clock())state.upload=null;
                if(sites.isEmpty() && state.sent.isEmpty())continue;
                Set<UUID> near=new HashSet<>();
                List<Live> live=new ArrayList<>();
                boolean sent=false;
                for(var e:sites) {
                    var m=e.mount;
                    if(m.center.distSqr(p.blockPosition())>160*160)continue;
                    near.add(e.id);
                    if(!Objects.equals(state.sent.get(e.id),e.revision)) {
                        if(sent)continue;
                        send(p,asset(e,false,""));
                        state.sent.put(e.id,e.revision);sent=true;
                    }
                    live.add(new Live(e.id,e.revision,m.center,m.turns,e.started,e.phase,watching && e.started==level.getGameTime()));
                }
                boolean removed=state.sent.keySet().retainAll(near);
                if(removed || !live.isEmpty())send(p,new Nearby(live));
            }
        }
    }
}
