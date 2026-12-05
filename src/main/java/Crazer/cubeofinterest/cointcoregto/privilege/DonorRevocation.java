package Crazer.cubeofinterest.cointcoregto.privilege;

import java.util.List;

/** Tracks donor entitlements, never treats an unavailable LP lookup as a loss. */
public final class DonorRevocation {
    private DonorRevocation() {}

    public enum Feature {
        FLY(1, true, "fly"), GOD(2, true, "god"), VANISH(4, false, "vanish", "v");

        public final int bit;
        public final boolean preserveInCreative;
        public final List<String> commands;

        Feature(int bit, boolean preserveInCreative, String... commands) {
            this.bit = bit;
            this.preserveInCreative = preserveInCreative;
            this.commands = List.of(commands);
        }
    }

    public record State(int entitled, int pending) {
        public State {
            if ((entitled & ~7) != 0 || (pending & ~7) != 0 || (entitled & pending) != 0)
                throw new IllegalArgumentException("Invalid donor revocation state");
        }

        public State observe(int current) {
            if ((current & ~7) != 0) throw new IllegalArgumentException("Invalid donor entitlement mask");
            return new State(current, (pending | (entitled & ~current)) & ~current);
        }

        public boolean empty() { return entitled == 0 && pending == 0; }
    }

    public interface Effects {
        boolean active(Feature feature) throws Exception;
        boolean permitted(Feature feature) throws Exception;
        void disable(Feature feature) throws Exception;
        void failed(Feature feature, Throwable failure);
    }

    public static int mask(String tier) {
        if (tier == null) return 0;
        return switch (tier) {
            case "thorium", "uranium", "plutonium" -> 0;
            case "quantum" -> 1;
            case "fusion" -> 3;
            case "singularity" -> 7;
            default -> throw new IllegalArgumentException("Unknown donor tier: " + tier);
        };
    }

    /** A protected active effect remains pending until it ends or its other permission ends. */
    public static State drain(State state, Effects effects) {
        int pending = state.pending;
        for (Feature feature : Feature.values()) {
            if ((pending & feature.bit) == 0) continue;
            try {
                if (!effects.active(feature)) pending &= ~feature.bit;
                else if (!effects.permitted(feature)) {
                    effects.disable(feature);
                    if (effects.active(feature)) throw new IllegalStateException("Provider did not disable " + feature);
                    pending &= ~feature.bit;
                }
            } catch (Exception | LinkageError error) {
                effects.failed(feature, error); // Retain the bit for a later retry/restart.
            }
        }
        return new State(state.entitled, pending);
    }
}
