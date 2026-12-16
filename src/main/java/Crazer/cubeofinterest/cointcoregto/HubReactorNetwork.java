package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material;
import Crazer.cubeofinterest.cointcoregto.HubReactorGridNetwork.Kind;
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
    private static final String VERSION = "3";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":world_project"), () -> VERSION,
            HubReactorNetwork::compatible, HubReactorNetwork::compatible);
    // Rules v4 include the stage gate. A client reading an older manifest must update before joining.
    private static final SimpleChannel SCORES = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":project_scores"), () -> VERSION,
            HubReactorNetwork::compatible, HubReactorNetwork::compatible);
    private static final SimpleChannel CHAIN = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":project_chain"), () -> VERSION,
            HubReactorNetwork::compatible, HubReactorNetwork::compatible);

    private static final SimpleChannel LAUNCH = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":project_launch"), () -> VERSION,
            HubReactorNetwork::compatible, HubReactorNetwork::compatible);
    // The SQL limit applies even when the daily quota panel is unavailable.
    private static final SimpleChannel DAILY = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse(CointCoreGTO.MODID + ":project_daily"), () -> VERSION,
            HubReactorNetwork::compatible, HubReactorNetwork::compatible);

    static boolean supportsDaily(ServerPlayer player) {
        return DAILY.isRemotePresent(player.connection.connection);
    }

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
            CHAIN.registerMessage(0, Directory.class, Directory::encode, Directory::decode, HubReactorNetwork::directory,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            LAUNCH.registerMessage(0, Broadcast.class, Broadcast::encode, Broadcast::decode, HubReactorNetwork::launch,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            DAILY.registerMessage(0, Directory.class, Directory::encode, Directory::decode, HubReactorNetwork::directory,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            DAILY.registerMessage(1, Broadcast.class, Broadcast::encode, Broadcast::decode, HubReactorNetwork::launch,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    static final class DailyWire {
        static void write(FriendlyByteBuf b,HubReactorQuota.View q) {
            b.writeVarInt(q.used()).writeVarInt(q.limit()).writeByte(q.percent()).writeBoolean(q.team()).writeBoolean(q.changed());
        }

        static HubReactorQuota.View read(FriendlyByteBuf b) {
            return new HubReactorQuota.View(b.readVarInt(),b.readVarInt(),b.readUnsignedByte(),b.readBoolean(),b.readBoolean());
        }
    }

    public record Row(int normal, int expert, int stock, HubReactorQuota.View quota) {
        public Row(int normal,int expert,int stock) { this(normal,expert,stock,null); }
        public int amount(int side) { return side == 0 ? normal : expert; }
    }

    public record Frame(UUID window, int sequence, boolean open, int side, boolean demo, boolean paused,
                        boolean online, List<Row> rows, String blocked, String notice, HubReactorChain project,
                        HubReactorRules rules) {
        public Frame(UUID window, int sequence, boolean open, int side, boolean demo, boolean paused,
                     boolean online, List<Row> rows, String blocked, String notice, HubReactorChain project) {
            this(window,sequence,open,side,demo,paused,online,rows,blocked,notice,project,HubReactorRules.defaults(demo));
        }
        public Frame(UUID window, int sequence, boolean open, int side, boolean demo, boolean paused,
                     boolean online, List<Row> rows, String blocked, String notice) {
            this(window,sequence,open,side,demo,paused,online,rows,blocked,notice,HubReactorChain.REACTOR);
        }
        public Frame {
            rows = List.copyOf(rows);
            if (side < -1 || side > 1 || sequence < 0 || rows.size() != rules.bill(project).size())
                throw new DecoderException("Invalid project");
            for (int i=0;i<rows.size();i++) {
                var m=rules.bill(project).get(i);
                Row r=rows.get(i);
                if (r.normal < 0 || r.expert < 0 || r.stock < 0 || r.normal > m.goal(0) || r.expert > m.goal(1))
                    throw new DecoderException("Invalid project row");
            }
        }

        public boolean phased() { return project == HubReactorChain.REACTOR && rules.phased(); }
        private int total(int side, int index) { return rows.get(index).amount(side); }
        public int phase() { return phased() ? HubReactorPhase.active(rules.bill(project), this::total) : -1; }
        public int phaseProgress(int index, int node) {
            return HubReactorPhase.ALL.get(index).fraction(rules.bill(project), node, this::total);
        }
        public boolean accepting(int i) {
            var m = rules.bill(project).get(i);
            return !m.resonance() && (!phased() || m.phase().ordinal() == phase());
        }
        public int progress(int node) {
            if (phased()) return HubReactorPhase.progress(rules.bill(project), node, this::total);
            int sum = 0;
            for (int i=0;i<rows.size();i++)
                sum+=(int)(10000L*rows.get(i).amount(node)/rules.bill(project).get(i).goal(node));
            return sum/rows.size();
        }

        public int overall() { return (progress(0) + progress(1)) / 2; }

        public int limit(int index) {
            if (side < 0 || paused || !online || !accepting(index)) return 0;
            Row r = rows.get(index);
            return Math.min(r.quota==null?64:Math.min(64,r.quota.left()),
                    Math.min(r.stock, rules.bill(project).get(index).goal(side) - r.amount(side)));
        }

        void encode(FriendlyByteBuf b) {
            b.writeUUID(window);
            b.writeVarInt(sequence);
            b.writeBoolean(open);
            if (!rules.equals(HubReactorRules.defaults(demo))) {
                b.writeByte(127);
                b.writeUtf(rules.serialize(),HubReactorRules.MAX_BYTES);
            }
            boolean daily=rows.stream().anyMatch(r->r.quota!=null);
            b.writeByte(daily?side+16:side);
            b.writeBoolean(demo);
            b.writeBoolean(paused);
            b.writeBoolean(online);
            for (Row r : rows) {
                b.writeVarInt(r.normal);
                b.writeVarInt(r.expert);
                b.writeVarInt(r.stock);
                if (daily) b.writeNullable(r.quota,DailyWire::write);
            }
            b.writeUtf(blocked, 192);
            b.writeUtf(notice, 192);
        }

        static Frame decode(FriendlyByteBuf b) {
            return decode(b, HubReactorChain.REACTOR);
        }
        static Frame decode(FriendlyByteBuf b, HubReactorChain project) {
            UUID id = b.readUUID();
            int seq = b.readVarInt();
            boolean open = b.readBoolean();
            int side = b.readByte();
            HubReactorRules config=null;
            if (side==127) {
                config=HubReactorRules.parse(b.readUtf(HubReactorRules.MAX_BYTES));
                side=b.readByte();
            }
            boolean daily=side==16 || side==17;
            if (daily) side-=16;
            boolean demo = b.readBoolean(), paused = b.readBoolean(), online = b.readBoolean();
            List<Row> rows = new ArrayList<>();
            for (var ignored:(config==null?HubReactorRules.defaults(demo):config).bill(project))
                rows.add(new Row(b.readVarInt(), b.readVarInt(), b.readVarInt(),daily?b.readNullable(DailyWire::read):null));
            return new Frame(id, seq, open, side, demo, paused, online, rows, b.readUtf(192), b.readUtf(192),project,
                    config==null?HubReactorRules.defaults(demo):config);
        }
    }

    // Archive tokens can request statistics only. Action packets must carry the active window token.
    public record Directory(Frame current, boolean started, List<UUID> archive, UUID replaces) {
        public Directory {
            archive = List.copyOf(archive);
            if (archive.size() != current.project.ordinal() || (!started && current.project != HubReactorChain.REACTOR))
                throw new DecoderException("Invalid project chain");
        }
        void encode(FriendlyByteBuf b) {
            b.writeEnum(current.project);
            b.writeBoolean(started);
            b.writeUUID(replaces);
            current.encode(b);
            for (UUID id : archive) b.writeUUID(id);
        }
        static Directory decode(FriendlyByteBuf b) {
            var stage = b.readEnum(HubReactorChain.class);
            boolean started = b.readBoolean();
            UUID replaces = b.readUUID();
            var current = Frame.decode(b, stage);
            List<UUID> ids = new ArrayList<>();
            for (int i = 0; i < stage.ordinal(); i++) ids.add(b.readUUID());
            return new Directory(current,started,ids,replaces);
        }
        public HubReactorChain.State state(HubReactorChain stage) {
            return stage.state(started ? current.project : null, current.overall() == 10000, current.paused);
        }
        public Frame detail(HubReactorChain stage) {
            if (!started || stage.ordinal() > current.project.ordinal()) return null;
            if (stage == current.project) return current;
            List<Row> rows = new ArrayList<>();
            for (var mat:current.rules.bill(stage)) {
                rows.add(new Row(mat.normal(),mat.expert(),0));
            }
            return new Frame(archive.get(stage.ordinal()),0,false,current.side,current.demo,false,
                    current.online,rows,"Архив","",stage,current.rules);
        }
    }

    private static void directory(Directory directory, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var connection = ctx.getNetworkManager();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHubReactor.receive(connection, directory)));
        ctx.setPacketHandled(true);
    }

    // One atomic refresh. A countdown must never get attached to a different project window.
    public record Broadcast(Directory data, boolean watch, int position, String player, int side) {
        public Broadcast {
            if (!data.started() || (data.current.project == HubReactorChain.REACTOR && data.current.overall() != 10000)
                    || (watch && !data.current.open) || position < -HubReactorLaunch.COUNTDOWN
                    || position > HubReactorLaunch.DURATION || side < 0 || side > 2)
                throw new DecoderException("Invalid reactor launch");
        }
        static Broadcast of(Directory data, boolean watch, HubReactorLaunch launch) {
            if (launch != null && launch.waiting()) throw new IllegalStateException("Reactor is awaiting construction");
            return launch == null ? new Broadcast(data,watch,HubReactorLaunch.DURATION,"",0)
                    : new Broadcast(data,watch,launch.position(),launch.player(),launch.side());
        }
        void encode(FriendlyByteBuf b) {
            data.encode(b);
            b.writeBoolean(watch);
            b.writeInt(position);
            b.writeUtf(player,32);
            b.writeByte(side);
        }
        static Broadcast decode(FriendlyByteBuf b) {
            return new Broadcast(Directory.decode(b),b.readBoolean(),b.readInt(),b.readUtf(32),b.readByte());
        }
    }

    private static void launch(Broadcast packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var connection = ctx.getNetworkManager();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHubReactor.receive(connection, packet)));
        ctx.setPacketHandled(true);
    }

    record Action(UUID window, int sequence, int index, int amount) {
        Action {
            if (sequence < 0 || index < -1 || index >= HubReactorMaterial.TOTAL_LIMIT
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
            if (scope < 0 || scope > HubReactorScores.BOTH || page < 0 || page > (HubReactorScores.MAX_ENTRIES-1)/HubReactorScores.SIZE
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
            if (page.materials().size()>HubReactorMaterial.TOTAL_LIMIT || (query.tab==Tab.MINE)==page.materials().isEmpty()
                    || page.ranks().size() > HubReactorScores.SIZE || page.history().size() > HubReactorScores.SIZE
                    || page.count() < 0 || page.count() > HubReactorScores.MAX_ENTRIES || page.place() < 0 || page.deliveries() < 0)
                throw new DecoderException("Invalid project statistics page");
        }
        void encode(FriendlyByteBuf b) {
            query.encode(b);
            b.writeVarInt(page.count());
            b.writeVarInt(page.place());
            putCounts(b, page.scores());
            if (query.tab==Tab.MINE && page.materials().size()!=Material.values().length) {
                b.writeVarInt(-1);
                b.writeByte(page.materials().size());
            }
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
                if (row.amount()<=64) b.writeByte(row.amount());
                else { b.writeByte(-1); b.writeVarInt(row.amount()); }
                b.writeLong(row.time());
                b.writeUtf(row.team(), 64);
            }
        }
        private static void putCounts(FriendlyByteBuf b, Counts v) {
            b.writeVarInt(v.normal());
            b.writeVarInt(v.expert());
        }
        private static Counts counts(FriendlyByteBuf b) {
            return counts(b,50000);
        }
        private static Counts counts(FriendlyByteBuf b,int max) {
            int n = b.readVarInt(), e = b.readVarInt();
            if (n < 0 || n > max || e < 0 || e > max) throw new DecoderException("Invalid scores");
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
            if (query.tab==Tab.MINE) {
                int n=Material.values().length;
                if (deliveries==-1) {
                    n=b.readUnsignedByte();
                    if (n<1 || n>HubReactorMaterial.TOTAL_LIMIT) throw new DecoderException("Invalid project statistics");
                    deliveries=b.readVarInt();
                }
                for (int i=0;i<n;i++) materials.add(counts(b,HubReactorRules.CAP));
            }
            List<Rank> ranks = new ArrayList<>();
            for (int i = size(b); i > 0; i--)
                ranks.add(new Rank(b.readVarInt(), b.readUtf(64), counts(b), b.readBoolean()));
            List<Payment> history = new ArrayList<>();
            for (int i = size(b); i > 0; i--) {
                int side = b.readByte(), mat = b.readByte(), count = b.readByte();
                boolean bulk = count == -1;
                if (bulk) count=b.readVarInt();
                if (side < 0 || side > 1 || mat < 0 || mat >= HubReactorMaterial.TOTAL_LIMIT
                        || count < (bulk ? 65 : 1) || count > (bulk ? HubReactorRules.CAP : 64))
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
        HubReactorRules rules;
        final List<UUID> archive = new ArrayList<>();
        int sequence;
        long expires;
        long nextPoll;
        long nextStats;
        long nextDispatch;
        long nextReplay;
        long nextZenith;
        long nextVote;
        boolean voting;
        long nextExpedition;
        boolean choosing;

        Window(UUID project) { this.project = project; }

        HubReactorPlan resolve(HubReactorPlan plan, UUID token) {
            if (plan == null || !plan.site.id().equals(project)) return null;
            if (this.token.equals(token)) return plan;
            int index = archive.indexOf(token);
            if (index < 0) return null;
            while (plan != null && plan.project.ordinal() > index) plan = plan.previous;
            return plan;
        }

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

        boolean dispatch(ServerPlayer player,HubReactor service,UUID token,boolean renew) {
            var w=windows.get(player);
            long tick=service.clock();
            if (w==null || w.expires<=tick || !w.token.equals(token)) return false;
            var plan=service.progress();
            if (plan==null || !plan.site.id().equals(w.project) || !plan.rules.equals(w.rules)) return false;
            if (renew) {
                if (tick<w.nextDispatch) return false;
                w.nextDispatch=tick+10;
                w.expires=tick+400;
            }
            return true;
        }

        boolean zenith(ServerPlayer player,HubReactor core,UUID token) {
            if (!dispatch(player,core,token,false)) return false;
            var w=windows.get(player);
            long tick=core.clock();
            if (w.nextZenith>tick+20) return false;
            w.nextZenith=Math.max(tick,w.nextZenith)+10;
            w.expires=tick+400;
            return true;
        }

        boolean replay(ServerPlayer player,HubReactor core,HubReactorReplayNetwork.Query query) {
            if (!dispatch(player,core,query.window(),false)) return false;
            var w=windows.get(player);
            long tick=core.clock();
            if (query.start()!=Long.MIN_VALUE) {
                // Allow opening a page and immediately choosing a row even at low TPS.
                if (w.nextReplay>tick+9) return false;
                w.nextReplay=Math.max(tick,w.nextReplay)+3;
            }
            w.expires=tick+400;
            return true;
        }

        boolean openReplay(ServerPlayer player,HubReactor core,long start) {
            var link=player.connection.connection;
            if (!HubReactorReplayNetwork.supported(link) || !HubReactorDispatchNetwork.supported(link)
                    || !HubReactorBuildNetwork.supported(link) || !CHAIN.isRemotePresent(link)
                    || !open(player,core)) return false;
            HubReactorReplayNetwork.show(player,windows.get(player).token,start);
            return true;
        }

        private boolean supported(ServerPlayer player,HubReactorPlan plan) {
            return plan==null || plan.rules.equals(HubReactorRules.defaults(plan.site.demo()))
                    || HubReactorAdminNetwork.supported(player.connection.connection);
        }

        boolean open(ServerPlayer player, HubReactor service) {
            var plan = service.progress();
            if (player.connection == null || !CHANNEL.isRemotePresent(player.connection.connection)
                    || (plan != null && !plan.site.gui()) || !supported(player,plan)) return false;
            if (!CHAIN.isRemotePresent(player.connection.connection)
                    && (plan == null || plan.project != HubReactorChain.REACTOR)) return false;
            replace(player, service, null, false);
            return true;
        }

        boolean watch(ServerPlayer player, HubReactor service) {
            if (player.connection == null || !CHANNEL.isRemotePresent(player.connection.connection)
                    || !LAUNCH.isRemotePresent(player.connection.connection) || !supported(player,service.progress())) return false;
            replace(player, service, null, true);
            return true;
        }

        private void replace(ServerPlayer player, HubReactor service, Window old, boolean watch) {
            var plan = service.progress();
            var w = new Window(plan == null ? null : plan.site.id());
            w.rules=plan==null?null:plan.rules;
            if (plan != null)
                for (int i = 0; i < plan.project.ordinal(); i++) w.archive.add(UUID.randomUUID());
            w.expires = service.clock() + 400;
            windows.put(player, w);
            send(player, service, w, old == null, "", old == null ? w.token : old.token, watch);
        }

        void handle(ServerPlayer player, HubReactor service, Action action) {
            Window w = windows.get(player);
            if (w == null || !w.consume(action, service.clock())) return;
            var plan = service.progress();
            if (!java.util.Objects.equals(w.project, plan == null ? null : plan.site.id()) || plan!=null && !plan.rules.equals(w.rules)) {
                if (plan != null && plan.site.gui() && CHAIN.isRemotePresent(player.connection.connection)) {
                    replace(player, service, w, false);
                    return;
                }
                windows.remove(player);
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Проект сменился. Открой /project заново."));
                return;
            }
            String text = action.index < 0 || plan == null || action.index>=plan.rows.size() ? "" : service.give(player, action.amount, plan.rows.get(action.index));
            send(player, service, w, false, text, w.token, false);
        }

        void notify(ServerPlayer player, HubReactor service, String message) {
            Window w = windows.get(player);
            if (w != null && service.progress() != null && service.progress().site.id().equals(w.project))
                send(player, service, w, false, message, w.token, false);
        }

        boolean expedition(ServerPlayer player, HubReactor service) {
            if (!HubReactorExpedition.enabled() || player.connection == null || !HubReactorExpeditionNetwork.supported(player.connection.connection)
                    || !CHAIN.isRemotePresent(player.connection.connection) || !open(player,service)) return false;
            cargo(player,service,windows.get(player),true);
            return true;
        }

        void expedition(ServerPlayer player, HubReactor service, HubReactorExpeditionNetwork.Request request) {
            if (!HubReactorExpedition.enabled()) return;
            Window w=windows.get(player);
            long now=service.clock();
            var plan=service.progress();
            if (w==null || !w.token.equals(request.window()) || w.expires<=now || plan==null
                    || !plan.site.id().equals(w.project) || !plan.gateBuilt() || w.choosing
                    || now<w.nextExpedition || request.sequence()!=w.sequence) return;
            var panel=service.expeditions.panel(player.getUUID());
            if (panel==null || !panel.mission().equals(request.mission())) return;
            w.nextExpedition=now+5;
            if (request.amount()==0 && panel.phase()==HubReactorExpedition.Phase.VOTE) {
                w.choosing=true;
                var route=HubReactorExpedition.ROUTES.get(request.index());
                service.expeditions.vote(player,request.mission(),route,ok -> {
                    w.choosing=false;
                    if (windows.get(player)==w && !player.isRemoved() && player.connection.connection.isConnected())
                        notify(player,service,ok ? "Голос учтён · "+route.title : "Голос не принят. Проверь время голосования.");
                });
            } else if (request.amount()>0 && panel.phase()==HubReactorExpedition.Phase.LOAD
                    && request.index()<panel.size() && plan.rules.equals(w.rules)
                    && w.rules.bill(panel.route()).equals(panel.rules().bill(panel.route()))
                    && w.consume(new Action(w.token,request.sequence(),request.index(),request.amount()),now)) {
                var mat=panel.rules().bill(panel.route()).get(request.index());
                String message=service.give(player,request.amount(),mat,request.mission());
                send(player,service,w,false,message,w.token,false);
            }
        }

        boolean energy(ServerPlayer player, HubReactor service) {
            if (player.connection == null || !HubReactorGridNetwork.supported(player.connection.connection)
                    || !CHAIN.isRemotePresent(player.connection.connection) || !open(player,service)) return false;
            grid(player,service,windows.get(player),Kind.OPEN);
            return true;
        }

        private void grid(ServerPlayer player, HubReactor service, Window w, Kind kind) {
            HubReactorGridNetwork.send(player,new HubReactorGridNetwork.Update(w.token,kind,
                    service.grid.panel(player.getUUID())));
        }

        void vote(ServerPlayer player, HubReactor service, HubReactorGridNetwork.Vote vote) {
            var w = windows.get(player);
            var plan = service.progress();
            long now = service.clock();
            if (w == null || !w.token.equals(vote.window()) || w.expires <= now || plan == null
                    || !plan.site.id().equals(w.project) || w.voting) return;
            if (now < w.nextVote) {
                grid(player,service,w,Kind.REJECTED);
                return;
            }
            w.voting = true;
            w.nextVote = now + 5;
            service.grid.vote(player,vote.round(),vote.choice(),ok -> {
                w.voting = false;
                if (windows.get(player) == w && !player.isRemoved() && player.connection.connection.isConnected())
                    grid(player,service,w,ok ? Kind.SAVED : Kind.REJECTED);
            });
        }

        void stats(ServerPlayer player, HubReactor service, Query query) {
            Window w = windows.get(player);
            long now = service.clock();
            if (w == null || w.expires <= now || w.nextStats > now || !supportsScores(player.connection.connection)) return;
            var plan = w.resolve(service.progress(), query.window);
            if (plan == null || !plan.rules.equals(w.rules)) return;
            w.nextStats = now + 3;
            var board = service.standings(plan);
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

        private void send(ServerPlayer player, HubReactor service, Window w, boolean open, String text, UUID replaces, boolean watch) {
            var plan = service.progress();
            if (!supported(player,plan)) return;
            if (plan!=null && !plan.rules.equals(w.rules)) {
                replace(player,service,w,watch);
                return;
            }
            int side = service.settings.lobby() ? -1 : service.settings.defaultGame().equals(service.settings.node()) ? 0 : 1;
            List<Row> rows = new ArrayList<>();
            var bill=plan==null?HubReactorRules.defaults(false).bill(HubReactorChain.REACTOR):plan.rows;
            var author=service.contributor(player);
            boolean daily=author!=null && supportsDaily(player);
            for (int i=0;i<bill.size();i++) {
                var m=bill.get(i);
                int count = side < 0 || plan == null || m.resonance() ? 0 : HubReactorEscrow.stock(player, m).count();
                rows.add(plan == null ? new Row(0,0,0) : new Row(plan.total(0, i), plan.total(1, i), count,
                        daily && !m.resonance()?service.quota(player.getUUID(),author,i):null));
            }
            var frame = new Frame(w.token, w.sequence, open, side, plan != null && plan.site.demo(), plan == null || plan.site.paused(),
                    service.fresh(), rows, service.blocked(player), text, plan == null ? HubReactorChain.REACTOR : plan.project,
                    plan==null ? HubReactorRules.defaults(false) : plan.rules);
            if (plan != null && plan.reactorBuilt() && !plan.waitingForSite() && LAUNCH.isRemotePresent(player.connection.connection))
                (daily?DAILY:LAUNCH).send(PacketDistributor.PLAYER.with(() -> player),
                        Broadcast.of(new Directory(frame, true, w.archive, replaces), watch, plan.launch));
            else if (CHAIN.isRemotePresent(player.connection.connection))
                (daily?DAILY:CHAIN).send(PacketDistributor.PLAYER.with(() -> player), new Directory(frame, plan != null, w.archive, replaces));
            else if (frame.project() == HubReactorChain.REACTOR)
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), frame);
            if (plan != null && plan.reactorBuilt() && HubReactorGridNetwork.supported(player.connection.connection))
                grid(player,service,w,Kind.SYNC);
            if (HubReactorExpedition.enabled() && plan != null && plan.gateBuilt()
                    && HubReactorExpeditionNetwork.supported(player.connection.connection))
                cargo(player,service,w,false);
        }

        private void cargo(ServerPlayer player,HubReactor service,Window w,boolean open) {
            var panel=service.expeditions.panel(player.getUUID());
            List<Integer> stocks=List.of();
            boolean current=HubReactorAdminNetwork.supported(player.connection.connection);
            if (panel!=null && !current && !panel.rules().equals(HubReactorRules.defaults(service.progress().site.demo()))) return;
            if (current && panel!=null && panel.phase()==HubReactorExpedition.Phase.LOAD)
                stocks=java.util.Collections.nCopies(panel.size(),0);
            HubReactorExpeditionNetwork.send(player,new HubReactorExpeditionNetwork.Update(w.token,open,panel,stocks));
        }
    }
}
