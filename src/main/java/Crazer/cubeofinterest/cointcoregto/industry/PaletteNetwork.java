package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.HubReactorAdmin;
import io.netty.handler.codec.DecoderException;
import net.minecraft.commands.Commands;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Full mod only. The hub neither has the GT registry nor participates in this channel. */
public final class PaletteNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:project_materials"), () -> VERSION,
            PaletteNetwork::compatible, PaletteNetwork::compatible);
    private static final org.apache.logging.log4j.Logger LOG = LogManager.getLogger("CointCoreGTO:Palette");
    private static PaletteBook book = PaletteBook.EMPTY;
    private static Path file;
    private static boolean blocked;

    static boolean compatible(String v) { return VERSION.equals(v) || NetworkRegistry.ABSENT.version().equals(v); }

    public static void install(IEventBus mod) {
        mod.addListener(PaletteNetwork::setup);
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(PaletteNetwork::starting);
        bus.addListener(PaletteNetwork::stopped);
        bus.addListener(PaletteNetwork::login);
        bus.addListener(PaletteNetwork::commands);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            NET.registerMessage(0, Save.class, Save::write, Save::read, (save, supplier) -> {
                var ctx = supplier.get();
                var player = ctx.getSender();
                if (player != null) ctx.enqueueWork(() -> apply(player, save));
                ctx.setPacketHandled(true);
            }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            NET.registerMessage(1, Sync.class, Sync::write, Sync::read, (sync, supplier) -> {
                var ctx = supplier.get();
                ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> PaletteClient.receive(ctx.getNetworkManager(), sync)));
                ctx.setPacketHandled(true);
            }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    private static void starting(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        file = (server.isDedicatedServer() ? FMLPaths.CONFIGDIR.get() : server.getWorldPath(LevelResource.ROOT)
                .resolve("serverconfig")).resolve("cointcoregto/project_materials.json");
        blocked = false;
        book = PaletteBook.EMPTY;
        ProjectMaterial.publish(Map.of());
        try {
            var loaded = PaletteBook.read(file);
            ProjectMaterial.publish(PaletteCatalog.validate(loaded));
            book = loaded;
        } catch (IOException | RuntimeException bad) {
            blocked = true;
            LOG.error("Cannot load {}. Using stock materials. Editor disabled to protect the file.", file, bad);
        }
    }

    private static void stopped(ServerStoppedEvent event) {
        ProjectMaterial.publish(Map.of());
        file = null;
        book = PaletteBook.EMPTY;
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("projectmaterials")
                .requires(s -> s.getEntity() instanceof ServerPlayer player && HubReactorAdmin.allowed(player))
                .executes(ctx -> open(ctx.getSource().getPlayerOrException())));
    }

    private static boolean connected(ServerPlayer p) {
        return p.connection != null && !p.hasDisconnected() && p.server.getPlayerList().getPlayer(p.getUUID()) == p
                && NET.isRemotePresent(p.connection.connection);
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && connected(p)) send(p, "", "");
    }

    private static int open(ServerPlayer p) {
        if (!HubReactorAdmin.allowed(p)) return 0;
        if (!connected(p) || blocked) {
            p.sendSystemMessage(Component.literal(blocked ? "Не удалось прочитать project_materials.json. Проверьте журнал."
                    : "Для редактора обновите CointCoreGTO на клиенте."));
            return 0;
        }
        send(p, ProjectWorks.PRESS.id, "");
        return 1;
    }

    private static void send(ServerPlayer p, String open, String message) {
        NET.send(PacketDistributor.PLAYER.with(() -> p), new Sync(book.encode(), open, message));
    }

    private static void apply(ServerPlayer p, Save save) {
        if (!connected(p) || file == null || blocked || !HubReactorAdmin.allowed(p)) return;
        try {
            if (StructureForms.active(save.machine)!=null) {
                send(p,save.machine,"Сервер использует свою форму. Выдели её через /projectshape.");
                return;
            }
            var next = book.apply(save.revision, save.machine, PaletteCatalog.defaults(save.machine), save.draft);
            if (next == book) {
                send(p, save.machine, "Изменений нет.");
                return;
            }
            var prepared = PaletteCatalog.validate(next);
            next.write(file);
            ProjectMaterial.publish(prepared);
            book = next;
            LOG.info("Player {} applied palette {} revision {}", p.getUUID(), save.machine, book.revision());
        } catch (IllegalArgumentException bad) {
            send(p, save.machine, bad.getMessage());
            return;
        } catch (IOException | RuntimeException bad) {
            LOG.error("Cannot save palette {}", file, bad);
            send(p, save.machine, "Не удалось сохранить. Проверьте журнал сервера.");
            return;
        }
        for (var other : p.server.getPlayerList().getPlayers()) {
            if (other != p && connected(other)) send(other, "", "");
        }
        send(p, save.machine, "Схема обновлена. Блоки в мире сохранены.");
    }

    static void save(long revision, String machine, Map<Character,String> draft) {
        NET.sendToServer(new Save(revision, machine, draft));
    }

    record Save(long revision, String machine, Map<Character,String> draft) {
        void write(FriendlyByteBuf b) {
            b.writeLong(revision);
            b.writeUtf(machine, 48);
            b.writeByte(draft.size());
            draft.forEach((code, id) -> {
                b.writeByte(code);
                b.writeUtf(id, PaletteBook.ID_LENGTH);
            });
        }
        static Save read(FriendlyByteBuf b) {
            long revision = b.readLong();
            String machine = b.readUtf(48);
            int size = b.readUnsignedByte();
            if (size < 1 || size > PaletteBook.MAX_ROWS || revision < 0) throw new DecoderException("Bad palette size");
            var rows = new LinkedHashMap<Character,String>();
            for (int i = 0; i < size; i++) {
                char code = (char)b.readUnsignedByte();
                if (code < 'A' || code > 'Z' || rows.put(code, b.readUtf(PaletteBook.ID_LENGTH)) != null)
                    throw new DecoderException("Bad palette slot");
            }
            if (b.isReadable()) throw new DecoderException("Trailing data in palette");
            return new Save(revision, machine, Map.copyOf(rows));
        }
    }

    record Sync(String book, String open, String message) {
        void write(FriendlyByteBuf b) {
            b.writeUtf(book, PaletteBook.MAX_TEXT).writeUtf(open, 48).writeUtf(message, 512);
        }
        static Sync read(FriendlyByteBuf b) {
            var sync = new Sync(b.readUtf(PaletteBook.MAX_TEXT), b.readUtf(48), b.readUtf(512));
            if (b.isReadable()) throw new DecoderException("Trailing palette data");
            return sync;
        }
    }
}
