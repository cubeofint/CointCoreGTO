package Crazer.cubeofinterest.cointcoregto;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Same sample clock on the dedicated hub and client, including MP3 encoder delay. */
public final class HubUmbraAudio {
    public static final int MAX_BYTES=6*1024*1024, CHUNK=24*1024, MAX_SECONDS=360;
    private HubUmbraAudio() {}

    public record Format(int rate,int channels,int frames) {
        public int duration() { return (int)Math.round(frames*1000.0/rate); }
    }
    @FunctionalInterface public interface Sink {
        void accept(short[] samples,int length,int rate,int channels);
    }

    public static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    // Strip album art and tags before sending music to players.
    static byte[] audioOnly(byte[] input) throws IOException {
        int begin=0,end=input.length;
        while (begin+10<=end && input[begin]=='I' && input[begin+1]=='D' && input[begin+2]=='3') {
            int length=0;
            for (int i=6;i<10;i++) {
                int b=input[begin+i];
                if (b<0) throw new IOException("Invalid ID3 size");
                length=128*length+b;
            }
            begin+=10+length;
        }
        if (end>=128 && input[end-128]=='T' && input[end-127]=='A' && input[end-126]=='G') end-=128;
        if (begin>=end) throw new IOException("Empty MP3");
        return java.util.Arrays.copyOfRange(input,begin,end);
    }

    public static Format decode(byte[] audio,Sink sink) throws Exception {
        if (audio.length<10 || audio.length>MAX_BYTES || audio[0]=='I' && audio[1]=='D' && audio[2]=='3')
            throw new IOException("Invalid MP3");
        var stream=new Bitstream(new ByteArrayInputStream(audio));
        var decoder=new Decoder();
        int rate=0,channels=0,frames=0;
        try {
            Header header;
            while ((header=stream.readFrame())!=null) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                var block=(SampleBuffer)decoder.decodeFrame(header,stream);
                if (rate==0) {
                    rate=block.getSampleFrequency();
                    channels=block.getChannelCount();
                }
                if (rate!=block.getSampleFrequency() || channels!=block.getChannelCount() ||
                        rate<8000 || rate>48000 || channels<1 || channels>2) throw new IOException("MP3 format changed");
                frames+=block.getBufferLength()/channels;
                if (frames>rate*MAX_SECONDS) throw new IOException("MP3 longer than 6 minutes");
                sink.accept(block.getBuffer(),block.getBufferLength(),rate,channels);
                stream.closeFrame();
            }
        } finally { stream.close(); }
        if (frames<rate*8 || rate==0) throw new IOException("Need at least 8 seconds of MP3 audio");
        return new Format(rate,channels,frames);
    }
}
