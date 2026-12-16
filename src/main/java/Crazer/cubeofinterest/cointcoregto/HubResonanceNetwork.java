package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubResonance;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubResonanceSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HubResonanceNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:hub_resonance"),()->"1",
            HubResonanceNetwork::compatible,HubResonanceNetwork::compatible);
    private static boolean compatible(String v) { return "1".equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    public static boolean supported(Connection c) { return c!=null && CHANNEL.isRemotePresent(c); }
    private HubResonanceNetwork() {}

    public record State(BlockPos center, Direction facing, boolean charging, boolean open, long remainingMs,
                        int active, int factor, int next, int total, int goal, int personal, String phase, int cooldownSeconds) {
        void write(FriendlyByteBuf b) {
            b.writeNullable(center,FriendlyByteBuf::writeBlockPos);
            b.writeEnum(facing==null?Direction.SOUTH:facing);
            b.writeBoolean(charging); b.writeBoolean(open); b.writeVarLong(remainingMs);
            b.writeVarInt(active); b.writeVarInt(factor); b.writeVarInt(next); b.writeVarInt(total);
            b.writeVarInt(goal); b.writeVarInt(personal); b.writeUtf(phase,80); b.writeVarInt(cooldownSeconds);
        }
        static State read(FriendlyByteBuf b) {
            return new State(b.readNullable(FriendlyByteBuf::readBlockPos), b.readEnum(Direction.class),
                    b.readBoolean(),b.readBoolean(),b.readVarLong(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readUtf(80),b.readVarInt());
        }
    }

    private record Settings(long revision,String times,String minutes,String factors) {
        Settings(long rev,HubResonanceRules rules) { this(rev,rules.times(),""+rules.minutes(),rules.factors()); }
        HubResonanceRules rules() { return HubResonanceRules.parse(times,minutes,factors); }
        void write(FriendlyByteBuf b) { b.writeLong(revision); b.writeUtf(times,48); b.writeUtf(minutes,4); b.writeUtf(factors,48); }
        static Settings read(FriendlyByteBuf b) { return new Settings(b.readLong(),b.readUtf(48),b.readUtf(4),b.readUtf(48)); }
    }
    private record Edit(Settings change) {}

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            CHANNEL.registerMessage(0,State.class,State::write,State::read,HubResonanceNetwork::receive,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(1,Settings.class,Settings::write,Settings::read,HubResonanceNetwork::show,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2,Edit.class,(e,b)->b.writeNullable(e.change,(buf,settings)->settings.write(buf)),
                    b->new Edit(b.readNullable(Settings::read)),HubResonanceNetwork::edit,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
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
