package Crazer.cubeofinterest.cointcoregto.building;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.building.client.BuildingScreen;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BuildingNetwork {
    private static final String VERSION = "1";
    private static final int MAX_PALETTE = 4096;
    private static final int MAX_BLOCK_ID_LENGTH = 128;
    private static final int MAX_MESSAGE_LENGTH = 512;
    private static final Set<Connection> PENDING = ConcurrentHashMap.newKeySet();
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CointCoreGTO.MODID, "building"), () -> VERSION,
            BuildingNetwork::acceptsVersion, BuildingNetwork::acceptsVersion);

    private BuildingNetwork() {}

    public enum Action { POINT_ONE, POINT_TWO, FILL, CANCEL, UNDO }

    public record View(BlockPos first, BlockPos second, int volume, int limit, boolean active, boolean canUndo) {}

    private static boolean acceptsVersion(String version) {
        return VERSION.equals(version) || NetworkRegistry.ABSENT.equals(version);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0, Update.class, Update::encode, Update::decode, Update::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(1, Request.class, Request::encode, Request::decode, Request::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
        });
    }

    static boolean open(ServerPlayer player) {
        if (!supports(player)) return false;
        BuildingAccess.checkPlayer(player, player.serverLevel());
        List<ResourceLocation> palette = BuiltInRegistries.BLOCK.keySet().stream()
                .filter(id -> id.toString().length() <= MAX_BLOCK_ID_LENGTH && DecorativeIds.allowed(id.toString()))
                .filter(id -> {
                    var block = BuiltInRegistries.BLOCK.get(id);
                    var state = block.defaultBlockState();
                    return (!state.isAir() || block == Blocks.AIR) && DecorativePolicy.allowed(state);
                })
                .sorted().limit(MAX_PALETTE).toList();
        send(player, true, BuildingService.view(player), "", palette);
        return true;
    }

    static void update(ServerPlayer player, String message) {
        if (!supports(player)) return;
        boolean allowed = BuildingConfig.enabled() && BuildingAccess.hasPermission(player);
        send(player, false, allowed ? BuildingService.view(player) : null, message, List.of());
    }

    private static void send(ServerPlayer player, boolean open, View view, String message, List<ResourceLocation> palette) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new Update(player.level().dimension().location(), open, view, message, palette));
    }

    private static boolean supports(ServerPlayer player) {
        return player != null && player.connection != null && player.connection.connection.isConnected()
                && CHANNEL.isRemotePresent(player.connection.connection);
    }

    public static void request(ResourceLocation dimension, Action action, ResourceLocation block) {
        CHANNEL.sendToServer(new Request(dimension, action, block));
    }

    private static void execute(ServerPlayer player, Request request) {
        if (!supports(player) || !player.level().dimension().location().equals(request.dimension)) return;
        try {
            BuildingAccess.require(BuildingConfig.enabled(), "//dset отключён в конфиге");
            BuildingAccess.require(BuildingAccess.hasPermission(player), "Нет permission " + BuildingAccess.PERMISSION);
            switch (request.action) {
                case POINT_ONE -> BuildingService.select(player, true);
                case POINT_TWO -> BuildingService.select(player, false);
                case FILL -> BuildingService.start(player, DecorativePolicy.parse(request.block.toString()));
                case CANCEL -> BuildingService.cancel(player);
                case UNDO -> BuildingService.undo(player);
            }
        } catch (BuildingAccess.Denied | IllegalArgumentException | CommandSyntaxException rejected) {
            String message = rejected.getMessage();
            update(player, message == null ? "Операция отклонена" : message);
        }
    }

    private record Update(ResourceLocation dimension, boolean open, View view, String message, List<ResourceLocation> palette) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeResourceLocation(dimension);
            buffer.writeBoolean(open);
            buffer.writeBoolean(view != null);
            if (view != null) {
                buffer.writeNullable(view.first, FriendlyByteBuf::writeBlockPos);
                buffer.writeNullable(view.second, FriendlyByteBuf::writeBlockPos);
                buffer.writeVarInt(view.volume);
                buffer.writeVarInt(view.limit);
                buffer.writeBoolean(view.active);
                buffer.writeBoolean(view.canUndo);
            }
            buffer.writeUtf(message, MAX_MESSAGE_LENGTH);
            if (open) {
                buffer.writeVarInt(palette.size());
                for (ResourceLocation id : palette) buffer.writeUtf(id.toString(), MAX_BLOCK_ID_LENGTH);
            }
        }

        static Update decode(FriendlyByteBuf buffer) {
            ResourceLocation dimension = buffer.readResourceLocation();
            boolean open = buffer.readBoolean();
            View view = buffer.readBoolean() ? new View(
                    buffer.readNullable(FriendlyByteBuf::readBlockPos), buffer.readNullable(FriendlyByteBuf::readBlockPos),
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean()) : null;
            String message = buffer.readUtf(MAX_MESSAGE_LENGTH);
            if (!open) return new Update(dimension, false, view, message, List.of());
            int count = buffer.readVarInt();
            if (count < 0 || count > MAX_PALETTE) throw new DecoderException("Invalid dset palette size: " + count);
            List<ResourceLocation> palette = new ArrayList<>(count);
            for (int i = 0; i < count; i++) palette.add(new ResourceLocation(buffer.readUtf(MAX_BLOCK_ID_LENGTH)));
            return new Update(dimension, true, view, message, palette);
        }

        void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            Connection connection = context.getNetworkManager();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> BuildingScreen.receive(connection, dimension, open, view, message, palette)));
            context.setPacketHandled(true);
        }
    }

    private record Request(ResourceLocation dimension, Action action, ResourceLocation block) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeResourceLocation(dimension);
            buffer.writeEnum(action);
            if (action == Action.FILL) buffer.writeUtf(block.toString(), MAX_BLOCK_ID_LENGTH);
        }

        static Request decode(FriendlyByteBuf buffer) {
            ResourceLocation dimension = buffer.readResourceLocation();
            Action action = buffer.readEnum(Action.class);
            ResourceLocation block = action == Action.FILL ? new ResourceLocation(buffer.readUtf(MAX_BLOCK_ID_LENGTH)) : null;
            return new Request(dimension, action, block);
        }

        void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            Connection connection = context.getNetworkManager();
            if (PENDING.add(connection)) {
                context.enqueueWork(() -> execute(context.getSender(), this))
                        .whenComplete((unused, failure) -> PENDING.remove(connection));
            }
            context.setPacketHandled(true);
        }
    }
}
