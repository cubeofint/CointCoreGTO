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
import java.util.LinkedHashMap;
import java.util.concurrent.CompletableFuture;

import static Crazer.cubeofinterest.cointcoregto.HubUmbraAudio.*;

/** Only the current track plays. The next one downloads and decodes ahead of the change. */
@Mod.EventBusSubscriber(modid="cointcoregto",value=Dist.CLIENT)
public final class ClientHubMusic {
    private static Session session,standby;
    private static long switchAt=Long.MAX_VALUE;
    private static final LinkedHashMap<String,byte[]> cache=new LinkedHashMap<>(8,.75f,true);
    private static final int CACHE_BYTES=24*1024*1024;
    private static int cached;
    private record Audio(Format format,ShortBuffer samples) {}
    private static final class Session {
        final Connection connection=ClientHub.connection();
        final String hash;
        Audio audio;
        byte[] file;
        int offset,source,buffer;
        long origin,context;
        float volume;
        boolean failed;

        Session(String hash) { this.hash=hash; }
        int position() { return Math.floorMod(Util.getMillis()-origin,audio.format.duration()); }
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
            if (session!=this || failed || audio==null) return;
            try {
                long ctx=ALC10.alcGetCurrentContext();
                if (ctx==0) return;
                if (context!=ctx) { source=buffer=0;context=ctx; }
                if (source==0) {
                    var pcm=audio.format;
                    buffer=AL10.alGenBuffers();
                    if (buffer==0) throw new IllegalStateException("Audio buffer unavailable");
                    AL10.alBufferData(buffer,pcm.channels()==1?AL10.AL_FORMAT_MONO16:AL10.AL_FORMAT_STEREO16,
                            audio.samples,pcm.rate());
                    source=AL10.alGenSources();
                    if (source==0) throw new IllegalStateException("Audio source unavailable");
                    AL10.alSourcei(source,AL10.AL_BUFFER,buffer);
                    AL10.alSourcei(source,AL10.AL_LOOPING,standby==null?AL10.AL_TRUE:AL10.AL_FALSE);
                    AL10.alSourcei(source,AL10.AL_SOURCE_RELATIVE,AL10.AL_TRUE);
                    gain();
                    AL10.alSourcef(source,AL11.AL_SEC_OFFSET,position()/1000f);
                    AL10.alSourcePlay(source);
                    if (AL10.alGetSourcei(source,AL10.AL_SOURCE_STATE)!=AL10.AL_PLAYING)
                        throw new IllegalStateException("Could not start Umbra music");
                } else {
                    AL10.alSourcei(source,AL10.AL_LOOPING,standby==null?AL10.AL_TRUE:AL10.AL_FALSE);
                    int actual=Math.round(AL10.alGetSourcef(source,AL11.AL_SEC_OFFSET)*1000);
                    int distance=Math.abs(actual-position());
                    if (AL10.alGetSourcei(source,AL10.AL_SOURCE_STATE)==AL10.AL_STOPPED) {
                        AL10.alSourcef(source,AL11.AL_SEC_OFFSET,position()/1000f);
                        AL10.alSourcePlay(source);
                    } else if (Math.min(distance,audio.format.duration()-distance)>55)
                        AL10.alSourcef(source,AL11.AL_SEC_OFFSET,position()/1000f);
                }
            } catch (RuntimeException e) { fail(e); }
        }
        void gain() {
            float focus=ClientHubUmbraEvent.heart(net.minecraft.Util.getMillis())?.08f:1;
            AL10.alSourcef(source,AL10.AL_GAIN,volume*focus*Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.RECORDS));
        }
    }

    private static boolean inside() {
        var mc=Minecraft.getInstance();
        return mc.level!=null && mc.level.dimension()==UmbraTransit.UMBRA && mc.player!=null;
    }
    private static void clear(boolean disconnect) {
        if (session!=null) session.stop();
        session=standby=null;
        switchAt=Long.MAX_VALUE;
        if (disconnect) { cache.clear();cached=0; }
    }
    private static Session find(String hash) {
        if (session!=null && session.hash.equals(hash)) return session;
        if (standby!=null && standby.hash.equals(hash)) return standby;
        return null;
    }
    private static Session prepare(String hash,int size) {
        var existing=find(hash);
        if (existing!=null) return existing;
        var track=new Session(hash);
        byte[] bytes=cache.get(hash);
        if (bytes!=null) decodeAsync(track,bytes);
        else {
            track.file=new byte[size];
            HubResonanceNetwork.download(hash);
        }
        return track;
    }
    public static void offer(Track t) {
        if (!inside() || t.bytes()==0) { clear(false);return; }
        if (t.hash().length()!=64 || t.bytes()<10 || t.bytes()>MAX_BYTES ||
                t.nextHash().length()!=64 || t.nextBytes()<10 || t.nextBytes()>MAX_BYTES ||
                t.duration()<8000 || t.duration()>MAX_SECONDS*1000 || t.position()<0 ||
                !Float.isFinite(t.volume()) || t.volume()<0 || t.volume()>1) return;
        if (session!=null && session.connection!=ClientHub.connection()) clear(true);
        var now=Util.getMillis();
        var current=prepare(t.hash(),t.bytes());
        var next=t.hash().equals(t.nextHash())?null:prepare(t.nextHash(),t.nextBytes());
        if (session!=null && session!=current) session.stop();
        session=current;
        standby=next;
        session.volume=t.volume();
        session.origin=now-t.position();
        switchAt=standby==null?Long.MAX_VALUE:session.origin+t.duration();
        if (now>=switchAt) rotate();
        else session.sync();
    }
    private static void rotate() {
        // Keep the old buffer until the next announcement, in case the playlist alternates A/B.
        var old=session;
        old.stop();
        session=standby;
        standby=old;
        session.volume=old.volume;
        session.origin=switchAt;
        switchAt=Long.MAX_VALUE;
        session.sync();
    }
    public static void append(Slice s) {
        var current=find(s.hash());
        if (current==null || current.file==null || s.offset()!=current.offset ||
                s.data().length>current.file.length-current.offset) return;
        System.arraycopy(s.data(),0,current.file,current.offset,s.data().length);
        current.offset+=s.data().length;
        if (current.offset!=current.file.length) return;
        byte[] bytes=current.file;
        current.file=null;
        decodeAsync(current,bytes);
    }
    private static void decodeAsync(Session current,byte[] bytes) {
        CompletableFuture.supplyAsync(()->{
            try {
                if (!HubUmbraAudio.hash(bytes).equals(current.hash)) throw new IllegalArgumentException("Invalid audio digest");
                // Count samples first to bound memory even for malformed or high-bitrate input.
                var pcm=decode(bytes,(samples,length,rate,channels)->{});
                ShortBuffer data=BufferUtils.createShortBuffer(pcm.frames()*pcm.channels());
                decode(bytes,(samples,length,rate,channels)->data.put(samples,0,length));
                return new Audio(pcm,data.flip());
            } catch (Exception e) { throw new java.util.concurrent.CompletionException(e); }
        },Util.backgroundExecutor()).whenComplete((audio,problem)->Minecraft.getInstance().execute(()->{
            if ((session!=current && standby!=current) || !inside()) return;
            if (problem!=null) { current.fail(problem);return; }
            if (cache.putIfAbsent(current.hash,bytes)==null) cached+=bytes.length;
            while (cached>CACHE_BYTES) cached-=cache.remove(cache.keySet().iterator().next()).length;
            current.audio=audio;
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
        if (Util.getMillis()>=switchAt) rotate();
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
