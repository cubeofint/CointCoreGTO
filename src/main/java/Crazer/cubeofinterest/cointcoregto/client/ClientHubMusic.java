package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork;
import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Slice;
import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Track;
import Crazer.cubeofinterest.cointcoregto.HubUmbraAudio;
import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.sound.SoundEngineLoadEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;

import java.nio.ShortBuffer;
import java.util.concurrent.CompletableFuture;

import static Crazer.cubeofinterest.cointcoregto.HubUmbraAudio.*;

/** One in-memory track per hub connection. Decoding never runs on the render thread. */
@Mod.EventBusSubscriber(modid="cointcoregto",value=Dist.CLIENT)
public final class ClientHubMusic {
    private static Session session;
    private static Audio cache;
    private record Audio(String hash,Format format,ShortBuffer samples) {}
    private static final class Session {
        final Connection connection=ClientHub.connection();
        final String hash;
        byte[] file;
        int offset,source,buffer;
        long origin,context;
        float volume;
        boolean failed;

        Session(Track t) { hash=t.hash(); }
        int position() { return Math.floorMod(Util.getMillis()-origin,cache.format.duration()); }
        void stop() {
            if (context!=0 && ALC10.alcGetCurrentContext()==context) {
                if (source!=0) { AL10.alSourceStop(source);AL10.alDeleteSources(source); }
                if (buffer!=0) AL10.alDeleteBuffers(buffer);
            }
            source=buffer=0;
            context=0;
        }
        void fail(Throwable problem) {
            failed=true;
            file=null;
            stop();
            LogManager.getLogger("CointCoreGTO:Umbra").warn("Music unavailable, keeping pulse cues",problem);
        }
        void sync() {
            if (failed || cache==null || !cache.hash.equals(hash)) return;
            try {
                long ctx=ALC10.alcGetCurrentContext();
                if (ctx==0) return;
                if (context!=ctx) { source=buffer=0;context=ctx; }
                if (source==0) {
                    var pcm=cache.format;
                    buffer=AL10.alGenBuffers();
                    if (buffer==0) throw new IllegalStateException("Audio buffer unavailable");
                    AL10.alBufferData(buffer,pcm.channels()==1?AL10.AL_FORMAT_MONO16:AL10.AL_FORMAT_STEREO16,
                            cache.samples,pcm.rate());
                    source=AL10.alGenSources();
                    if (source==0) throw new IllegalStateException("Audio source unavailable");
                    AL10.alSourcei(source,AL10.AL_BUFFER,buffer);
                    AL10.alSourcei(source,AL10.AL_LOOPING,AL10.AL_TRUE);
                    AL10.alSourcei(source,AL10.AL_SOURCE_RELATIVE,AL10.AL_TRUE);
                    gain();
                    AL10.alSourcef(source,AL11.AL_SEC_OFFSET,position()/1000f);
                    AL10.alSourcePlay(source);
                    if (AL10.alGetSourcei(source,AL10.AL_SOURCE_STATE)!=AL10.AL_PLAYING)
                        throw new IllegalStateException("Could not start Umbra music");
                } else {
                    int actual=Math.round(AL10.alGetSourcef(source,AL11.AL_SEC_OFFSET)*1000);
                    int distance=Math.abs(actual-position());
                    if (Math.min(distance,cache.format.duration()-distance)>55)
                        AL10.alSourcef(source,AL11.AL_SEC_OFFSET,position()/1000f);
                }
            } catch (RuntimeException e) { fail(e); }
        }
        void gain() {
            AL10.alSourcef(source,AL10.AL_GAIN,volume*Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.RECORDS));
        }
    }

    private static boolean inside() {
        var mc=Minecraft.getInstance();
        return mc.level!=null && mc.level.dimension()==UmbraTransit.UMBRA && mc.player!=null;
    }
    private static void clear(boolean disconnect) {
        if (session!=null) session.stop();
        session=null;
        if (disconnect) cache=null;
    }
    public static void offer(Track t) {
        if (!inside() || t.bytes()==0) { clear(false);return; }
        if (t.hash().length()!=64 || t.bytes()<10 || t.bytes()>MAX_BYTES ||
                !Float.isFinite(t.volume()) || t.volume()<0 || t.volume()>1) return;
        if (session==null || session.connection!=ClientHub.connection() || !session.hash.equals(t.hash())) {
            clear(false);
            session=new Session(t);
            if (cache==null || !cache.hash.equals(t.hash())) {
                cache=null;
                session.file=new byte[t.bytes()];
                HubResonanceNetwork.download(t.hash());
            }
        }
        session.volume=t.volume();
        session.origin=Util.getMillis()-t.position();
        session.sync();
    }
    public static void append(Slice s) {
        var current=session;
        if (current==null || current.file==null || !current.hash.equals(s.hash()) ||
                s.offset()!=current.offset || s.data().length>current.file.length-current.offset) return;
        System.arraycopy(s.data(),0,current.file,current.offset,s.data().length);
        current.offset+=s.data().length;
        if (current.offset!=current.file.length) return;
        byte[] bytes=current.file;
        current.file=null;
        CompletableFuture.supplyAsync(()->{
            try {
                if (!HubUmbraAudio.hash(bytes).equals(current.hash)) throw new IllegalArgumentException("Invalid audio digest");
                // Count samples first to bound memory even for malformed or high-bitrate input.
                var pcm=decode(bytes,(samples,length,rate,channels)->{});
                ShortBuffer data=BufferUtils.createShortBuffer(pcm.frames()*pcm.channels());
                decode(bytes,(samples,length,rate,channels)->data.put(samples,0,length));
                return new Audio(current.hash,pcm,data.flip());
            } catch (Exception e) { throw new java.util.concurrent.CompletionException(e); }
        },Util.backgroundExecutor()).whenComplete((audio,problem)->Minecraft.getInstance().execute(()->{
            if (session!=current || !inside()) return;
            if (problem!=null) { current.fail(problem);return; }
            cache=audio;
            current.sync();
        }));
    }
    static boolean audible() {
        return session!=null && session.source!=0 && session.volume>0 &&
                Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.RECORDS)>0;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || session==null) return;
        if (session.connection!=ClientHub.connection() || !inside()) { clear(session.connection!=ClientHub.connection());return; }
        if (session.source!=0 && session.context==ALC10.alcGetCurrentContext()) {
            session.gain();
            var mc=Minecraft.getInstance();
            if (audible() && mc.player.tickCount%10==0 && mc.getMusicManager().isPlayingMusic(mc.getSituationalMusic()))
                mc.getMusicManager().stopPlaying();
        }
    }
    @SubscribeEvent public static void reset(SoundEngineLoadEvent event) {
        // Old OpenAL names belonged to the destroyed context.
        if (session!=null) {
            session.source=session.buffer=0;
            session.context=0;
            session.failed=false;
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(true); }
}
