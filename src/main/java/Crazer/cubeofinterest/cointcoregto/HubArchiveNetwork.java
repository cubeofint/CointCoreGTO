package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubArchivePage.Field;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubArchiveBook;
import io.netty.handler.codec.DecoderException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubArchiveNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:station_archive"),()->"1",
            HubArchiveNetwork::compatible,HubArchiveNetwork::compatible);

    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection c) {
        return c!=null && c.isConnected() && (c.isMemoryConnection() || CHANNEL.isRemotePresent(c));
    }
    public enum Result { SYNC, SAVED, DENIED, CONFLICT }

    private static final class Wire {
        private static void write(FriendlyByteBuf buf,Map<Field,String> values) {
            buf.writeByte(values.size());
            values.forEach((key,value)->{ buf.writeEnum(key); buf.writeUtf(value,key.limit); });
        }
        private static Map<Field,String> read(FriendlyByteBuf buf,HubArchivePage page) {
            int count=buf.readUnsignedByte();
            if (count>page.fields.size()) throw new DecoderException("Too many archive fields");
            var values=new EnumMap<Field,String>(Field.class);
            for (int i=0;i<count;i++) {
                var key=buf.readEnum(Field.class);
                String value=buf.readUtf(key.limit);
                if (!page.defaults.containsKey(key) || !key.valid(value) || values.put(key,value)!=null)
                    throw new DecoderException("Invalid archive field");
            }
            return Map.copyOf(values);
        }
    }

    record Request(int token,HubArchivePage page,Map<Field,String> before,Map<Field,String> after) {
        void encode(FriendlyByteBuf buf) {
            buf.writeInt(token).writeBoolean(page!=null);
            if (page!=null) {
                buf.writeEnum(page);
                Wire.write(buf,before);
                Wire.write(buf,after);
            }
        }
        static Request decode(FriendlyByteBuf buf) {
            int token=buf.readInt();
            var page=buf.readBoolean()?buf.readEnum(HubArchivePage.class):null;
            var req=page==null?new Request(token,null,null,null):new Request(token,page,Wire.read(buf,page),Wire.read(buf,page));
            if (buf.isReadable()) throw new DecoderException("Unexpected archive data");
            return req;
        }
    }

    public record Book(int token,Result result,boolean operator,Map<HubArchivePage,Map<Field,String>> changes) {
        void encode(FriendlyByteBuf buf) {
            buf.writeInt(token);
            buf.writeEnum(result);
            buf.writeBoolean(operator).writeByte(changes.size());
            changes.forEach((page,values)->{ buf.writeEnum(page); Wire.write(buf,values); });
        }
        static Book decode(FriendlyByteBuf buf) {
            int token=buf.readInt();
            var result=buf.readEnum(Result.class);
            boolean op=buf.readBoolean();
            int count=buf.readUnsignedByte();
            if (count>HubArchivePage.values().length) throw new DecoderException("Too many archive pages");
            var changes=new EnumMap<HubArchivePage,Map<Field,String>>(HubArchivePage.class);
            for (int i=0;i<count;i++) {
                var page=buf.readEnum(HubArchivePage.class);
                if (changes.put(page,Wire.read(buf,page))!=null) throw new DecoderException("Duplicate archive page");
            }
            if (buf.isReadable()) throw new DecoderException("Unexpected archive data");
            return new Book(token,result,op,Map.copyOf(changes));
        }
    }

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Request.class,Request::encode,Request::decode,HubArchiveNetwork::request,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Book.class,Book::encode,Book::decode,(msg,context)->{
                var ctx=context.get();
                ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                        ClientHubArchiveBook.receive(ctx.getNetworkManager(),msg)));
                ctx.setPacketHandled(true);
            },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    public static void fetch(int token) { CHANNEL.sendToServer(new Request(token,null,null,null)); }
    public static void save(int token,HubArchivePage page,Map<Field,String> before,Map<Field,String> after) {
        CHANNEL.sendToServer(new Request(token,page,before,after));
    }

    private static void request(Request req,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        ctx.enqueueWork(()->{
            if (player==null || player instanceof FakePlayer || player.hasDisconnected()
                    || player.server.getPlayerList().getPlayer(player.getUUID())!=player
                    || !HubOrbitLift.station(player.level())) return;
            var level=player.serverLevel();
            var data=HubArchiveData.get(level);
            Result result=Result.SYNC;
            if (req.page!=null) {
                if (!HubProtection.stationOperator(player)) result=Result.DENIED;
                else result=data.update(req.page,req.before,req.after)?Result.SAVED:Result.CONFLICT;
            }
            var changes=data.snapshot();
            send(player,req.token,result,changes);
            if (result==Result.SAVED && !req.before.equals(req.after))
                for (var other:level.players()) if (other!=player) send(other,0,Result.SYNC,changes);
        });
        ctx.setPacketHandled(true);
    }

    private static void send(ServerPlayer p,int token,Result result,Map<HubArchivePage,Map<Field,String>> changes) {
        if (p.connection!=null && supported(p.connection.connection))
            CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Book(token,result,HubProtection.stationOperator(p),changes));
    }
}
