package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Reserve only the explicitly bound site, including the space for future segments. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class HubReactorWorldProtection {
    private static HubReactor site(LevelAccessor world) {
        if (!(world instanceof ServerLevel level) || level!=level.getServer().overworld()) return null;
        var service=HubReactor.get(level.getServer());
        return service==null || service.installation==null ? null : service;
    }

    private static boolean contains(HubReactor service,BlockPos pos) {
        return service.installation.contains(pos) || service.architect.library.contains(pos,0);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void left(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && HubReactorArchitect.tool(player.getMainHandItem())
                && site(event.getLevel())!=null) event.setCanceled(true);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var site=site(event.getLevel());
        if (site==null) return;
        if (HubReactorArchitect.tool(player.getMainHandItem())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        var pos=event.getPos();
        if (contains(site,pos)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            if (event.getHand()==InteractionHand.MAIN_HAND) {
                var service=HubReactor.get(player.server);
                if (service!=null && !service.views.open(player,service))
                    player.sendSystemMessage(Component.literal("Мировые проекты · /project status"));
            }
        } else if (event.getFace()!=null && contains(site,pos.relative(event.getFace()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void breaking(BlockEvent.BreakEvent event) {
        var site=site(event.getLevel());
        if (site!=null && (contains(site,event.getPos()) || HubReactorArchitect.tool(event.getPlayer().getMainHandItem()))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void placement(BlockEvent.EntityPlaceEvent event) {
        var site=site(event.getLevel());
        if (site==null) return;
        if (contains(site,event.getPos()) || event instanceof BlockEvent.EntityMultiPlaceEvent multi
                && multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot->contains(site,snapshot.getPos())))
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void spawn(MobSpawnEvent.PositionCheck event) {
        var site=site(event.getLevel());
        if (site!=null && contains(site,event.getEntity().blockPosition())) event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent
    public static void explode(ExplosionEvent.Detonate event) {
        var site=site(event.getLevel());
        if (site!=null) event.getAffectedBlocks().removeIf(p->contains(site,p));
    }

    @SubscribeEvent
    public static void piston(PistonEvent.Pre event) {
        var site=site(event.getLevel());
        if (site==null || !site.installation.nearPiston(event.getPos()) && !site.architect.library.contains(event.getPos(),14)) return;
        if (contains(site,event.getPos()) || contains(site,event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var moves=event.getStructureHelper();
        if (moves==null || !moves.resolve()) return;
        if (moves.getToDestroy().stream().anyMatch(p->contains(site,p)) || moves.getToPush().stream()
                .anyMatch(p->contains(site,p) || contains(site,p.relative(moves.getPushDirection()))))
            event.setCanceled(true);
    }
}
