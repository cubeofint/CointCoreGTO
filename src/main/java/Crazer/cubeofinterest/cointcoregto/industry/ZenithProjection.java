package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.Panel;
import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.lang.ref.WeakReference;

import static Crazer.cubeofinterest.cointcoregto.industry.ZenithProjectionPlan.State;

/** Private construction aid. No inventory access, ghost blocks in the level, or client-to-server requests. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class ZenithProjection {
    private static ZenithProjection active;

    private final WeakReference<ZenithMachine> controller;
    private final Direction front;
    private final BlockPos receiver;
    private final ZenithTier tier;
    private final StructureForm baseDesign, design;
    private final ZenithProjectionPlan plan;
    private final ProjectMaterial[] blocks = new ProjectMaterial[128];
    private final ItemStack[] icons = new ItemStack[128];
    private final AABB[] boxes;
    private boolean layered;
    private int refresh;
    private int focus = -1;

    @Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        static final KeyMapping BLUEPRINT = new KeyMapping("Зенит · План строительства LuV",
                KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "key.categories.cointcoregto");

        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
            event.register(BLUEPRINT);
        }
    }

    private ZenithProjection(ZenithMachine machine, ZenithTier tier, boolean layered) {
        this.controller = new WeakReference<>(machine);
        this.receiver = machine.receiverPos();
        this.front = machine.getFrontFacing();
        this.tier = tier;
        this.layered = layered;
        baseDesign = machine.design(0);
        design = tier == ZenithTier.LUV ? baseDesign : machine.design(tier.ordinal());
        plan = new ZenithProjectionPlan(machine.getPos(), front, tier.ordinal(), design);
        var ids = design == null ? ZenithMachine.upgradedLayout().panels() : design.blocks();
        boxes = new AABB[plan.cells.size()];
        for (int i = 0; i < boxes.length; i++) {
            var cell = plan.cells.get(i);
            boxes[i] = new AABB(cell.pos());
            char code = cell.code();
            if (icons[code] != null) continue;
            if (cell.clearance()) {
                icons[code] = ItemStack.EMPTY;
                continue;
            }
            if (design != null) {
                var block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(ids.get(code)));
                blocks[code] = ProjectMaterial.fixed(block);
            } else {
                char key = ZenithLayout.stageCode(tier.ordinal(), code);
                String id = code == 'R' ? "cointcoregto:project_receiver" : ids.get(key);
                blocks[code] = ZenithMachine.panel(key, id);
            }
            icons[code] = new ItemStack(blocks[code].primary());
        }
    }

    private static ZenithMachine unfinished(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.screen != null || mc.player.isSpectator()
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !(mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof MetaMachineBlock)
                || !(MetaMachine.getMachine(mc.level.getBlockEntity(hit.getBlockPos())) instanceof ZenithMachine machine)
                || machine.isFormed()) return null;
        return machine;
    }

    @SubscribeEvent(priority=EventPriority.LOW)
    public static void use(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isShiftKeyDown() || !mc.player.getMainHandItem().isEmpty()
                || !mc.player.getOffhandItem().isEmpty()) return;
        var machine = unfinished(mc);
        if (machine == null) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        openBase(mc, machine);
    }

    private static void openBase(Minecraft mc, ZenithMachine machine) {
        var view = active != null && active.controller.get() == machine && active.plan.base() && active.valid(mc)
                ? active : new ZenithProjection(machine, ZenithTier.LUV, true);
        if (!view.fitsHeight(mc, machine.getPos())) return;
        view.update(mc.level);
        mc.setScreen(new ZenithProjectionScreen(view, machine.getPos(), view.front, view.plan, view.icons));
    }

    private boolean fitsHeight(Minecraft mc, BlockPos controller) {
        int bottom = plan.base() || design != null ? -plan.anchor.getY()
                : (tier.ordinal() - 1) * ZenithLayout.STAGE_HEIGHT + 1;
        int low = mc.level.getMinBuildHeight() - bottom;
        int high = mc.level.getMaxBuildHeight() - bottom - plan.height();
        if (controller.getY() >= low && controller.getY() <= high) return true;
        mc.player.displayClientMessage(Component.literal("Зенит · Для этого яруса нужен контроллер на Y "
                + low + " … " + high), true);
        return false;
    }

    boolean current() { return active == this; }
    void start(int layer) {
        if (!valid(Minecraft.getInstance())) return;
        plan.pin(layer);
        focus = -1;
        active = this;
    }
    void stop() { if (current()) active = null; }
    boolean previewTick(Minecraft mc) {
        if (!valid(mc)) return false;
        if (!current() && --refresh <= 0) update(mc.level);
        return true;
    }

    public static boolean showing(BlockPos pos) {
        return active != null && active.receiver.equals(pos) && active.valid(Minecraft.getInstance());
    }

    static Component materialName(ItemStack icon) {
        var id = ForgeRegistries.ITEMS.getKey(icon.getItem());
        var name = icon.getHoverName();
        return id != null && id.getNamespace().equals("factory_blocks")
                ? name.copy().append(" · " + id.getPath()) : name;
    }

    public static boolean layered(BlockPos pos) {
        return showing(pos) && active.layered;
    }

    public static void setLayered(BlockPos pos, boolean value) {
        if (showing(pos)) {
            active.layered = value;
            active.focus = -1;
        }
    }

    public static boolean toggle(Panel panel, boolean layered) {
        var mc = Minecraft.getInstance();
        if (showing(panel.pos())) {
            active = null;
            return true;
        }
        if (mc.level == null || mc.player == null || panel.upgrade().isBlank() || panel.tier() == ZenithTier.MAX)
            return false;
        var machine = ZenithMachine.atReceiver(mc.level, panel.pos());
        if (machine != null && machine.isFormed()) {
            var next = new ZenithProjection(machine, ZenithTier.at(panel.tier().ordinal() + 1), layered);
            if (!next.fitsHeight(mc, machine.getPos())) return false;
            next.update(mc.level);
            if (!next.plan.complete()) {
                active = next;
                return true;
            }
        }
        mc.player.displayClientMessage(Component.literal("Зенит · Проверь конструкцию и открой приёмник заново."), true);
        return false;
    }

    private boolean valid(Minecraft mc) {
        var machine = controller.get();
        return machine != null && mc.level != null && mc.player != null && machine.getLevel() == mc.level
                && !machine.holder.isRemoved() && machine.isFormed() != plan.base() && machine.getFrontFacing() == front
                && machine.design(0) == baseDesign && (plan.base() || machine.design(tier.ordinal()) == design)
                && receiver.closerToCenterThan(mc.player.position(), design == null && baseDesign == null ? 112 : 192);
    }

    private void update(ClientLevel level) {
        // The rotated footprint need not be centred on the controller. Unloaded chunks stay unknown.
        int startX = plan.minChunkX, startZ = plan.minChunkZ;
        int width = plan.chunksX, depth = plan.chunksZ;
        var chunks = new LevelChunk[width * depth];
        for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++)
            chunks[x + width*z] = level.getChunkSource().getChunkNow(startX+x, startZ+z);
        plan.scan(cell -> {
            var pos = cell.pos();
            var chunk = chunks[((pos.getX() >> 4)-startX) + width*((pos.getZ() >> 4)-startZ)];
            if (chunk == null) return State.UNKNOWN;
            var state = chunk.getBlockState(pos);
            if (cell.clearance()) return state.isAir() ? State.CORRECT : State.WRONG;
            return blocks[cell.code()].matches(state) ? State.CORRECT : state.isAir() ? State.MISSING : State.WRONG;
        });
        refresh = plan.base() || design != null ? 10 : 5;
    }

    private void target(Minecraft mc) {
        focus = -1;
        var camera = mc.gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        var end = eye.add(net.minecraft.world.phys.Vec3.directionFromRotation(camera.getXRot(), camera.getYRot()).scale(12));
        double nearest = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK
                ? mc.hitResult.getLocation().distanceToSqr(eye) + .01 : 144;
        boolean sliced = slices();
        for (int i = plan.from(sliced), endIndex = plan.to(sliced); i < endIndex; i++) {
            if (!plan.visible(i, sliced) || !plan.cells.get(i).pos().closerToCenterThan(eye, 13)) continue;
            var hit = boxes[i].clip(eye, end);
            if (hit.isEmpty()) continue;
            double distance = eye.distanceToSqr(hit.get());
            if (distance < nearest) {
                nearest = distance;
                focus = i;
            }
        }
    }

    // At most one maximum-size floor of translucent boxes per frame, even for a solid custom module.
    private boolean slices() {
        return layered || (design != null && plan.cells.size() > StructureForm.MAX_EDGE * StructureForm.MAX_EDGE);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { active = null; }

    static void refreshMaterials() {
        if (active == null) return;
        for (int i = 0; i < active.blocks.length; i++) {
            if (active.blocks[i] != null) active.icons[i] = new ItemStack(active.blocks[i].primary());
        }
        active.refresh = 0;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        while (Keys.BLUEPRINT.consumeClick()) {
            if (mc.screen != null || mc.player == null || mc.player.isSpectator()) continue;
            var target = unfinished(mc);
            if (target == null && active != null && active.plan.base() && active.valid(mc)) target = active.controller.get();
            if (target != null) openBase(mc, target);
        }
        if (active == null) return;
        var machine = active.controller.get();
        if (active.plan.base() && machine != null && machine.isFormed() && mc.player != null
                && machine.getLevel() == mc.level && !machine.holder.isRemoved()) {
            mc.player.displayClientMessage(Component.literal("Зенит · База LuV собрана"), true);
            active = null;
            return;
        }
        if (!active.valid(mc)) { active = null; return; }
        if (mc.isPaused()) return;
        if (--active.refresh <= 0) {
            active.update(mc.level);
            if (!active.plan.base() && active.plan.complete()) {
                mc.player.displayClientMessage(Component.literal("Зенит · Ярус " + active.tier.label() + " собран"), true);
                active = null;
                return;
            }
        }
        active.target(mc);
    }

    @SubscribeEvent(priority=EventPriority.LOW)
    public static void render(RenderLevelStageEvent event) {
        if (active == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (!active.valid(mc)) return;
        var p = active;
        var held = mc.player.getMainHandItem();
        ZenithProjectionRenderer.draw(event, p.plan, p.boxes, p.slices(), p.focus, held, p.blocks);
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.options.hideGui || mc.player == null) return;
        if (active == null || !active.valid(mc)) {
            if (mc.player.getMainHandItem().isEmpty() && mc.player.getOffhandItem().isEmpty()
                    && !mc.player.isShiftKeyDown() && unfinished(mc) != null) {
                var gui = event.getGuiGraphics();
                gui.drawCenteredString(mc.font, mc.options.keyUse.getTranslatedKeyMessage().copy()
                        .append(" · План строительства LuV"), gui.guiWidth()/2, gui.guiHeight()-80, 0xff70ecff);
            }
            return;
        }
        var p = active;
        var plan = p.plan;
        var g = event.getGuiGraphics();
        var font = mc.font;
        int n = plan.materials + (plan.base() ? 1 : 0);
        int placed = plan.correct + (plan.base() ? 1 : 0);
        var target = p.focus < 0 ? null : plan.cells.get(p.focus);
        String mode = plan.base() || (p.design != null && p.slices()) ? "  ·  Слой " + plan.layer() + "/" + plan.height()
                + (plan.pinned() != 0 ? " (фикс.)" : !p.layered ? " (авто)" : "") : p.layered ? "  ·  Послойно" : "";
        String status = "Зенит  /  " + p.tier.label() + mode + "    " + placed + " / " + n;
        if (plan.base() && plan.complete()) status = "Зенит · Ожидание проверки GT";
        if (plan.wrong > 0) status += "   §cОшибки " + plan.wrong;
        if (plan.unknown > 0) status += "   §7Вне чанков " + plan.unknown;
        int width = Math.min(g.guiWidth() - 12, Math.max(font.width(status) + 22, target == null ? 178 : 252));
        int left = (g.guiWidth() - width) / 2;
        int top = g.guiHeight() - 83 - (target == null ? 0 : 25);
        int color = 0xff000000 | p.tier.color();
        g.fill(left, top, left + width, g.guiHeight() - 62, 0xd0091626);
        g.fill(left, top, left + 2, g.guiHeight() - 62, color);
        g.drawString(font, font.plainSubstrByWidth(status, width - 12), left + 7, top + 5, 0xffedf8ff, false);
        g.fill(left + 7, top + 16, left + width - 7, top + 18, 0xff304862);
        g.fill(left + 7, top + 16, left + 7 + (width - 14) * placed / n, top + 18, color);
        if (target == null) return;
        var icon = p.icons[target.code()];
        boolean wrong = plan.state(p.focus) == State.WRONG;
        String name = target.clearance() ? "Убери блок · здесь нужен воздух"
                : (wrong ? "Замени на " : "") + materialName(icon).getString();
        g.renderItem(icon, left + 7, top + 23);
        g.drawString(font, font.plainSubstrByWidth(name, width - 35), left + 28, top + 21,
                wrong ? 0xffff8080 : 0xff9bebff, false);
        String info = target.pos().toShortString() + "   ·   Слой " + target.layer() + "/" + plan.height()
                + (target.clearance() ? "" : "   ·   Нужно " + plan.needed(target.code()));
        g.drawString(font, font.plainSubstrByWidth(info, width - 35), left + 28, top + 33, 0xffbacce1, false);
    }
}
