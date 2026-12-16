package Crazer.cubeofinterest.cointcoregto;

import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.level.ServerPlayer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.function.LongPredicate;

public final class FTBQuestAccess {

    private static final Logger LOGGER =
            LogManager.getLogger("CointCoreGTO:DimensionAccess");

    private FTBQuestAccess() {
    }

    public static boolean isQuestCompleted(
            ServerPlayer player,
            String questIdHex
    ) {
        final long questId;

        try {
            questId = Long.parseUnsignedLong(
                    normalizeQuestId(questIdHex),
                    16
            );
        } catch (NumberFormatException exception) {
            LOGGER.error(
                    "Некорректный ID FTB-квеста: {}",
                    questIdHex,
                    exception
            );
            return false;
        }

        return completedQuests(player).test(questId);
    }

    static LongPredicate completedQuests(ServerPlayer player) {
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        if (file == null) return id -> false;

        TeamData progress = FTBTeamsAPI.api().getManager().getTeamForPlayer(player)
                .map(team -> file.getNullableTeamData(team.getId()))
                .orElse(null);

        return id -> {
            Quest quest = file.getQuest(id);
            return quest != null && progress != null && progress.isCompleted(quest);
        };
    }

    public static boolean hasQuest(long id) {
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        return file != null && file.getQuest(id) != null;
    }

    private static String normalizeQuestId(String value) {
        String result = value.trim();

        if (
                result.startsWith("0x")
                        || result.startsWith("0X")
        ) {
            result = result.substring(2);
        }

        return result;
    }
}
