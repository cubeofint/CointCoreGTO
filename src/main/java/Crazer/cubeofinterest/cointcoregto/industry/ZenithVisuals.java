package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiver;
import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.WeakHashMap;

/** All effects are local. The receiver supplies the deadline, tier and cargo count for a flight. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class ZenithVisuals {
    private static final WeakHashMap<ZenithMachine, ZenithVisuals> LOADED = new WeakHashMap<>();
    private final ZenithActivation activation = new ZenithActivation();
    private ZenithTier tier;
    private int age = -1, loads = 1, nextScan;

    private ZenithVisuals() {}
    static boolean isEmpty() { return LOADED.isEmpty(); }
    static void track(ZenithMachine machine) { LOADED.put(machine, new ZenithVisuals()); }
    static void untrack(ZenithMachine machine) { LOADED.remove(machine); }

    static void render(RenderLevelStageEvent event, float time, VertexConsumer solid, VertexConsumer glow) {
        var eye=event.getCamera().getPosition();
        var level=Minecraft.getInstance().level;
        var pose=event.getPoseStack();
        for (var entry:LOADED.entrySet()) {
            var machine=entry.getKey();
            if (machine.getLevel()!=level || machine.holder.isRemoved() || !machine.isFormed()) continue;
            var front=machine.getFrontFacing();
            var center=machine.getPos().relative(front.getOpposite(),24);
            double distance=center.distToCenterSqr(eye);
            if (distance>256*256 || !event.getFrustum().isVisible(
                    new AABB(center).inflate(50,0,50).expandTowards(0,268,0))) continue;
            var fx=entry.getValue();
            if (fx.tier==null) continue;
            // Interpolate in real game ticks, then project onto the original 30s choreography.
            float seconds=fx.age<0 ? -1 : 30f*(fx.age+event.getPartialTick())/fx.tier.ticks();
            pose.pushPose();
            try {
                pose.translate(center.getX()+.5-eye.x,center.getY()-eye.y,center.getZ()+.5-eye.z);
                pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
                var scene=new ProjectWorksRenderer.Scene(pose,solid,glow,fx.age>=0,time,distance<70*70);
                ZenithAnimation.render(scene,seconds,fx.tier,fx.loads);
                if (fx.activation.tier()!=null)
                    ZenithAnimation.activation(scene,fx.activation.tier(),(fx.activation.age()+event.getPartialTick())/20f);
            } finally { pose.popPose(); }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || LOADED.isEmpty()) return;
        var client=Minecraft.getInstance();
        if (client.level==null || client.player==null || client.isPaused()) return;
        for (var entry:LOADED.entrySet()) {
            var machine=entry.getKey();
            if (machine.getLevel()!=client.level || machine.holder.isRemoved()) continue;
            var fx=entry.getValue();
            if (!machine.isFormed()) {
                fx.age=-1;
                fx.tier=null;
                fx.nextScan=0;
                fx.activation.observe(-1,false);
                continue;
            }
            int remaining=ProjectReceiver.flightTicks(machine);
            fx.activation.tick();
            if (--fx.nextScan<=0) {
                var parts=machine.inspectModules();
                fx.activation.observe(parts.tierIndex(),parts.observed());
                if (remaining<=0) fx.tier=ZenithTier.at(parts.tierIndex());
                fx.nextScan=20;
            }
            if (fx.activation.age()==0 || fx.activation.age()==28 || fx.activation.age()==54) {
                var center=machine.getPos().relative(machine.getFrontFacing().getOpposite(),ZenithLayout.EDGE);
                if (fx.activation.age()==0)
                    sound(client.level,center,7,SoundEvents.BEACON_POWER_SELECT,.42f,1.02f);
                else if (fx.activation.age()==28)
                    sound(client.level,center,12,SoundEvents.RESPAWN_ANCHOR_CHARGE,.42f,.80f);
                else sound(client.level,center,16,SoundEvents.AMETHYST_BLOCK_CHIME,.72f,1.25f);
            }
            if (remaining<=0) {
                // Reset airborne colour on arrival without changing the last mechanical observation.
                if (fx.age>=0) fx.tier=ProjectReceiver.flightTier(machine);
                fx.age=-1;
                continue;
            }
            int prior=fx.age;
            // Consecutive launches need not have an idle frame between them.
            if (prior<0 || remaining>fx.tier.ticks()-prior) {
                fx.tier=ProjectReceiver.flightTier(machine);
                if (fx.tier==null) {
                    fx.age=-1;
                    continue;
                }
                fx.loads=Math.max(1,Math.min(12,ProjectReceiver.flightLoads(machine)));
                prior=-1;
            }
            int duration=fx.tier.ticks();
            int age=Math.max(0,duration-remaining);
            fx.age=age;
            if (prior==age) continue;
            var pos=machine.getPos().relative(machine.getFrontFacing().getOpposite(),24);
            if (!pos.closerToCenterThan(client.player.position(),96)) continue;
            // Do not play old sounds when a viewer enters in the middle of a launch.
            int previous=Math.max(prior,age-(duration<=120?2:5));
            effects(client.level,pos,machine.getFrontFacing(),Math.floorDiv(previous*600,duration),
                    age*600/duration,age,fx.tier);
        }
    }

    // Scale distance, not volume. Minecraft otherwise requires volume > 1 just to reach
    // the controller 24 blocks away, making even the smallest relay full blast on the pad.
    private static void sound(ClientLevel level,BlockPos center,int height,SoundEvent sound,float volume,float pitch) {
        var ear=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double x=center.getX()+.5-ear.x, y=center.getY()+height-ear.y, z=center.getZ()+.5-ear.z;
        if (x*x+y*y+z*z>=48*48) return;
        level.playLocalSound(ear.x+x/3,ear.y+y/3,ear.z+z/3,sound,SoundSource.BLOCKS,volume,pitch,false);
    }

    private static void effects(ClientLevel level,BlockPos pos,Direction front,int prior,int t,int tick,ZenithTier tier) {
        boolean fast=tier.ticks()<=120;
        // The two bays are on opposite sides in local coordinates. Track the sound
        // with the machinery instead of broadcasting the entire flight from ground level.
        if (!fast) {
            if (prior<0) sound(level,pos,7,SoundEvents.BEACON_POWER_SELECT,.30f,1.5f);
            if (prior<60 && t>=60)
                sound(level,pos.relative(front.getClockWise(),13),7,SoundEvents.PISTON_EXTEND,.47f,.68f);
            if (prior<66 && t>=66)
                sound(level,pos.relative(front.getCounterClockWise(),13),7,SoundEvents.PISTON_EXTEND,.47f,.79f);
            if (prior<134 && t>=134) sound(level,pos,5,SoundEvents.IRON_TRAPDOOR_CLOSE,.51f,.54f);
            if (prior<201 && t>=201)
                sound(level,pos,13,SoundEvents.RESPAWN_ANCHOR_CHARGE,.49f,.65f+.045f*tier.ordinal());
            if (prior<270 && t>=270) sound(level,pos,4,SoundEvents.FIRE_EXTINGUISH,.26f,.64f);
            // First ticks at which the cabin centre (height + 7) crosses the three collars.
            if (prior<350 && t>=350) sound(level,pos,16,SoundEvents.BEACON_POWER_SELECT,.45f,.86f);
            if (prior<395 && t>=395) sound(level,pos,37,SoundEvents.BEACON_POWER_SELECT,.42f,1.08f);
            if (prior<414 && t>=414) sound(level,pos,55,SoundEvents.BEACON_POWER_SELECT,.40f,1.29f);
            if (prior<595 && t>=595) sound(level,pos,4,SoundEvents.PISTON_CONTRACT,.42f,.66f);
        }
        // OpV and MAX can launch back to back every 6 / 3 seconds. Keep only the lock,
        // lift and departure cues on these tiers, without stacking long sound tails.
        if (prior<190 && t>=190)
            sound(level,pos,9,SoundEvents.IRON_DOOR_CLOSE,fast ? .24f : .60f,fast ? .94f : .60f);
        if (prior<280 && t>=280)
            sound(level,pos,6,SoundEvents.BEACON_ACTIVATE,fast ? .31f : .66f,fast ? 1.24f : .67f);
        if (prior<460 && t>=460)
            sound(level,pos,19,SoundEvents.AMETHYST_BLOCK_CHIME,fast ? .18f : .46f,fast ? 1.3f : .89f);
        // Four fixed relief ports, timed with the visible steam and the final brake pulse.
        if ((t>=270 && t<313 && tick%3==0) || (prior<589 && t>=589)) {
            for (int x : ProjectWorksRenderer.Scene.SIDES) for (int z : ProjectWorksRenderer.Scene.SIDES) {
                level.addParticle(ParticleTypes.CLOUD,pos.getX()+.5+x*3.4,pos.getY()+3.48,pos.getZ()+.5+z*4.87,
                        x*.065,.075,z*.14);
            }
        }
    }
}
