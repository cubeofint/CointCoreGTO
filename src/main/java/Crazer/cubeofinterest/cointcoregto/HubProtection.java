package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.cards.CardTableRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HubProtection {
    private static final String GRANTED_FLIGHT = "CointCoreGTOHubGrantedFlight";
    private static final String GRANTED_GOD = "CointCoreGTOHubGrantedGod";
    private static final String GRANTED_VISION = "CointCoreGTOHubGrantedVision";
    private static final String DISABLED_COMFORT = "CointCoreGTOHubDisabledComfort";
    private static final String EVENT_COMFORT = "CointCoreGTOEventComfort";
    private static final String EVENT_MODE = "CointCoreGTOEventMode";
    private static final int VISION_TICKS = 400;
    private static Predicate<ServerPlayer> buildPermission = player -> false;

    private HubProtection() {}

    static void setBuildPermission(Predicate<ServerPlayer> permission) {
        buildPermission = permission;
    }

    private static boolean guest(ServerPlayer player) {
        if (!HubService.isLobby(player.server)) return false;
        if (station(player.level())) return !stationBuilder(player);
        return !player.hasPermissions(2)
                && !HubService.hasEvents(player) && !buildPermission.test(player);
    }

    // The map stays protected even during startup or loss of the hub session. Do not rely on
    // adventure mode, a general build permission, or WorldEdit's creative-mode fallback here.
    static boolean stationOperator(ServerPlayer player) {
        return player.server.isDedicatedServer()
                ? player.server.getPlayerList().getOps().get(player.getGameProfile())!=null
                : player.hasPermissions(2);
    }

    static boolean stationBuilder(boolean operator,boolean events,boolean fake) {
        return !fake && (operator || events);
    }

    static boolean stationBuilder(ServerPlayer player) {
        return stationBuilder(stationOperator(player),HubService.hasEvents(player),player instanceof FakePlayer);
    }

    private static boolean station(LevelAccessor level) {
        return level instanceof ServerLevel server && HubOrbitLift.station(server);
    }

    private static boolean denyEdit(LevelAccessor level,Entity actor) {
        if (station(level)) return !(actor instanceof ServerPlayer player) || !stationBuilder(player);
        return actor instanceof ServerPlayer player && guest(player);
    }

    static boolean hasComfort(ServerPlayer player) {
        return HubService.isLobby(player.server) && HubConfig.guestBuffs() && !player.isCreative() && !player.isSpectator();
    }

    static int eventMode(ServerPlayer player, boolean creative) {
        if (!HubService.isLobby(player.server) || !HubService.hasEvents(player)) {
            player.sendSystemMessage(Component.literal("Смена режима для «Ивентов» доступна только в хабе."));
            return 0;
        }
        player.getPersistentData().putBoolean(EVENT_MODE, true);
        player.setGameMode(creative ? GameType.CREATIVE : GameType.SURVIVAL);
        updateComfort(player, hasComfort(player));
        player.sendSystemMessage(Component.literal(creative ? "Хаб · Творческий режим" : "Хаб · Выживание"));
        return 1;
    }

    static int toggleComfort(ServerPlayer player, String command) {
        var data = player.getPersistentData();
        if (!hasComfort(player)) {
            if (!HubService.hasEvents(player) || player.isCreative() || player.isSpectator()) return 0;
            var enabled = data.getCompound(EVENT_COMFORT);
            boolean enable = !enabled.getBoolean(command);
            enabled.putBoolean(command, enable);
            data.put(EVENT_COMFORT, enabled);
            updateComfort(player, false);
            player.sendSystemMessage(Component.literal("/" + command + (enable ? " включено." : " выключено.")));
            return 1;
        }
        var disabled = data.getCompound(DISABLED_COMFORT);
        boolean enable = disabled.getBoolean(command);
        disabled.putBoolean(command, !enable);
        data.put(DISABLED_COMFORT, disabled);
        updateComfort(player, true);
        player.sendSystemMessage(Component.literal("/" + command + (enable ? " включено в хабе." : " выключено в хабе.")));
        return 1;
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (guest(player)) player.setGameMode(GameType.ADVENTURE);
        arrive(player);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) arrive(player);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.tickCount % 20 != 0
                || !(event.player instanceof ServerPlayer player) || !player.isAlive()) return;
        if (player.getPersistentData().getBoolean(EVENT_MODE) && !HubService.hasEvents(player)) {
            player.getPersistentData().remove(EVENT_MODE);
            if (guest(player)) player.setGameMode(GameType.ADVENTURE);
        }
        if (player.tickCount >= 40 && (HubService.isLobby(player.server) || !player.server.isDedicatedServer()))
            HubHorizonStory.pulse(player);
        HubEvents.refreshLabel(player);
        updateComfort(player, hasComfort(player));
        if (guest(player)) player.getFoodData().setFoodLevel(20);
    }

    static void welcome(ServerPlayer player) {
        var tag = player.getPersistentData();
        String key = net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG;
        var saved = tag.getCompound(key);
        if (saved.getBoolean("CointHorizonBriefing")) return;
        var reactor = HubReactor.get(player.server);
        if (player.server.isDedicatedServer() && (reactor == null || !reactor.fresh() || reactor.installation == null)) return;
        saved.putBoolean("CointHorizonBriefing", true);
        tag.put(key, saved);
        if (reactor != null && reactor.installation != null && reactor.installation.installedStage() > 0) return;
        player.sendSystemMessage(Component.literal("ГОРИЗОНТ  //  АВАРИЙНЫЙ ПРОТОКОЛ").withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                .append(Component.literal("\nРезерв энергии — " + HubStationSystems.RESERVE_PERCENT + "%"
                        + "\nОсновной реактор — СВЯЗЬ ПОТЕРЯНА\nВспомогательные системы — ОТКЛЮЧЕНЫ")
                        .withStyle(s -> s.withColor(ChatFormatting.GOLD).withBold(false)))
                .append(Component.literal("\nДобро пожаловать, инженер. Мы ждали вас.")
                        .withStyle(s -> s.withColor(ChatFormatting.WHITE).withBold(false))));
    }

    @SubscribeEvent
    public static void checkBounds(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        boolean lobby = HubService.isLobby(event.getServer());
        if (!lobby && event.getServer().isDedicatedServer()) return;
        // The connection restores the coordinates it saved before running the player tick.
        // Correct positions before that snapshot is taken.
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (lobby && player.isAlive()) enforceHubBounds(player);
            HubMonorail.tick(player);
            HubOrbitLift.tick(player, lobby);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        player.getPersistentData().remove(EVENT_COMFORT);
        HubEvents.forget(player);
        HubMonorail.finish(player, false);
        HubOrbitLift.forget(player);
        HubHorizonStory.forget(player);
        updateComfort(player, false);
        player.getPersistentData().remove(DISABLED_COMFORT);
    }

    private static void arrive(ServerPlayer player) {
        HubMonorail.recover(player);
        if (HubService.isLobby(player.server)) {
            if (HubConfig.spawnOnJoin() && guest(player)) toSpawn(player, player.server.overworld());
            else enforceHubBounds(player);
            HubOrbitLift.arrive(player);
        } else if (!player.server.isDedicatedServer()) {
            HubOrbitLift.arrive(player);
        }
        updateComfort(player, hasComfort(player));
    }

    private static void updateComfort(ServerPlayer player, boolean active) {
        var data = player.getPersistentData();
        var disabled = data.getCompound(DISABLED_COMFORT);
        if (data.contains(EVENT_COMFORT) && !HubService.hasEvents(player)) data.remove(EVENT_COMFORT);
        var enabled = data.getCompound(EVENT_COMFORT);
        boolean useEvent = !player.isCreative() && !player.isSpectator();
        boolean god = active ? !disabled.getBoolean("god") : useEvent && enabled.getBoolean("god");
        boolean fly = active ? !disabled.getBoolean("fly") : useEvent && enabled.getBoolean("fly");
        boolean nv = active ? !disabled.getBoolean("nv") : useEvent && enabled.getBoolean("nv");
        updateAbilities(player, fly, god);
        updateVision(player, nv);
        if (god) player.clearFire();
    }

    private static void updateAbilities(ServerPlayer player, boolean flight, boolean god) {
        var data = player.getPersistentData();
        Abilities abilities = player.getAbilities();
        boolean hadFlight = abilities.mayfly;
        boolean wasFlying = abilities.flying;
        boolean wasInvulnerable = abilities.invulnerable;
        boolean nativeAbilities = player.isCreative() || player.isSpectator();
        if (flight && !abilities.mayfly) {
            data.putBoolean(GRANTED_FLIGHT, true);
            abilities.mayfly = true;
        } else if (!flight && data.getBoolean(GRANTED_FLIGHT)) {
            data.remove(GRANTED_FLIGHT);
            if (!nativeAbilities) {
                abilities.mayfly = false;
                abilities.flying = false;
            }
        }
        if (god && !abilities.invulnerable) {
            data.putBoolean(GRANTED_GOD, true);
            abilities.invulnerable = true;
        } else if (!god && data.getBoolean(GRANTED_GOD)) {
            data.remove(GRANTED_GOD);
            if (!nativeAbilities) abilities.invulnerable = false;
        }
        if (abilities.mayfly != hadFlight || abilities.flying != wasFlying || abilities.invulnerable != wasInvulnerable) {
            player.onUpdateAbilities();
        }
    }

    private static void updateVision(ServerPlayer player, boolean enabled) {
        var data = player.getPersistentData();
        boolean wasGranted = data.getBoolean(GRANTED_VISION);
        if (!enabled && !wasGranted) return;
        MobEffectInstance vision = player.getEffect(MobEffects.NIGHT_VISION);
        boolean hubVision = wasGranted && vision != null && vision.getAmplifier() == 0
                && vision.isAmbient() && !vision.isVisible() && vision.showIcon()
                && vision.getDuration() >= 0 && vision.getDuration() <= VISION_TICKS;
        if (enabled && (vision == null || hubVision && vision.getDuration() < 220)) {
            if (player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, VISION_TICKS, 0, true, false, true))) {
                data.putBoolean(GRANTED_VISION, true);
            }
        } else if (!enabled) {
            data.remove(GRANTED_VISION);
            if (hubVision) player.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    private static void enforceHubBounds(ServerPlayer player) {
        if (HubResonanceWorld.enforceVisit(player)) return;
        ServerLevel overworld = player.server.overworld();
        boolean inVoid = player.serverLevel() == overworld && player.getY() < overworld.getMinBuildHeight();
        if (inVoid || outsideHub(player, overworld, HubConfig.hubRadius()) && guest(player)) {
            toSpawn(player, overworld);
            player.displayClientMessage(Component.literal(inVoid
                    ? "Вы вернулись из бездны на спавн хаба."
                    : "Дальше хаба не уйти. Другие серверы доступны по клавише M."), true);
        }
    }

    private static boolean outsideHub(ServerPlayer player, ServerLevel overworld, int radius) {
        if (player.serverLevel() != overworld) return true;
        if (radius == 0) return false;
        BlockPos spawn = overworld.getSharedSpawnPos();
        double dx = player.getX() - (spawn.getX() + 0.5D);
        double dz = player.getZ() - (spawn.getZ() + 0.5D);
        return dx * dx + dz * dz > (double) radius * radius;
    }

    static void toSpawn(ServerPlayer player, ServerLevel overworld) {
        BlockPos spawn = overworld.getSharedSpawnPos();
        player.stopRiding();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        player.teleportTo(overworld, spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D,
                overworld.getSharedSpawnAngle(), 0.0F);
    }

    @SubscribeEvent
    public static void pickup(EntityItemPickupEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && guest(player) && HubConfig.guestBuffs()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void toss(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !guest(player) || !HubConfig.guestBuffs()) return;
        // Forge calls this event after the stack is removed from the inventory.
        ItemStack stack = event.getEntity().getItem();
        player.getInventory().add(stack);
        if (stack.isEmpty()) event.setCanceled(true);
        player.containerMenu.broadcastChanges();
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void leftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !station(event.getLevel())
                || stationBuilder(player)) return;
        event.setCanceled(true);
        var pos=event.getPos();
        if (player.connection!=null && player.canReach(pos,1.5) && event.getLevel().hasChunkAt(pos))
            player.connection.send(new ClientboundBlockUpdatePacket(event.getLevel(),pos));
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (denyEdit(event.getLevel(),event.getPlayer())
                || HubResonanceWorld.protectedAt(event.getLevel(), event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (denyEdit(event.getLevel(),event.getEntity())
                || HubResonanceWorld.protectedAt(event.getLevel(), event.getPos())
                || event instanceof BlockEvent.EntityMultiPlaceEvent multi && multi.getReplacedBlockSnapshots().stream()
                .anyMatch(snapshot -> HubResonanceWorld.protectedAt(event.getLevel(), snapshot.getPos()))) event.setCanceled(true);
    }

    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate event) {
        if (station(event.getLevel())) event.getAffectedBlocks().clear();
    }

    @SubscribeEvent public static void piston(PistonEvent.Pre event) {
        if (station(event.getLevel())) event.setCanceled(true);
    }

    @SubscribeEvent public static void trample(BlockEvent.FarmlandTrampleEvent event) {
        if (station(event.getLevel()) && denyEdit(event.getLevel(),event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !denyEdit(event.getLevel(),player)) return;
        var state = event.getLevel().getBlockState(event.getPos());
        if (state.is(CardTableRegistry.TABLE.get()) || state.is(BlockTags.BUTTONS)) event.setUseItem(Event.Result.DENY);
        else event.setCanceled(true);
    }

    @SubscribeEvent
    public static void useItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player && denyEdit(event.getLevel(),player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void attack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && denyEdit(player.level(),player)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void damage(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        boolean protectedFromDamage = hasComfort(player)
                ? !player.getPersistentData().getCompound(DISABLED_COMFORT).getBoolean("god")
                : guest(player) || (player.getPersistentData().getCompound(EVENT_COMFORT).getBoolean("god")
                && HubService.hasEvents(player));
        if (protectedFromDamage) event.setCanceled(true);
    }
}
