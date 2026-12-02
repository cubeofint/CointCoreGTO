package Crazer.cubeofinterest.cointcoregto.poll;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.poll.client.PollClient;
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

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PollNetwork {
    private static final String VERSION = "1";
    // Optional on either side: old clients may play, but are never sent poll packets.
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CointCoreGTO.MODID, "polls"), () -> VERSION,
            version -> VERSION.equals(version) || NetworkRegistry.ABSENT.equals(version),
            version -> VERSION.equals(version) || NetworkRegistry.ABSENT.equals(version));
    private static boolean initialized;

    public enum Outcome { SAVED, CLOSED, RETRY }

    private PollNetwork() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(PollNetwork::register);
    }

    private static synchronized void register() {
        if (initialized) return;
        initialized = true;
        CHANNEL.registerMessage(0, Prompt.class, Prompt::encode, Prompt::decode, Prompt::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, Reply.class, Reply::encode, Reply::decode, Reply::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, Vote.class, Vote::encode, Vote::decode, Vote::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    static boolean supports(ServerPlayer player) {
        return player.connection != null && player.connection.connection.isConnected()
                && CHANNEL.isRemotePresent(player.connection.connection);
    }

    static void prompt(ServerPlayer player, PollDefinition definition, long timeLeftMillis) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Prompt(definition, timeLeftMillis));
    }

    static void reply(ServerPlayer player, String id, Outcome outcome) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Reply(id, outcome));
    }

    public static void vote(String id, int choice) {
        CHANNEL.sendToServer(new Vote(id, choice));
    }

    private record Prompt(PollDefinition definition, long timeLeftMillis) {
        static void encode(Prompt packet, FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.definition.toJson(), PollDefinition.MAX_JSON_LENGTH);
            buffer.writeLong(packet.timeLeftMillis);
        }

        static Prompt decode(FriendlyByteBuf buffer) {
            return new Prompt(PollDefinition.parse(buffer.readUtf(PollDefinition.MAX_JSON_LENGTH)), buffer.readLong());
        }

        static void handle(Prompt packet, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            Connection connection = context.getNetworkManager();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> PollClient.receive(connection, packet.definition, packet.timeLeftMillis)));
            context.setPacketHandled(true);
        }
    }

    private record Reply(String id, Outcome outcome) {
        static void encode(Reply packet, FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.id, 48);
            buffer.writeEnum(packet.outcome);
        }

        static Reply decode(FriendlyByteBuf buffer) {
            return new Reply(buffer.readUtf(48), buffer.readEnum(Outcome.class));
        }

        static void handle(Reply packet, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            Connection connection = context.getNetworkManager();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> PollClient.reply(connection, packet.id, packet.outcome)));
            context.setPacketHandled(true);
        }
    }

    private record Vote(String id, int choice) {
        static void encode(Vote packet, FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.id, 48);
            buffer.writeByte(packet.choice);
        }

        static Vote decode(FriendlyByteBuf buffer) {
            return new Vote(buffer.readUtf(48), buffer.readByte());
        }

        static void handle(Vote packet, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null) PollService.vote(player, packet.id, packet.choice);
            });
            context.setPacketHandled(true);
        }
    }
}
