package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import Crazer.cubeofinterest.cointcoregto.client.ParallaxVisuals;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.blockentity.ITickSubscription;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IInteractedMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gto.datasynclib.annotations.SyncToClient;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/** A single server clock drives the physical aperture, the locks and the client projection. */
public final class ParallaxMachine extends MultiblockControllerMachine implements IInteractedMachine {
    public static final int OPENING = 92, HOLD = 1800, CLOSING = 92;
    public static final int DURATION = OPENING + HOLD + CLOSING;
    private static final int[] LOCKS = {21, 28, 35, 41, 48, 55, 62, 69};
    private static final ProjectWorksLayout LAYOUT = ParallaxLayout.build();
    private static MultiblockMachineDefinition definition;

    @SyncToClient
    private long openedAt = -1;
    private TickableSubscription watch;

    public ParallaxMachine(MetaMachineBlockEntity holder) { super(holder); }

    public static MultiblockMachineDefinition machine() { return definition; }
    public BlockPos origin() { return getPos().relative(getFrontFacing(), -ParallaxLayout.FRONT); }
    public long openedAt() { return openedAt; }
    @Override public boolean allowFlip() { return false; }
    @Override public boolean requiresServerCheck() { return true; }

    private static Block material(String id) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) throw new IllegalStateException("Missing Parallax block " + id);
        return block;
    }

    static void register(GTRegistrate registry) {
        if (definition != null) return;
        definition = registry.multiblock("project_parallax", ParallaxMachine::new,
                        MetaMachineBlock::new, MetaMachineItem::new, MetaMachineBlockEntity::createBlockEntity)
                .langValue("Звёздные врата «Параллакс»")
                .rotationState(RotationState.NON_Y_AXIS).recipeType(GTRecipeTypes.DUMMY_RECIPES)
                .appearanceBlock(() -> GTBlocks.CASING_TITANIUM_STABLE.get())
                .pattern(def -> {
                    var pattern = FactoryBlockPattern.start();
                    for (String[] row : LAYOUT.aisles()) pattern.aisle(row);
                    LAYOUT.panels().forEach((key, id) -> {
                        Block panel = material(id);
                        // Only the bottom half slab gives the designer's walkable ramp.
                        pattern.where(key, key == 'S' ? Predicates.custom(
                                state -> state.getBlockState() == panel.defaultBlockState(),
                                () -> new BlockInfo(panel), () -> new Block[]{panel}) : Predicates.blocks(panel));
                    });
                    return pattern.where('X', Predicates.controller(def))
                            .where(' ', Predicates.any()).where('#', Predicates.air()).build();
                })
                .shapeInfos(def -> {
                    var shape = MultiblockShapeInfo.builder();
                    for (String[] row : LAYOUT.aisles()) shape.aisle(row);
                    LAYOUT.panels().forEach((key, id) -> shape.where(key, material(id)));
                    return List.of(shape.where('X', def, Direction.SOUTH)
                            .where(' ', Blocks.AIR).where('#', Blocks.AIR).build(def, 0));
                })
                .renderer(() -> new WorkableCasingMachineRenderer(
                        new ResourceLocation("cointcoregto", "block/workshop/project_parallax"),
                        new ResourceLocation("cointcoregto", "block/machines/project_parallax"), false))
                .tooltips(Component.translatable("project.works.project_parallax"))
                .register();
    }

    @Override public InteractionResult onUse(BlockState state, Level level, BlockPos pos, Player player,
                                             InteractionHand hand, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer user
                && !(user instanceof FakePlayer) && !user.isSpectator()) {
            user.displayClientMessage(Component.literal(activate(server)), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private String activate(ServerLevel level) {
        if (!isFormed() || checking() || getMultiblockState().cache.isEmpty())
            return "Параллакс · Проверьте сборку врат";
        if (level.dimension() == UmbraTransit.UMBRA || level.getServer().getLevel(UmbraTransit.UMBRA) == null)
            return "Параллакс · Переход в Умбру недоступен";
        long now = level.getGameTime();
        if (openedAt >= 0) {
            long age = now - openedAt;
            if (age < OPENING) return "Параллакс · Синхронизация замков";
            if (age >= OPENING + HOLD) return "Параллакс · Закрытие врат";
            return "Путь в Умбру открыт · " + (OPENING + HOLD - age + 19) / 20 + " с";
        }
        openedAt = now;
        requestSync();
        level.playSound(null, getPos(), SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.1f, .65f);
        level.playSound(null, origin().above(11), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 2.2f, .58f);
        return "Параллакс · Открытие врат. Пройдите по мосту в Умбру в течение 90 секунд";
    }

    private void tickGate() {
        if (!isFormed() || holder.isRemoved() || checking()) return;
        if (getMultiblockState().cache.isEmpty()) {
            // Terminal demolition can erase the matched positions before GT invalidates the controller.
            requestCheck();
            return;
        }
        if (openedAt < 0 || !(getLevel() instanceof ServerLevel level)) return;
        long age = level.getGameTime() - openedAt;
        if (age < 0 || age >= DURATION) {
            openedAt = -1;
            requestSync();
            return;
        }
        BlockPos center = origin();
        Direction front = getFrontFacing();
        if (age < OPENING) {
            for (int i = 0; i < LOCKS.length; i++) {
                if (age != LOCKS[i]) continue;
                double angle = Math.toRadians(22.5 + 45 * i);
                BlockPos latch = center.above((int) (12.4 + 9 * Math.cos(angle)))
                        .relative(front.getClockWise(), (int) Math.round(9 * Math.sin(angle))).relative(front, 3);
                level.playSound(null, latch, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 2.5f, .66f + i * .11f);
            }
            return;
        }
        if (age == OPENING) {
            level.playSound(null, center.above(8), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2.4f, .72f);
            level.playSound(null, center.above(6), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.6f, .86f);
        }
        if (age == OPENING + HOLD)
            level.playSound(null, center.above(10), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 2f, .72f);
        if (age >= OPENING + HOLD) return;

        // Only query entities on the threshold. No level-wide player scan or chunk tickets.
        boolean alongZ = front.getAxis() == Direction.Axis.Z;
        AABB aperture = new AABB(center.above(5)).expandTowards(0, 14, 0)
                .inflate(alongZ ? 7 : .3, 0, alongZ ? .3 : 7);
        for (var player : level.getEntitiesOfClass(ServerPlayer.class, aperture)) {
            if (player.isSleeping() || player.isOnPortalCooldown()) continue;
            // Flight is common at OpV. Use the same opening as the rendered ring.
            double across = alongZ ? player.getX() - center.getX() - .5 : player.getZ() - center.getZ() - .5;
            double up = player.getBoundingBox().getCenter().y - center.getY() - 12.4;
            if (across * across + up * up > 7.3 * 7.3) continue;
            UmbraTransit.enter(player, center, front);
        }
    }

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        if (!isRemote()) watch = subscribeServerTick(watch, this::tickGate, 1);
    }

    @Override public void onStructureInvalid() {
        watch = ITickSubscription.unsubscribe(watch);
        openedAt = -1;
        super.onStructureInvalid();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (isRemote()) ParallaxVisuals.track(this);
    }

    @Override public void onUnload() {
        watch = ITickSubscription.unsubscribe(watch);
        if (isRemote()) ParallaxVisuals.untrack(this);
        super.onUnload();
    }
}
