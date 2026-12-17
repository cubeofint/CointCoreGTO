package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.industry.ProjectWorks;
import Crazer.cubeofinterest.cointcoregto.industry.ZenithMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.CustomTask;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;

/** Full game nodes only. The lightweight station has neither GT nor FTB Quests. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID)
public final class GuideQuestBridge {
    private static long nextWarning;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void inspect(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || event.getHand() != InteractionHand.MAIN_HAND) return;
        var service = HubReactor.get(player.server);
        if (service == null || service.settings.lobby()) return;
        var level = player.serverLevel();
        var pos = event.getPos();
        var id = ForgeRegistries.BLOCKS.getKey(level.getBlockState(pos).getBlock());
        if (id == null || !id.getNamespace().equals(CointCoreGTO.MODID)
                || !(id.getPath().equals("project_press") || id.getPath().equals("project_zenith"))) return;
        var machine = MetaMachine.getMachine(level.getBlockEntity(pos));
        if (machine instanceof ProjectWorks.Controller press && press.works == ProjectWorks.PRESS && press.isFormed())
            service.guide.inspect(service, player, HubGuide.PRESS);
        if (machine instanceof ZenithMachine zenith && zenith.hasAssembledFrame())
            service.guide.inspect(service, player, HubGuide.ZENITH);
    }

    static void apply(ServerPlayer player, HubGuide.Progress progress) {
        try {
            var file = ServerQuestFile.INSTANCE;
            if (file == null || progress.demo()) return;
            var chapter = file.getChapter(HubGuide.CHAPTER);
            if (chapter == null) return;
            var data = FTBTeamsAPI.api().getManager().getTeamForPlayer(player)
                    .map(team -> file.getNullableTeamData(team.getId())).orElse(null);
            if (data == null || data.isLocked()) return;
            for (var page : HubGuide.ALL) {
                var quest = file.getQuest(page.questId());
                if (quest == null || quest.getChapter() != chapter || data.isCompleted(quest)
                        || !data.canStartTasks(quest)) continue;
                for (int i = 0; i < page.tasks(); i++) {
                    if (!progress.credited(page,i)) continue;
                    var task = file.getTask(page.taskId(i));
                    if (task instanceof CustomTask && task.getQuest() == quest && data.getProgress(task) == 0)
                        data.setProgress(task,1);
                }
            }
        } catch (RuntimeException | LinkageError error) {
            if (System.currentTimeMillis() >= nextWarning) {
                nextWarning = System.currentTimeMillis() + 60_000;
                LogManager.getLogger("CointCoreGTO:Guide").warn("Cannot update the Horizon quest chapter", error);
            }
        }
    }
}
