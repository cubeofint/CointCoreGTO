package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiver;
import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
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
    private ZenithTier tier;
    private int age = -1, loads = 1, idleRefresh;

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
                ZenithAnimation.render(new ProjectWorksRenderer.Scene(pose,solid,glow,fx.age>=0,time,distance<70*70),
                        seconds,fx.tier,fx.loads);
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
                fx.idleRefresh=0;
                continue;
            }
            int remaining=ProjectReceiver.flightTicks(machine);
            if (remaining<=0) {
                // Idle machines need only the trim colour. Never query their cargo manifest.
                if (fx.age>=0 || --fx.idleRefresh<=0) {
                    fx.tier=ProjectReceiver.flightTier(machine);
                    fx.idleRefresh=20;
                }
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
            effects(client.level,pos,Math.floorDiv(previous*600,duration),age*600/duration,age,fx.tier);
        }
    }

    private static void sound(ClientLevel level,BlockPos center,SoundEvent sound,float pitch) {
        level.playLocalSound(center.getX()+.5,center.getY()+5,center.getZ()+.5,sound,
                SoundSource.BLOCKS,2.7f,pitch,false);
    }

    private static void effects(ClientLevel level,BlockPos pos,int prior,int t,int tick,ZenithTier tier) {
        boolean fast=tier.ticks()<=120;
        if (prior<0 && !fast) sound(level,pos,SoundEvents.BEACON_ACTIVATE,.67f);
        if (prior<60 && t>=60) sound(level,pos,SoundEvents.PISTON_EXTEND,.60f);
        if (prior<134 && t>=134) sound(level,pos,SoundEvents.IRON_TRAPDOOR_CLOSE,.55f);
        if (prior<200 && t>=200) sound(level,pos,SoundEvents.RESPAWN_ANCHOR_CHARGE,.75f+.06f*tier.ordinal());
        if (prior<280 && t>=280) sound(level,pos,SoundEvents.FIREWORK_ROCKET_LAUNCH,.52f);
        if (!fast && prior<360 && t>=360) sound(level,pos,SoundEvents.BEACON_POWER_SELECT,1.15f);
        if (prior<460 && t>=460) sound(level,pos,tier.ordinal()==8
                ? SoundEvents.ENDERMAN_TELEPORT : SoundEvents.AMETHYST_BLOCK_CHIME,.8f);
        if (prior<585 && t>=585) sound(level,pos,SoundEvents.PISTON_CONTRACT,fast?1.12f:.65f);
        if (t>=276 && t<330 && (tick&1)==0) {
            for (int i=0;i<8;i++) {
                double a=(i+.1*t)*Math.PI/4, x=Math.cos(a), z=Math.sin(a);
                level.addParticle(ParticleTypes.CLOUD,pos.getX()+.5+x*4.5,pos.getY()+3.25,pos.getZ()+.5+z*4.5,
                        x*.18,.06,z*.18);
            }
        }
    }
}
