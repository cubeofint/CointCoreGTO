package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.ClaimRules.Flag;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID)
public final class ClaimProtection {
    private ClaimProtection() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onSpawn(MobSpawnEvent.FinalizeSpawn event) {
        if (event.getSpawnType() == MobSpawnType.SPAWNER || !(event.getLevel() instanceof ServerLevel level)) return;
        if (ClaimFlags.restricted(level, BlockPos.containing(event.getX(), event.getY(), event.getZ()), Flag.SPAWN) != null)
            event.setSpawnCancelled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(AttackEntityEvent event) {
        if (denied(event.getEntity(), event.getTarget())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDamage(LivingAttackEvent event) {
        Entity cause = event.getSource().getEntity();
        if (denied(cause == null ? event.getSource().getDirectEntity() : cause, event.getEntity()))
            event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onImpact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit && denied(event.getProjectile(), hit.getEntity()))
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
    }

    static boolean denied(Entity attacker, Entity victim) {
        if (!(victim.level() instanceof ServerLevel level) || !(victim instanceof LivingEntity)) return false;
        if (attacker instanceof Projectile projectile) attacker = projectile.getOwner();
        if (attacker == null || attacker == victim || attacker instanceof FakePlayer || victim instanceof FakePlayer) return false;
        if (attacker instanceof ServerPlayer player) {
            if (victim instanceof ServerPlayer) {
                return ClaimFlags.restricted(level, victim.blockPosition(), Flag.PVP) != null
                        || ClaimFlags.restricted(player.serverLevel(), player.blockPosition(), Flag.PVP) != null;
            }
            if (victim instanceof Mob) {
                var team = ClaimFlags.restricted(level, victim.blockPosition(), Flag.DAMAGE);
                return team != null && !team.isTeamMember(player.getUUID());
            }
        }
        return attacker instanceof Mob && victim instanceof ServerPlayer
                && ClaimFlags.restricted(level, victim.blockPosition(), Flag.DAMAGE) != null;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLava(BlockEvent.FluidPlaceBlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getNewState().is(BlockTags.FIRE)
                && ClaimFlags.preventFire(level, event.getPos())) event.setCanceled(true);
    }
}
