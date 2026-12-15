package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiver;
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

import static Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.FLIGHT_TICKS;

/** All effects are local. Only the flight deadline is distributed with the receiver's chunk. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class ZenithVisuals {
    private static final WeakHashMap<ZenithMachine, ZenithVisuals> LOADED = new WeakHashMap<>();
    private int age = -1;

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
            int age=entry.getValue().age;
            float seconds=age<0 ? -1 : (age+event.getPartialTick())/20f;
            pose.pushPose();
            try {
                pose.translate(center.getX()+.5-eye.x,center.getY()-eye.y,center.getZ()+.5-eye.z);
                pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
                ZenithAnimation.render(new ProjectWorksRenderer.Scene(pose,solid,glow,age>=0,time,distance<70*70),seconds);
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
            int remaining=machine.isFormed()?ProjectReceiver.flightTicks(machine):0;
            int age=remaining==0?-1:FLIGHT_TICKS-remaining;
            int prior=fx.age;
            fx.age=age;
            if (age<0 || prior==age) continue;
            var pos=machine.getPos().relative(machine.getFrontFacing().getOpposite(),24);
            if (!pos.closerToCenterThan(client.player.position(),96)) continue;
            // Do not play old sounds when a viewer enters in the middle of a launch.
            effects(client.level,pos,Math.max(prior,age-5),age);
        }
    }

    private static void sound(ClientLevel level,BlockPos center,SoundEvent sound,float pitch) {
        level.playLocalSound(center.getX()+.5,center.getY()+5,center.getZ()+.5,sound,
                SoundSource.BLOCKS,2.7f,pitch,false);
    }

    private static void effects(ClientLevel level,BlockPos pos,int prior,int t) {
        if (prior<0 && t<5) sound(level,pos,SoundEvents.BEACON_ACTIVATE,.67f);
        if (prior<60 && t>=60) sound(level,pos,SoundEvents.PISTON_EXTEND,.60f);
        if (prior<134 && t>=134) sound(level,pos,SoundEvents.IRON_TRAPDOOR_CLOSE,.55f);
        if (prior<200 && t>=200) sound(level,pos,SoundEvents.RESPAWN_ANCHOR_CHARGE,.75f);
        if (prior<280 && t>=280) sound(level,pos,SoundEvents.FIREWORK_ROCKET_LAUNCH,.52f);
        if (prior<360 && t>=360) sound(level,pos,SoundEvents.BEACON_POWER_SELECT,1.15f);
        if (prior<460 && t>=460) sound(level,pos,SoundEvents.AMETHYST_BLOCK_CHIME,.8f);
        if (prior<585 && t>=585) sound(level,pos,SoundEvents.PISTON_CONTRACT,.65f);
        if (t>=276 && t<330 && (t&1)==0) {
            for (int i=0;i<8;i++) {
                double a=(i+.1*t)*Math.PI/4, x=Math.cos(a), z=Math.sin(a);
                level.addParticle(ParticleTypes.CLOUD,pos.getX()+.5+x*4.5,pos.getY()+3.25,pos.getZ()+.5+z*4.5,
                        x*.18,.06,z*.18);
            }
        }
    }
}
