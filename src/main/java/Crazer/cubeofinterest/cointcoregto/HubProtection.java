package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.cards.CardTableRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HubProtection {
    private static final String BUILD = "cointcoregto.hub.build";

    private HubProtection() {}

    private static boolean guest(ServerPlayer player) {
        return HubService.isLobby(player.server) && !player.hasPermissions(2) && !CointCoreGTO.hasPermissionNode(player, BUILD);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && guest(player)) player.setGameMode(GameType.ADVENTURE);
    }

    @SubscribeEvent
    public static void food(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player.tickCount % 20 == 0
                && event.player instanceof ServerPlayer player && guest(player)) player.getFoodData().setFoodLevel(20);
    }

    @SubscribeEvent
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && guest(player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && guest(player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !guest(player)) return;
        var state = event.getLevel().getBlockState(event.getPos());
        if (state.is(CardTableRegistry.TABLE.get()) || state.is(BlockTags.BUTTONS)) event.setUseItem(Event.Result.DENY);
        else event.setCanceled(true);
    }

    @SubscribeEvent
    public static void useItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player && guest(player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void attack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && guest(player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void damage(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && guest(player)) event.setCanceled(true);
    }
}
