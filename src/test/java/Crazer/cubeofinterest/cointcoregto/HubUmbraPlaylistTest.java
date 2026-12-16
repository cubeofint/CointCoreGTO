package Crazer.cubeofinterest.cointcoregto;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static Crazer.cubeofinterest.cointcoregto.HubUmbraPlaylist.*;
import static org.junit.jupiter.api.Assertions.*;

class HubUmbraPlaylistTest {
    private static Song song(String name,int duration,int bpm,int offset) {
        return new Song(name,name,new byte[0],new HubUmbraBeat(duration,bpm,offset));
    }
    private static HubUmbraPlaylist playlist(List<Song> tracks) {
        return new HubUmbraPlaylist(new Library(tracks,.55f,0),new Random(73),0);
    }

    @Test void noRepeatedTrackUntilEverySongHasPlayedIncludingShuffleSeam() {
        var tracks=List.of(song("a",10000,120,0),song("b",8900,100,103),song("c",12900,150,313));
        var player=playlist(tracks);
        long now=0;
        var orders=new HashSet<String>();
        for (int pass=0;pass<40;pass++) {
            var order=new StringBuilder();
            var visited=new HashSet<Song>();
            for (int i=0;i<tracks.size();i++) {
                Song current=player.current(),next=player.next();
                assertSame(current,player.offered(current.hash()));
                assertSame(next,player.offered(next.hash()));
                assertNull(player.offered("unknown"));
                assertTrue(visited.add(current));
                assertNotSame(current,next);
                order.append(current.hash());
                now+=current.grid().duration();
                assertFalse(player.advance(now-1));
                assertTrue(player.advance(now));
                assertSame(next,player.current());
                assertEquals(0,player.position(now));
            }
            orders.add(order.toString());
        }
        assertTrue(orders.size()>1);
    }

    @Test void nextGridTakesOverDuringAnActiveRound() {
        var a=new HubUmbraBeat(10000,120,300);
        var b=new HubUmbraBeat(13000,100,100);
        // 8300 and 9300 ms on A, then 100 ms on B would put two strikes only 800 ms apart.
        assertEquals(List.of(1300,2300,4300,5500,6700),a.next(7000,b));
        assertEquals(b.next(130),a.next(10130,b));
    }

    @Test void shortTracksFastForwardAndLatencyPreserveThePromisedNotes() {
        var tracks=List.of(song("a",8000,73,230),song("b",8230,96,610),song("c",8780,145,780));
        var player=playlist(tracks);
        for (long start=0;start<180000;start+=191) {
            player.advance(start);
            var hits=player.notes(player.position(start+175));
            assertEquals(5,hits.size());
            var clock=playlist(tracks);
            int last=0;
            for (int hit:hits) {
                assertTrue(hit-last>=810);
                long instant=start+175+hit;
                clock.advance(instant);
                var grid=clock.current().grid();
                int stride=grid.bpm()<=72?1:grid.bpm()<=144?2:4;
                double period=60000.*stride/grid.bpm();
                double phase=(clock.position(instant)-grid.offsetMs())/period;
                assertEquals(Math.round(phase),phase,0.001);
                last=hit;
            }
        }
    }

    @Test void singleTrackStillLoopsWithoutPreparingAnotherDownload() {
        var song=song("single",8300,134,170);
        var player=playlist(List.of(song));
        assertFalse(player.advance(83452));
        assertSame(song,player.next());
        assertEquals(song.grid().next(8210),player.notes(8210));
        assertEquals(452,player.position(83452));
    }

    @Test void emptyFolderKeepsLegacyModeAndInvalidPlaylistReportsIndividualErrors(@TempDir Path temp) throws Exception {
        var warnings=new ArrayList<String>();
        assertNull(load(temp,warnings::add));
        var folder=temp.resolve("music");
        assertTrue(Files.isDirectory(folder));
        Files.writeString(folder.resolve("notes.txt"),"ignored");
        assertNull(load(temp,warnings::add));
        Files.writeString(folder.resolve("bad.mp3"),"short");
        Files.writeString(folder.resolve("ритм.MP3"),"short");
        assertThrows(IOException.class,()->load(temp,warnings::add));
        assertEquals(2,warnings.size());
        Files.writeString(temp.resolve("music.json"),"{\"enabled\":false}");
        assertNull(load(temp,warnings::add));
    }
}
