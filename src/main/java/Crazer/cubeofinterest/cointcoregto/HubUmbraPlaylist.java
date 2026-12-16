package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.Gson;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

import static Crazer.cubeofinterest.cointcoregto.HubUmbraAudio.*;

/** A shuffled bag. Keep the next two grids fixed even when a turn crosses a shuffle boundary. */
final class HubUmbraPlaylist {
    private static final String DEFAULTS="""
            {
              "enabled": true,
              "file": "umbra.mp3",
              "bpm": 0,
              "offsetMs": null,
              "volume": 0.65,
              "tracks": {}
            }
            """;
    private static final int MAX_TRACKS=64, MAX_TOTAL=96*1024*1024;
    private record Timing(double bpm,Integer offsetMs) {}
    private record Settings(Boolean enabled,String file,double bpm,Integer offsetMs,Float volume,Map<String,Timing> tracks) {}
    record Song(String name,String hash,byte[] data,HubUmbraBeat grid) {}
    record Library(List<Song> songs,float volume,int skipped) {}

    static Library load(Path dir,Consumer<String> warning) throws IOException {
        var music=dir.resolve("music");
        Files.createDirectories(music);
        var config=dir.resolve("music.json");
        if (Files.notExists(config)) Files.writeString(config,DEFAULTS,java.nio.file.StandardOpenOption.CREATE_NEW);
        var options=new Gson().fromJson(Files.readString(config),Settings.class);
        if (options==null) throw new IOException("Empty music.json");
        if (Boolean.FALSE.equals(options.enabled())) return null;
        float volume=options.volume()==null?.65f:options.volume();
        if (!Float.isFinite(volume) || volume<0 || volume>1) throw new IOException("Volume must be 0–1");
        List<Path> files;
        if (Files.isSymbolicLink(music)) throw new IOException("Expected a local music folder");
        try (var paths=Files.list(music)) {
            files=paths.filter(p->p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp3"))
                    .filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).limit(MAX_TRACKS+1)
                    // When copies share audio, prefer a file with explicit beat settings.
                    .sorted(Comparator.<Path,Boolean>comparing(p->options.tracks()==null ||
                            options.tracks().get(p.getFileName().toString())==null).thenComparing(Path::getFileName))
                    .toList();
        }
        if (files.size()>MAX_TRACKS) throw new IOException("Playlist exceeds "+MAX_TRACKS+" MP3 files");
        boolean legacy=files.isEmpty();
        if (legacy) {
            String name=options.file()==null?"umbra.mp3":options.file();
            if (!name.matches("(?iu)[\\p{L}\\p{N} _.()-]{1,120}\\.mp3"))
                throw new IOException("Use an MP3 filename without folders");
            var path=dir.resolve(name);
            if ("umbra.mp3".equals(name) && Files.notExists(path)) return null;
            if (!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing MP3 file");
            files=List.of(path);
        }
        var songs=new ArrayList<Song>();
        var seen=new HashSet<String>();
        int total=0;
        String lastError="";
        for (var path:files) {
            String name=path.getFileName().toString();
            var timing=legacy?new Timing(options.bpm(),options.offsetMs()):
                    options.tracks()==null?null:options.tracks().get(name);
            try {
                byte[] raw;
                try (var in=Files.newInputStream(path)) { raw=in.readNBytes(MAX_BYTES+1); }
                if (raw.length>MAX_BYTES) throw new IOException("MP3 exceeds 6 MiB");
                byte[] audio=audioOnly(raw);
                String hash=hash(audio);
                if (seen.contains(hash)) throw new IOException("Duplicate audio");
                var detector=new HubUmbraBeat.Detector();
                var format=decode(audio,detector);
                var grid=detector.analyze(format.duration(),timing==null?0:timing.bpm(),timing==null?null:timing.offsetMs());
                songs.add(new Song(name,hash,audio,grid));
                seen.add(hash);
                total+=audio.length;
            } catch (Exception e) {
                lastError=name+" · "+e.getMessage();
                warning.accept(lastError);
            }
            if (total>MAX_TOTAL) throw new IOException("Playlist exceeds 96 MiB");
        }
        if (songs.isEmpty()) throw new IOException("No playable MP3 · "+lastError);
        return new Library(List.copyOf(songs),volume,files.size()-songs.size());
    }

    private final Library library;
    private final Random random;
    private final ArrayList<Song> bag;
    private int index;
    private long start;
    private Song current,next,after;
    HubUmbraPlaylist(Library library,Random random,long start) {
        this.library=library;
        this.random=random;
        this.start=start;
        bag=new ArrayList<>(library.songs());
        index=bag.size();
        current=draw(null);
        next=draw(current);
        after=draw(next);
    }
    private Song draw(Song previous) {
        if (index==bag.size()) {
            Collections.shuffle(bag,random);
            if (bag.size()>1 && bag.get(0)==previous) Collections.swap(bag,0,1+random.nextInt(bag.size()-1));
            index=0;
        }
        return bag.get(index++);
    }
    boolean advance(long now) {
        long before=start;
        while (now-start>=current.grid.duration()) {
            start+=current.grid.duration();
            current=next;
            next=after;
            after=draw(next);
        }
        return start!=before && current!=next;
    }
    Song current() { return current; }
    Song next() { return next; }
    float volume() { return library.volume; }
    int position(long now) { return Math.toIntExact(now-start); }
    List<Integer> notes(int position) { return current.grid.next(position,next.grid,after.grid); }
    Song offered(String hash) {
        return current.hash.equals(hash)?current:next.hash.equals(hash)?next:null;
    }
    String status() {
        return current.name+" · "+current.grid.bpm()+" BPM · смещение "+current.grid.offsetMs()+" мс · "
                +current.grid.duration()/1000+" с"+(current==next?"":" · В списке "+bag.size()+" · Далее "+next.name)
                +(library.skipped==0?"":" · Пропущено "+library.skipped+" (см. журнал)");
    }
}
