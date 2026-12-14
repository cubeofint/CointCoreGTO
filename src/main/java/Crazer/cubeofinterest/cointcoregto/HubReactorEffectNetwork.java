package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubReactorEffects.Layer;
import Crazer.cubeofinterest.cointcoregto.HubReactorEffects.Style;
import Crazer.cubeofinterest.cointcoregto.HubReactorTemplate.Layout;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorEffects;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Independent optional channel. Only the editor gets a silhouette. Spectators receive visible layers only. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorEffectNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_effects"),()->"1",
            HubReactorEffectNetwork::accepts,HubReactorEffectNetwork::accepts);
    private static boolean accepts(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection c) { return c!=null && CHANNEL.isRemotePresent(c); }

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Edit.class,Edit::encode,Edit::decode,HubReactorEffectNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1,Reply.class,Reply::encode,Reply::decode,HubReactorEffectNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2,Snapshot.class,Snapshot::encode,Snapshot::decode,HubReactorEffectNetwork::display,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    private static final class Wire {
        static void write(FriendlyByteBuf b,List<Layer> layers) {
            b.writeByte(layers.size());
            for (var l:layers) {
                b.writeEnum(l.style());
                b.writeShort(l.x2()).writeShort(l.y2()).writeShort(l.z2()).writeByte(l.size4())
                        .writeByte(l.speed()).writeByte(l.start()).writeInt(l.color());
            }
        }
        static List<Layer> read(FriendlyByteBuf b) {
            int n=b.readUnsignedByte();
            if (n>HubReactorEffects.LIMIT) throw new DecoderException("Too many layers");
            var list=new ArrayList<Layer>(n);
            for (int i=0;i<n;i++) {
                list.add(new Layer(b.readEnum(Style.class),b.readShort(),b.readShort(),b.readShort(),
                        b.readUnsignedByte(),b.readByte(),b.readUnsignedByte(),b.readInt()));
            }
            return List.copyOf(list);
        }
        static void end(FriendlyByteBuf b) {
            if (b.isReadable()) throw new DecoderException("Trailing project effect data");
        }
    }

    public record Edit(UUID id,HubReactorEffects draft) {
        void encode(FriendlyByteBuf b) {
            b.writeUUID(id).writeBoolean(draft!=null);
            if (draft!=null) { b.writeLong(draft.revision());Wire.write(b,draft.layers()); }
        }
        static Edit decode(FriendlyByteBuf b) {
            var edit=new Edit(b.readUUID(),b.readBoolean()?new HubReactorEffects(b.readLong(),Wire.read(b)):null);
            Wire.end(b);
            return edit;
        }
    }

    public record Site(UUID id,Layout layout,BlockPos center,int turns,List<Layer> layers) {
        public Site {
            if (turns<0 || turns>3) throw new IllegalArgumentException("Invalid rotation");
            layers=new HubReactorEffects(0,layers).validate(layout).layers();
        }
        void encode(FriendlyByteBuf b) {
            b.writeUUID(id).writeByte(layout.width()).writeByte(layout.height()).writeByte(layout.depth());
            b.writeBlockPos(center).writeByte(turns);
            Wire.write(b,layers);
        }
        static Site decode(FriendlyByteBuf b) {
            return new Site(b.readUUID(),new Layout(b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte()),
                    b.readBlockPos(),b.readUnsignedByte(),Wire.read(b));
        }
    }

    public record Reply(UUID id,String message,Site site,boolean mounted,long revision,int[] cells) {
        static Reply error(UUID id,String message) { return new Reply(id,message,null,false,0,new int[0]); }
        void encode(FriendlyByteBuf b) {
            b.writeUUID(id).writeUtf(message,200).writeBoolean(site!=null);
            if (site!=null) {
                site.encode(b);b.writeBoolean(mounted).writeLong(revision);
                b.writeVarIntArray(cells);
            }
        }
        static Reply decode(FriendlyByteBuf b) {
            UUID id=b.readUUID();
            String text=b.readUtf(200);
            var reply=b.readBoolean()?new Reply(id,text,Site.decode(b),b.readBoolean(),b.readLong(),b.readVarIntArray(1024)):error(id,text);
            Wire.end(b);
            if (reply.site!=null) {
                if (!id.equals(reply.site.id) || reply.revision<0) throw new DecoderException("Invalid effects reply");
                for (int cell:reply.cells)
                    if (cell<0 || cell>=reply.site.layout.volume()) throw new DecoderException("Invalid preview");
            }
            return reply;
        }
    }

    public record Snapshot(List<Site> sites) {
        void encode(FriendlyByteBuf b) {
            b.writeByte(sites.size());
            for (var site:sites) site.encode(b);
        }
        static Snapshot decode(FriendlyByteBuf b) {
            int n=b.readUnsignedByte();
            if (n>HubReactorArchitectNetwork.CAPACITY) throw new DecoderException("Too many sites");
            var sites=new ArrayList<Site>(n);
            for (int i=0;i<n;i++) sites.add(Site.decode(b));
            Wire.end(b);
            return new Snapshot(List.copyOf(sites));
        }
    }

    public static void request(Edit edit) { CHANNEL.sendToServer(edit); }
    static void send(ServerPlayer p,Object packet) {
        if (supported(p.connection.connection)) CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
    }
    private static void handle(Edit request,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var p=ctx.getSender();
        if (p!=null) ctx.enqueueWork(()->{
            if (p.connection.connection!=ctx.getNetworkManager() || p.server.getPlayerList().getPlayer(p.getUUID())!=p) return;
            var service=HubReactor.get(p.server);
            if (service!=null && service.architect!=null && HubReactorCommands.admin(p.createCommandSourceStack()))
                service.architect.editEffects(p,request);
            else send(p,Reply.error(request.id(),"Для эффектов нужен OP 3 в основном мире хаба."));
        });
        ctx.setPacketHandled(true);
    }
    private static void display(Object packet,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ClientHubReactorEffects.receive(connection,packet)));
        ctx.setPacketHandled(true);
    }
}
