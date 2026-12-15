package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ProjectReceiverScreen;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The client may only select a row from a short-lived, single-use server quote. */
public final class ProjectReceiverNetwork {
    public static final int REFRESH=-1, RETURN=-2, STOP=-3, PAUSE=-4, RESUME=-5, DISPATCH=0;
    private static final String VERSION="6";
    private static final SimpleChannel NET=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:project_receiver"),()->VERSION,
            ProjectReceiverNetwork::compatible, ProjectReceiverNetwork::compatible);

    private static boolean compatible(String v) { return VERSION.equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    static boolean supported(ServerPlayer player) { return NET.isRemotePresent(player.connection.connection); }
    static void send(ServerPlayer player,Panel panel) { NET.send(PacketDistributor.PLAYER.with(()->player),panel); }
    public static void request(Panel panel,int index,int amount) {
        NET.sendToServer(new Request(panel.pos,panel.token,index,amount));
    }

    public static void launch(Panel panel,List<Load> loads,boolean automatic) {
        NET.sendToServer(new Request(panel.pos,panel.token,loads,automatic));
    }

    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            NET.registerMessage(0,Request.class,Request::encode,Request::decode,(req,supplier)->{
                var ctx=supplier.get();
                var player=ctx.getSender();
                if (player!=null) ctx.enqueueWork(()->{
                    var level=player.serverLevel();
                    if (!player.hasDisconnected() && req.pos.closerToCenterThan(player.position(),7)
                            && level.hasChunkAt(req.pos) && level.getBlockEntity(req.pos) instanceof ProjectReceiver.Device d)
                        d.interact(player,req);
                });
                ctx.setPacketHandled(true);
            },Optional.of(NetworkDirection.PLAY_TO_SERVER));
            NET.registerMessage(1,Panel.class,Panel::encode,Panel::decode,(panel,supplier)->{
                var ctx=supplier.get();
                ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        ()->()->ProjectReceiverScreen.receive(ctx.getNetworkManager(),panel)));
                ctx.setPacketHandled(true);
            },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    public record Load(int index, int amount, int perFlight) {
        public Load {
            if (index < 0 || index >= HubReactorMaterial.LIMIT*2 || amount < 1 || amount > HubReactorRules.CAP
                    || perFlight < 1 || perFlight > amount) throw new DecoderException("Invalid Zenith cargo");
        }
    }

    record Request(BlockPos pos, UUID token, int action, List<Load> loads, boolean automatic) {
        Request(BlockPos pos,UUID token,int index,int amount) {
            this(pos,token,index<0?index:DISPATCH,index<0?List.of():List.of(new Load(index,amount,amount)),false);
            if (index<0 && amount!=0) throw new DecoderException("Unexpected receiver amount");
        }
        Request(BlockPos pos,UUID token,List<Load> loads,boolean automatic) {
            this(pos,token,DISPATCH,loads,automatic);
        }
        Request {
            loads=List.copyOf(loads);
            if (action < RESUME || action > DISPATCH || (action==DISPATCH)==loads.isEmpty()
                    || loads.size()>ZenithTier.MAX.slots() || automatic && action!=DISPATCH)
                throw new DecoderException("Invalid receiver action");
            int mask=0;
            for (var load:loads) {
                int bit=1<<load.index();
                if ((mask&bit)!=0 || !automatic && load.amount()!=load.perFlight())
                    throw new DecoderException("Duplicate row or invalid one-time amount");
                mask|=bit;
            }
        }
        void encode(FriendlyByteBuf b) {
            b.writeBlockPos(pos).writeUUID(token).writeByte(action).writeBoolean(automatic).writeByte(loads.size());
            for (var l:loads) {
                b.writeByte(l.index());
                b.writeVarInt(l.amount()).writeVarInt(l.perFlight());
            }
        }
        static Request decode(FriendlyByteBuf b) {
            var pos=b.readBlockPos();
            var token=b.readUUID();
            int action=b.readByte();
            boolean automatic=b.readBoolean();
            int size=b.readUnsignedByte();
            if (size>ZenithTier.MAX.slots()) throw new DecoderException("Too many cargo rows");
            var loads=new ArrayList<Load>(size);
            for (int i=0;i<size;i++) loads.add(new Load(b.readUnsignedByte(),b.readVarInt(),b.readVarInt()));
            if (b.isReadable()) throw new DecoderException("Trailing receiver data");
            return new Request(pos,token,action,loads,automatic);
        }
    }

    public record Row(String id,int left,long stock,boolean cargo,HubReactorQuota.View quota,int weight,int minTier) {
        public Row(String id,int left,long stock,boolean cargo) { this(id,left,stock,cargo,null); }
        public Row(String id,int left,long stock,boolean cargo,HubReactorQuota.View quota) {
            this(id,left,stock,cargo,quota,HubReactorMaterial.defaultWeight(id));
        }
        public Row(String id,int left,long stock,boolean cargo,HubReactorQuota.View quota,int weight) {
            this(id,left,stock,cargo,quota,weight,-1);
        }
        public Row {
            if (!HubReactorMaterial.resource(id) || left<0 || left>HubReactorRules.CAP || stock<0
                    || !ZenithTier.MAX.supports(minTier) || weight<1 || weight>HubReactorMaterial.maxWeight(minTier))
                throw new DecoderException("Invalid receiver row");
        }
        public boolean locked(ZenithTier tier) { return !tier.supports(minTier); }
        public int limit() { return (int)Math.min(left,stock); }
        public String unit() { return HubReactorMaterial.liquid(id)?" мБ":" шт."; }
    }

    public enum State { ACTIVE, WAITING, PAUSED, BLOCKED }

    public record Pending(String id, int left, int rate, int weight, int minTier) {
        public Pending(String id, int left, int rate) { this(id,left,rate,HubReactorMaterial.defaultWeight(id)); }
        public Pending(String id, int left, int rate, int weight) { this(id,left,rate,weight,-1); }
        public Pending {
            if (!HubReactorMaterial.resource(id) || left<1 || left>HubReactorRules.CAP || rate<1 || rate>left
                    || !ZenithTier.MAX.supports(minTier) || weight<1 || weight>HubReactorMaterial.maxWeight(minTier))
                throw new DecoderException("Invalid Zenith remainder");
        }
        public int flights() { return 1+(left-1)/rate; }
    }

    public record Manifest(State state, ZenithTier tier, List<Pending> lines) {
        public Manifest {
            lines=List.copyOf(lines);
            if (state==null || tier==null || !tier.automatic() || lines.isEmpty() || lines.size()>tier.slots()
                    || lines.stream().anyMatch(l->l.rate()>tier.capacity(l.id()) || !tier.supports(l.minTier())))
                throw new DecoderException("Invalid Zenith manifest");
        }
        public boolean paused() { return state==State.PAUSED || state==State.BLOCKED; }
        public int flights() { return lines.stream().mapToInt(Pending::flights).max().orElse(0); }
        void encode(FriendlyByteBuf b) {
            b.writeEnum(state).writeByte(tier.ordinal()).writeByte(lines.size());
            for (var line:lines) b.writeUtf(line.id,128).writeVarInt(line.left).writeVarInt(line.rate)
                    .writeVarInt(line.weight).writeByte(line.minTier);
        }
        static Manifest decode(FriendlyByteBuf b) {
            State state=b.readEnum(State.class);
            ZenithTier tier=ZenithTier.at(b.readUnsignedByte());
            int size=b.readUnsignedByte();
            if (size>ZenithTier.MAX.slots()) throw new DecoderException("Too many pending cargo rows");
            var lines=new ArrayList<Pending>(size);
            for (int i=0;i<size;i++) lines.add(new Pending(b.readUtf(128),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readByte()));
            return new Manifest(state,tier,lines);
        }
    }

    public record Panel(BlockPos pos,UUID token,String title,int side,List<Row> rows,String notice,
                        boolean canSend,String refund,int units,ZenithTier tier,int flightTicks,
                        boolean owner,Manifest manifest,String upgrade,UUID replyTo) {
        public boolean running() { return manifest!=null; }
        public Panel {
            rows=List.copyOf(rows);
            if (tier==null || flightTicks<0 || flightTicks>ZenithTier.LUV.ticks()
                    || (flightTicks>0 || manifest!=null || !refund.isEmpty()) && canSend
                    || rows.size()>HubReactorMaterial.LIMIT*2 || side< -1 || side>1 || units<0 || units>HubReactorRules.CAP
                    || !refund.isEmpty() && !HubReactorMaterial.resource(refund))
                throw new DecoderException("Invalid ME panel");
        }
        void encode(FriendlyByteBuf b) {
            boolean daily=rows.stream().anyMatch(r->r.quota!=null);
            b.writeBlockPos(pos).writeUUID(token).writeUtf(title,80).writeByte(daily?side+16:side).writeByte(rows.size());
            for (var row:rows) {
                b.writeUtf(row.id,128).writeVarInt(row.left).writeVarLong(row.stock).writeBoolean(row.cargo);
                if (daily) b.writeNullable(row.quota,HubReactorNetwork.DailyWire::write);
                b.writeVarInt(row.weight).writeByte(row.minTier);
            }
            b.writeUtf(notice,192).writeBoolean(canSend);
            b.writeUtf(refund,128).writeVarInt(units).writeByte(tier.ordinal()).writeShort(flightTicks).writeBoolean(owner);
            b.writeNullable(manifest,(buf,value)->value.encode(buf));
            b.writeNullable(replyTo,FriendlyByteBuf::writeUUID);
            b.writeUtf(upgrade,256);
        }
        static Panel decode(FriendlyByteBuf b) {
            var pos=b.readBlockPos();
            var token=b.readUUID();
            String title=b.readUtf(80);
            int side=b.readByte(),size=b.readUnsignedByte();
            if (size>HubReactorMaterial.LIMIT*2) throw new DecoderException("Too many receiver rows");
            var rows=new ArrayList<Row>();
            boolean daily=side==16 || side==17;
            if (daily) side-=16;
            for(int i=0;i<size;i++) rows.add(new Row(b.readUtf(128),b.readVarInt(),b.readVarLong(),b.readBoolean(),
                    daily?b.readNullable(HubReactorNetwork.DailyWire::read):null,b.readVarInt(),b.readByte()));
            String notice=b.readUtf(192);
            boolean canSend=b.readBoolean();
            String refund=b.readUtf(128);
            int units=b.readVarInt();
            ZenithTier tier=ZenithTier.at(b.readUnsignedByte());
            int flight=b.readShort();
            boolean owner=b.readBoolean();
            var manifest=b.readNullable(Manifest::decode);
            var replyTo=b.readNullable(FriendlyByteBuf::readUUID);
            var panel=new Panel(pos,token,title,side,rows,notice,canSend,refund,units,
                    tier,flight,owner,manifest,b.readUtf(256),replyTo);
            if (b.isReadable()) throw new DecoderException("Trailing ME panel data");
            return panel;
        }
    }
}
