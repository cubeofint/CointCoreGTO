package Crazer.cubeofinterest.cointcoregto.industry;

/** Reconstruct the cable, grapple and launch cradle from a single server deadline.
 * All times are in a 30-unit cycle, including on the fast endgame tiers. */
record ZenithFlight(float cradle, float hook, float grip, float feed, float open, float power) {
    static final float REST = 24, HANDOFF = 59, ORBIT = 229;
    static final float DOCKED = 5.8f, START = 10, TOP = 17.5f, RELEASE = 18.2f, UNLOAD = 23.5f;
    private static final ZenithFlight IDLE = new ZenithFlight(0, REST, 0, 0, 0, 0);

    static float ease(float start, float end, float time) {
        float u = Math.max(0, Math.min(1, (time - start) / (end - start)));
        return u*u*(3 - 2*u);
    }

    static ZenithFlight at(float t) {
        if (t < 0 || t >= 30) return IDLE;
        // Hold both decks level while the docking shoes release. The winch can
        // accelerate again only after the load has cleared the guide rollers.
        float cradle = HANDOFF * (ease(START, TOP, t) - ease(19, 28.7f, t));
        float hook;
        if (t < DOCKED) hook = REST * (1 - ease(.45f, DOCKED, t));
        else if (t < RELEASE) hook = cradle;
        else if (t < UNLOAD) hook = HANDOFF + (ORBIT - HANDOFF) * ease(RELEASE, UNLOAD, t);
        else hook = ORBIT - (ORBIT - REST) * ease(23.8f, 30, t);
        float grip = ease(DOCKED, 7.55f, t) * (1 - ease(22.9f, UNLOAD, t));
        float feed = ease(1.7f, 4.95f, t);
        float open = ease(10.3f, 13.5f, t) * (1 - ease(28.6f, 30, t));
        float power = ease(7, 10.55f, t) * (1 - ease(20.8f, 24, t));
        return new ZenithFlight(cradle, hook, grip, feed, open, power);
    }

    // Trigger crossing sounds at the same instant as the moving deck, including
    // when an entire 30-unit sequence lasts only 60 game ticks.
    static int crossingTick(int ring) {
        for (int tick = 200; tick <= 350; tick++)
            if (at(tick / 20f).cradle + 7 >= ring) return tick;
        throw new IllegalArgumentException("Unreachable ring " + ring);
    }
}
