package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubConstruction;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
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
import java.util.function.Supplier;

/** Optional, one-way lookahead. Vanilla block updates remain authoritative on every client. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorConstructionNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID+":project_builders"),()->"1",
            HubReactorConstructionNetwork::compatible,HubReactorConstructionNetwork::compatible);

    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }

    /** One gripped component and the rest of the weld points in this pass. */
    public record Pass(int lane,ResourceLocation material,List<BlockPos> targets) {}
    public record Frame(BlockPos center,int turns,int ticks,int built,int total,List<Pass> passes) {
        void encode(FriendlyByteBuf b) {
            b.writeBlockPos(center).writeByte(turns).writeByte(ticks);
            b.writeVarInt(built).writeVarInt(total).writeByte(passes.size());
            for (var pass:passes) {
                b.writeByte(pass.lane);
                b.writeResourceLocation(pass.material).writeByte(pass.targets.size());
                for (var p:pass.targets)
                    b.writeByte(p.getX()-center.getX()).writeByte(p.getY()-center.getY()).writeByte(p.getZ()-center.getZ());
            }
        }

        static Frame decode(FriendlyByteBuf b) {
            var center=b.readBlockPos();
            int turns=b.readUnsignedByte(), ticks=b.readUnsignedByte(), built=b.readVarInt(), total=b.readVarInt();
            int count=b.readUnsignedByte(), mask=0, left=Math.min(48,total-built);
            if (turns>3 || ticks<1 || ticks>20 || built<0 || total<built || total>40000 || count>4)
                throw new DecoderException("Invalid construction progress");
            var passes=new ArrayList<Pass>(count);
            for (int i=0;i<count;i++) {
                int lane=b.readUnsignedByte();
                var material=b.readResourceLocation();
                int n=b.readUnsignedByte();
                if (lane>=4 || (mask & 1<<lane)!=0 || n==0 || n>left)
                    throw new DecoderException("Invalid construction pass");
                mask|=1<<lane;
                left-=n;
                var targets=new ArrayList<BlockPos>(n);
                for (int j=0;j<n;j++) {
                    int x=b.readByte(), y=b.readUnsignedByte(), z=b.readByte();
                    if (Math.abs(x)>32 || Math.abs(z)>32 || y>63)
                        throw new DecoderException("Invalid construction point");
                    targets.add(center.offset(x,y,z));
                }
                passes.add(new Pass(lane,material,List.copyOf(targets)));
            }
            if (b.isReadable()) throw new DecoderException("Trailing construction data");
            return new Frame(center,turns,ticks,built,total,List.copyOf(passes));
        }
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,Frame.class,Frame::encode,Frame::decode,
                    HubReactorConstructionNetwork::show,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    static void send(ServerLevel level,Frame frame) {
        for (var player:level.players())
            if (player.blockPosition().distSqr(frame.center)<160*160 && CHANNEL.isRemotePresent(player.connection.connection))
                CHANNEL.send(PacketDistributor.PLAYER.with(()->player),frame);
    }

    private static void show(Frame frame,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ClientHubConstruction.receive(connection,frame)));
        ctx.setPacketHandled(true);
    }
}
