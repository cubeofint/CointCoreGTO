package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubFreight;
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
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

/** A read-only view of the two pads. There are no serverbound freight messages. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorFreightNetwork {
    public static final int DURATION = HubReactorDispatch.END;
    public static final int DISPATCH = HubReactorDispatch.LAND+13_000, ASSEMBLY = 12_000, FINALE = 4_000;
    // Optional v1 peers reject elapsed times >= 20 s. Negotiate the new feed separately.
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_freight_v2"),()->"1",
            HubReactorFreightNetwork::compatible,HubReactorFreightNetwork::compatible);

    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }

    public enum Mode { LIVE, PREVIEW, REPLAY }

    public record Flight(long id,int elapsed,String player,String resource,long amount,int more,Mode mode) {
        public boolean preview() { return mode==Mode.PREVIEW; }

        void write(FriendlyByteBuf b) {
            b.writeVarLong(id).writeVarInt(elapsed).writeUtf(player,32).writeUtf(resource,128)
                    .writeVarLong(amount).writeVarInt(more).writeEnum(mode);
        }

        static Flight read(FriendlyByteBuf b) {
            var f=new Flight(b.readVarLong(),b.readVarInt(),b.readUtf(32),b.readUtf(128),
                    b.readVarLong(),b.readVarInt(),b.readEnum(Mode.class));
            if (f.id<=0 || f.elapsed<0 || f.elapsed>=DURATION || !HubReactorMaterial.resource(f.resource)
                    || f.amount<=0 || f.more<0) throw new DecoderException("Invalid freight");
            return f;
        }
    }

    /** Center of a single pad, in the first layer of air above the ground. */
    public record Port(BlockPos center,int turns,String project,Flight flight) {
        static void write(FriendlyByteBuf b,Port port) {
            b.writeBoolean(port!=null);
            if (port==null) return;
            b.writeBlockPos(port.center).writeByte(port.turns);
            b.writeUtf(port.project,64).writeBoolean(port.flight!=null);
            if (port.flight!=null) port.flight.write(b);
        }

        static Port read(FriendlyByteBuf b) {
            if (!b.readBoolean()) return null;
            var center=b.readBlockPos();
            int turns=b.readUnsignedByte();
            if (turns>3) throw new DecoderException("Invalid dock orientation");
            return new Port(center,turns,b.readUtf(64),b.readBoolean()?Flight.read(b):null);
        }
    }

    /** Block centre in pad coordinates. An all-zero offset selects the retractable test stand. */
    public record Job(int elapsed,int x,int y,int z) {
        public boolean stand() { return z==0; }

        static void write(FriendlyByteBuf b,Job job) {
            b.writeBoolean(job!=null);
            if (job!=null) b.writeVarInt(job.elapsed).writeByte(job.x).writeByte(job.y).writeByte(job.z);
        }

        static Job read(FriendlyByteBuf b,Port pad,int side) {
            if (!b.readBoolean()) return null;
            var job=new Job(b.readVarInt(),b.readByte(),b.readByte(),b.readByte());
            if (pad==null || job.elapsed<0 || job.elapsed>=ASSEMBLY || !job.valid(side))
                throw new DecoderException("Invalid freight assembly");
            return job;
        }

        boolean valid(int side) {
            if (stand()) return x==0 && y==0;
            int outward=side==0?-x:x;
            return outward>=-6 && outward<=28 && y>=0 && y<64 && z>=-78 && z<=-15;
        }
    }

    public record Frame(Port normal,Port expert,Job normalJob,Job expertJob,int finale) {
        public Frame(Port normal,Port expert) { this(normal,expert,null,null,-1); }

        void encode(FriendlyByteBuf b) {
            Port.write(b,normal);
            Port.write(b,expert);
            // Optional tail after both ports. The crane clock remains independent.
            if (normalJob!=null || expertJob!=null || finale>=0) {
                Job.write(b,normalJob);
                Job.write(b,expertJob);
                b.writeShort(finale);
            }
        }
        static Frame decode(FriendlyByteBuf b) {
            var a=Port.read(b);
            var e=Port.read(b);
            if (!b.isReadable()) return new Frame(a,e);
            var frame=new Frame(a,e,Job.read(b,a,0),Job.read(b,e,1),b.readShort());
            if (frame.finale< -1 || frame.finale>=FINALE) throw new DecoderException("Invalid freight finale");
            return frame;
        }
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Frame.class,Frame::encode,Frame::decode,
                    HubReactorFreightNetwork::show,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    static void send(ServerPlayer player,Frame frame) {
        if (CHANNEL.isRemotePresent(player.connection.connection))
            CHANNEL.send(PacketDistributor.PLAYER.with(()->player),frame);
    }

    private static void show(Frame frame,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        Connection connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ClientHubFreight.receive(connection,frame)));
        ctx.setPacketHandled(true);
    }
}
