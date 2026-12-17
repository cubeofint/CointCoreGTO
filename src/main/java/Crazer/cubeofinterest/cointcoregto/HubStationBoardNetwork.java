package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubBoards;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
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

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static Crazer.cubeofinterest.cointcoregto.HubStationBoard.Pose;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubStationBoardNetwork {
    private static final String PERMISSION="cointcoregto.station.admin";
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":station_boards"),()->"1",
            HubStationBoardNetwork::compatible,HubStationBoardNetwork::compatible);

    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    private static final class Wire {
        static void write(FriendlyByteBuf b,Pose p) {
            b.writeShort(p.x()).writeShort(p.y()).writeShort(p.z()).writeShort(p.scale()).writeShort(p.yaw());
        }
        static Pose read(FriendlyByteBuf b) {
            return new Pose(b.readShort(),b.readShort(),b.readShort(),b.readShort(),b.readShort());
        }
        static void end(FriendlyByteBuf b) {
            if (b.isReadable()) throw new DecoderException("Unexpected board data");
        }
    }

    public enum Result { SYNC, OPEN, DENIED, SAVED, CONFLICT }
    enum Action { FETCH, EDIT, SAVE }

    record Request(int token,Action action,HubStationBoard id,Pose before,Pose after) {
        void encode(FriendlyByteBuf b) {
            b.writeInt(token);
            b.writeEnum(action);
            if (action==Action.SAVE) {
                b.writeEnum(id);
                Wire.write(b,before);
                Wire.write(b,after);
            }
        }
        static Request decode(FriendlyByteBuf b) {
            int token=b.readInt();
            var action=b.readEnum(Action.class);
            var msg=action==Action.SAVE ? new Request(token,action,b.readEnum(HubStationBoard.class),Wire.read(b),Wire.read(b))
                    : new Request(token,action,null,null,null);
            Wire.end(b);
            return msg;
        }
    }

    public record Layout(int token,Result result,Map<HubStationBoard,Pose> offsets) {
        void encode(FriendlyByteBuf b) {
            b.writeInt(token);
            b.writeEnum(result);
            b.writeByte(offsets.size());
            offsets.forEach((id,pose)->{ b.writeEnum(id); Wire.write(b,pose); });
        }
        static Layout decode(FriendlyByteBuf b) {
            int token=b.readInt();
            var result=b.readEnum(Result.class);
            int size=b.readUnsignedByte();
            if (size>HubStationBoard.values().length) throw new DecoderException("Too many boards");
            var map=new EnumMap<HubStationBoard,Pose>(HubStationBoard.class);
            for (int i=0;i<size;i++) {
                var id=b.readEnum(HubStationBoard.class);
                var p=Wire.read(b);
                if (!id.accepts(p) || map.put(id,p)!=null) throw new DecoderException("Invalid board");
            }
            Wire.end(b);
            return new Layout(token,result,Map.copyOf(map));
        }
    }

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Request.class,Request::encode,Request::decode,HubStationBoardNetwork::request,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Layout.class,Layout::encode,Layout::decode,HubStationBoardNetwork::layout,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    public static boolean supported(Connection c) {
        return c!=null && c.isConnected() && (c.isMemoryConnection() || CHANNEL.isRemotePresent(c));
    }
    public static void fetch(int token,boolean edit) {
        CHANNEL.sendToServer(new Request(token,edit?Action.EDIT:Action.FETCH,null,null,null));
    }
    public static void save(int token,HubStationBoard id,Pose before,Pose after) {
        CHANNEL.sendToServer(new Request(token,Action.SAVE,id,before,after));
    }

    private static void layout(Layout msg,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                ClientHubBoards.receive(ctx.getNetworkManager(),msg)));
        ctx.setPacketHandled(true);
    }

    private static void request(Request msg,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        ctx.enqueueWork(()->{
            if (player==null || player.hasDisconnected() || !HubOrbitLift.station(player.level())
                    || player.server.getPlayerList().getPlayer(player.getUUID())!=player) return;
            var level=player.serverLevel();
            var data=HubStationBoardData.get(level);
            Result result=Result.SYNC;
            if (msg.action!=Action.FETCH) {
                if (!HubReactorAdmin.allowed(player,PERMISSION)) result=Result.DENIED;
                else if (msg.action==Action.EDIT) result=Result.OPEN;
                else result=data.update(msg.id,msg.before,msg.after)?Result.SAVED:Result.CONFLICT;
            }
            var offsets=data.snapshot();
            send(player,new Layout(msg.token,result,offsets));
            if (result==Result.SAVED && !msg.before.equals(msg.after)) {
                var sync=new Layout(0,Result.SYNC,offsets);
                for (var other:level.players()) if (other!=player) send(other,sync);
            }
        });
        ctx.setPacketHandled(true);
    }

    private static void send(ServerPlayer p,Layout layout) {
        if (p.connection!=null && supported(p.connection.connection))
            CHANNEL.send(PacketDistributor.PLAYER.with(()->p),layout);
    }
}
