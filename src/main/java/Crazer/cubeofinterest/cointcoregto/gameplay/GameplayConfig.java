package Crazer.cubeofinterest.cointcoregto.gameplay;

import Crazer.cubeofinterest.cointcoregto.privilege.DonorRevocation;
import com.google.gson.Gson;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

record GameplayConfig(List<Era> eras, List<Donor> donors, int adminHomes, int maxHomes, int donorCheckTicks,
                      int loginSyncTicks, int partySyncTicks, long chargeEU, int chargeCooldownSeconds,
                      int voteSeconds, int voteCooldownSeconds, int hoppersPerChunk, Cleanup cleanup, Kits kits,
                      int welcomeDelayTicks, int blankLines, List<String> welcome, Map<String, String> tooltips) {
    record Era(String quest, String group, String title, int homes) {}
    record Donor(String group, int claimed, int forceLoaded, int homes) {}
    record Kits(int defaultSlots, Map<String, Integer> slots, List<String> suggestions) {}
    record Cleanup(int fastCheckTicks, int fastAgeTicks, int intervalTicks, int warningTicks,
                   int safeRadius, int batchSize, Set<String> fastItems) {}

    static GameplayConfig load() {
        Path file = FMLPaths.CONFIGDIR.get().resolve("cointcoregto-gameplay.json");
        try {
            if (Files.notExists(file)) {
                try (var defaults = GameplayConfig.class.getResourceAsStream("/cointcoregto/gameplay.json")) {
                    if (defaults == null) throw new IOException("Missing default gameplay.json");
                    Files.copy(defaults, file);
                }
            }
            return parse(Files.readString(file));
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Cannot load " + file, e);
        }
    }

    static GameplayConfig parse(String json) {
        var config = new Gson().fromJson(json, GameplayConfig.class);
        config.validate();
        return config;
    }

    private void validate() {
        require(maxHomes > 0 && maxHomes <= 1000 && adminHomes >= 0 && adminHomes <= maxHomes, "homes");
        require(!eras.isEmpty() && !donors.isEmpty(), "eras/donors");
        Set<String> groups = new HashSet<>();
        Set<Long> quests = new HashSet<>();
        for (Era era : eras) {
            require(era.quest.matches("[a-fA-F0-9]{16}") && quests.add(Long.parseUnsignedLong(era.quest, 16))
                    && era.group.matches("[a-z0-9_-]+") && groups.add(era.group) && !era.title.isBlank()
                    && era.homes >= 0 && era.homes <= maxHomes, "era " + era.group);
        }
        for (Donor donor : donors) {
            DonorRevocation.mask(donor.group);
            require(donor.group.matches("[a-z0-9_-]+") && groups.add(donor.group)
                    && donor.homes >= 0 && donor.claimed >= 0 && donor.forceLoaded >= 0, "donor " + donor.group);
        }
        require(donorCheckTicks > 0 && loginSyncTicks > 0 && partySyncTicks > 0, "rank timers");
        require(chargeEU > 0 && chargeCooldownSeconds >= 0 && voteSeconds > 0 && voteSeconds <= 86400
                && voteCooldownSeconds >= 0 && hoppersPerChunk > 0, "commands/hoppers");
        require(cleanup.fastCheckTicks > 0 && cleanup.fastAgeTicks > 0 && cleanup.warningTicks > 0
                && cleanup.intervalTicks > cleanup.warningTicks && cleanup.batchSize > 0
                && cleanup.safeRadius > 0 && cleanup.fastItems.stream().allMatch(GameplayConfig::itemId), "cleanup");
        require(kits.defaultSlots >= 0 && kits.defaultSlots <= 36 && kits.slots.values().stream()
                .allMatch(n -> n >= 0 && n <= 36) && kits.suggestions != null, "kits");
        require(welcomeDelayTicks > 0 && blankLines >= 0 && blankLines <= 100 && welcome != null
                && tooltips.keySet().stream().allMatch(GameplayConfig::itemId), "welcome/tooltips");
    }

    private static boolean itemId(String id) {
        return id.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+");
    }

    private static void require(boolean valid, String field) {
        if (!valid) throw new IllegalArgumentException("Invalid gameplay setting: " + field);
    }

    int highestEra(Set<String> groups) {
        for (int i = eras.size() - 1; i >= 0; i--) if (groups.contains(eras.get(i).group)) return i;
        return -1;
    }

    Donor highestDonor(Set<String> active) {
        for (int i = donors.size() - 1; i >= 0; i--) if (active.contains(donors.get(i).group)) return donors.get(i);
        return null;
    }

    int homes(int era, Donor donor, boolean admin) {
        if (admin) return adminHomes;
        long base = era < 0 ? 0 : eras.get(era).homes;
        return (int) Math.min(maxHomes, base + (donor == null ? 0 : donor.homes));
    }
}
