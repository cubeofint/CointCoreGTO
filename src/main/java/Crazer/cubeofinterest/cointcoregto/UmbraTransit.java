package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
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

/** Legacy game-node dimension. Keep safe return routes for existing saves, with no mining or gate entry. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID)
public final class UmbraTransit {
    private UmbraTransit() {}

    public static final ResourceKey<Level> UMBRA = ResourceKey.create(Registries.DIMENSION,
            new ResourceLocation(CointCoreGTO.MODID, "umbra"));
    private static final String ROUTE = "cointcoregto:umbra_route";
    private static final BlockPos LANDING = pos(UmbraIsland.LANDING);
    private static final BlockPos ORE = pos(UmbraIsland.SEAM);
    private static final BlockPos EXIT = pos(UmbraIsland.RETURN);

    private static BlockPos pos(UmbraIsland.Cell cell) { return new BlockPos(cell.x(), cell.y(), cell.z()); }

    static Block oreBlock() { return new Anchor(true); }
    static Block returnBlock() { return new Anchor(false); }

    public static net.minecraft.world.item.Item crystal() { return ProjectContent.UMBRA_CRYSTAL.get(); }
    public static BlockPos seam() { return ORE; }
    public static BlockPos exit() { return EXIT; }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.level().dimension() == UMBRA)
            player.sendSystemMessage(Component.translatable("project.umbra.legacy_return"));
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
                if (ore) user.displayClientMessage(Component.translatable("project.umbra.legacy_return"), true);
                else leave(user);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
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
        if (event.getDimension() == UMBRA && event.getEntity() instanceof ServerPlayer p && !observer(p)) {
            event.setCanceled(true);
            p.displayClientMessage(Component.translatable("project.works.project_parallax"), true);
        }
    }

    private static boolean observer(ServerPlayer p) {
        return (p.isCreative() || p.isSpectator()) && p.hasPermissions(3);
    }

    @SubscribeEvent public static void changed(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getFrom() == UMBRA) event.getEntity().getPersistentData().remove(ROUTE);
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
