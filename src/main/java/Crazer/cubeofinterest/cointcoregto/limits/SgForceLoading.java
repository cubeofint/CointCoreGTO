package Crazer.cubeofinterest.cointcoregto.limits;

import org.apache.logging.log4j.LogManager;
import dev.architectury.event.CompoundEventResult;
import dev.ftb.mods.ftbchunks.api.ClaimResult;
import dev.ftb.mods.ftbchunks.api.ClaimedChunk;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.event.ClaimedChunkEvent;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.apache.logging.log4j.Logger;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.UUID;

final class SgForceLoading {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:SgForceLoading");
    private static final String DENIED = "Команда завершила квест SG. Принудительная прогрузка недоступна.";
    private static boolean installed;
    private static SgForceLoading current;
    private final MinecraftServer server;
    private final long questId;
    private final ArrayDeque<ClaimedChunk> pending = new ArrayDeque<>();
    private boolean missingQuest;
    private int unloaded, skipped;

    SgForceLoading(MinecraftServer server, long questId) {
        this.server = server;
        this.questId = questId;
        if (!installed) {
            ClaimedChunkEvent.BEFORE_LOAD.register((source, chunk) -> {
                SgForceLoading active = current;
                if (active != null && source.getServer() == active.server && active.completed(chunk)) {
                    return CompoundEventResult.interruptFalse(ClaimResult.customProblem(DENIED));
                }
                return CompoundEventResult.pass();
            });
            installed = true;
        }
        current = this;
    }

    void close() {
        pending.clear();
        if (current == this) current = null;
    }

    private boolean completed(ClaimedChunk chunk) {
        var file = ServerQuestFile.INSTANCE;
        if (file == null) return false;
        var team = chunk.getTeamData().getTeam();
        if (!team.isValid() || team.isServerTeam()) return false;
        var quest = file.getQuest(questId);
        if (quest == null) return false;
        // Team quests have one shared completion flag. Do not create missing progress or inspect LP ranks.
        TeamData data = file.getNullableTeamData(team.getId());
        return data != null && data.isCompleted(quest);
    }

    Component scan(boolean enqueue) {
        var file = ServerQuestFile.INSTANCE;
        if (file == null || !FTBChunksAPI.api().isManagerLoaded()) {
            return Component.literal("FTB Quests или FTB Chunks ещё не загружены.");
        }
        if (file.getQuest(questId) == null) {
            if (!missingQuest) LOG.warn("[GTO] Quest {} not found. No chunks will be unloaded.", Long.toHexString(questId));
            missingQuest = true;
            return Component.literal("Квест SG не найден. Прогрузки не менялись.");
        }
        missingQuest = false;
        var teams = new HashMap<UUID, Boolean>();
        int count = 0;
        for (var chunk : FTBChunksAPI.api().getManager().getAllClaimedChunks()) {
            if (!chunk.isForceLoaded()) continue;
            var id = chunk.getTeamData().getTeam().getId();
            if (teams.computeIfAbsent(id, ignored -> completed(chunk))) {
                count++;
                if (enqueue) pending.addLast(chunk);
            }
        }
        long done = teams.values().stream().filter(Boolean::booleanValue).count();
        return Component.literal("SG · команд с прогрузкой после завершения " + done
                + " · прогружаемых чанков " + count + " · в очереди " + pending.size());
    }

    void tick(boolean rescan) {
        if (!rescan && pending.isEmpty()) return;
        try {
            runPass(rescan);
        } catch (RuntimeException error) {
            pending.clear();
            unloaded = skipped = 0;
            LOG.error("[GTO] SG force-loading check failed. Retrying on the next scan.", error);
        }
    }

    private void runPass(boolean rescan) {
        if (rescan && pending.isEmpty()) scan(true);
        if (pending.isEmpty()) return;
        // The FTB implementation may save chunk data on unload, so spread work across ticks.
        var chunk = pending.removeFirst();
        if (FTBChunksAPI.api().isManagerLoaded()
                && FTBChunksAPI.api().getManager().getChunk(chunk.getPos()) == chunk
                && chunk.isForceLoaded() && completed(chunk)) {
            var result = chunk.getTeamData().unForceLoad(server.createCommandSourceStack(), chunk.getPos(), false);
            if (result.isSuccess() && !chunk.isForceLoaded()) unloaded++;
            else skipped++;
        }
        if (pending.isEmpty()) {
            LOG.info("[GTO] SG force-loading pass finished. Unloaded {}, denied by FTB {}", unloaded, skipped);
            unloaded = skipped = 0;
        }
    }
}
