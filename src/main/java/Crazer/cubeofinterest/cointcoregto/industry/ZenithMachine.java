package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiver;
import Crazer.cubeofinterest.cointcoregto.ZenithLimit;
import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.blockentity.ITickSubscription;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IInteractedMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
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
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/** GT checks the structure. Its adjacent AE2 receiver owns the network, quote and flight. */
public final class ZenithMachine extends MultiblockControllerMachine implements IInteractedMachine {
    private static final ProjectWorksLayout LAYOUT = ZenithLayout.build();
    private static final ProjectWorksLayout UPGRADED = ZenithLayout.upgraded(LAYOUT,
            stage -> "cointcoregto:" + ZenithUpgrade.path(ZenithTier.at(stage)));
    private static MultiblockMachineDefinition definition;
    private Inspection clientInspection;
    private long clientCheckedAt;
    private TickableSubscription formationWatch;

    public static MultiblockMachineDefinition machine() { return definition; }
    static ProjectWorksLayout layout() { return LAYOUT; }
    static ProjectWorksLayout upgradedLayout() { return UPGRADED; }

    private static Block material(String id) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) throw new IllegalStateException("Missing Zenith block " + id);
        return block;
    }

    private static MultiblockShapeInfo preview(MultiblockMachineDefinition def, ProjectWorksLayout layout) {
        var shape = MultiblockShapeInfo.builder();
        for (String[] row : layout.aisles()) shape.aisle(row);
        layout.panels().forEach((key, id) -> shape.where(key, material(id)));
        return shape.where('X', def, Direction.SOUTH)
                .where('R', material("cointcoregto:project_receiver"))
                .where(' ', Blocks.AIR).where('#', Blocks.AIR).build(def, layout == UPGRADED ? 1 : 0);
    }

    private static BlockPattern pattern(MultiblockMachineDefinition def, ProjectWorksLayout layout) {
        var pattern = FactoryBlockPattern.start();
        for (String[] row : layout.aisles()) pattern.aisle(row);
        layout.panels().forEach((key, id) -> pattern.where(key, Predicates.blocks(material(id))));
        return pattern.where('X', Predicates.controller(def))
                .where('R', Predicates.blocks(material("cointcoregto:project_receiver")))
                .where(' ', Predicates.any()).where('#', Predicates.air()).build();
    }

    // GT checks the controller's suppliers. EMI and the Advanced Terminal read the
    // definition instead, so old lifts can still form without adding a third page or
    // moving any of the eight module indices. Build the legacy matcher only on demand.
    @Override public Supplier<BlockPattern>[] getPattern() {
        return Recognition.PATTERNS;
    }

    private static final class Recognition {
        static final Supplier<BlockPattern>[] PATTERNS = create();

        private static Supplier<BlockPattern>[] create() {
            var current = definition.getPatternFactory();
            var patterns = Arrays.copyOf(current, current.length + 1);
            patterns[current.length] = () -> Legacy.PATTERN;
            return patterns;
        }
    }

    private static final class Legacy {
        static final BlockPattern PATTERN = pattern(definition, ZenithLayout.legacy());
    }

    static void register(GTRegistrate registry) {
        if (definition != null) return;
        var builder = registry.multiblock("project_zenith", ZenithMachine::new,
                        MetaMachineBlock::new, MetaMachineItem::new, MetaMachineBlockEntity::createBlockEntity)
                .langValue("Орбитальный грузовой комплекс «Зенит»")
                .rotationState(RotationState.NON_Y_AXIS).recipeType(GTRecipeTypes.DUMMY_RECIPES)
                .appearanceBlock(() -> GTBlocks.CASING_TITANIUM_STABLE.get())
                // GTO builds its EMI pages from the pattern factories. The base pattern
                // stays first so every partial upgrade still forms a working elevator.
                .pattern(def -> pattern(def, LAYOUT))
                .addAlternativePattern(def -> pattern(def, UPGRADED));
        // Keep main patterns 0 (LuV) and 1 (MAX) stable for existing terminals.
        // Each optional GT module adds exactly one tier, never another ME port.
        for (int stage = 1; stage <= ZenithLayout.STAGES; stage++) {
            int index = stage;
            builder.addSubPattern(def -> pattern(def, ZenithLayout.module(UPGRADED, index)));
        }
        definition = builder
                .shapeInfos(def -> List.of(preview(def, LAYOUT), preview(def, UPGRADED)))
                .renderer(() -> new WorkableCasingMachineRenderer(
                        new ResourceLocation("cointcoregto", "block/workshop/project_zenith"),
                        new ResourceLocation("cointcoregto", "block/machines/project_zenith"), false))
                .tooltips(Component.translatable("project.works.project_zenith"),
                        Component.translatable("project.zenith.terminal.build"),
                        Component.translatable("project.zenith.terminal.levels"),
                        Component.translatable("project.zenith.terminal.team_limit"),
                        Component.translatable("project.zenith.upgrade.position"),
                        Component.translatable("project.zenith.upgrade.preview"))
                .register();
    }

    public ZenithMachine(MetaMachineBlockEntity holder) { super(holder); }

    @Override public boolean requiresServerCheck() { return true; }

    // Advanced Terminal demolition can clear GT's position set while leaving the
    // controller formed. A real match always contains the mandatory base and port.
    // Only the server has that set. The client receives GT's normal formed sync.
    public boolean hasAssembledFrame() {
        return isFormed() && !checking() && !getMultiblockState().cache.isEmpty();
    }

    private void checkDemolition() {
        if (isFormed() && !checking() && !holder.isRemoved() && getMultiblockState().cache.isEmpty()) {
            // Let GT invalidate, notify clients and resume matching for a rebuild.
            requestCheck();
        }
    }

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        if (!isRemote()) formationWatch = subscribeServerTick(formationWatch, this::checkDemolition, 5);
    }

    @Override public void onStructureInvalid() {
        formationWatch = ITickSubscription.unsubscribe(formationWatch);
        super.onStructureInvalid();
    }

    @Override public boolean checkPattern() {
        if (!ZenithLimit.formation(this).isEmpty()) {
            // A legacy duplicate may be physically complete. Back off instead of
            // checking the entire shaft every time GT polls an unformed controller.
            setWaitingTime(10);
            return false;
        }
        return super.checkPattern();
    }

    @Override public void onMachineRemoved() {
        ZenithLimit.removed(this);
        super.onMachineRemoved();
    }

    @Override public boolean allowFlip() { return false; }
    public BlockPos receiverPos() { return getPos().relative(getFrontFacing().getCounterClockWise()); }

    // A lower tier caused by a missing chunk is a safe shipment limit, never an observed downgrade.
    public record Inspection(int tierIndex, BlockPos missingPos, Block missingBlock, boolean observed) {}

    public int tierIndex() { return inspectModules().tierIndex(); }
    public BlockPos missingPos() { return inspectModules().missingPos(); }
    public Block missingBlock() { return inspectModules().missingBlock(); }

    /** Server requests always see the current build. Only the purely visual client scan is cached. */
    public Inspection inspectModules() {
        Level level = getLevel();
        if (level == null || holder.isRemoved()) return new Inspection(-1, null, null, false);
        if (!level.isClientSide) return scan(level);
        long now = level.getGameTime();
        if (clientInspection == null || now < clientCheckedAt || now - clientCheckedAt >= 40) {
            clientInspection = scan(level);
            clientCheckedAt = now;
        }
        return clientInspection;
    }

    // Resolve only after Forge has populated the registry. Never cache a world or actual block states.
    private static final class ModuleBlocks {
        static final Block[] REQUIRED = new Block[128];
        static { UPGRADED.panels().forEach((key, id) -> REQUIRED[key] = material(id)); }
    }

    private Inspection scan(Level level) {
        var front = getFrontFacing();
        var right = front.getCounterClockWise();
        var origin = getPos().relative(front, -ZenithLayout.EDGE);
        var pos = new BlockPos.MutableBlockPos();
        LevelChunk chunk = null;
        for (var part : ZenithLayout.MODULES) {
            pos.set(origin.getX() + right.getStepX() * part.x() + front.getStepX() * part.z(),
                    origin.getY() + part.y(),
                    origin.getZ() + right.getStepZ() * part.x() + front.getStepZ() * part.z());
            int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
            if (chunk == null || chunk.getPos().x != cx || chunk.getPos().z != cz) {
                chunk = level.getChunkSource().getChunkNow(cx, cz);
            }
            Block expected = ModuleBlocks.REQUIRED[part.code()];
            if (chunk == null || !chunk.getBlockState(pos).is(expected)) {
                return new Inspection(part.stage() - 1, pos.immutable(), expected, chunk != null);
            }
        }
        return new Inspection(ZenithLayout.STAGES, null, null, true);
    }

    @Override public InteractionResult onUse(BlockState state, Level level, BlockPos pos, Player player,
                                             InteractionHand hand, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer user) ProjectReceiver.openZenith(user, this);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (isRemote()) ZenithVisuals.track(this);
        else ZenithLimit.loaded(this);
    }

    @Override public void onUnload() {
        formationWatch = ITickSubscription.unsubscribe(formationWatch);
        clientInspection = null;
        if (isRemote()) ZenithVisuals.untrack(this);
        super.onUnload();
    }
}
