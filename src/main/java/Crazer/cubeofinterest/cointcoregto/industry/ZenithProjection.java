package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.Panel;
import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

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
    private final ZenithProjectionPlan plan;
    private final Block[] blocks = new Block[128];
    private final ItemStack[] icons = new ItemStack[128];
    private final AABB[] boxes;
    private boolean layered;
    private int refresh;
    private int focus = -1;

    private ZenithProjection(ZenithMachine machine, ZenithTier tier, boolean layered) {
        this.controller = new WeakReference<>(machine);
        this.receiver = machine.receiverPos();
        this.front = machine.getFrontFacing();
        this.tier = tier;
        this.layered = layered;
        plan = new ZenithProjectionPlan(machine.getPos(), front, tier.ordinal());
        var ids = ZenithMachine.upgradedLayout().panels();
        boxes = new AABB[plan.cells.size()];
        for (int i = 0; i < boxes.length; i++) {
            var cell = plan.cells.get(i);
            boxes[i] = new AABB(cell.pos());
            char code = cell.code();
            if (blocks[code] != null) continue;
            var block = ForgeRegistries.BLOCKS.getValue(ResourceLocation.tryParse(ids.get(code)));
            if (block == null || block == Blocks.AIR) throw new IllegalStateException("Missing Zenith material " + code);
            blocks[code] = block;
            icons[code] = new ItemStack(block);
        }
    }

    public static boolean showing(BlockPos pos) {
        return active != null && active.receiver.equals(pos) && active.valid(Minecraft.getInstance());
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
        // The panel is anchored on the receiver, one block right of the controller.
        if (mc.level == null || mc.player == null || panel.upgrade().isBlank() || panel.tier() == ZenithTier.MAX)
            return false;
        for (var dir : Direction.Plane.HORIZONTAL) {
            var pos = panel.pos().relative(dir);
            if (!mc.level.hasChunkAt(pos)
                    || !(MetaMachine.getMachine(mc.level.getBlockEntity(pos)) instanceof ZenithMachine machine)
                    || !machine.receiverPos().equals(panel.pos())) continue;
            if (!machine.isFormed()) break;
            var next = new ZenithProjection(machine, ZenithTier.at(panel.tier().ordinal() + 1), layered);
            next.update(mc.level);
            if (next.plan.complete()) break;
            active = next;
            return true;
        }
        mc.player.displayClientMessage(Component.literal("Зенит · Проверь конструкцию и открой приёмник заново."), true);
        return false;
    }

    private boolean valid(Minecraft mc) {
        var machine = controller.get();
        return machine != null && mc.level != null && mc.player != null && machine.getLevel() == mc.level
                && !machine.holder.isRemoved() && machine.isFormed() && machine.getFrontFacing() == front
                && receiver.closerToCenterThan(mc.player.position(), 112);
    }

    private void update(ClientLevel level) {
        plan.scan(cell -> {
            var pos = cell.pos();
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return State.UNKNOWN;
            var state = chunk.getBlockState(pos);
            return state.is(blocks[cell.code()]) ? State.CORRECT : state.isAir() ? State.MISSING : State.WRONG;
        });
        refresh = 5;
    }

    private void target(Minecraft mc) {
        focus = -1;
        var camera = mc.gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        var end = eye.add(net.minecraft.world.phys.Vec3.directionFromRotation(camera.getXRot(), camera.getYRot()).scale(12));
        double nearest = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK
                ? mc.hitResult.getLocation().distanceToSqr(eye) + .01 : 144;
        for (int i = 0; i < boxes.length; i++) {
            if (!plan.visible(i, layered) || !plan.cells.get(i).pos().closerToCenterThan(eye, 13)) continue;
            var hit = boxes[i].clip(eye, end);
            if (hit.isEmpty()) continue;
            double distance = eye.distanceToSqr(hit.get());
            if (distance < nearest) {
                nearest = distance;
                focus = i;
            }
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { active = null; }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || active == null) return;
        var mc = Minecraft.getInstance();
        if (!active.valid(mc)) { active = null; return; }
        if (mc.isPaused()) return;
        if (--active.refresh <= 0) {
            active.update(mc.level);
            if (active.plan.complete()) {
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
        ZenithProjectionRenderer.draw(event, p.plan, p.boxes, p.layered, p.focus, held, p.icons);
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (active == null || mc.screen != null || mc.options.hideGui || !active.valid(mc)) return;
        var p = active;
        var plan = p.plan;
        var g = event.getGuiGraphics();
        var font = mc.font;
        int n = plan.cells.size();
        var target = p.focus < 0 ? null : plan.cells.get(p.focus);
        String status = "Зенит  /  " + p.tier.label() + (p.layered ? "  ·  Послойно" : "")
                + "    " + plan.correct + " / " + n;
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
        g.fill(left + 7, top + 16, left + 7 + (width - 14) * plan.correct / n, top + 18, color);
        if (target == null) return;
        var icon = p.icons[target.code()];
        boolean wrong = plan.state(p.focus) == State.WRONG;
        String name = (wrong ? "Замени на " : "") + icon.getHoverName().getString();
        g.renderItem(icon, left + 7, top + 23);
        g.drawString(font, font.plainSubstrByWidth(name, width - 35), left + 28, top + 21,
                wrong ? 0xffff8080 : 0xff9bebff, false);
        String info = target.pos().toShortString() + "   ·   Слой " + target.layer() + "/7   ·   Нужно " + plan.needed(target.code());
        g.drawString(font, font.plainSubstrByWidth(info, width - 35), left + 28, top + 33, 0xffbacce1, false);
    }
}
