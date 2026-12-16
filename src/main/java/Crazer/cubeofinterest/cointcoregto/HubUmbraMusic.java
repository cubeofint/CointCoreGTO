package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.Gson;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static Crazer.cubeofinterest.cointcoregto.HubUmbraAudio.*;

/** One loop for the whole island. Only the lobby reads the file and distributes it. */
final class HubUmbraMusic {
    private static final String DEFAULTS="""
            {
              "enabled": true,
              "file": "umbra.mp3",
              "bpm": 0,
              "offsetMs": null,
              "volume": 0.65
            }
            """;
    private record Settings(Boolean enabled,String file,double bpm,Integer offsetMs,Float volume) {}
    record Song(String name,String hash,byte[] data,HubUmbraBeat grid,float volume) {}
    private final HubReactor reactor;
    private Song song;
    private long epoch;
    private boolean loading;
    private String error;
    private final ArrayDeque<Stream> sending=new ArrayDeque<>();

    static final class Stream {
        final ServerPlayer player;
        int offset;
        String hash;
        Stream(ServerPlayer player) { this.player=player; }
    }

    HubUmbraMusic(HubReactor reactor) { this.reactor=reactor; }

    static Song load(Path dir) throws Exception {
        Files.createDirectories(dir);
        var config=dir.resolve("music.json");
        if (Files.notExists(config)) Files.writeString(config,DEFAULTS,java.nio.file.StandardOpenOption.CREATE_NEW);
        var options=new Gson().fromJson(Files.readString(config),Settings.class);
        if (options==null) throw new IOException("Empty music.json");
        if (Boolean.FALSE.equals(options.enabled())) return null;
        String name=options.file()==null?"umbra.mp3":options.file();
        if (!name.matches("(?iu)[\\p{L}\\p{N} _.()-]{1,120}\\.mp3"))
            throw new IOException("Use an MP3 filename without folders");
        var path=dir.resolve(name);
        if ("umbra.mp3".equals(name) && Files.notExists(path)) return null;
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing MP3 file");
        float volume=options.volume()==null?.65f:options.volume();
        if (!Float.isFinite(volume) || volume<0 || volume>1) throw new IOException("Volume must be 0–1");
        byte[] raw;
        try (var in=Files.newInputStream(path)) { raw=in.readNBytes(MAX_BYTES+1); }
        if (raw.length>MAX_BYTES) throw new IOException("MP3 exceeds 6 MiB");
        byte[] audio=audioOnly(raw);
        var detector=new HubUmbraBeat.Detector();
        var format=decode(audio,detector);
        var grid=detector.analyze(format.duration(),options.bpm(),options.offsetMs());
        return new Song(name,hash(audio),audio,grid,volume);
    }

    String status() {
        String current=song==null?"Ритм без трека · config/cointcoregto/umbra/music.json":
                song.name+" · "+song.grid.bpm()+" BPM · смещение "+song.grid.offsetMs()+" мс · "+song.grid.duration()/1000+" с";
        return "Умбра · "+current+(loading?" · Анализ…":error==null?"":" · Ошибка загрузки · "+error);
    }

    void reload(CommandSourceStack caller,Runnable changed) {
        if (loading) {
            if (caller!=null) caller.sendSystemMessage(Component.literal(status()));
            return;
        }
        loading=true;
        var path=FMLPaths.CONFIGDIR.get().resolve("cointcoregto/umbra");
        CompletableFuture.supplyAsync(()->{
            try { return load(path); }
            catch (Exception e) { throw new java.util.concurrent.CompletionException(e); }
        },Util.backgroundExecutor()).whenComplete((loaded,failure)->reactor.server.execute(()->{
            if (HubReactor.get(reactor.server)!=reactor) return;
            loading=false;
            if (failure==null) {
                song=loaded;
                epoch=Util.getMillis();
                error=null;
                sending.removeIf(stream->song==null || !song.hash.equals(stream.hash));
                changed.run();
            } else {
                var cause=failure.getCause()==null?failure:failure.getCause();
                error=cause.getMessage()==null?cause.getClass().getSimpleName():cause.getMessage();
            }
            var log=LogManager.getLogger("CointCoreGTO:Umbra");
            if (failure==null) log.info(status()); else log.warn(status(),failure);
            if (caller!=null) caller.sendSystemMessage(Component.literal(status()));
        }));
    }

    private int position(ServerPlayer p,long now) {
        return Math.floorMod(now-epoch+HubResonanceRhythm.latency(p.latency)/2,song.grid.duration());
    }
    List<Integer> notes(ServerPlayer p,long now) {
        return song==null?List.of():song.grid.next(position(p,now));
    }
    void sync(ServerPlayer p,long now) {
        if (song!=null) HubResonanceNetwork.music(p,new HubResonanceNetwork.Track(
                song.hash,song.data.length,position(p,now),song.volume));
    }
    void reset(Stream stream) {
        // An unchanged MP3 can keep streaming while its beat settings are reloaded.
        if (song==null || !song.hash.equals(stream.hash)) {
            stream.offset=0;
            stream.hash=null;
        }
        if (song==null) HubResonanceNetwork.music(stream.player,new HubResonanceNetwork.Track("",0,0,0));
        else sync(stream.player,Util.getMillis());
    }
    void request(Stream stream,String hash) {
        if (song==null || stream.hash!=null || !song.hash.equals(hash)) return;
        stream.hash=hash;
        sending.addLast(stream);
    }
    void leave(Stream stream) { sending.remove(stream); }

    void tick() {
        // At most one 24 KiB packet per visitor per tick; bounded round-robin across the hub.
        for (int n=Math.min(12,sending.size());n>0;n--) {
            var stream=sending.removeFirst();
            if (!stream.player.connection.connection.isConnected()) continue;
            int end=Math.min(stream.offset+CHUNK,song.data.length);
            HubResonanceNetwork.music(stream.player,new HubResonanceNetwork.Slice(song.hash,stream.offset,
                    Arrays.copyOfRange(song.data,stream.offset,end)));
            stream.offset=end;
            if (end<song.data.length) sending.addLast(stream);
        }
    }
}
