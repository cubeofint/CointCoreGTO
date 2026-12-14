package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material;
import Crazer.cubeofinterest.cointcoregto.HubReactorScores.*;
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
    // Keep v1 hand-ins usable for profiles which have not yet received the rankings UI.
    private static final SimpleChannel SCORES = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":project_scores"), () -> VERSION,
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
            SCORES.registerMessage(0, Query.class, Query::encode, Query::decode, HubReactorNetwork::query,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            SCORES.registerMessage(1, Report.class, Report::encode, Report::decode, HubReactorNetwork::report,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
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

    public record Query(UUID window, Tab tab, int scope, int page) {
        public Query {
            if (scope < 0 || scope > HubReactorScores.BOTH || page < 0 || page > 4000
                    || (tab == Tab.MINE && page != 0)
                    || ((tab == Tab.MINE || tab == Tab.HISTORY) && scope != HubReactorScores.BOTH))
                throw new DecoderException("Invalid project statistics query");
        }
        void encode(FriendlyByteBuf b) {
            b.writeUUID(window);
            b.writeEnum(tab);
            b.writeByte(scope);
            b.writeVarInt(page);
        }
        static Query decode(FriendlyByteBuf b) {
            return new Query(b.readUUID(), b.readEnum(Tab.class), b.readByte(), b.readVarInt());
        }
    }

    public record Report(Query query, Page page) {
        public Report {
            if (page.materials().size() != (query.tab == Tab.MINE ? Material.values().length : 0)
                    || page.ranks().size() > HubReactorScores.SIZE || page.history().size() > HubReactorScores.SIZE
                    || page.count() < 0 || page.count() > 20000 || page.place() < 0 || page.deliveries() < 0)
                throw new DecoderException("Invalid project statistics page");
        }
        void encode(FriendlyByteBuf b) {
            query.encode(b);
            b.writeVarInt(page.count());
            b.writeVarInt(page.place());
            putCounts(b, page.scores());
            b.writeVarInt(page.deliveries());
            for (Counts v : page.materials()) putCounts(b, v);
            b.writeByte(page.ranks().size());
            for (Rank row : page.ranks()) {
                b.writeVarInt(row.place());
                b.writeUtf(row.name(), 64);
                putCounts(b, row.scores());
                b.writeBoolean(row.mine());
            }
            b.writeByte(page.history().size());
            for (Payment row : page.history()) {
                b.writeByte(row.side());
                b.writeByte(row.material());
                b.writeByte(row.amount());
                b.writeLong(row.time());
                b.writeUtf(row.team(), 64);
            }
        }
        private static void putCounts(FriendlyByteBuf b, Counts v) {
            b.writeVarInt(v.normal());
            b.writeVarInt(v.expert());
        }
        private static Counts counts(FriendlyByteBuf b) {
            int n = b.readVarInt(), e = b.readVarInt();
            if (n < 0 || n > 50000 || e < 0 || e > 50000) throw new DecoderException("Invalid scores");
            return new Counts(n, e);
        }
        private static int size(FriendlyByteBuf b) {
            int n = b.readUnsignedByte();
            if (n > HubReactorScores.SIZE) throw new DecoderException("Oversized leaderboard");
            return n;
        }
        static Report decode(FriendlyByteBuf b) {
            var query = Query.decode(b);
            int total = b.readVarInt(), place = b.readVarInt();
            Counts scores = counts(b);
            int deliveries = b.readVarInt();
            List<Counts> materials = new ArrayList<>();
            if (query.tab == Tab.MINE) for (Material ignored : Material.values()) materials.add(counts(b));
            List<Rank> ranks = new ArrayList<>();
            for (int i = size(b); i > 0; i--)
                ranks.add(new Rank(b.readVarInt(), b.readUtf(64), counts(b), b.readBoolean()));
            List<Payment> history = new ArrayList<>();
            for (int i = size(b); i > 0; i--) {
                int side = b.readByte(), mat = b.readByte(), count = b.readByte();
                if (side < 0 || side > 1 || mat < 0 || mat >= Material.values().length || count < 1 || count > 64)
                    throw new DecoderException("Invalid delivery history");
                history.add(new Payment(side, mat, count, b.readLong(), b.readUtf(64)));
            }
            return new Report(query, new Page(total, place, scores, deliveries, materials, ranks, history));
        }
    }

    public static boolean supportsScores(net.minecraft.network.Connection connection) {
        return SCORES.isRemotePresent(connection);
    }

    public static void request(Query query) { SCORES.sendToServer(query); }

    private static void report(Report report, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var connection = ctx.getNetworkManager();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHubReactor.receive(connection, report)));
        ctx.setPacketHandled(true);
    }

    private static void query(Query query, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var player = ctx.getSender();
        if (player != null) ctx.enqueueWork(() -> {
            var service = HubReactor.get(player.server);
            if (service != null && player.connection.connection == ctx.getNetworkManager()
                    && player.connection.connection.isConnected() && player.server.getPlayerList().getPlayer(player.getUUID()) == player)
                service.views.stats(player, service, query);
        });
        ctx.setPacketHandled(true);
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
        long nextStats;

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

        void stats(ServerPlayer player, HubReactor service, Query query) {
            Window w = windows.get(player);
            long now = service.clock();
            var plan = service.progress();
            if (w == null || !w.token.equals(query.window) || w.expires <= now || w.nextStats > now
                    || plan == null || !w.project.equals(plan.site.id()) || !supportsScores(player.connection.connection)) return;
            w.nextStats = now + 3;
            var board = service.standings();
            if (board == null) return;
            Page page = board.page(player.getUUID(), query.tab, query.scope, query.page, id -> {
                var online = player.server.getPlayerList().getPlayer(id);
                if (online != null) return online.getGameProfile().getName();
                var cache = player.server.getProfileCache();
                if (cache != null) {
                    var profile = cache.get(id);
                    if (profile.isPresent()) return profile.get().getName();
                }
                return "Игрок · " + id.toString().substring(0, 6);
            });
            SCORES.send(PacketDistributor.PLAYER.with(() -> player), new Report(query, page));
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
