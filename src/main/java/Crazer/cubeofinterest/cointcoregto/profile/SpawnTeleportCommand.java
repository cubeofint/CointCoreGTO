package Crazer.cubeofinterest.cointcoregto.profile;

import Crazer.cubeofinterest.cointcoregto.ClusterTestModule;
import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.invview.InvViewMenu;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.rcon.RconConsoleSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.server.ServerLifecycleHooks;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SpawnTeleportCommand {
    private static final Logger LOGGER = LogManager.getLogger(SpawnTeleportCommand.class);
    private static final String RECEIPT = "coint_profile_spawn";
    private static final String GAME = "gto";

    private SpawnTeleportCommand() {}

    public static String azLinkSpawnEndpoint() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null && server.isDedicatedServer() && server.isRunning() && ClusterTestModule.canEditLocalOfflinePlayerData()
                ? GAME + ".main" : null;
    }

    public static String azLinkSpawnTeleport(UUID player, UUID request, long expires) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || azLinkSpawnEndpoint() == null) {
            return "busy";
        }
        try {
            Result result = server.isSameThread()
                    ? apply(server, player, request, expires)
                    : server.submit(() -> apply(server, player, request, expires)).get(4, TimeUnit.SECONDS);
            return result.savedAt() > 0 ? result.state() + ":" + result.savedAt() : result.state();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return "unknown";
        } catch (ExecutionException | TimeoutException error) {
            return "unknown";
        }
    }

    private static Result apply(MinecraftServer server, UUID player, UUID request, long expires) {
        try {
            return execute(server, player, request, expires, true);
        } catch (IOException | RuntimeException error) {
            LOGGER.warn("Spawn teleport could not confirm request {}", request, error);
            return Result.of("unknown");
        }
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cointspawn").requires(SpawnTeleportCommand::trusted)
                .then(Commands.literal(GAME)
                        .then(Commands.literal("status")
                                .then(Commands.argument("uuid", StringArgumentType.word())
                                        .then(Commands.argument("request", StringArgumentType.word())
                                                .executes(context -> run(context, false)))))
                        .then(Commands.literal("move")
                                .then(Commands.argument("uuid", StringArgumentType.word())
                                        .then(Commands.argument("request", StringArgumentType.word())
                                                .then(Commands.argument("expires", LongArgumentType.longArg(1))
                                                        .executes(context -> run(context, true))))))));
    }

    private static boolean trusted(CommandSourceStack source) {
        return source.getEntity() == null && (source.source == source.getServer() || source.source instanceof RconConsoleSource);
    }

    private static int run(CommandContext<CommandSourceStack> context, boolean move) {
        CommandSourceStack source = context.getSource();
        if (!trusted(source) || !source.getServer().isSameThread()) {
            return 0;
        }
        UUID player = uuid(StringArgumentType.getString(context, "uuid"));
        UUID request = uuid(StringArgumentType.getString(context, "request"));
        if (player == null || request == null) {
            return 0;
        }

        Result result;
        try {
            long expires = move ? LongArgumentType.getLong(context, "expires") : 0L;
            result = execute(source.getServer(), player, request, expires, move);
        } catch (IOException | RuntimeException error) {
            LOGGER.warn("Spawn teleport could not confirm request {}", request, error);
            result = Result.of("unknown");
        }

        JsonObject response = new JsonObject();
        response.addProperty("api", 1);
        response.addProperty("game", GAME);
        response.addProperty("uuid", player.toString());
        response.addProperty("request", request.toString());
        response.addProperty("state", result.state());
        if (result.savedAt() > 0) {
            response.addProperty("saved_at", result.savedAt());
        }
        source.sendSuccess(() -> Component.literal("COINTSPAWN " + response), false);
        return result.state().equals("moved") ? 1 : 0;
    }

    private static Result execute(MinecraftServer server, UUID player, UUID request, long expires, boolean move) throws IOException {
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) {
            Result confirmed = receipt(online.getPersistentData(), request);
            return confirmed != null ? confirmed : Result.of(move ? "online" : "absent");
        }

        Path file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player + ".dat");
        if (Files.notExists(file)) {
            return Files.exists(file.resolveSibling(file.getFileName() + "_old"))
                    ? Result.of("unknown") : Result.of(move ? "no_data" : "absent");
        }
        CompoundTag data = read(file);
        CompoundTag forgeData = data.getCompound("ForgeData");
        Result confirmed = receipt(forgeData, request);
        if (confirmed != null || !move) {
            return confirmed == null ? Result.of("absent") : confirmed;
        }

        long now = Instant.now().getEpochSecond();
        if (now >= expires || expires > now + 30) {
            return Result.of("expired");
        }
        if (!ClusterTestModule.canEditLocalOfflinePlayerData()) {
            return Result.of("unsupported_cluster");
        }
        if (server.getPlayerList().getPlayers().stream()
                .anyMatch(viewer -> viewer.containerMenu instanceof InvViewMenu menu
                        && menu.offline() && menu.editable() && player.equals(menu.targetId()))) {
            return Result.of("busy");
        }
        if (data.contains("RootVehicle") || data.contains("Riding")) {
            return Result.of("mounted");
        }
        if (data.contains("Health", Tag.TAG_ANY_NUMERIC) && data.getFloat("Health") <= 0.0F) {
            return Result.of("dead");
        }
        if (forgeData.getCompound(Player.PERSISTED_NBT_TAG).getCompound(RECEIPT).getLong("at") + 3600 > now) {
            return Result.of("cooldown");
        }

        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        if (!overworld.getWorldBorder().isWithinBounds(spawn)) {
            return Result.of("invalid_spawn");
        }
        data.putString("Dimension", overworld.dimension().location().toString());
        data.put("Pos", vector(spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D));
        data.put("Motion", vector(0, 0, 0));
        data.putFloat("FallDistance", 0.0F);
        data.putBoolean("FallFlying", false);
        data.putShort("SleepTimer", (short) 0);
        data.putBoolean("OnGround", false);

        CompoundTag persistent = forgeData.getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag marker = new CompoundTag();
        marker.putString("id", request.toString());
        marker.putLong("at", now);
        persistent.put(RECEIPT, marker);
        forgeData.put(Player.PERSISTED_NBT_TAG, persistent);
        data.put("ForgeData", forgeData);
        if (!save(file, data, expires)) {
            return Result.of("expired");
        }

        CompoundTag saved = read(file);
        Result verified = receipt(saved.getCompound("ForgeData"), request);
        if (verified == null || !data.get("Pos").equals(saved.get("Pos"))
                || !data.getString("Dimension").equals(saved.getString("Dimension"))) {
            return Result.of("unknown");
        }
        return verified;
    }

    private static Result receipt(CompoundTag forgeData, UUID request) {
        CompoundTag marker = forgeData.getCompound(Player.PERSISTED_NBT_TAG).getCompound(RECEIPT);
        long at = marker.getLong("at");
        return at > 0 && request.toString().equals(marker.getString("id")) ? new Result("moved", at) : null;
    }

    private static ListTag vector(double x, double y, double z) {
        ListTag values = new ListTag();
        values.add(DoubleTag.valueOf(x));
        values.add(DoubleTag.valueOf(y));
        values.add(DoubleTag.valueOf(z));
        return values;
    }

    private static CompoundTag read(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > 16L * 1024L * 1024L) {
            throw new IOException("Player data is not a regular save of supported size");
        }
        try (InputStream input = Files.newInputStream(file)) {
            return NbtIo.readCompressed(input);
        }
    }

    private static boolean save(Path file, CompoundTag data, long expires) throws IOException {
        Path directory = file.getParent();
        Path staged = Files.createTempFile(directory, ".spawn-", ".tmp");
        Path backup = null;
        try {
            try (OutputStream output = Files.newOutputStream(staged)) {
                NbtIo.writeCompressed(data, output);
            }
            force(staged);
            backup = Files.createTempFile(directory, ".spawn-backup-", ".tmp");
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            force(backup);
            if (Instant.now().getEpochSecond() >= expires) {
                return false;
            }
            Files.move(backup, file.resolveSibling(file.getFileName() + "_old"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } finally {
            Files.deleteIfExists(staged);
            if (backup != null) {
                Files.deleteIfExists(backup);
            }
        }
    }

    private static void force(Path path) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
    }

    private static UUID uuid(String text) {
        try {
            UUID parsed = UUID.fromString(text);
            return parsed.toString().equals(text) ? parsed : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private record Result(String state, long savedAt) {
        private static Result of(String state) {
            return new Result(state, 0);
        }
    }
}
