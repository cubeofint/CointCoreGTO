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

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import java.util.List;
import java.util.function.Supplier;

/** GT checks the structure. Its adjacent AE2 receiver owns the network, quote and flight. */
public final class ZenithMachine extends MultiblockControllerMachine implements IInteractedMachine {
    private static final ProjectWorksLayout LAYOUT = ZenithLayout.build();
    private static final ProjectWorksLayout UPGRADED = ZenithLayout.upgraded(LAYOUT,
            stage -> "cointcoregto:" + ZenithUpgrade.path(ZenithTier.at(stage)), true, true);
    private static MultiblockMachineDefinition definition;
    private Inspection clientInspection;
    private long clientCheckedAt;
    private TickableSubscription formationWatch;
    private StructureForm assembled;
    private StructureForm offsetsFor;
    private BlockPos centerOffset, portOffset;
    private long checkedDesign=Long.MIN_VALUE;

    public static MultiblockMachineDefinition machine() { return definition; }
    static ProjectWorksLayout layout() { return LAYOUT; }
    static ProjectWorksLayout upgradedLayout() { return UPGRADED; }

    private static Block material(String id) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) throw new IllegalStateException("Missing Zenith block " + id);
        return block;
    }

    static ProjectMaterial panel(char code, String id) {
        var original = material(id);
        if (Character.isDigit(code) || code == 'R') return ProjectMaterial.fixed(original);
        return ProjectMaterial.resolve(PaletteCatalog.zenith(code / 128), (char) (code % 128), original);
    }

    static MultiblockShapeInfo preview(MultiblockMachineDefinition def, ProjectWorksLayout layout) {
        var shape = MultiblockShapeInfo.builder();
        for (String[] row : layout.aisles()) shape.aisle(row);
        layout.panels().forEach((key, id) -> shape.where(key, panel(key, id).primary()));
        return shape.where('X', def, Direction.SOUTH)
                .where('R', material("cointcoregto:project_receiver"))
                .where(' ', Blocks.AIR).where('#', Blocks.AIR).build(def, layout == UPGRADED ? 1 : 0);
    }

    private static BlockPattern pattern(MultiblockMachineDefinition def, ProjectWorksLayout layout) {
        var pattern = FactoryBlockPattern.start();
        for (String[] row : layout.aisles()) pattern.aisle(row);
        layout.panels().forEach((key, id) -> pattern.where(key, layout == LAYOUT || layout == UPGRADED || key >= 128
                ? panel(key, id).predicate() : Predicates.blocks(material(id))));
        return pattern.where('X', Predicates.controller(def))
                .where('R', Predicates.blocks(material("cointcoregto:project_receiver")))
                .where(' ', Predicates.any()).where('#', Predicates.air()).build();
    }

    // Historical bases are only exposed to GT while testing an existing structure.
    @Override public Supplier<BlockPattern>[] getPattern() {
        var patterns=super.getPattern();
        return StructureForms.matchers(PaletteCatalog.ZENITH,patterns);
    }

    static BlockPattern legacyPattern() { return Legacy.PATTERN; }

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
                        Component.literal("Положение модулей · смотри актуальную схему в EMI"),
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
        if (!isRemote()) assembled=StructureForms.matched(PaletteCatalog.ZENITH,getMatchedPattern());
        super.onStructureFormed();
        if (!isRemote()) formationWatch = subscribeServerTick(formationWatch, this::checkDemolition, 5);
    }

    @Override public void onStructureInvalid() {
        assembled=null;
        checkedDesign=Long.MIN_VALUE;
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
        return StructureForms.check(super::checkPattern);
    }

    @Override public void onMachineRemoved() {
        ZenithLimit.removed(this);
        super.onMachineRemoved();
    }

    @Override public boolean allowFlip() { return false; }
    StructureForm design(int stage) {
        if (stage!=0 || !isFormed()) return StructureForms.active(PaletteCatalog.zenith(stage));
        if (!isRemote()) return assembled;
        // GT only synchronizes formation, not which historic pattern matched. Locate the real port on the client.
        long now=getLevel().getGameTime();
        if (checkedDesign!=Long.MIN_VALUE && now>=checkedDesign && now-checkedDesign<20) return assembled;
        checkedDesign=now;
        assembled=null;
        for (var form:StructureForms.forms(PaletteCatalog.ZENITH)) {
            var pos=StructureForm.world(getPos(),getFrontFacing(),form.find('R').subtract(form.anchor()));
            if (getLevel().hasChunkAt(pos) && getLevel().getBlockState(pos).getBlock() instanceof ProjectReceiver) {
                assembled=form;
                break;
            }
        }
        return assembled;
    }

    private void updateOffsets() {
        var f=design(0);
        if (offsetsFor==f && portOffset!=null) return;
        offsetsFor=f;
        portOffset=f==null ? new BlockPos(1,0,0) : f.find('R').subtract(f.anchor());
        centerOffset=f==null ? new BlockPos(0,0,-ZenithLayout.EDGE)
                : f.liftOrigin().subtract(f.anchor());
    }

    public BlockPos receiverPos() {
        updateOffsets();
        return StructureForm.world(getPos(),getFrontFacing(),portOffset);
    }

    BlockPos liftCenter() {
        updateOffsets();
        return StructureForm.world(getPos(),getFrontFacing(),centerOffset);
    }

    public static ZenithMachine atReceiver(Level level,BlockPos receiver) {
        if (level==null) return null;
        ZenithMachine pending=null;
        for (var offset:StructureForms.portOffsets()) for (var face:Direction.Plane.HORIZONTAL) {
            var pos=StructureForm.world(receiver,face,offset);
            if (!level.hasChunkAt(pos) || !(MetaMachine.getMachine(level.getBlockEntity(pos)) instanceof ZenithMachine m)
                    || m.getFrontFacing()!=face || !m.receiverPos().equals(receiver)) continue;
            if (m.isFormed()) return m;
            pending=m;
        }
        return pending;
    }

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
        static final ProjectMaterial[] REQUIRED = new ProjectMaterial[128 * (ZenithLayout.STAGES + 1)];
        static { UPGRADED.panels().forEach((key, id) -> REQUIRED[key] = panel(key, id)); }
    }

    private Inspection scan(Level level) {
        var designs=StructureForms.modules();
        if (!designs.isEmpty()) return scanDesigns(level,designs);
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
            var expected = ModuleBlocks.REQUIRED[ZenithLayout.stageCode(part.stage(), part.code())];
            if (chunk == null || !expected.matches(chunk.getBlockState(pos))) {
                return new Inspection(part.stage() - 1, pos.immutable(), expected.primary(), chunk != null);
            }
        }
        return new Inspection(ZenithLayout.STAGES, null, null, true);
    }

    private Inspection scanDesigns(Level level, List<List<List<StructurePattern.Cell>>> designs) {
        for (int i=0;i<designs.size();i++) {
            Inspection first=null;
            boolean complete=false, loaded=true;
            for (var version:designs.get(i)) {
                boolean valid=true;
                for (var cell:version) {
                    var pos=StructureForm.world(getPos(),getFrontFacing(),cell.offset());
                    var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
                    if (chunk!=null && cell.material().matches(chunk.getBlockState(pos))) continue;
                    if (first==null) first=new Inspection(i,pos,cell.material().primary(),chunk!=null);
                    loaded&=chunk!=null;
                    valid=false;
                    break;
                }
                if (valid) { complete=true; break; }
            }
            if (!complete) return new Inspection(i,first.missingPos(),first.missingBlock(),loaded);
        }
        return new Inspection(ZenithLayout.STAGES,null,null,true);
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
