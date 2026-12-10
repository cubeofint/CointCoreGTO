package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubWardrobe;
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
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HubWardrobeNetwork {
    private static final String VERSION = "1";
    private static final int MAX_REQUEST_ID = HubWardrobe.MAX_ID_LENGTH + HubWardrobe.NAMESPACE.length();
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":hub_wardrobe"), () -> VERSION,
            HubWardrobeNetwork::accepts, HubWardrobeNetwork::accepts);

    private HubWardrobeNetwork() {}

    private static boolean accepts(String version) {
        return VERSION.equals(version) || NetworkRegistry.ABSENT.version().equals(version);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0, Request.class, Request::encode, Request::decode, (packet, supplier) -> {
                var context = supplier.get();
                ServerPlayer player = context.getSender();
                if (player != null) context.enqueueWork(() -> HubService.wardrobe(player, packet));
                context.setPacketHandled(true);
            }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(1, Reply.class, Reply::encode, Reply::decode, (packet, supplier) -> {
                var context = supplier.get();
                context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> ClientHubWardrobe.receive(context.getNetworkManager(), packet)));
                context.setPacketHandled(true);
            }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    public static boolean supports(Connection connection) {
        return connection != null && connection.isConnected() && CHANNEL.isRemotePresent(connection);
    }

    public static void request(Action action, String id, String variant, boolean enabled) {
        CHANNEL.sendToServer(new Request(action, id, variant, enabled));
    }

    static void send(ServerPlayer player, Reply reply) {
        if (player.connection != null && supports(player.connection.connection)) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), reply);
        }
    }

    public enum Action { OPEN, REFRESH, WEAR, UNEQUIP, TRAIL }

    record Request(Action action, String id, String variant, boolean enabled) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeEnum(action);
            buffer.writeUtf(id, MAX_REQUEST_ID);
            buffer.writeUtf(variant, 32);
            buffer.writeBoolean(enabled);
        }

        static Request decode(FriendlyByteBuf buffer) {
            return new Request(buffer.readEnum(Action.class), buffer.readUtf(MAX_REQUEST_ID), buffer.readUtf(32), buffer.readBoolean());
        }
    }

    public record Reply(boolean open, List<String> medals, List<String> usable, String message) {
        static Reply menu(boolean open, HubWardrobe.Catalog catalog) {
            return new Reply(open, catalog.medals(), catalog.usable(), "");
        }

        static Reply error(boolean open, String message) {
            return new Reply(open, List.of(), List.of(), message);
        }

        void encode(FriendlyByteBuf buffer) {
            buffer.writeBoolean(open);
            buffer.writeCollection(medals, (out, id) -> out.writeUtf(id, HubWardrobe.MAX_ID_LENGTH));
            buffer.writeCollection(usable, (out, id) -> out.writeUtf(id, HubWardrobe.MAX_ID_LENGTH));
            buffer.writeUtf(message, 256);
        }

        static Reply decode(FriendlyByteBuf buffer) {
            return new Reply(buffer.readBoolean(), readIds(buffer), readIds(buffer), buffer.readUtf(256));
        }

        private static List<String> readIds(FriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count > HubWardrobe.MAX_OPTIONS) throw new DecoderException("Invalid cosmetic catalog size");
            List<String> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) ids.add(buffer.readUtf(HubWardrobe.MAX_ID_LENGTH));
            return List.copyOf(ids);
        }
    }
}
