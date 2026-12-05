package Crazer.cubeofinterest.cointcoregto.privilege;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static Crazer.cubeofinterest.cointcoregto.privilege.DonorRevocation.Feature.*;
import static org.junit.jupiter.api.Assertions.*;

class DonorRevocationTest {
    @Test
    void tiersMatchTheActualFeatureThresholds() {
        assertEquals(0, DonorRevocation.mask(null));
        for (String tier : List.of("thorium", "uranium", "plutonium")) assertEquals(0, DonorRevocation.mask(tier));
        assertEquals(1, DonorRevocation.mask("quantum"));
        assertEquals(3, DonorRevocation.mask("fusion"));
        assertEquals(7, DonorRevocation.mask("singularity"));
        assertThrows(IllegalArgumentException.class, () -> DonorRevocation.mask("unknown"));
    }

    @Test
    void anActiveDonorDoesNotLoseAnyNativeEffects() {
        Effects effects = new Effects();
        var state = DonorRevocation.drain(new DonorRevocation.State(7, 0), effects);
        assertEquals(7, state.entitled());
        assertEquals(EnumSet.allOf(DonorRevocation.Feature.class), effects.active);
        assertTrue(effects.disabled.isEmpty());
    }

    @Test
    void expiryTurnsOffEachActiveEffectOnlyOnce() {
        Effects effects = new Effects();
        var expired = new DonorRevocation.State(7, 0).observe(0);
        var drained = DonorRevocation.drain(expired, effects);
        assertTrue(drained.empty());
        assertEquals(List.of(FLY, GOD, VANISH), effects.disabled);
        assertTrue(effects.active.isEmpty());
        assertEquals(drained, DonorRevocation.drain(drained, effects));
        assertEquals(3, effects.disabled.size());
    }

    @Test
    void downgradeKeepsFlightWhileRemovingHigherTierEffects() {
        Effects effects = new Effects();
        var lower = DonorRevocation.drain(new DonorRevocation.State(7, 0).observe(1), effects);
        assertEquals(new DonorRevocation.State(1, 0), lower);
        assertEquals(EnumSet.of(FLY), effects.active);
        assertEquals(List.of(GOD, VANISH), effects.disabled);
    }

    @Test
    void otherActivePermissionsProtectStateUntilThosePermissionsEnd() {
        Effects effects = new Effects();
        effects.permitted.addAll(Set.of(FLY, GOD, VANISH));
        var expired = new DonorRevocation.State(7, 0).observe(0);
        assertEquals(expired, DonorRevocation.drain(expired, effects));
        assertTrue(effects.disabled.isEmpty());
        effects.permitted.remove(GOD);
        var next = DonorRevocation.drain(expired, effects);
        assertEquals(5, next.pending());
        assertEquals(List.of(GOD), effects.disabled);
    }

    @Test
    void inactiveNativeFlightNeverDisablesAnotherFlightSource() {
        Effects effects = new Effects();
        effects.active.clear(); // Vanilla/mod-item flight is outside the FTBE canFly flag.
        var expired = new DonorRevocation.State(1, 0).observe(0);
        assertTrue(DonorRevocation.drain(expired, effects).empty());
        assertTrue(effects.disabled.isEmpty());
    }

    @Test
    void providerFailureRetainsOnlyTheFailedEffectForRetryAfterRestart() {
        Effects effects = new Effects();
        effects.failDisable.add(GOD);
        var failed = DonorRevocation.drain(new DonorRevocation.State(7, 0).observe(0), effects);
        assertEquals(new DonorRevocation.State(0, 2), failed);
        assertEquals(List.of(GOD), effects.failures);
        assertEquals(EnumSet.of(GOD), effects.active);
        var restored = new DonorRevocation.State(failed.entitled(), failed.pending());
        effects.failDisable.clear();
        assertTrue(DonorRevocation.drain(restored, effects).empty());
    }

    @Test
    void unknownPermissionStateDoesNotRevokeAnExistingEffect() {
        Effects effects = new Effects();
        effects.permissionUnavailable = true;
        var expired = new DonorRevocation.State(1, 0).observe(0);
        assertEquals(expired, DonorRevocation.drain(expired, effects));
        assertTrue(effects.disabled.isEmpty());
        assertEquals(List.of(FLY), effects.failures);
    }

    @Test
    void anUnacknowledgedNativeToggleRemainsPending() {
        Effects effects = new Effects();
        effects.ignoreDisable.add(VANISH);
        var expired = new DonorRevocation.State(7, 0).observe(0);
        var next = DonorRevocation.drain(expired, effects);
        assertEquals(4, next.pending());
        assertEquals(List.of(VANISH), effects.failures);
    }

    @Test
    void renewalCancelsAQueuedRevocation() {
        Effects effects = new Effects();
        var expired = new DonorRevocation.State(7, 0).observe(0);
        var renewed = expired.observe(7);
        assertEquals(new DonorRevocation.State(7, 0), DonorRevocation.drain(renewed, effects));
        assertTrue(effects.disabled.isEmpty());
    }

    @Test
    void missingOptionalProviderDoesNotCrashTheOtherRevocations() {
        Effects effects = new Effects();
        effects.vanishUnavailable = true;
        var expired = DonorRevocation.drain(new DonorRevocation.State(7, 0).observe(0), effects);
        assertEquals(4, expired.pending());
        assertEquals(List.of(FLY, GOD), effects.disabled);
        effects.vanishUnavailable = false;
        assertTrue(DonorRevocation.drain(expired, effects).empty());
    }

    @Test
    void stateAndCreativeExceptionsHaveStrictBoundaries() {
        assertTrue(FLY.preserveInCreative);
        assertTrue(GOD.preserveInCreative);
        assertFalse(VANISH.preserveInCreative);
        assertThrows(IllegalArgumentException.class, () -> new DonorRevocation.State(8, 0));
        assertThrows(IllegalArgumentException.class, () -> new DonorRevocation.State(1, 1));
        assertThrows(IllegalArgumentException.class, () -> new DonorRevocation.State(0, -1));
    }

    private static class Effects implements DonorRevocation.Effects {
        final EnumSet<DonorRevocation.Feature> active = EnumSet.allOf(DonorRevocation.Feature.class);
        final EnumSet<DonorRevocation.Feature> permitted = EnumSet.noneOf(DonorRevocation.Feature.class);
        final EnumSet<DonorRevocation.Feature> failDisable = EnumSet.noneOf(DonorRevocation.Feature.class);
        final EnumSet<DonorRevocation.Feature> ignoreDisable = EnumSet.noneOf(DonorRevocation.Feature.class);
        final List<DonorRevocation.Feature> disabled = new ArrayList<>();
        final List<DonorRevocation.Feature> failures = new ArrayList<>();
        boolean permissionUnavailable;
        boolean vanishUnavailable;

        @Override public boolean active(DonorRevocation.Feature feature) {
            if (feature == VANISH && vanishUnavailable) throw new NoClassDefFoundError("vmod unavailable");
            return active.contains(feature);
        }
        @Override public boolean permitted(DonorRevocation.Feature feature) {
            if (permissionUnavailable) throw new IllegalStateException("LP unavailable");
            return permitted.contains(feature);
        }
        @Override public void disable(DonorRevocation.Feature feature) {
            if (failDisable.contains(feature)) throw new IllegalStateException("Native update failed");
            disabled.add(feature);
            if (!ignoreDisable.contains(feature)) active.remove(feature);
        }
        @Override public void failed(DonorRevocation.Feature feature, Throwable failure) { failures.add(feature); }
    }
}
