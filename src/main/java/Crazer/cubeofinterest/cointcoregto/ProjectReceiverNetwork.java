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
    public static final int REFRESH=-1, RETURN=-2;
    public static final int FLIGHT_TICKS=600;
    private static final String VERSION="2";
    private static final SimpleChannel NET=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("cointcoregto:project_receiver"),()->VERSION,
            ProjectReceiverNetwork::compatible, ProjectReceiverNetwork::compatible);

    private static boolean compatible(String v) { return VERSION.equals(v) || NetworkRegistry.ABSENT.version().equals(v); }
    static boolean supported(ServerPlayer player) { return NET.isRemotePresent(player.connection.connection); }
    static void send(ServerPlayer player,Panel panel) { NET.send(PacketDistributor.PLAYER.with(()->player),panel); }
    public static void request(Panel panel,int index,int amount) {
        NET.sendToServer(new Request(panel.pos,panel.token,index,amount));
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

    record Request(BlockPos pos,UUID token,int index,int amount) {
        Request {
            if (index<RETURN || index>=HubReactorMaterial.LIMIT*2 || (index<0 ? amount!=0 :
                    amount<1 || amount>HubReactorRules.CAP)) throw new DecoderException("Invalid receiver action");
        }
        void encode(FriendlyByteBuf b) { b.writeBlockPos(pos).writeUUID(token).writeByte(index); b.writeVarInt(amount); }
        static Request decode(FriendlyByteBuf b) {
            var value=new Request(b.readBlockPos(),b.readUUID(),b.readByte(),b.readVarInt());
            if (b.isReadable()) throw new DecoderException("Trailing receiver data");
            return value;
        }
    }

    public record Row(String id,int left,long stock,boolean cargo) {
        public Row {
            if (!HubReactorMaterial.resource(id) || left<0 || left>HubReactorRules.CAP || stock<0)
                throw new DecoderException("Invalid receiver row");
        }
        public int limit() { return (int)Math.min(left,stock); }
        public String unit() { return HubReactorMaterial.liquid(id)?" мБ":" шт."; }
    }

    public record Panel(BlockPos pos,UUID token,String title,int side,List<Row> rows,String notice,
                        boolean canSend,String refund,int units,int flightTicks) {
        public boolean zenith() { return flightTicks>=0; }
        public Panel {
            rows=List.copyOf(rows);
            if (flightTicks< -1 || flightTicks>FLIGHT_TICKS || flightTicks>0 && canSend
                    || rows.size()>HubReactorMaterial.LIMIT*2 || side< -1 || side>1 || units<0 || units>HubReactorRules.CAP
                    || !refund.isEmpty() && !HubReactorMaterial.resource(refund))
                throw new DecoderException("Invalid ME panel");
        }
        void encode(FriendlyByteBuf b) {
            b.writeBlockPos(pos).writeUUID(token).writeUtf(title,80).writeByte(side).writeByte(rows.size());
            for (var row:rows) b.writeUtf(row.id,128).writeVarInt(row.left).writeVarLong(row.stock).writeBoolean(row.cargo);
            b.writeUtf(notice,192).writeBoolean(canSend);
            b.writeUtf(refund,128).writeVarInt(units).writeShort(flightTicks);
        }
        static Panel decode(FriendlyByteBuf b) {
            var pos=b.readBlockPos();
            var token=b.readUUID();
            String title=b.readUtf(80);
            int side=b.readByte(),size=b.readUnsignedByte();
            if (size>HubReactorMaterial.LIMIT*2) throw new DecoderException("Too many receiver rows");
            var rows=new ArrayList<Row>();
            for(int i=0;i<size;i++) rows.add(new Row(b.readUtf(128),b.readVarInt(),b.readVarLong(),b.readBoolean()));
            var panel=new Panel(pos,token,title,side,rows,b.readUtf(192),b.readBoolean(),b.readUtf(128),b.readVarInt(),b.readShort());
            if (b.isReadable()) throw new DecoderException("Trailing ME panel data");
            return panel;
        }
    }
}
