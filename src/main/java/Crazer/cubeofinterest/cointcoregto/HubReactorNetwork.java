package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor;
import io.netty.handler.codec.DecoderException;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HubReactorNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":world_project"), () -> VERSION,
            HubReactorNetwork::compatible, HubReactorNetwork::compatible);

    private HubReactorNetwork() {}

    private static boolean compatible(String v) {
        return VERSION.equals(v) || NetworkRegistry.ABSENT.version().equals(v);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0, Frame.class, Frame::encode, Frame::decode, HubReactorNetwork::show,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(1, Action.class, Action::encode, Action::decode, HubReactorNetwork::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
        });
    }

    public record Row(int normal, int expert, int stock) {
        public int amount(int side) { return side == 0 ? normal : expert; }
    }

    public record Frame(UUID window, int sequence, boolean open, int side, boolean demo, boolean paused,
                        boolean online, List<Row> rows, String blocked, String notice) {
        public Frame {
            rows = List.copyOf(rows);
            if (side < -1 || side > 1 || sequence < 0 || rows.size() != Material.values().length)
                throw new DecoderException("Invalid project");
            for (Material m : Material.values()) {
                Row r = rows.get(m.ordinal());
                if (r.normal < 0 || r.expert < 0 || r.stock < 0 || r.normal > m.goal(demo) || r.expert > m.goal(demo))
                    throw new DecoderException("Invalid project row");
            }
        }

        public int progress(int node) {
            int sum = 0;
            for (Material m : Material.values()) sum += 2000 * rows.get(m.ordinal()).amount(node) / m.goal(demo);
            return sum;
        }

        public int overall() { return (progress(0) + progress(1)) / 2; }

        public int limit(int index) {
            if (side < 0 || paused || !online) return 0;
            Row r = rows.get(index);
            return Math.min(64, Math.min(r.stock, Material.values()[index].goal(demo) - r.amount(side)));
        }

        void encode(FriendlyByteBuf b) {
            b.writeUUID(window);
            b.writeVarInt(sequence);
            b.writeBoolean(open);
            b.writeByte(side);
            b.writeBoolean(demo);
            b.writeBoolean(paused);
            b.writeBoolean(online);
            for (Row r : rows) {
                b.writeVarInt(r.normal);
                b.writeVarInt(r.expert);
                b.writeVarInt(r.stock);
            }
            b.writeUtf(blocked, 192);
            b.writeUtf(notice, 192);
        }

        static Frame decode(FriendlyByteBuf b) {
            UUID id = b.readUUID();
            int seq = b.readVarInt();
            boolean open = b.readBoolean();
            int side = b.readByte();
            boolean demo = b.readBoolean(), paused = b.readBoolean(), online = b.readBoolean();
            List<Row> rows = new ArrayList<>();
            for (Material ignored : Material.values()) rows.add(new Row(b.readVarInt(), b.readVarInt(), b.readVarInt()));
            return new Frame(id, seq, open, side, demo, paused, online, rows, b.readUtf(192), b.readUtf(192));
        }
    }

    record Action(UUID window, int sequence, int index, int amount) {
        Action {
            if (sequence < 0 || index < -1 || index >= Material.values().length
                    || (index == -1 ? amount != 0 : amount < 1 || amount > 64))
                throw new DecoderException("Invalid project action");
        }

        void encode(FriendlyByteBuf b) {
            b.writeUUID(window);
            b.writeVarInt(sequence);
            b.writeByte(index);
            b.writeByte(amount);
        }

        static Action decode(FriendlyByteBuf b) {
            return new Action(b.readUUID(), b.readVarInt(), b.readByte(), b.readUnsignedByte());
        }
    }

    public static void request(Frame view, int index, int amount) {
        CHANNEL.sendToServer(new Action(view.window, view.sequence, index, amount));
    }

    private static void show(Frame frame, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var connection = ctx.getNetworkManager();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHubReactor.receive(connection, frame)));
        ctx.setPacketHandled(true);
    }

    private static void handle(Action action, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var player = ctx.getSender();
        if (player != null) ctx.enqueueWork(() -> {
            var service = HubReactor.get(player.server);
            if (service != null && player.connection.connection == ctx.getNetworkManager()
                    && player.connection.connection.isConnected() && player.server.getPlayerList().getPlayer(player.getUUID()) == player)
                service.views.handle(player, service, action);
        });
        ctx.setPacketHandled(true);
    }

    static final class Window {
        final UUID token = UUID.randomUUID();
        final UUID project;
        int sequence;
        long expires;
        long nextPoll;

        Window(UUID project) { this.project = project; }

        boolean consume(Action action, long now) {
            if (!token.equals(action.window) || expires <= now) return false;
            if (action.index < 0) {
                if (now < nextPoll) return false;
                nextPoll = now + 15;
            } else {
                if (action.sequence != sequence) return false;
                sequence++;
            }
            expires = now + 400;
            return true;
        }
    }

    /** Accessed only by the server thread. Refreshes never query SQL or reopen a dismissed screen. */
    static final class Views {
        private final Map<ServerPlayer, Window> windows = new HashMap<>();

        void clean(long now) {
            windows.entrySet().removeIf(entry -> entry.getValue().expires <= now || entry.getKey().isRemoved());
        }

        boolean open(ServerPlayer player, HubReactor service) {
            var plan = service.progress();
            if (plan == null || !plan.site.gui() || player.connection == null
                    || !CHANNEL.isRemotePresent(player.connection.connection)) return false;
            var w = new Window(plan.site.id());
            w.expires = service.clock() + 400;
            windows.put(player, w);
            send(player, service, w, true, "");
            return true;
        }

        void handle(ServerPlayer player, HubReactor service, Action action) {
            Window w = windows.get(player);
            if (w == null || !w.consume(action, service.clock())) return;
            var plan = service.progress();
            if (plan == null || !w.project.equals(plan.site.id())) {
                windows.remove(player);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Проект сменился. Открой /project заново."));
                return;
            }
            String text = action.index < 0 ? "" : service.give(player, action.amount, Material.values()[action.index]);
            send(player, service, w, false, text);
        }

        void notify(ServerPlayer player, HubReactor service, String message) {
            Window w = windows.get(player);
            if (w != null && service.progress() != null && w.project.equals(service.progress().site.id()))
                send(player, service, w, false, message);
        }

        private void send(ServerPlayer player, HubReactor service, Window w, boolean open, String text) {
            var plan = service.progress();
            int side = service.settings.lobby() ? -1 : plan.side(service.settings.node());
            List<Row> rows = new ArrayList<>();
            for (Material m : Material.values()) {
                int count = side < 0 ? 0 : HubReactorEscrow.stock(player, m).count();
                rows.add(new Row(plan.total(0, m), plan.total(1, m), count));
            }
            var frame = new Frame(w.token, w.sequence, open, side, plan.site.demo(), plan.site.paused(),
                    service.fresh(), rows, service.blocked(player), text);
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), frame);
        }
    }
}
