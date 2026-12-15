package Crazer.cubeofinterest.cointcoregto;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.zip.CRC32;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildStore.MAX_HEADER_BYTES;
import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildStore.headerBytes;

/** Immutable, randomly seekable tape. A frame remains visible until the next recorded change. */
public final class HubReactorReplay {
    private static final int MAGIC=0x52504c01;
    static final int MAX_BYTES=384*1024, MAX_FRAMES=1800, MAX_MS=300_000;

    public record Summary(long start,int duration,int layout,boolean demo,int before,int after,int total) {
        public Summary {
            if (start<=0 || start>Long.MAX_VALUE-86_400_000L-MAX_MS || duration<=0 || duration>MAX_MS
                    || total<=0 || total>40_000 || before<0 || before>total || after<0 || after>total)
                throw new IllegalArgumentException("Invalid shift summary");
        }
    }

    private final Summary summary;
    private final List<HubReactorBuildView> frames;
    private final int[] times;
    private final int[][] changes;

    HubReactorReplay(long start,int duration,List<HubReactorBuildView> frames) {
        int n=frames.size();
        if (n<1 || n>MAX_FRAMES) throw new IllegalArgumentException("Invalid replay frame count");
        this.frames=List.copyOf(frames);
        var first=frames.get(0);
        summary=new Summary(start,duration,first.layout(),first.demo(),first.built(),frames.get(n-1).built(),first.parts().size());
        times=new int[n];
        changes=new int[4][n];
        for (int i=0;i<n;i++) {
            var v=frames.get(i);
            if (v.layout()!=first.layout() || v.demo()!=first.demo() || v.now()>start+duration
                    || (i==0?v.now()!=start:v.now()<=frames.get(i-1).now()))
                throw new IllegalArgumentException("Mixed or unordered shift frames");
            times[i]=(int)(v.now()-start);
            for (int lane=0;lane<4;lane++) {
                boolean moved=i==0 || !v.targets().get(lane).equals(frames.get(i-1).targets().get(lane));
                changes[lane][i]=moved?times[i]:changes[lane][i-1];
            }
        }
    }

    public Summary summary() { return summary; }
    List<HubReactorBuildView> frames() { return frames; }
    private int index(int ms) {
        int i=Arrays.binarySearch(times,Math.max(0,ms));
        return i>=0?i:-i-2;
    }
    public HubReactorBuildView at(int elapsedMs) { return frames.get(index(elapsedMs)); }
    public int targetStart(int lane,int elapsedMs) { return changes[lane][index(elapsedMs)]; }
    public int targetEnd(int lane,int elapsedMs) {
        int[] starts=changes[lane];
        int left=index(elapsedMs),right=times.length,current=starts[left];
        while (left+1<right) {
            int mid=(left+right)>>>1;
            if (starts[mid]==current) left=mid;
            else right=mid;
        }
        return right<times.length?times[right]:summary.duration();
    }

    static HubReactorBuildView timed(HubReactorBuildView v,long time,boolean stop) {
        var phase=stop && v.phase()==HubReactorBuildView.Phase.BUILDING?HubReactorBuildView.Phase.PAUSED:v.phase();
        return new HubReactorBuildView(v.layout(),phase,v.demo(),time,v.normal(),v.expert(),v.funded(),v.owned(),
                stop?HubReactorBuildView.IDLE:v.targets(),v.normalSupply(),v.expertSupply());
    }

    private static int crc(byte[] data,int length) {
        var check=new CRC32();
        check.update(data,0,length);
        return (int)check.getValue();
    }

    // Only the changed cell indices are stored between frames. XOR also captures a repair or removal.
    byte[] encode() {
        var b=ByteBuffer.allocate(Math.min(MAX_BYTES,8192+frames.size()*64+2*summary.total()));
        b.putInt(MAGIC).putLong(summary.start()).putInt(summary.duration()).putShort((short)frames.size());
        BitSet previous=new BitSet();
        for (var v:frames) {
            var next=v.owned();
            previous.xor(next);
            byte[] frame=HubReactorBuildStore.encode(v);
            int length=headerBytes(frame[0]);
            int size=length+2+previous.cardinality()*2;
            if (b.position()+size+4>MAX_BYTES) throw new IllegalArgumentException("Shift exceeds byte budget");
            if (b.remaining()<size+4) {
                var expanded=ByteBuffer.allocate(Math.min(MAX_BYTES,Math.max(b.capacity()*2,b.position()+size+4)));
                b=expanded.put(b.flip());
            }
            b.put(frame,0,length).putShort((short)previous.cardinality());
            for (int i=previous.nextSetBit(0);i>=0;i=previous.nextSetBit(i+1)) b.putShort((short)i);
            previous=next;
        }
        b.putInt(crc(b.array(),b.position()));
        return Arrays.copyOf(b.array(),b.position());
    }

    static HubReactorReplay decode(byte[] bytes) {
        if (bytes.length<22 || bytes.length>MAX_BYTES) throw new IllegalArgumentException("Invalid replay size");
        var b=ByteBuffer.wrap(bytes);
        if (b.getInt()!=MAGIC || b.getInt(bytes.length-4)!=crc(bytes,bytes.length-4))
            throw new IllegalArgumentException("Invalid replay header or checksum");
        b.limit(bytes.length-4);
        long start=b.getLong();
        int duration=b.getInt(), n=Short.toUnsignedInt(b.getShort());
        if (n<1 || n>MAX_FRAMES) throw new IllegalArgumentException("Invalid replay length");
        try {
            var frames=new ArrayList<HubReactorBuildView>(n);
            BitSet mask=new BitSet();
            byte[] header=new byte[MAX_HEADER_BYTES];
            for (int i=0;i<n;i++) {
                header[0]=b.get();
                int length=headerBytes(header[0]);
                b.get(header,1,length-1);
                int count=Short.toUnsignedInt(b.getShort()),prev=-1;
                for (int j=0;j<count;j++) {
                    int id=Short.toUnsignedInt(b.getShort());
                    if (id<=prev || id>=40_000) throw new IllegalArgumentException("Invalid shift cell");
                    mask.flip(id);
                    prev=id;
                }
                var bits=mask.toByteArray();
                var raw=Arrays.copyOf(header,length+bits.length);
                System.arraycopy(bits,0,raw,length,bits.length);
                frames.add(HubReactorBuildStore.decode(raw));
            }
            if (b.hasRemaining()) throw new IllegalArgumentException("Trailing shift data");
            return new HubReactorReplay(start,duration,frames);
        } catch (BufferUnderflowException truncated) {
            throw new IllegalArgumentException("Truncated shift",truncated);
        }
    }
}
