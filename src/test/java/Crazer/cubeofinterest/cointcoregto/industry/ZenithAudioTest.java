package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ZenithAudioTest {
    @Test void eachCueFiresOnceEvenOnRepeatedOrCorrectedTicksAndConsecutiveFlights() {
        var cursor=new ZenithAudio.Cursor();
        for (var tier : ZenithTier.values()) {
            for (int flight=0;flight<2;flight++) {
                cursor.reset();
                var played=new ArrayList<ZenithAudio.Cue>();
                for (int t=0;t<tier.ticks();t++) {
                    ZenithAudio.Cue cue;
                    while ((cue=cursor.poll(tier,t,true))!=null) {
                        assertEquals(t,cue.tick());
                        assertTrue(cue.pitch()>=.5f && cue.pitch()<=2);
                        assertTrue(cue.volume()>0 && cue.volume()<=1);
                        played.add(cue);
                    }
                    assertNull(cursor.poll(tier,t-1,true));
                }
                assertEquals(List.of(ZenithAudio.track(tier)),played);
            }
        }
    }

    @Test void noBacklogOnArrivalAndNoSoundsFromMissingHardwareOnEditedStructures() {
        var cursor=new ZenithAudio.Cursor();
        assertNull(cursor.poll(ZenithTier.LUV,147,true));
        assertEquals(149,cursor.poll(ZenithTier.LUV,150,true).tick());
        assertNull(cursor.poll(ZenithTier.LUV,153,false));
        assertEquals(154,cursor.poll(ZenithTier.LUV,154,false).tick());
        assertNull(cursor.poll(ZenithTier.LUV,161,false));
        assertNull(cursor.poll(ZenithTier.LUV,399,true));
    }

    @Test void launchAndFastCutMatchTheFilm() {
        var cursor=new ZenithAudio.Cursor();
        assertEquals("zenith_motor",cursor.poll(ZenithTier.MAX,3,true).sound().getPath());
        assertEquals("zenith_winch",cursor.poll(ZenithTier.MAX,3,true).sound().getPath());
        assertNull(cursor.poll(ZenithTier.MAX,3,true));
        cursor.reset();
        assertNull(cursor.poll(ZenithTier.MAX,9,true));
        assertEquals(List.of(154,170,186,ZenithFlight.crossingTick(16),
                        ZenithFlight.crossingTick(37),ZenithFlight.crossingTick(55)),
                Arrays.stream(ZenithAudio.track(ZenithTier.LUV))
                        .filter(c -> c.sound().getPath().contains("note_"))
                        .map(ZenithAudio.Cue::tick).toList());
        var fast=ZenithAudio.track(ZenithTier.MAX);
        assertEquals(List.of(0,1,15,20,36),Arrays.stream(fast).map(ZenithAudio.Cue::tick).toList());
        assertEquals("zenith_detach",fast[4].sound().getPath());
    }

    @Test void everyCueHasLocalisedSubtitlesAndPositionalMonoAudio() throws IOException {
        var root=Path.of("src/main/resources/assets/cointcoregto");
        JsonObject sounds=JsonParser.parseString(Files.readString(root.resolve("sounds.json"))).getAsJsonObject();
        var ru=JsonParser.parseString(Files.readString(root.resolve("lang/ru_ru.json"))).getAsJsonObject();
        var en=JsonParser.parseString(Files.readString(root.resolve("lang/en_us.json"))).getAsJsonObject();
        var keys=new java.util.HashSet<>(List.of(ZenithAudio.SERVICE.getPath()));
        for (var tier : ZenithTier.values())
            for (var cue : ZenithAudio.track(tier)) keys.add(cue.sound().getPath());
        for (var key : keys) {
            var event=sounds.getAsJsonObject(key);
            String subtitle=event.get("subtitle").getAsString();
            assertTrue(ru.has(subtitle) && en.has(subtitle),key);
            var asset=event.getAsJsonArray("sounds").get(0).getAsJsonObject();
            assertEquals("cointcoregto:"+key,asset.get("name").getAsString());
            assertEquals(key.equals("zenith_service")?24:96,asset.get("attenuation_distance").getAsInt());
            byte[] data=Files.readAllBytes(root.resolve("sounds/"+key+".ogg"));
            int packet=27+(data[26]&255);
            assertEquals("OggS",new String(data,0,4,java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals("vorbis",new String(data,packet+1,6,java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals(1,data[packet+11],key);
        }
    }
}
