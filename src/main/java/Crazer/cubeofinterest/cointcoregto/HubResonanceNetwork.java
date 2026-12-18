package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubResonance;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubResonanceSettings;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubSmithy;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubRhythm;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubMusic;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubResonanceResults;
import Crazer.cubeofinterest.cointcoregto.HubResonanceSession.Pulse;
import Crazer.cubeofinterest.cointcoregto.HubResonanceSession.Results;
import Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.Profile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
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
import java.util.UUID;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubResonanceNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:hub_resonance"),()->"5",
            HubResonanceNetwork::compatible,HubResonanceNetwork::compatible);
    private static boolean compatible(String v) { return "5".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    private static final SimpleChannel EVENTS=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:umbra_event"),()->"1",
            v->"1".equals(v) || NetworkRegistry.ABSENT.version().equals(v),
            v->"1".equals(v) || NetworkRegistry.ABSENT.version().equals(v));
    record EventUpdate(HubUmbraEvent.View view,BlockPos destination) {
        void write(FriendlyByteBuf b) {
            b.writeEnum(view.kind());
            b.writeInt(view.age());
            b.writeVarInt(view.progress()).writeVarInt(view.mask()).writeVarInt(view.bank());
            b.writeNullable(destination,FriendlyByteBuf::writeBlockPos);
        }
        static EventUpdate read(FriendlyByteBuf b) {
            return new EventUpdate(new HubUmbraEvent.View(b.readEnum(HubUmbraEvent.Kind.class),b.readInt(),
                    b.readVarInt(),b.readVarInt(),b.readVarInt()),b.readNullable(FriendlyByteBuf::readBlockPos));
        }
    }
    static boolean showsEvents(ServerPlayer p) { return EVENTS.isRemotePresent(p.connection.connection); }
    static void event(ServerPlayer p,HubUmbraEvent.View view,BlockPos target) {
        if(showsEvents(p)) EVENTS.send(PacketDistributor.PLAYER.with(()->p),new EventUpdate(view,target));
    }
    // Optional, clientbound only. Older rhythm clients can still play during a rolling update.
    private static final SimpleChannel EFFECTS=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:umbra_pulse"),()->"1",
            v->"1".equals(v) || NetworkRegistry.ABSENT.version().equals(v),
            v->"1".equals(v) || NetworkRegistry.ABSENT.version().equals(v));
    record Meter(Pulse value,BlockPos reactor) {
        void write(FriendlyByteBuf b) {
            b.writeVarInt(value.charge()).writeVarInt(value.sharedMs()).writeVarInt(value.personalMs());
            b.writeVarInt(value.combo()).writeVarInt(value.best()).writeVarInt(value.bursts());
            b.writeNullable(reactor,FriendlyByteBuf::writeBlockPos);
        }
        static Meter read(FriendlyByteBuf b) {
            return new Meter(new Pulse(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt()),b.readNullable(FriendlyByteBuf::readBlockPos));
        }
    }
    static void sendPulse(ServerPlayer p,Pulse value,BlockPos reactor) {
        if (EFFECTS.isRemotePresent(p.connection.connection))
            EFFECTS.send(PacketDistributor.PLAYER.with(()->p),new Meter(value,reactor));
    }
    static void report(ServerPlayer p,Results result) {
        if (EFFECTS.isRemotePresent(p.connection.connection))
            EFFECTS.send(PacketDistributor.PLAYER.with(()->p),result);
        else p.sendSystemMessage(Component.literal("Умбра · Кристаллы "+result.crystals()+" · Лучшая серия "+result.best()));
    }
    public static boolean supported(Connection c) { return c!=null && CHANNEL.isRemotePresent(c); }
    private HubResonanceNetwork() {}

    public record State(BlockPos center, Direction facing, boolean charging, boolean open, long remainingMs,
                        int active, int factor, int next, int total, int goal, int personal, String phase) {
        void write(FriendlyByteBuf b) {
            b.writeNullable(center,FriendlyByteBuf::writeBlockPos);
            b.writeEnum(facing==null?Direction.SOUTH:facing);
            b.writeBoolean(charging); b.writeBoolean(open); b.writeVarLong(remainingMs);
            b.writeVarInt(active); b.writeVarInt(factor); b.writeVarInt(next); b.writeVarInt(total);
            b.writeVarInt(goal); b.writeVarInt(personal); b.writeUtf(phase,80);
        }
        static State read(FriendlyByteBuf b) {
            return new State(b.readNullable(FriendlyByteBuf::readBlockPos), b.readEnum(Direction.class),
                    b.readBoolean(),b.readBoolean(),b.readVarLong(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readUtf(80));
        }
    }

    private record Settings(long revision,String times,String minutes,String factors) {
        Settings(long rev,HubResonanceRules rules) { this(rev,rules.times(),""+rules.minutes(),rules.factors()); }
        HubResonanceRules rules() { return HubResonanceRules.parse(times,minutes,factors); }
        void write(FriendlyByteBuf b) { b.writeLong(revision); b.writeUtf(times,48); b.writeUtf(minutes,4); b.writeUtf(factors,48); }
        static Settings read(FriendlyByteBuf b) { return new Settings(b.readLong(),b.readUtf(48),b.readUtf(4),b.readUtf(48)); }
    }
    private record Edit(Settings change) {}
    private static Profile profile(FriendlyByteBuf b) {
        return new Profile(b.readVarInt(),b.readVarInt(),b.readBoolean());
    }
    private static void writeProfile(FriendlyByteBuf b,Profile p) {
        b.writeVarInt(p.xp());b.writeVarInt(p.shards());b.writeBoolean(p.forged());
    }
    public record Beat(int serial,BlockPos target,int pattern,int marks,Profile tool,java.util.List<Integer> notes) {
        public static final java.util.List<BlockPos> VEINS=UmbraIsland.VEINS.stream()
                .map(c->new BlockPos(c.x(),c.y(),c.z())).toList();
        public static final int IDLE=-1, SAVING=-2, SPHERE=-3, TARGET_MS=4000;
        public static net.minecraft.world.phys.Vec3 sphere(BlockPos target,int serial) {
            double a=serial*2.39996323;
            return target.getCenter().add(Math.cos(a)*1.12,2.1+(serial&3)*.17,Math.sin(a)*1.12);
        }
        public int at(int note) { return notes.isEmpty()?HubResonanceRhythm.time(pattern,note):notes.get(note); }
        void write(FriendlyByteBuf b) {
            b.writeInt(serial);b.writeBlockPos(target);b.writeVarInt(pattern);b.writeVarInt(marks);writeProfile(b,tool);
            b.writeBoolean(!notes.isEmpty());
            for (int time:notes) b.writeVarInt(time);
        }
        static Beat read(FriendlyByteBuf b) {
            int serial=b.readInt();var target=b.readBlockPos();
            int pattern=b.readVarInt(),marks=b.readVarInt();var tool=profile(b);
            var notes=new java.util.ArrayList<Integer>();
            if (b.readBoolean()) for (int i=0;i<HubResonanceRhythm.NOTES;i++) notes.add(b.readVarInt());
            return new Beat(serial,target,pattern,marks,tool,java.util.List.copyOf(notes));
        }
    }
    public record Track(String hash,int bytes,int position,float volume,int duration,String nextHash,int nextBytes) {}
    public record Slice(String hash,int offset,byte[] data) {}
    private record Download(String hash) {}
    private record Strike(int serial) {}
    private record Craft(UUID run) {}
    private record Smithy(UUID run,Profile tool,boolean reply) {
        void write(FriendlyByteBuf b) { b.writeUUID(run);writeProfile(b,tool);b.writeBoolean(reply); }
        static Smithy read(FriendlyByteBuf b) { return new Smithy(b.readUUID(),profile(b),b.readBoolean()); }
    }

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            EVENTS.registerMessage(0,EventUpdate.class,EventUpdate::write,EventUpdate::read,
                    (s,c)->clientPacket(c,()->Crazer.cubeofinterest.cointcoregto.client.ClientHubUmbraEvent.receive(s.view,s.destination)),
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            EFFECTS.registerMessage(0,Meter.class,Meter::write,Meter::read,
                    (s,c)->clientPacket(c,()->ClientHubResonance.meter(s.value,s.reactor)),Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            EFFECTS.registerMessage(1,Results.class,(s,b)->{
                b.writeBoolean(s.trial()).writeBoolean(s.ended());
                b.writeVarInt(s.participants()).writeVarInt(s.total()).writeVarInt(s.bursts());
                b.writeVarInt(s.crystals()).writeVarInt(s.rank()).writeVarInt(s.attempts()).writeVarInt(s.hits());
                b.writeVarInt(s.perfect()).writeVarInt(s.best()).writeVarInt(s.xp()).writeVarInt(s.spheres());
            },b->new Results(b.readBoolean(),b.readBoolean(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt()),
                    (s,c)->clientPacket(c,()->ClientHubResonanceResults.queue(s)),Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(0,State.class,State::write,State::read,HubResonanceNetwork::receive,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(1,Settings.class,Settings::write,Settings::read,HubResonanceNetwork::show,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2,Edit.class,(e,b)->b.writeNullable(e.change,(buf,settings)->settings.write(buf)),
                    b->new Edit(b.readNullable(Settings::read)),HubResonanceNetwork::edit,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(3,Beat.class,Beat::write,Beat::read,HubResonanceNetwork::beat,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(4,Strike.class,(s,b)->b.writeInt(s.serial),b->new Strike(b.readInt()),
                    (s,c)->action(c,(m,p)->m.strike(p,s.serial)),Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(5,Smithy.class,Smithy::write,Smithy::read,HubResonanceNetwork::smithy,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(6,Craft.class,(s,b)->b.writeUUID(s.run),b->new Craft(b.readUUID()),
                    (s,c)->action(c,(m,p)->m.smithy(p,s.run)),Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(7,Track.class,(s,b)->{
                        b.writeUtf(s.hash,64).writeVarInt(s.bytes).writeVarInt(s.position).writeFloat(s.volume);
                        b.writeVarInt(s.duration).writeUtf(s.nextHash,64).writeVarInt(s.nextBytes);
                    },
                    b->new Track(b.readUtf(64),b.readVarInt(),b.readVarInt(),b.readFloat(),b.readVarInt(),b.readUtf(64),b.readVarInt()),
                    (s,c)->clientPacket(c,()->ClientHubMusic.offer(s)),Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(8,Download.class,(s,b)->b.writeUtf(s.hash,64),b->new Download(b.readUtf(64)),
                    (s,c)->action(c,(m,p)->m.requestMusic(p,s.hash)),Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(9,Slice.class,(s,b)->b.writeUtf(s.hash,64).writeVarInt(s.offset).writeByteArray(s.data),
                    b->new Slice(b.readUtf(64),b.readVarInt(),b.readByteArray(HubUmbraAudio.CHUNK)),
                    (s,c)->clientPacket(c,()->ClientHubMusic.append(s)),Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }
    static void send(ServerPlayer p,State s) {
        if (supported(p.connection.connection)) CHANNEL.send(PacketDistributor.PLAYER.with(()->p),s);
    }
    static void show(ServerPlayer p,HubResonanceStore.Options o) {
        if (supported(p.connection.connection))
            CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Settings(o.revision(),o.rules()));
    }
    public static void request() { CHANNEL.sendToServer(new Edit(null)); }
    public static void strike(int serial) { CHANNEL.sendToServer(new Strike(serial)); }
    public static void forge(UUID run) { CHANNEL.sendToServer(new Craft(run)); }
    public static void download(String hash) { CHANNEL.sendToServer(new Download(hash)); }
    static void music(ServerPlayer p,Object packet) {
        if (supported(p.connection.connection)) CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
    }
    private static void clientPacket(Supplier<NetworkEvent.Context> context,Runnable task) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->{
            if (ctx.getNetworkManager()==Crazer.cubeofinterest.cointcoregto.client.ClientHub.connection()) task.run();
        }));
        ctx.setPacketHandled(true);
    }
    static void send(ServerPlayer p,Beat beat) {
        if (supported(p.connection.connection)) CHANNEL.send(PacketDistributor.PLAYER.with(()->p),beat);
    }
    static void smithy(ServerPlayer p,UUID run,Profile profile,boolean reply) {
        if (supported(p.connection.connection)) CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Smithy(run,profile,reply));
    }
    private static void action(Supplier<NetworkEvent.Context> context,java.util.function.BiConsumer<HubResonanceMining,ServerPlayer> action) {
        var ctx=context.get();
        ctx.enqueueWork(()->{
            var p=ctx.getSender();
            if (p==null || !p.connection.connection.isConnected()) return;
            var r=HubReactor.get(p.server);
            if (r!=null && r.resonance.world!=null) action.accept(r.resonance.world.mining,p);
        });
        ctx.setPacketHandled(true);
    }
    private static void beat(Beat beat,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->{
            if (ctx.getNetworkManager()==Crazer.cubeofinterest.cointcoregto.client.ClientHub.connection())
                ClientHubRhythm.receive(beat);
        }));
        ctx.setPacketHandled(true);
    }
    private static void smithy(Smithy message,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->{
            if (ctx.getNetworkManager()!=Crazer.cubeofinterest.cointcoregto.client.ClientHub.connection()) return;
            if (message.reply) ClientHubSmithy.reply(message.run,message.tool);
            else ClientHubSmithy.open(message.run,message.tool);
        }));
        ctx.setPacketHandled(true);
    }
    public static void save(long revision,HubResonanceRules rules) { CHANNEL.sendToServer(new Edit(new Settings(revision,rules))); }

    private static void receive(State s,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->{
            if (ctx.getNetworkManager()==Crazer.cubeofinterest.cointcoregto.client.ClientHub.connection())
                ClientHubResonance.receive(s);
        }));
        ctx.setPacketHandled(true);
    }
    private static void show(Settings s,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->{
            if (ctx.getNetworkManager()==Crazer.cubeofinterest.cointcoregto.client.ClientHub.connection())
                ClientHubResonanceSettings.open(s.revision,s.rules());
        }));
        ctx.setPacketHandled(true);
    }
    private static void edit(Edit e,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()->{
            ServerPlayer p=ctx.getSender();
            if (p==null || !HubReactorAdmin.allowed(p)) return;
            var service=HubReactor.get(p.server);
            if (service==null) return;
            if (e.change==null) service.resonance.settings(p);
            else try {
                service.resonance.save(p,e.change.revision,e.change.rules());
            } catch (IllegalArgumentException ex) {
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal(ex.getMessage()));
            }
        });
        ctx.setPacketHandled(true);
    }
}
