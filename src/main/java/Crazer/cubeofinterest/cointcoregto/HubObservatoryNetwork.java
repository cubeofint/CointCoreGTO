package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubObservatory;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubObservatory.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubObservatoryNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":observatory"),()->"1",
            HubObservatoryNetwork::compatible,HubObservatoryNetwork::compatible);

    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    private static final class Wire {
        static void write(FriendlyByteBuf b,Aim a) {
            b.writeFloat(a.yaw()).writeFloat(a.pitch()).writeByte(a.zoom());
            b.writeEnum(a.mode());
        }
        static Aim read(FriendlyByteBuf b) {
            return new Aim(b.readFloat(),b.readFloat(),b.readUnsignedByte(),b.readEnum(Mode.class));
        }
    }

    record Point(Aim aim,boolean expose) {
        void encode(FriendlyByteBuf b) { Wire.write(b,aim); b.writeBoolean(expose); }
        static Point decode(FriendlyByteBuf b) {
            var a=Wire.read(b);
            if (b.readableBytes()!=1) throw new DecoderException("Bad scope packet");
            return new Point(a,b.readBoolean());
        }
    }

    public record View(int stage,Aim motor,List<Shot> shots,int elapsed) {
        void encode(FriendlyByteBuf b) {
            b.writeByte(stage);
            Wire.write(b,motor);
            b.writeByte(elapsed).writeByte(shots.size());
            for (var s:shots) {
                b.writeEnum(s.target()).writeUtf(s.observer(),32).writeLong(s.time()).writeFloat(s.phase());
                Wire.write(b,s.lens());
            }
        }
        static View decode(FriendlyByteBuf b) {
            int stage=b.readUnsignedByte();
            Aim motor=Wire.read(b);
            int elapsed=b.readUnsignedByte(),count=b.readUnsignedByte();
            if (stage>HubStationSystems.DAWN || elapsed>=EXPOSURE || count>TARGETS.size())
                throw new DecoderException("Bad observation feed");
            var list=new ArrayList<Shot>(count);
            for (int i=0;i<count;i++)
                list.add(new Shot(b.readEnum(Target.class),b.readUtf(32),b.readLong(),b.readFloat(),Wire.read(b)));
            if (b.isReadable()) throw new DecoderException("Trailing observation data");
            return new View(stage,motor,List.copyOf(list),elapsed);
        }
    }

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Point.class,Point::encode,Point::decode,HubObservatoryNetwork::observe,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,View.class,View::encode,View::decode,HubObservatoryNetwork::show,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    public static void aim(Connection connection,Aim a,boolean expose) {
        if (connection!=null && connection.isConnected() && CHANNEL.isRemotePresent(connection))
            CHANNEL.sendToServer(new Point(a,expose));
    }

    private static void show(View view,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubObservatory.receive(ctx.getNetworkManager(),view)));
        ctx.setPacketHandled(true);
    }

    private static void observe(Point point,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        ctx.enqueueWork(()->{
            if (player==null) return;
            var hub=HubReactor.get(player.server);
            if (hub!=null && hub.installation!=null && present(player)) hub.telescope.point(player,point);
        });
        ctx.setPacketHandled(true);
    }

    private static boolean present(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.hasDisconnected()
                && p.level()==p.server.overworld() && HubOrbitLift.station(p.level())
                && HubStationBoard.atDesk(HubStationBoardData.get(p.serverLevel()).pose(HubStationBoard.OBSERVATORY),
                        p.getX(),p.getY(),p.getZ());
    }

    private static final class Session {
        final Exposure progress=new Exposure();
        long last=-100;
        Point input;
    }

    /** Main thread only. Shared physical drive, independent eyepieces, first successful plate wins. */
    static final class Station {
        private final WeakHashMap<ServerPlayer,Session> sessions=new WeakHashMap<>();
        private UUID run;
        private Aim motor=HOME;
        private long changed=-100;
        private boolean moved;

        private void point(ServerPlayer p,Point point) {
            long tick=p.level().getGameTime();
            var s=sessions.computeIfAbsent(p,k->new Session());
            if (!point.expose) {
                s.progress.stop();
                if (s.input!=null && s.input.expose) s.input=new Point(s.input.aim,false);
            }
            if (tick-s.last<2) return;
            if (s.input==null || !s.input.aim.equals(point.aim) || point.expose && !s.input.expose) {
                motor=point.aim;
                moved=true;
                changed=tick;
            }
            s.last=tick;
            s.input=point;
        }

        void tick(HubReactor service) {
            var level=service.server.overworld();
            if (!HubOrbitLift.station(level)) return;
            long tick=level.getGameTime();
            if (tick%4!=0) return;
            var plan=service.progress();
            boolean season=plan!=null && plan.phased();
            boolean powered=season && service.readyToMount() && service.installation.boundTo(plan.run);
            int stage=powered?service.installation.storyStage():0;
            UUID id=season?plan.run:null;
            if (!java.util.Objects.equals(id,run)) {
                sessions.clear();
                run=id;
                moved=true;
            }
            if (!service.fresh()) { sessions.clear(); return; }
            if (tick-changed>180 && !HOME.equals(motor)) { motor=HOME; moved=true; }
            if (level.players().isEmpty()) { sessions.clear(); return; }
            var data=id==null?null:HubObservatoryData.get(level,id);
            boolean update=moved || tick%20==0;
            moved=false;
            var iterator=sessions.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry=iterator.next();
                var s=entry.getValue();
                var p=entry.getKey();
                if (p==null || tick-s.last>KEEP_ALIVE || !present(p)) { iterator.remove(); continue; }
                if (!s.input.expose || data==null) { s.progress.stop(); continue; }
                var lens=s.input.aim;
                Target found=null;
                for (var t:TARGETS) if (t.ready(lens,t.phase(tick,stage))) { found=t; break; }
                Target result=s.progress.sample(tick,found);
                if (result==null) continue;
                if (data.add(new Shot(result,p.getGameProfile().getName(),System.currentTimeMillis(),
                        result.phase(tick,stage),lens))) {
                    p.displayClientMessage(Component.literal("Гелиос  ·  Снимок передан в архив станции"),false);
                    update=true;
                }
            }
            if (!update && sessions.isEmpty()) return;
            List<Shot> shots=data==null?List.of():data.shots();
            var boards=HubStationBoardData.get(level);
            for (var p:level.players()) {
                var s=sessions.get(p);
                if (!update && s==null) continue;
                if (!boards.near(HubStationBoard.OBSERVATORY,p.position(),64) &&
                        !boards.near(HubStationBoard.HELIOS,p.position(),34)) continue;
                if (p.connection==null || !CHANNEL.isRemotePresent(p.connection.connection)) continue;
                CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new View(stage,motor,shots,
                        s==null?0:s.progress.elapsed(tick)));
            }
        }
    }
}
