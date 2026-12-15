package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;

/** Local, transient. Comparing actual observations avoids replaying an upgrade when a chunk returns. */
final class ZenithActivation {
    static final int DURATION = 90;
    private int observed = -1;
    private int age = -1;

    void observe(int tier, boolean known) {
        if (!known || tier < 0 || tier < observed) age = -1;
        else if (observed >= 0 && tier > observed) age = 0;
        observed = known ? tier : -1;
    }

    void tick() {
        if (age >= 0 && ++age >= DURATION) age = -1;
    }

    int age() { return age; }
    ZenithTier tier() { return age < 0 ? null : ZenithTier.at(observed); }
}
