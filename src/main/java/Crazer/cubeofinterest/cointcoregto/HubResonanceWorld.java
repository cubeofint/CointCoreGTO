package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.core.BlockPos;
import net.minecraft.Util;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Lobby-only transport. Admission belongs to this connection and opening, never to a saved player tag. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID)
public final class HubResonanceWorld {
    static final ResourceKey<Level> UMBRA = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(CointCoreGTO.MODID, "umbra"));
    private static final BlockPos LANDING = pos(UmbraIsland.LANDING);
    private static final BlockPos EXIT = pos(UmbraIsland.RETURN);
    private static final AABB ISLAND = new AABB(-17, 65, -17, 33, 121, 33);
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static BlockPos pos(UmbraIsland.Cell cell) { return new BlockPos(cell.x(), cell.y(), cell.z()); }

    private final HubReactor reactor;
    final HubResonanceMining mining;
    private boolean prepared;
    private final HubResonanceWorldSite site;
    private final Set<ServerPlayer> visitors = Collections.newSetFromMap(new IdentityHashMap<>());
    private final IdentityHashMap<ServerPlayer, HubResonanceTrial> trials = new IdentityHashMap<>();
    private boolean charging, open;
    private long nextAttempt;

    HubResonanceWorld(HubReactor reactor) {
        this.reactor = reactor;
        mining = new HubResonanceMining(reactor,this);
        site = HubResonanceWorldSite.get(reactor.server.overworld());
    }

    BlockPos center() { return site.center(); }
    boolean overlaps(AABB box) { return site.overlaps(box); }
    Direction facing() { return site.facing(); }
    boolean ready() { return center() != null && reactor.server.getLevel(UMBRA) != null; }

    String place(ServerPlayer admin) {
        if (reactor.server.getLevel(UMBRA) == null)
            return "Хаб не загрузил измерение cointcoregto:umbra. Проверьте версию хаба и перезапустите его.";
        return site.place(reactor, admin);
    }

    String remove() {
        if (open || !visitors.isEmpty() || !trials.isEmpty()) return "Дождитесь закрытия врат и выхода участников.";
        return site.remove(reactor);
    }

    HubResonanceTrial trial(ServerPlayer player) { return trials.get(player); }

    private boolean admits(ServerPlayer player) {
        var test=trial(player);
        return test==null ? open : test.valid(Util.getMillis(),player.hasPermissions(3),open || charging);
    }

    String test(ServerPlayer p,String action,int value) {
        if (!p.hasPermissions(3) || p instanceof FakePlayer) return "Нужны права оператора хаба.";
        var test=trial(p);
        if (action.equals("start") && test==null) {
            if (p.serverLevel()!=reactor.server.overworld() || p.isSpectator() || !p.isAlive())
                return "Начните тест на палубе станции вне режима наблюдателя.";
            if (!ready()) return "Нужны установленные врата и загруженное измерение Умбры.";
            if (open || charging) return "Дождитесь окончания общего сеанса Умбры.";
            if (!HubResonanceNetwork.supported(p.connection.connection)) return "Обновите клиент CointCoreGTO.";
            if (mining.pending(p)) return "Дождитесь ответа кузницы.";
            test=new HubResonanceTrial(Util.getMillis(),value);
            trials.put(p,test);
            privateState(p,test);
            return "Тест Умбры · "+value+" мин. · Только для вас, без зачёта. /resonance warp · Нужен свободный слот на панели.";
        }
        if (test==null) return "Личный тест выключен. /resonance test start 30";
        if (action.startsWith("event_") && admits(p)) {
            long now=Util.getMillis();
            var kind=HubUmbraEvent.Kind.valueOf(action.substring(6));
            if (kind!=HubUmbraEvent.Kind.EVAC && test.left(now)<kind.duration+66000)
                return "Не хватает времени до эвакуации. Заверши тест и запусти новый.";
            if (!HubResonanceNetwork.showsEvents(p)) return "Обнови CointCoreGTO на клиенте.";
            test.rehearse(kind,now);
            return "Личный тест · "+kind.title+(kind==HubUmbraEvent.Kind.EVAC?" · Тест закончится после эвакуации":" · Начало через 5 секунд");
        }
        if (action.equals("stop")) {
            stopTest(p);
            return "Тест Умбры завершён. Временный прогресс удалён.";
        }
        if (!admits(p)) return "Сеанс завершён.";
        if (action.equals("level") || action.equals("reset")) {
            if (action.equals("reset")) test.reset(); else test.level(value);
            mining.updateTrial(p,test);
            privateState(p,test);
        }
        var tool=test.tool();
        return "Тест Умбры · "+((test.left(Util.getMillis())+999)/1000)+" с · "+
                (tool.forged()?"Камертон ур. "+tool.level():"Учебная кирка")+" · Опыт "+tool.xp()+
                " · Осколки "+tool.shards()+" · Кристаллы "+test.crystals()+" (без зачёта)";
    }

    private void privateState(ServerPlayer p, HubResonanceTrial test) {
        var rules=reactor.resonance.rules();
        var tool=test.tool();
        int goal=tool.forged()?HubResonanceRhythm.LEVELS.get(HubResonanceRhythm.LEVELS.size()-1):HubResonanceRhythm.COST;
        HubResonanceNetwork.send(p,new HubResonanceNetwork.State(center(),facing(),false,true,
                test.left(Util.getMillis()),1,rules.factor(1),rules.next(1),
                Math.min(goal,tool.forged()?tool.xp():tool.shards()),goal,test.crystals(),
                tool.forged()?"Тест · Опыт":"Тест · Осколки"));
    }

    private void stopTest(ServerPlayer p) {
        var test=trial(p);
        // enforceVisit may have returned the player earlier in this same tick.
        boolean extracted=test!=null && test.left(Util.getMillis())==0
                && test.crystals()>0 && p.isAlive() && p.hasPermissions(3);
        if (visitors.contains(p)) leave(p);
        trials.remove(p);
        HubResonanceNetwork.send(p,new HubResonanceNetwork.State(center(),facing(),false,false,
                0,0,10,0,0,0,0,""));
        if(extracted && p.serverLevel()==reactor.server.overworld() && reactor.progress()!=null)
            mining.wave(p,reactor.progress());
    }

    boolean inside(ServerPlayer player) {
        return admits(player) && player.isAlive() && !player.isSpectator() && visitors.contains(player)
                && player.serverLevel() == reactor.server.getLevel(UMBRA) && ISLAND.contains(player.position());
    }

    void tick(boolean charging, boolean open, int active) {
        var hub = reactor.server.overworld();
        var umbra = reactor.server.getLevel(UMBRA);
        open &= center() != null && umbra != null;
        charging &= !open && center() != null && umbra != null;
        if (center() != null && (open != this.open || charging && !this.charging)) {
            var sound = open ? SoundEvents.BEACON_ACTIVATE : charging ? SoundEvents.BEACON_POWER_SELECT
                    : SoundEvents.BEACON_DEACTIVATE;
            hub.playSound(null, center().above(9), sound, SoundSource.BLOCKS, 2.5F, .75F);
        }
        this.open = open;
        this.charging = charging;
        if (!trials.isEmpty()) for (var player : List.copyOf(trials.keySet())) {
            if (!ready() || !admits(player) || !player.isAlive() || player.isSpectator()) {
                stopTest(player);
                player.sendSystemMessage(Component.literal("Личный тест Умбры завершён. Временный прогресс удалён."));
            } else {
                var test=trial(player);
                long now=Util.getMillis();
                mining.advance(test.session,now,test.left(now),1);
                if (reactor.clock()%20==0) privateState(player,test);
            }
        }
        if (!open && !visitors.isEmpty()) {
            boolean collected=reactor.resonance.quotaReached();
            for (var player : List.copyOf(visitors)) {
                if (admits(player)) continue;
                leave(player);
                if(collected)player.sendSystemMessage(Component.literal("Умбра · Цель этапа достигнута. Вы вернулись на станцию."));
            }
        }
        if (!open && trials.isEmpty()) prepared=false;
        mining.tick(active,open); // Advance the shared soundtrack even between openings.
        if (!open && !charging && trials.isEmpty()) return;
        long tick = reactor.clock();
        if (open && !visitors.isEmpty() && tick % 10 == 0) {
            umbra.sendParticles(ParticleTypes.REVERSE_PORTAL, EXIT.getX() + .5, EXIT.getY() + 1, EXIT.getZ() + .5,
                    8, .45, .55, .45, .12);
        }
        if (!hub.hasChunkAt(center())) return;
        var across = facing().getClockWise();
        if ((open || charging) && tick % 4 == 0) {
            double angle = tick * .055;
            for (int i = 0; i < 4; i++, angle += Math.PI / 2) {
                double offset = Math.cos(angle) * 7.5;
                hub.sendParticles(open ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK,
                        center().getX() + .5 + across.getStepX() * offset, center().getY() + 12.4 + Math.sin(angle) * 7.5,
                        center().getZ() + .5 + across.getStepZ() * offset, 3, .15, .16, .15, .04);
            }
        }
        if ((!open && trials.isEmpty()) || tick < nextAttempt) return;
        var box = new AABB(center().above(5)).expandTowards(0, 14, 0)
                .inflate(across.getStepX() == 0 ? .4 : 7, 0, across.getStepZ() == 0 ? .4 : 7);
        // Query the loaded aperture only. A successful transfer removes the player from hub.players().
        for (var player : hub.getEntitiesOfClass(ServerPlayer.class, box)) {
            if (!admits(player) || player instanceof FakePlayer || player.isSpectator() || !player.isAlive() || player.isSleeping()
                    || player.isPassenger() || player.isVehicle() || player.isOnPortalCooldown()) continue;
            double x = across.getStepX() == 0 ? player.getZ() - center().getZ() - .5 : player.getX() - center().getX() - .5;
            double y = player.getBoundingBox().getCenter().y - center().getY() - 12.4;
            if (x * x + y * y > 7.3 * 7.3) continue;
            // Closing the grid may fill the last hotbar slot. Check it after returning items.
            if (HubResonanceTool.freeSlot(player)>=0) closeBeforeCrossing(player);
            if (HubResonanceTool.freeSlot(player)<0) {
                if (tick%20==0) player.displayClientMessage(Component.literal("Освободи слот на панели для кирки"),true);
                continue;
            }
            if (!prepare(umbra)) {
                player.sendSystemMessage(Component.literal("Параллакс · Площадка Умбры недоступна."));
                nextAttempt = tick + 60;
                break;
            }
            // Spread simultaneous arrivals across the nine clear walkway cells.
            int slot = Math.floorMod(player.getUUID().hashCode(), 9);
            var landing = LANDING.offset(slot % 3 - 1, 0, slot / 3 - 1);
            visitors.add(player);
            if (!transfer(player, umbra, safe(umbra, landing) ? landing : LANDING, 180)) visitors.remove(player);
            else mining.enter(player);
        }
    }

    String warp(ServerPlayer player) {
        var hub=reactor.server.overworld();
        if (center()==null) return "Врата ещё не установлены.";
        if (player.serverLevel()!=hub || !player.isAlive() || player.isPassenger() || player.isVehicle()
                || player.isSleeping() || player.isSpectator() || player.isOnPortalCooldown())
            return "Переход доступен с палубы станции. Дождитесь окончания перемещения.";
        for (int offset:new int[]{4,5,6}) for (int lane:new int[]{0,-1,1}) {
            var feet=center().relative(facing(),offset).relative(facing().getClockWise(),lane).above(5);
            if (safe(hub,feet) && hub.noCollision(player,player.getBoundingBox().move(Vec3.atBottomCenterOf(feet).subtract(player.position())))
                    && transfer(player,hub,feet,facing().getOpposite().toYRot())) {
                player.setPortalCooldown(15);
                return "Параллакс · Портальный зал";
            }
        }
        return "Перед вратами нет свободного места.";
    }

    private static void closeBeforeCrossing(ServerPlayer player) {
        // Vanilla clears menus during dimension removal, when isAlive() is already false
        // and carried/crafting stacks would be dropped into the old world.
        if (player.containerMenu!=player.inventoryMenu || !player.inventoryMenu.getCraftSlots().isEmpty()
                || !player.containerMenu.getCarried().isEmpty()) player.closeContainer();
    }

    void leave(ServerPlayer player) {
        visitors.remove(player);
        mining.leave(player);
        if (player.level().dimension() != UMBRA || !player.isAlive()) return;
        closeBeforeCrossing(player);
        var hub = reactor.server.overworld();
        int lane = Math.floorMod(player.getUUID().hashCode(), 3) - 1;
        var bridge = center() == null ? null : center().relative(facing(), 4).relative(facing().getClockWise(), lane).above(5);
        player.stopRiding();
        if (bridge != null && hub.getBlockState(bridge.below()).is(Blocks.POLISHED_BLACKSTONE_BRICKS)
                && safe(hub, bridge) && transfer(player, hub, bridge, facing().toYRot())) return;
        HubProtection.toSpawn(player, hub);
    }

    private static boolean transfer(ServerPlayer player, ServerLevel level, BlockPos feet, float yaw) {
        player.teleportTo(level, feet.getX() + .5, feet.getY(), feet.getZ() + .5, yaw, -7);
        if (player.serverLevel() != level) return false;
        player.setPortalCooldown();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        level.playSound(null, feet, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, .85F, .8F);
        return true;
    }

    private static boolean safe(ServerLevel level, BlockPos feet) {
        return level.getWorldBorder().isWithinBounds(feet) && !level.isOutsideBuildHeight(feet.below())
                && !level.isOutsideBuildHeight(feet.above()) && level.isEmptyBlock(feet) && level.isEmptyBlock(feet.above())
                && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP);
    }

    private boolean prepare(ServerLevel level) {
        if (!prepared) {
            // The finite island occupies its own void dimension. Leave any existing blocks intact.
            UmbraIsland.layout().forEach((cell, material) -> {
                var point = pos(cell);
                if (level.isEmptyBlock(point)) level.setBlock(point, material(material).defaultBlockState(), FLAGS);
            });
        }
        return prepared=safe(level, LANDING) && level.getBlockState(EXIT).is(Blocks.SEA_LANTERN)
                && HubResonanceMining.VEINS.stream().allMatch(pos->level.getBlockState(pos).is(Blocks.AMETHYST_BLOCK));
    }

    private static Block material(UmbraIsland.Material m) {
        return switch (m) {
            case STONE -> Blocks.BLACKSTONE;
            case BASALT -> Blocks.SMOOTH_BASALT;
            case OBSIDIAN -> Blocks.OBSIDIAN;
            case BRICKS -> Blocks.POLISHED_BLACKSTONE_BRICKS;
            case INLAY -> Blocks.CHISELED_POLISHED_BLACKSTONE;
            case LAMP, EXIT -> Blocks.SEA_LANTERN;
            case VIOLET -> Blocks.CRYING_OBSIDIAN;
            case PURPLE -> Blocks.PURPLE_STAINED_GLASS;
            case AMETHYST, ORE -> Blocks.AMETHYST_BLOCK;
            case LILAC -> Blocks.MAGENTA_STAINED_GLASS;
            case CYAN -> Blocks.LIGHT_BLUE_STAINED_GLASS;
        };
    }

    private static HubResonanceWorld get(ServerLevel level) {
        var service = HubReactor.get(level.getServer());
        return service == null ? null : service.resonance.world;
    }

    /** Called before the normal hub radius check. A relog cannot restore admission. */
    static boolean enforceVisit(ServerPlayer player) {
        if (player.level().dimension() != UMBRA) return false;
        var world = get(player.serverLevel());
        if (world == null) return false;
        if (world.inside(player)) return true;
        if (world.admits(player) && world.visitors.contains(player) && !player.isSpectator() && safe(player.serverLevel(), LANDING)
                && transfer(player, player.serverLevel(), LANDING, 180)) return true;
        world.leave(player);
        return true;
    }

    @SubscribeEvent public static void travel(EntityTravelToDimensionEvent event) {
        if (event.getDimension() != UMBRA || !(event.getEntity() instanceof ServerPlayer player)) return;
        var world = get(player.serverLevel());
        if (world != null && (!world.admits(player) || !world.visitors.contains(player))) event.setCanceled(true);
    }

    @SubscribeEvent public static void drops(net.minecraftforge.event.entity.living.LivingDropsEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && get(player.serverLevel())!=null)
            event.getDrops().removeIf(item->HubResonanceTool.loan(item.getItem()));
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && get(player.serverLevel())!=null) HubResonanceTool.clear(player);
    }

    @SubscribeEvent public static void disconnect(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var world = get(player.serverLevel());
            if (world != null) { world.trials.remove(player); world.visitors.remove(player);world.mining.leave(player); }
        }
    }

    @SubscribeEvent public static void changed(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getFrom() == UMBRA && event.getEntity() instanceof ServerPlayer player) {
            var world = get(player.serverLevel());
            if (world != null) { world.visitors.remove(player);world.mining.leave(player); }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var world = get(player.serverLevel());
        if (world == null) return;
        if (event.getLevel().dimension() != UMBRA) {
            if (player.serverLevel()==world.reactor.server.overworld()
                    && (world.site.contains(event.getPos()) || event.getLevel().getBlockState(event.getPos()).is(net.minecraft.tags.BlockTags.ANVIL)
                    && !player.isShiftKeyDown())) {
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
                if (event.getHand()==InteractionHand.MAIN_HAND && player.canReach(event.getPos(),0))
                    world.mining.smithy(player,null);
            }
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        var at = event.getPos();
        if (event.getHand() != InteractionHand.MAIN_HAND || !world.inside(player) || !player.canReach(at, 0)) return;
        var state = player.level().getBlockState(at);
        if (at.equals(EXIT) && state.is(Blocks.SEA_LANTERN)) world.leave(player);
        else if (state.is(Blocks.AMETHYST_BLOCK)) player.displayClientMessage(Component.literal("Ударь киркой по отмеченной жиле левой кнопкой"),true);
    }

    static boolean protectedAt(LevelAccessor level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel)) return false;
        var world = get(serverLevel);
        return world != null && (serverLevel.dimension() == UMBRA
                || serverLevel == serverLevel.getServer().overworld() && world.site.contains(pos));
    }

    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && get(level) != null)
            event.getAffectedBlocks().removeIf(pos -> protectedAt(level, pos));
    }

    @SubscribeEvent public static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var world = get(level);
        if (world == null) return;
        if (level.dimension() == UMBRA) { event.setCanceled(true); return; }
        if (world.center() == null || !world.center().closerThan(event.getPos(), 48)) return;
        var move = event.getStructureHelper();
        if (protectedAt(level, event.getFaceOffsetPos()) || move != null && move.resolve()
                && (move.getToDestroy().stream().anyMatch(p -> protectedAt(level, p))
                || move.getToPush().stream().anyMatch(p -> protectedAt(level, p)
                || protectedAt(level, p.relative(move.getPushDirection()))))) event.setCanceled(true);
    }
}
