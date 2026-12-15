package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiver;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IInteractedMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.client.renderer.machine.WorkableCasingMachineRenderer;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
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
import net.minecraftforge.registries.ForgeRegistries;

/** GT checks the structure. Its adjacent AE2 receiver owns the network, quote and flight. */
public final class ZenithMachine extends MultiblockControllerMachine implements IInteractedMachine {
    private static final ProjectWorksLayout LAYOUT = ZenithLayout.build();
    private static MultiblockMachineDefinition definition;

    public static MultiblockMachineDefinition machine() { return definition; }
    static ProjectWorksLayout layout() { return LAYOUT; }

    private static Block material(String id) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) throw new IllegalStateException("Missing Zenith block " + id);
        return block;
    }

    static void register(GTRegistrate registry) {
        if (definition != null) return;
        definition = registry.multiblock("project_zenith", ZenithMachine::new,
                        MetaMachineBlock::new, MetaMachineItem::new, MetaMachineBlockEntity::createBlockEntity)
                .langValue("Орбитальный грузовой комплекс «Зенит»")
                .rotationState(RotationState.NON_Y_AXIS).recipeType(GTRecipeTypes.DUMMY_RECIPES)
                .appearanceBlock(() -> GTBlocks.CASING_TITANIUM_STABLE.get())
                .pattern(def -> {
                    var pattern = FactoryBlockPattern.start();
                    for (String[] row : LAYOUT.aisles()) pattern.aisle(row);
                    LAYOUT.panels().forEach((key, id) -> pattern.where(key, Predicates.blocks(material(id))));
                    return pattern.where('X', Predicates.controller(def))
                            .where('R', Predicates.blocks(material("cointcoregto:project_receiver")))
                            .where(' ', Predicates.any()).where('#', Predicates.air()).build();
                })
                .shapeInfo(def -> {
                    var shape = MultiblockShapeInfo.builder();
                    for (String[] row : LAYOUT.aisles()) shape.aisle(row);
                    LAYOUT.panels().forEach((key, id) -> shape.where(key, material(id)));
                    return shape.where('X', def, Direction.SOUTH)
                            .where('R', material("cointcoregto:project_receiver"))
                            .where(' ', Blocks.AIR).where('#', Blocks.AIR).build(def);
                })
                .renderer(() -> new WorkableCasingMachineRenderer(
                        new ResourceLocation("cointcoregto", "block/workshop/project_zenith"),
                        new ResourceLocation("cointcoregto", "block/machines/project_zenith"), false))
                .tooltips(Component.translatable("project.works.project_zenith"))
                .register();
    }

    public ZenithMachine(MetaMachineBlockEntity holder) { super(holder); }

    @Override public boolean allowFlip() { return false; }
    public BlockPos receiverPos() { return getPos().relative(getFrontFacing().getCounterClockWise()); }

    @Override public InteractionResult onUse(BlockState state, Level level, BlockPos pos, Player player,
                                             InteractionHand hand, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer user) ProjectReceiver.openZenith(user, this);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (isRemote()) ZenithVisuals.track(this);
    }

    @Override public void onUnload() {
        if (isRemote()) ZenithVisuals.untrack(this);
        super.onUnload();
    }
}
