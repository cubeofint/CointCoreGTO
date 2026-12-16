package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubUmbraPlaylist.Song;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

import static Crazer.cubeofinterest.cointcoregto.HubUmbraAudio.CHUNK;

/** Server-owned island clock. Only the current and upcoming tracks can be requested. */
final class HubUmbraMusic {
    private static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger("CointCoreGTO:Umbra");
    private final HubReactor reactor;
    private HubUmbraPlaylist playlist;
    private boolean loading;
    private String error;
    private final ArrayDeque<Stream> sending=new ArrayDeque<>();

    static final class Stream {
        final ServerPlayer player;
        final HashMap<String,Integer> offsets=new HashMap<>();
        boolean queued;
        Stream(ServerPlayer player) { this.player=player; }

        boolean pending(Song song) {
            return offsets.getOrDefault(song.hash(),Integer.MAX_VALUE)<song.data().length;
        }
    }

    HubUmbraMusic(HubReactor reactor) { this.reactor=reactor; }

    String status() {
        String current=playlist==null?"Ритм без трека · config/cointcoregto/umbra/music.json":playlist.status();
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
            try { return HubUmbraPlaylist.load(path,msg->LOG.warn("Пропущен трек Умбры · {}",msg)); }
            catch (Exception e) { throw new java.util.concurrent.CompletionException(e); }
        },Util.backgroundExecutor()).whenComplete((loaded,failure)->reactor.server.execute(()->{
            if (HubReactor.get(reactor.server)!=reactor) return;
            loading=false;
            if (failure==null) {
                playlist=loaded==null?null:new HubUmbraPlaylist(loaded,ThreadLocalRandom.current(),Util.getMillis());
                error=null;
                if (loaded!=null) for (var song:loaded.songs())
                    LOG.info("Трек Умбры · {} · {} BPM · смещение {} мс",song.name(),song.grid().bpm(),song.grid().offsetMs());
                changed.run();
            } else {
                var cause=failure.getCause()==null?failure:failure.getCause();
                error=cause.getMessage()==null?cause.getClass().getSimpleName():cause.getMessage();
            }
            if (failure==null) LOG.info(status()); else LOG.warn(status(),failure);
            if (caller!=null) caller.sendSystemMessage(Component.literal(status()));
        }));
    }

    private int position(ServerPlayer p,long now) {
        return playlist.position(now+HubResonanceRhythm.latency(p.latency)/2);
    }
    List<Integer> notes(ServerPlayer p,long now) {
        return playlist==null?List.of():playlist.notes(position(p,now));
    }
    void sync(ServerPlayer p,long now) {
        if (playlist==null) return;
        var song=playlist.current();
        var next=playlist.next();
        HubResonanceNetwork.music(p,new HubResonanceNetwork.Track(song.hash(),song.data().length,position(p,now),
                playlist.volume(),song.grid().duration(),next.hash(),next.data().length));
    }
    void reset(Stream stream) {
        if (playlist==null) {
            leave(stream);
            HubResonanceNetwork.music(stream.player,new HubResonanceNetwork.Track("",0,0,0,0,"",0));
        } else {
            // Preserve a partial prefetch when that song becomes current.
            stream.offsets.keySet().removeIf(hash->playlist.offered(hash)==null);
            sync(stream.player,Util.getMillis());
        }
    }
    void request(Stream stream,String hash) {
        if (playlist==null || playlist.offered(hash)==null || stream.offsets.putIfAbsent(hash,0)!=null) return;
        enqueue(stream);
    }
    private void enqueue(Stream stream) {
        if (!stream.queued) {
            stream.queued=true;
            sending.addLast(stream);
        }
    }
    void leave(Stream stream) {
        if (stream.queued) sending.remove(stream);
        stream.queued=false;
        stream.offsets.clear();
    }
    boolean tick(long now) {
        if (playlist==null) return false;
        boolean changed=playlist.advance(now);
        // Current audio has priority. Bound throughput to one packet per visitor and 12 per tick.
        var current=playlist.current();
        var next=playlist.next();
        for (int n=Math.min(12,sending.size());n>0;n--) {
            var stream=sending.removeFirst();
            stream.queued=false;
            if (!stream.player.connection.connection.isConnected()) continue;
            Song song=stream.pending(current)?current:next;
            if (!stream.pending(song)) continue;
            int offset=stream.offsets.get(song.hash());
            int end=Math.min(offset+CHUNK,song.data().length);
            HubResonanceNetwork.music(stream.player,new HubResonanceNetwork.Slice(song.hash(),offset,
                    Arrays.copyOfRange(song.data(),offset,end)));
            stream.offsets.put(song.hash(),end);
            if (stream.pending(current) || stream.pending(next)) enqueue(stream);
        }
        return changed;
    }
}
