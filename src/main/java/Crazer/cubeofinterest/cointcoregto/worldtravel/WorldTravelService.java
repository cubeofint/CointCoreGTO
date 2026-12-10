package Crazer.cubeofinterest.cointcoregto.worldtravel;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.DimensionQuestAccessHandler;
import Crazer.cubeofinterest.cointcoregto.HubService;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork.Entry;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelNetwork.Status;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelSavedData.Destination;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

import java.util.List;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WorldTravelService {
    private WorldTravelService() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> WorldTravelNetwork.setGameRoutes((player, id, dimension) -> {
            if (id == null) open(player);
            else travel(player, id, dimension);
        }));
    }

    static int open(ServerPlayer player) {
        if (HubService.isLobby(player.server)) return HubService.open(player);
        if (!WorldTravelNetwork.supports(player.connection.connection)) {
            reject(player, "Для меню путешествий нужна новая версия CointCoreGTO на клиенте.");
            return 0;
        }
        List<Entry> entries = WorldTravelSavedData.get(player.server).destinations().stream()
                .map(destination -> view(player, destination)).toList();
        WorldTravelNetwork.show(player, entries);
        return 1;
    }

    private static Entry view(ServerPlayer player, Destination destination) {
        ServerLevel level = level(player, destination);
        String requirement = level == null ? null : DimensionQuestAccessHandler.unmetRequirement(player, destination.dimension());
        Status status = level == null ? Status.UNAVAILABLE : requirement == null ? Status.OPEN : Status.LOCKED;
        return new Entry(destination.id(), destination.name(), destination.tier(), destination.dimension(), status,
                requirement == null ? "" : requirement);
    }

    static void travel(ServerPlayer player, String id, ResourceLocation expectedDimension) {
        if (!player.isAlive() || player.isSleeping() || HubService.isLobby(player.server)) return;

        Destination destination = WorldTravelSavedData.get(player.server).destination(id);
        if (destination == null || !destination.dimension().equals(expectedDimension)) {
            reject(player, "Точка путешествия изменилась. Откройте меню ещё раз.");
            return;
        }

        ServerLevel level = level(player, destination);
        if (level == null) {
            reject(player, "Мир сейчас недоступен.");
            return;
        }

        // The menu is a snapshot. Recheck the player's current team progress before moving.
        String requirement = DimensionQuestAccessHandler.unmetRequirement(player, destination.dimension());
        if (requirement != null) {
            reject(player, requirement);
            return;
        }

        BlockPos pos = BlockPos.containing(destination.x(), destination.y(), destination.z());
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            reject(player, "Точка путешествия находится за границей мира.");
            return;
        }
        player.teleportTo(level, destination.x(), destination.y(), destination.z(), destination.yaw(), destination.pitch());
    }

    private static ServerLevel level(ServerPlayer player, Destination destination) {
        return player.server.getLevel(ResourceKey.create(Registries.DIMENSION, destination.dimension()));
    }

    private static void reject(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.RED), false);
    }
}
