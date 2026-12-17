package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubGuide;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/** The terminal is read-only. No client acknowledgement can change a player's progress. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubGuideNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:horizon_guide"), () -> "1",
            HubGuideNetwork::compatible, HubGuideNetwork::compatible);

    private static boolean compatible(String v) {
        return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v);
    }

    private record Update(HubGuide.Progress data) {
        void write(FriendlyByteBuf b) {
            b.writeBoolean(data != null);
            if (data != null) b.writeShort(data.mask()).writeByte(data.stages()).writeBoolean(data.demo());
        }
        static Update read(FriendlyByteBuf b) {
            return new Update(b.readBoolean() ? new HubGuide.Progress(b.readUnsignedShort(),
                    b.readUnsignedByte(),b.readBoolean()) : null);
        }
    }

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0, Update.class, Update::write, Update::read, (packet, ctx) -> {
                var context = ctx.get();
                context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        ClientHubGuide.receive(context.getNetworkManager(),packet.data())));
                context.setPacketHandled(true);
            }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    static void send(ServerPlayer p, HubGuide.Progress progress) {
        if (p.connection.connection.isConnected() && CHANNEL.isRemotePresent(p.connection.connection))
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),new Update(progress));
    }
}
