package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiver;
import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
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

import java.util.ArrayList;
import java.util.WeakHashMap;

/** All effects are local. The receiver supplies the deadline, tier and cargo count for a flight. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class ZenithVisuals {
    private static final WeakHashMap<ZenithMachine, ZenithVisuals> LOADED = new WeakHashMap<>();
    private final ZenithAudio.Cursor audio = new ZenithAudio.Cursor();
    private final ArrayList<SoundInstance> playing = new ArrayList<>();
    private long lastService = Long.MIN_VALUE;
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
    static void untrack(ZenithMachine machine) {
        var fx=LOADED.remove(machine);
        if (fx!=null) fx.silence();
    }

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
            var fx=entry.getValue();
            if (machine.getLevel()!=client.level || machine.holder.isRemoved() || !machine.isFormed()) {
                fx.silence();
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
                if (fx.stationHardware) fx.service(client.level.getGameTime());
                continue;
            }
            int prior=fx.age;
            // A time correction can increase remaining without starting another flight.
            long deadline=client.level.getGameTime()+remaining;
            if (prior<0 || deadline!=fx.deadline) {
                fx.silence();
                fx.audio.reset();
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
            int frame=Math.round(fx.clock.at(0));
            ZenithAudio.Cue cue;
            while ((cue=fx.audio.poll(fx.tier,frame,fx.stationHardware))!=null)
                fx.play(cue.sound(),cue.x(),cue.height(),0,cue.volume(),cue.pitch(),96);
            if (prior==age) continue;
            var pos=fx.center;
            if (!pos.closerToCenterThan(client.gameRenderer.getMainCamera().getPosition(),112)) continue;
            // Avoid a burst of old particles when a viewer joins mid-flight.
            int previous=Math.max(prior,age-(duration<=120?2:5));
            fx.vapour(client.level,pos,Math.floorDiv(previous*600,duration),
                    age*600/duration,age);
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

    private void play(ResourceLocation event, int right, int height, int forward, float volume, float pitch, int range) {
        var client=Minecraft.getInstance();
        var side=facing.getCounterClockWise();
        double x=center.getX()+centerX+(side.getStepX()*right+facing.getStepX()*forward)*radiusScale;
        double y=center.getY()+height*heightScale;
        double z=center.getZ()+centerZ+(side.getStepZ()*right+facing.getStepZ()*forward)*radiusScale;
        if (client.gameRenderer.getMainCamera().getPosition().distanceToSqr(x,y,z)>=range*range) return;
        var manager=client.getSoundManager();
        var instance=new SimpleSoundInstance(event,SoundSource.BLOCKS,volume,pitch,
                SoundInstance.createUnseededRandom(),false,0,SoundInstance.Attenuation.LINEAR,x,y,z,false);
        playing.removeIf(sound -> !manager.isActive(sound));
        manager.play(instance);
        playing.add(instance);
    }

    private void silence() {
        if (playing.isEmpty()) return;
        var manager=Minecraft.getInstance().getSoundManager();
        for (var instance : playing) manager.stop(instance);
        playing.clear();
    }

    private void service(long time) {
        // ZenithTower offsets opposite cars by half a cycle. The relay clicks
        // 56 ticks into the clip, just as a car reaches the top or bottom.
        if (time==lastService || time%100!=17) return;
        lastService=time;
        for (int x : ProjectWorksRenderer.Scene.SIDES) for (int z : ProjectWorksRenderer.Scene.SIDES) {
            int phase=(int)(time%400)+(x>0 ? 200 : 0)+(x==z ? 100 : 0);
            if (phase%200==117)
                play(ZenithAudio.SERVICE, x*(x==z?12:14), phase%400==117?51:43, z*(x==z?14:12),.28f,1,24);
        }
    }

    private void vapour(ClientLevel level,BlockPos pos,int prior,int t,int tick) {
        if ((t >= 189 && t < 223 && tick % 3 == 0) || (prior < 571 && t >= 571)) {
            for (int x : ProjectWorksRenderer.Scene.SIDES) for (int z : ProjectWorksRenderer.Scene.SIDES) {
                level.addParticle(ParticleTypes.CLOUD,pos.getX()+centerX+x*3.4*radiusScale,pos.getY()+3.48*heightScale,pos.getZ()+centerZ+z*4.87*radiusScale,
                        x*.065,.075,z*.14);
            }
        }
    }
}
