package Crazer.cubeofinterest.cointcoregto;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.BitSet;
import java.util.List;
import java.util.UUID;

/** Public podium and one visitor's own numbers. Never send the full ledger to a client. */
public final class HubHorizon {
    private HubHorizon() {}
    public static final int WALL_X = 20, WALL_Z = 27, FLOOR = 112;
    public static final int PHASES = 9, HISTORY = 8;
    public static final Personal EMPTY = new Personal(0,0,0,0,0);
    public record Personal(int normal, int expert, int place, int deliveries, int crystals) {
        void encode(FriendlyByteBuf b) {
            b.writeVarInt(normal).writeVarInt(expert).writeVarInt(place).writeVarInt(deliveries).writeVarInt(crystals);
        }
        static Personal decode(FriendlyByteBuf b) {
            return new Personal(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt());
        }
    }
    public record Entry(UUID id, String name, int place, int points, int side) {
        void encode(FriendlyByteBuf b) {
            b.writeUUID(id).writeUtf(name,80).writeVarInt(place).writeVarInt(points).writeByte(side);
        }
        static Entry decode(FriendlyByteBuf b) {
            return new Entry(b.readUUID(),b.readUtf(80),b.readVarInt(),b.readVarInt(),b.readByte());
        }
    }
    private static <T> List<T> read(FriendlyByteBuf b, int limit, java.util.function.Function<FriendlyByteBuf,T> decoder) {
        int n=b.readVarInt();
        if (n<0 || n>limit) throw new DecoderException("Invalid Horizon list");
        var items=new java.util.ArrayList<T>(n);
        for (int i=0;i<n;i++) items.add(decoder.apply(b));
        return items;
    }
    public record Period(long start, long end) {}
    public record Season(UUID run, List<Period> dates, List<Entry> engineers, List<Entry> teams,
                         String first, String last, Personal mine, boolean ready) {
        public Season {
            if (dates.size()!=PHASES || engineers.size()>3 || teams.size()>3) throw new IllegalArgumentException();
            dates=List.copyOf(dates);
            engineers=List.copyOf(engineers);
            teams=List.copyOf(teams);
        }
        void encode(FriendlyByteBuf b) {
            b.writeUUID(run);
            for (var date:dates) b.writeLong(date.start).writeLong(date.end);
            b.writeCollection(engineers,(buf,item)->item.encode(buf));
            b.writeCollection(teams,(buf,item)->item.encode(buf));
            b.writeUtf(first,80).writeUtf(last,80);
            mine.encode(b);
            b.writeBoolean(ready);
        }
        static Season decode(FriendlyByteBuf b) {
            var id=b.readUUID();
            var dates=new java.util.ArrayList<Period>();
            for (int i=0;i<PHASES;i++) dates.add(new Period(b.readLong(),b.readLong()));
            return new Season(id,dates,read(b,3,Entry::decode),read(b,3,Entry::decode),
                    b.readUtf(80),b.readUtf(80),Personal.decode(b),b.readBoolean());
        }
    }
    /** The unlock cursor is always the current hub installation, independent of archived seasons. */
    public record View(int unlocked, boolean live, List<Season> seasons) {
        public View {
            if (unlocked<0 || unlocked>PHASES || seasons.size()>HISTORY || live && seasons.isEmpty())
                throw new DecoderException("Invalid Horizon cursor");
            seasons=List.copyOf(seasons);
        }
        void encode(FriendlyByteBuf b) {
            b.writeByte(unlocked).writeBoolean(live);
            b.writeCollection(seasons,(buf,s)->s.encode(buf));
        }
        static View decode(FriendlyByteBuf b) {
            return new View(b.readUnsignedByte(),b.readBoolean(),read(b,HISTORY,Season::decode));
        }
    }
    /** Indexed in the same order as the server's shell. No dependency on block update ordering. */
    public record Projection(BlockPos center, int turns, int layout, BitSet installed) {
        public Projection {
            var shell=HubReactorShell.saved(layout);
            if ((shell!=HubReactorShell.AURORA && shell!=HubReactorShell.AURORA_INDUSTRIAL)
                    || turns<0 || turns>3 || installed.length()>HubReactorAurora.preview().size())
                throw new DecoderException("Invalid Aurora projection");
            installed=(BitSet)installed.clone();
        }
        void encode(FriendlyByteBuf b) {
            b.writeBlockPos(center).writeByte(turns).writeInt(layout);
            b.writeByteArray(installed.toByteArray());
        }
        static Projection decode(FriendlyByteBuf b) {
            return new Projection(b.readBlockPos(),b.readUnsignedByte(),b.readInt(),
                    BitSet.valueOf(b.readByteArray((HubReactorAurora.preview().size()+7)/8)));
        }
    }
}
