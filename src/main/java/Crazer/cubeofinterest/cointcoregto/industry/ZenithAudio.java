package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;

/** Spatial one-shots from the launch film, placed on the same timeline as the animated parts. */
final class ZenithAudio {
    record Cue(int tick, ResourceLocation sound, int x, int height, float volume, float pitch, boolean fitting) {}

    static final ResourceLocation SERVICE = sound("service");
    private static final Cue[][] TRACKS = new Cue[ZenithTier.values().length][];
    static {
        for (var tier : ZenithTier.values()) TRACKS[tier.ordinal()] = score(tier.ticks());
    }

    private static ResourceLocation sound(String key) {
        return new ResourceLocation("cointcoregto", "zenith_" + key);
    }

    private final ArrayList<Cue> track = new ArrayList<>();
    private final int duration;

    private ZenithAudio(int duration) { this.duration = duration; }

    private void add(int step, String key, int x, int y, float volume, float pitch) {
        add(step,key,x,y,volume,pitch,false);
    }

    private void add(int step, String key, int x, int y, float volume, float pitch, boolean fitting) {
        track.add(new Cue(Math.round(step * duration / 600f),sound(key),x,y,volume,pitch,fitting));
    }

    private static Cue[] score(int duration) {
        var s = new ZenithAudio(duration);
        // A short, tapered bed instead of a persistent loop on an unloaded machine.
        for (int tick = 0; tick < duration; tick += 60)
            s.track.add(new Cue(tick,sound("motor"),0,15,.058f,1,false));
        if (duration <= 120) {
            // The MAX cut is three seconds long. Leave space for the next automatic launch.
            float speed = 60f/duration;
            s.add(9,"winch",0,22,.54f,1.74f*speed);
            s.add(149,"lock",0,8,.91f,1.62f*speed);
            s.add(197,"boost",0,11,.70f,speed);
            s.add(364,"detach",0,50,.82f,speed);
        } else {
            float speed = Math.min(1.55f,600f/duration);
            s.add(9,"winch",0,22,.59f,speed);
            s.add(34,"winch",-13,7,.29f,Math.min(2,1.45f*speed));
            s.add(39,"winch",13,7,.29f,Math.min(2,1.41f*speed));
            s.add(116,"lock",0,5,.47f,1.14f*speed);
            s.add(149,"lock",0,8,.91f,.93f*speed);
            s.add(153,"air",0,5,.54f,speed,true);
            s.add(154,"note_330",-4,6,.14f,1);
            s.add(160,"winch",4,5,.43f,Math.min(2,1.4f*speed),true);
            s.add(170,"note_440",0,6,.14f,1);
            s.add(184,"lock",4,5,.45f,.85f*speed,true);
            s.add(184,"air",0,4,.60f,1.12f*speed);
            s.add(186,"note_660",4,6,.14f,1);
            s.add(197,"climb",0,11,.71f,speed);
            s.add(220,"air",0,12,.37f,Math.min(2,1.8f*speed));
            s.add(ZenithFlight.crossingTick(16),"note_220",-4,16,.15f,1);
            s.add(260,"winch",5,68,.59f,.82f*speed);
            s.add(ZenithFlight.crossingTick(37),"note_330",0,37,.17f,1);
            s.add(280,"air",0,39,.33f,1.12f*speed);
            s.add(ZenithFlight.crossingTick(55),"note_440",4,55,.20f,1);
            s.add(350,"lock",0,63,.46f,1.2f*speed);
            s.add(360,"air",0,64,.38f,.9f*speed);
            s.add(364,"release",0,63,.76f,speed);
            s.add(364,"lock",0,8,.36f,.66f*speed);
            s.add(480,"air",0,56,.39f,Math.min(2,1.63f*speed));
            s.add(539,"brake",0,9,.50f,speed);
            s.add(540,"air",0,7,.58f,speed);
            s.add(573,"lock",0,4,.73f,.72f*speed);
            s.add(593,"lock",0,5,.46f,Math.min(2,1.3f*speed),true);
        }
        s.track.sort(Comparator.comparingInt(Cue::tick));
        return s.track.toArray(Cue[]::new);
    }

    static Cue[] track(ZenithTier tier) { return TRACKS[tier.ordinal()]; }

    // Keep a cursor per machine. Repeated/interpolated ticks cannot replay a hit,
    // and a late observer hears only what is happening now.
    static final class Cursor {
        private int index;
        void reset() { index = 0; }
        Cue poll(ZenithTier tier, int tick, boolean fittings) {
            var cues = track(tier);
            while (index < cues.length && cues[index].tick <= tick) {
                var cue = cues[index++];
                // The first update normally arrives a few ticks into the flight.
                // Keep the motor and first winch audible even on a 60-tick MAX run.
                int grace = cue.tick <= 9 ? 4 : 1;
                if (tick - cue.tick <= grace && (!cue.fitting || fittings)) return cue;
            }
            return null;
        }
    }
}
