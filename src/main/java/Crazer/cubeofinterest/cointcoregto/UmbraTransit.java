package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundCooldownPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-local route. Returning uses the stored bridge, never an address sent by a client. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID)
public final class UmbraTransit {
    private UmbraTransit() {}

    public static final ResourceKey<Level> UMBRA = ResourceKey.create(Registries.DIMENSION,
            new ResourceLocation(CointCoreGTO.MODID, "umbra"));
    private static final String ROUTE = "cointcoregto:umbra_route";
    private static final String READY = "cointcoregto:umbra_ready";
    private static final int RECHARGE = 20 * 60;
    private static final BlockPos LANDING = pos(UmbraIsland.LANDING);
    private static final BlockPos ORE = pos(UmbraIsland.SEAM);
    private static final BlockPos EXIT = pos(UmbraIsland.RETURN);

    private static BlockPos pos(UmbraIsland.Cell cell) { return new BlockPos(cell.x(), cell.y(), cell.z()); }

    static Block oreBlock() { return new Anchor(true); }
    static Block returnBlock() { return new Anchor(false); }

    public static net.minecraft.world.item.Item crystal() { return ProjectContent.UMBRA_CRYSTAL.get(); }
    public static BlockPos seam() { return ORE; }

    // A private vanilla cooldown drives the HUD and the growth of the floating crystal.
    // The persistent server timestamp alone determines whether mining is allowed.
    private static void showRecharge(ServerPlayer p) {
        long end = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(READY);
        int ticks = (int)Math.min(RECHARGE, Math.max(0, end - p.server.overworld().getGameTime()));
        p.connection.send(new ClientboundCooldownPacket(ProjectContent.UMBRA_CRYSTAL.get(), ticks));
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.level().dimension()==UMBRA)
            showRecharge(player);
    }

    private static final class Anchor extends Block {
        private final boolean ore;

        Anchor(boolean ore) {
            super(BlockBehaviour.Properties.of().strength(-1, 3600000).noLootTable()
                    .sound(SoundType.AMETHYST).lightLevel(state -> 15));
            this.ore = ore;
        }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                                InteractionHand hand, BlockHitResult hit) {
            if (level.dimension() != UMBRA || !(ore ? ORE : EXIT).equals(pos)) return InteractionResult.PASS;
            if (player instanceof ServerPlayer user && !(user instanceof FakePlayer)
                    && user.isAlive() && !user.isSpectator() && user.canReach(pos, 1)) {
                if (ore) mine(user, player.getItemInHand(hand));
                else leave(user);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    private static void mine(ServerPlayer player, ItemStack tool) {
        if (!player.getPersistentData().contains(ROUTE)) {
            tell(player, "Кристалл можно добыть только после прохода через врата «Параллакс».");
            return;
        }
        if (!player.isCreative() && !tool.is(ItemTags.PICKAXES) && !tool.canPerformAction(ToolActions.PICKAXE_DIG)) {
            tell(player, "Нажмите ПКМ по жиле с киркой в руке.");
            return;
        }
        // Each traveller has their own seam timer. Relogging or dying does not refresh it.
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        long now = player.server.overworld().getGameTime();
        long left = saved.getLong(READY) - now;
        if (left > 0) {
            tell(player, "Жила восстановится через " + (left + 19) / 20 + " с.");
            return;
        }
        var crystal = new ItemStack(ProjectContent.UMBRA_CRYSTAL.get());
        var inv = player.getInventory();
        if ((inv.getFreeSlot() < 0 && inv.getSlotWithRemainingSpace(crystal) < 0) || !inv.add(crystal)) {
            tell(player, "Освободите место для кристалла Умбры.");
            return;
        }
        saved.putLong(READY, now + RECHARGE);
        data.put(Player.PERSISTED_NBT_TAG, saved);
        showRecharge(player);
        ServerLevel level = player.serverLevel();
        level.playSound(null, ORE, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 1, .75F);
        level.sendParticles(ParticleTypes.END_ROD, ORE.getX()+.5, ORE.getY()+1, ORE.getZ()+.5, 28, .42, .32, .42, .08);
        tell(player, "Кристалл Умбры получен. Пульт возврата у южной арки или /umbra return.");
    }

    public static void enter(ServerPlayer player, BlockPos origin, Direction front) {
        if (player.level().dimension() == UMBRA || player instanceof FakePlayer || player.isSpectator()
                || !player.isAlive() || player.isPassenger() || player.isVehicle()) return;
        var level = player.server.getLevel(UMBRA);
        if (level == null || !prepare(level)) {
            if (player.tickCount % 20 == 0) tell(player, "Площадка Умбры недоступна.");
            return;
        }
        var route = new CompoundTag();
        route.putString("world", player.level().dimension().location().toString());
        route.putLong("bridge", origin.relative(front, 4).above(5).asLong());
        route.putFloat("yaw", front.toYRot());
        player.getPersistentData().put(ROUTE, route);
        if (!transfer(player, level, LANDING, 180, -9)) {
            player.getPersistentData().remove(ROUTE);
            return;
        }
        tell(player, "Умбра · ПКМ киркой по сияющей жиле впереди. Пульт возврата позади или /umbra return.");
    }

    private static boolean transfer(ServerPlayer player, ServerLevel level, BlockPos feet, float yaw, float pitch) {
        player.teleportTo(level, feet.getX()+.5, feet.getY(), feet.getZ()+.5, yaw, pitch);
        if (player.level() != level) return false;
        player.setPortalCooldown();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        level.playSound(null, feet, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, .85F, .8F);
        return true;
    }

    private static void leave(ServerPlayer player) {
        if (player.level().dimension() != UMBRA || !player.isAlive()) return;
        var route = player.getPersistentData().getCompound(ROUTE);
        var id = ResourceLocation.tryParse(route.getString("world"));
        var home = id == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        if (home != null && home.dimension() != UMBRA) {
            var bridge = BlockPos.of(route.getLong("bridge"));
            if (safe(home, bridge) && transfer(player, home, bridge, route.getFloat("yaw"), 0)) return;
        }
        var world = player.server.overworld();
        var spawn = world.getSharedSpawnPos();
        for (var candidate : BlockPos.spiralAround(spawn, 8, Direction.EAST, Direction.SOUTH)) {
            var feet = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, candidate);
            if (!safe(world, feet)) continue;
            if (transfer(player, world, feet, world.getSharedSpawnAngle(), 0)) return;
            break;
        }
        tell(player, "Нет безопасного выхода. Обратитесь к администрации.");
    }

    private static boolean safe(ServerLevel level, BlockPos feet) {
        if (!level.getWorldBorder().isWithinBounds(feet) || level.isOutsideBuildHeight(feet.above())
                || level.isOutsideBuildHeight(feet.below())) return false;
        var floor = level.getBlockState(feet.below());
        return floor.isFaceSturdy(level, feet.below(), Direction.UP) && !floor.is(Blocks.MAGMA_BLOCK)
                && !floor.is(Blocks.CACTUS) && level.isEmptyBlock(feet) && level.isEmptyBlock(feet.above());
    }

    private static boolean prepare(ServerLevel level) {
        // Only fill empty cells on this dimension's reserved outcrop. Never rebuild a player's world.
        if (!level.getBlockState(EXIT).is(ProjectContent.UMBRA_RETURN.get())
                || !level.getBlockState(ORE).is(ProjectContent.UMBRA_ORE.get())) {
            UmbraIsland.layout().forEach((cell, material) -> {
                var at = pos(cell);
                if (level.isEmptyBlock(at)) level.setBlock(at, material(material).defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            });
        }
        return safe(level, LANDING) && level.getBlockState(EXIT).is(ProjectContent.UMBRA_RETURN.get())
                && level.getBlockState(ORE).is(ProjectContent.UMBRA_ORE.get());
    }

    private static Block material(UmbraIsland.Material m) {
        return switch (m) {
            case STONE -> Blocks.BLACKSTONE;
            case BASALT -> Blocks.SMOOTH_BASALT;
            case OBSIDIAN -> Blocks.OBSIDIAN;
            case BRICKS -> Blocks.POLISHED_BLACKSTONE_BRICKS;
            case INLAY -> Blocks.CHISELED_POLISHED_BLACKSTONE;
            case LAMP -> Blocks.SEA_LANTERN;
            case VIOLET -> Blocks.CRYING_OBSIDIAN;
            case PURPLE -> Blocks.PURPLE_STAINED_GLASS;
            case AMETHYST -> Blocks.AMETHYST_BLOCK;
            case LILAC -> Blocks.MAGENTA_STAINED_GLASS;
            case CYAN -> Blocks.LIGHT_BLUE_STAINED_GLASS;
            case ORE -> ProjectContent.UMBRA_ORE.get();
            case EXIT -> ProjectContent.UMBRA_RETURN.get();
        };
    }

    private static void tell(ServerPlayer p, String message) { p.displayClientMessage(Component.literal(message), true); }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("umbra")
                .then(Commands.literal("return").executes(context -> {
                    var p = context.getSource().getPlayerOrException();
                    if (p.level().dimension() != UMBRA) return 0;
                    leave(p);
                    return 1;
                })));
    }

    @SubscribeEvent public static void travel(EntityTravelToDimensionEvent event) {
        if (event.getDimension() == UMBRA && event.getEntity() instanceof ServerPlayer p
                && !p.getPersistentData().contains(ROUTE) && !observer(p)) {
            event.setCanceled(true);
            tell(p, "Для входа в Умбру пройдите через врата «Параллакс».");
        }
    }

    private static boolean observer(ServerPlayer p) {
        return (p.isCreative() || p.isSpectator()) && p.hasPermissions(3);
    }

    @SubscribeEvent public static void changed(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getFrom() == UMBRA) event.getEntity().getPersistentData().remove(ROUTE);
        if (event.getTo()==UMBRA && event.getEntity() instanceof ServerPlayer player) showRecharge(player);
    }

    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().dimension() != UMBRA
                || !(event.player instanceof ServerPlayer p) || !p.isAlive() || p.tickCount % 5 != 0) return;
        if (!p.getPersistentData().contains(ROUTE) && !observer(p)) leave(p);
        else if (p.getY() < 65 && !p.isSpectator()) {
            if (safe(p.serverLevel(), LANDING)) transfer(p, p.serverLevel(), LANDING, 180, -9);
            else leave(p);
        }
    }

    @SubscribeEvent public static void breaking(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && level.dimension() == UMBRA) event.setCanceled(true);
    }

    @SubscribeEvent public static void placing(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level level && level.dimension() == UMBRA) event.setCanceled(true);
    }

    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel().dimension() == UMBRA) event.getAffectedBlocks().clear();
    }

    @SubscribeEvent public static void interaction(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().dimension() != UMBRA) return;
        event.setUseItem(Event.Result.DENY);
        if (ORE.equals(event.getPos()) || EXIT.equals(event.getPos())) event.setUseBlock(Event.Result.ALLOW);
    }
}
