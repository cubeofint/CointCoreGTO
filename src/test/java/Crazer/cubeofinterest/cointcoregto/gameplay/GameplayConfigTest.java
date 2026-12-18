package Crazer.cubeofinterest.cointcoregto.gameplay;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GameplayConfigTest {
    private static String defaults() throws IOException {
        try (var in = GameplayConfig.class.getResourceAsStream("/cointcoregto/gameplay.json")) {
            assertNotNull(in);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test void stockProgressionAndTechnicalHomeRanks() throws IOException {
        var config = GameplayConfig.parse(defaults());
        assertEquals(List.of("stone", "steam", "ulv", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv",
                "uhv", "uev", "uiv", "uxv", "opv", "max", "sg"), config.eras().stream().map(GameplayConfig.Era::group).toList());
        assertEquals("3BC9246D8FD4B649", config.eras().get(0).quest());
        assertEquals("5D828A5258BFF11F", config.eras().get(5).quest());
        assertEquals("3448FEC025A0CA9C", config.eras().get(17).quest());
        assertEquals(5, config.highestEra(Set.of("quantum", "stone", "hv")));
        assertEquals(-1, config.highestEra(Set.of("admin", "fusion")));
        assertNull(config.highestDonor(Set.of("hv", "admin")));
        var tier = config.highestDonor(Set.of("plutonium", "fusion", "thorium"));
        assertEquals(new GameplayConfig.Donor("fusion", 150, 75, 5), tier);
        assertEquals(11, config.homes(5, tier, false));
        assertEquals(28, config.homes(5, tier, true));
        assertEquals(0, config.homes(-1, null, false));
        assertEquals(24, config.homes(17, config.highestDonor(Set.of("singularity")), false));
    }

    @Test void clientServerParityAndTimers() throws IOException {
        var cfg = GameplayConfig.parse(defaults());
        assertEquals(35, cfg.tooltips().size());
        assertTrue(cfg.tooltips().get("minecraft:hopper").contains("{limit}"));
        assertEquals(22, cfg.cleanup().fastItems().size());
        assertTrue(cfg.cleanup().fastItems().containsAll(Set.of("gtceu:tiny_ash_dust", "minecraft:cobblestone")));
        assertFalse(cfg.cleanup().fastItems().contains("minecraft:diamond"));
        assertEquals(50, cfg.cleanup().safeRadius());
        assertEquals(200, cfg.cleanup().fastAgeTicks());
        assertEquals(12000, cfg.cleanup().intervalTicks());
        assertEquals(64, cfg.cleanup().batchSize());
        assertEquals(300, cfg.chargeCooldownSeconds());
        assertEquals(1_000_000L, cfg.chargeEU());
        assertEquals(36, cfg.kits().slots().get("uranium"));
        assertEquals(33, cfg.kits().slots().get("fusion"));
        assertEquals(7, cfg.welcome().size());
    }

    @Test void ambiguousQuestAndUnsafeCleanupAreRejected() throws IOException {
        var json = defaults();
        assertThrows(IllegalArgumentException.class, () -> GameplayConfig.parse(
                json.replace("24C53B5FF515ACAC", "3BC9246D8FD4B649")));
        assertThrows(IllegalArgumentException.class, () -> GameplayConfig.parse(
                json.replace("\"safeRadius\": 50", "\"safeRadius\": 0")));
        assertThrows(IllegalArgumentException.class, () -> GameplayConfig.parse(
                json.replace("minecraft:stone", "minecraft:*")));
    }

    @Test void voteInitiatorCountsOnceAndTieDoesNotPass() throws IOException {
        var votes = new ServerVotes(GameplayConfig.parse(defaults()));
        UUID first = UUID.randomUUID(), other = UUID.randomUUID();
        votes.begin(ServerVotes.Choice.DAY, first, 100);
        assertTrue(votes.passed());
        assertFalse(votes.record(first, false));
        assertTrue(votes.record(other, false));
        assertFalse(votes.record(other, true));
        assertFalse(votes.passed());
        assertTrue(votes.record(UUID.randomUUID(), true));
        assertTrue(votes.passed());
        votes.begin(ServerVotes.Choice.RAIN, other, 200);
        assertEquals(1, votes.yesCount());
        assertTrue(votes.record(first, false));
        assertFalse(votes.passed());
    }
}
