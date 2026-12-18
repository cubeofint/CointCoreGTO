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
import net.minecraft.resources.ResourceLocation;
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
    private static final SoundEvent WINCH = cue("winch"), LOCK = cue("lock"), CLIMB = cue("climb"),
            RELEASE = cue("release"), BRAKE = cue("brake");
    private static final int LOW = ZenithFlight.crossingTick(16), MIDDLE = ZenithFlight.crossingTick(37),
            HIGH = ZenithFlight.crossingTick(55);

    private static SoundEvent cue(String name) {
        return SoundEvent.createVariableRangeEvent(new ResourceLocation("cointcoregto", "zenith_" + name));
    }
    private final ZenithActivation activation = new ZenithActivation();
    private final ZenithAnimation.FlightClock clock = new ZenithAnimation.FlightClock();
    private long deadline;
    private ZenithTier tier;
    private StructureForm base;
    private BlockPos center;
    private Direction facing;
    private boolean stationHardware;
    private float radiusScale = 1, heightScale = 1;
    private double centerX, centerZ;
    private int age = -1, loads = 1, nextScan;

    private ZenithVisuals() {}

    private void updateFrame(ZenithMachine machine) {
        var current = machine.design(0);
        if (center != null && facing == machine.getFrontFacing() && base == current) return;
        base = current;
        stationHardware = ZenithAnimation.hasMounts(base);
        facing = machine.getFrontFacing();
        center = machine.liftCenter();
        // Even footprints are centred between blocks. liftCenter selects the higher local index.
        var right = facing.getCounterClockWise();
        boolean automatic = base != null && base.cabin()==null;
        double x = automatic && base.width()%2 == 0 ? -.5 : 0;
        double z = automatic && base.depth()%2 == 0 ? -.5 : 0;
        centerX = .5 + x*right.getStepX() + z*facing.getStepX();
        centerZ = .5 + x*right.getStepZ() + z*facing.getStepZ();
        // Keep the moving assembly and round guide rails concentric on a rectangular pad.
        radiusScale = base == null ? 1f : Math.min(base.width(),base.depth()) / (2f*ZenithLayout.EDGE+1);
        heightScale = base == null ? 1f : (base.height()-base.liftOrigin().getY()) / (float)ZenithMachine.layout().height();
    }

    static boolean isEmpty() { return LOADED.isEmpty(); }
    static void track(ZenithMachine machine) { LOADED.put(machine, new ZenithVisuals()); }
    static void untrack(ZenithMachine machine) { LOADED.remove(machine); }

    static void render(RenderLevelStageEvent event, float time, VertexConsumer solid, VertexConsumer glow, VertexConsumer panels) {
        var eye=event.getCamera().getPosition();
        var level=Minecraft.getInstance().level;
        var pose=event.getPoseStack();
        for (var entry:LOADED.entrySet()) {
            var machine=entry.getKey();
            if (machine.getLevel()!=level || machine.holder.isRemoved() || !machine.isFormed()) continue;
            var fx=entry.getValue();
            if (fx.tier==null) continue;
            var center=fx.center;
            double distance=center.distToCenterSqr(eye);
            float radius=50*fx.radiusScale;
            if (distance>256*256 || !event.getFrustum().isVisible(
                    new AABB(center).inflate(radius,0,radius).expandTowards(0,268*fx.heightScale,0))) continue;
            // Interpolate in real game ticks, then project onto the original 30s choreography.
            float seconds=fx.age<0 ? -1 : 30f*fx.clock.at(event.getPartialTick())/fx.tier.ticks();
            pose.pushPose();
            try {
                pose.translate(center.getX()+fx.centerX-eye.x,center.getY()-eye.y,center.getZ()+fx.centerZ-eye.z);
                pose.mulPose(Axis.YP.rotationDegrees(-fx.facing.toYRot()));
                if (fx.radiusScale!=1 || fx.heightScale!=1) pose.scale(fx.radiusScale,fx.heightScale,fx.radiusScale);
                // Looking down on the moving carriage from a catwalk is also a close-up.
                double dx = center.getX()+fx.centerX-eye.x, dz = center.getZ()+fx.centerZ-eye.z;
                double dy = Math.max(0, Math.abs(center.getY()+35*fx.heightScale-eye.y)-35*fx.heightScale);
                boolean detail = dx*dx+dy*dy+dz*dz < 56*56;
                var scene=new ProjectWorksRenderer.Scene(pose,solid,glow,fx.age>=0,time,detail);
                ZenithAnimation.render(scene,seconds,fx.tier,fx.loads,ZenithLightLayer.vertices(),panels,fx.stationHardware);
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
            fx.updateFrame(machine);
            int remaining=ProjectReceiver.flightTicks(machine);
            fx.activation.tick();
            if (--fx.nextScan<=0) {
                var parts=machine.inspectModules();
                fx.activation.observe(parts.tierIndex(),parts.observed());
                if (remaining<=0) fx.tier=ZenithTier.at(parts.tierIndex());
                fx.nextScan=20;
            }
            if (fx.activation.age()==0 || fx.activation.age()==28 || fx.activation.age()==54) {
                var center=fx.center;
                if (fx.activation.age()==0)
                    fx.sound(client.level,center,7,SoundEvents.BEACON_POWER_SELECT,.42f,1.02f);
                else if (fx.activation.age()==28)
                    fx.sound(client.level,center,12,SoundEvents.RESPAWN_ANCHOR_CHARGE,.42f,.80f);
                else fx.sound(client.level,center,16,SoundEvents.AMETHYST_BLOCK_CHIME,.72f,1.25f);
            }
            if (remaining<=0) {
                // Reset airborne colour on arrival without changing the last mechanical observation.
                if (fx.age>=0) fx.tier=ProjectReceiver.flightTier(machine);
                fx.age=-1;
                continue;
            }
            int prior=fx.age;
            // A time correction can increase remaining without starting another flight.
            long deadline=client.level.getGameTime()+remaining;
            if (prior<0 || deadline!=fx.deadline) {
                fx.deadline=deadline;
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
            fx.clock.tick(age,duration,prior<0);
            fx.age=age;
            if (prior==age) continue;
            var pos=fx.center;
            if (!pos.closerToCenterThan(client.gameRenderer.getMainCamera().getPosition(),112)) continue;
            // Do not play old sounds when a viewer enters in the middle of a launch.
            int previous=Math.max(prior,age-(duration<=120?2:5));
            fx.effects(client.level,pos,machine.getFrontFacing(),Math.floorDiv(previous*600,duration),
                    age*600/duration,age,fx.tier);
        }
    }

    // Scale distance, not volume. Minecraft otherwise requires volume > 1 just to reach
    // the controller 24 blocks away, making even the smallest relay full blast on the pad.
    private void sound(ClientLevel level,BlockPos center,int height,SoundEvent sound,float volume,float pitch) {
        var ear=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double x=center.getX()+centerX-ear.x, y=center.getY()+height*heightScale-ear.y, z=center.getZ()+centerZ-ear.z;
        if (x*x+y*y+z*z>=48*48) return;
        level.playLocalSound(ear.x+x/3,ear.y+y/3,ear.z+z/3,sound,SoundSource.BLOCKS,volume,pitch,false);
    }

    private void effects(ClientLevel level,BlockPos pos,Direction front,int prior,int t,int tick,ZenithTier tier) {
        boolean fast=tier.ticks()<=120;
        // The MAX cycle lasts three seconds. Use short cues instead of overlapping
        // full-length motors, including during uninterrupted automatic deliveries.
        if (!fast) {
            float pitch = Math.min(1.65f, 600f / tier.ticks());
            if (prior < 10 && t >= 10) sound(level,pos,22,WINCH,.54f,pitch);
            if (prior < 34 && t >= 34)
                sound(level,pos.relative(front.getClockWise(),Math.round(13*radiusScale)),7,SoundEvents.PISTON_EXTEND,.42f,.68f);
            if (prior < 40 && t >= 40)
                sound(level,pos.relative(front.getCounterClockWise(),Math.round(13*radiusScale)),7,SoundEvents.PISTON_EXTEND,.42f,.83f);
            if (prior < 116 && t >= 116) sound(level,pos,5,SoundEvents.IRON_TRAPDOOR_CLOSE,.42f,.55f);
            if (prior < 185 && t >= 185) sound(level,pos,6,SoundEvents.FIRE_EXTINGUISH,.26f,.64f);
            if (prior < 197 && t >= 197) sound(level,pos,11,CLIMB,.62f,pitch);
            if (prior < LOW && t >= LOW) sound(level,pos,16,SoundEvents.BEACON_POWER_SELECT,.34f,.78f);
            if (prior < MIDDLE && t >= MIDDLE) sound(level,pos,37,SoundEvents.BEACON_POWER_SELECT,.34f,1.02f);
            if (prior < HIGH && t >= HIGH) sound(level,pos,55,SoundEvents.BEACON_POWER_SELECT,.34f,1.27f);
            if (prior < 350 && t >= 350) sound(level,pos,63,LOCK,.56f,1.23f);
            if (prior < 539 && t >= 539) sound(level,pos,9,BRAKE,.54f,pitch);
            if (prior < 573 && t >= 573) sound(level,pos,4,LOCK,.37f,.78f);
        }
        if (prior < 149 && t >= 149) sound(level,pos,8,LOCK,fast ? .32f : .89f,fast ? 1.24f : .92f);
        if (fast && prior < 200 && t >= 200) sound(level,pos,7,SoundEvents.BEACON_ACTIVATE,.29f,1.42f);
        if (prior < 364 && t >= 364) {
            // The structure transmits the separation thump down its columns to the pad.
            sound(level,pos,63,RELEASE,fast ? .23f : .66f,fast ? 1.7f : 1);
            sound(level,pos,8,LOCK,fast ? .15f : .44f,.61f);
        }
        if ((t >= 189 && t < 223 && tick % 3 == 0) || (prior < 571 && t >= 571)) {
            for (int x : ProjectWorksRenderer.Scene.SIDES) for (int z : ProjectWorksRenderer.Scene.SIDES) {
                level.addParticle(ParticleTypes.CLOUD,pos.getX()+centerX+x*3.4*radiusScale,pos.getY()+3.48*heightScale,pos.getZ()+centerZ+z*4.87*radiusScale,
                        x*.065,.075,z*.14);
            }
        }
    }
}
