package Crazer.cubeofinterest.cointcoregto.industry;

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
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/** Keep existing builds and registry IDs intact. Only the shared hub gate can open. */
public final class ParallaxMachine extends MultiblockControllerMachine implements IInteractedMachine {
    public static final int OPENING = 92, HOLD = 1800, CLOSING = 92;
    public static final int DURATION = OPENING + HOLD + CLOSING;
    private static final ProjectWorksLayout LAYOUT = ParallaxLayout.build();
    private static MultiblockMachineDefinition definition;

    private TickableSubscription watch;

    public ParallaxMachine(MetaMachineBlockEntity holder) { super(holder); }

    public static MultiblockMachineDefinition machine() { return definition; }
    public BlockPos origin() { return getPos().relative(getFrontFacing(), -ParallaxLayout.FRONT); }
    public long openedAt() { return -1; }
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
        if (player instanceof ServerPlayer user && !(user instanceof FakePlayer) && !user.isSpectator()) {
            user.displayClientMessage(Component.translatable("project.works.project_parallax"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private void tickGate() {
        if (!isFormed() || holder.isRemoved() || checking()) return;
        if (getMultiblockState().cache.isEmpty()) {
            // Terminal demolition can erase the matched positions before GT invalidates the controller.
            requestCheck();
        }
    }

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        if (!isRemote()) watch = subscribeServerTick(watch, this::tickGate, 1);
    }

    @Override public void onStructureInvalid() {
        watch = ITickSubscription.unsubscribe(watch);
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
