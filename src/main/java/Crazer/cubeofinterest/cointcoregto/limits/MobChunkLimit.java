package Crazer.cubeofinterest.cointcoregto.limits;

import org.apache.logging.log4j.LogManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.raid.Raider;
import net.minecraftforge.common.Tags;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Set;

final class MobChunkLimit {
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:MobChunkLimit");
    // Exact vanilla allowlist from the two GTO KubeJS installations.
    private static final Set<String> TYPES = Set.of(
            "allay", "axolotl", "bat", "bee", "blaze", "camel",
            "cat", "cave_spider", "chicken", "cod", "cow", "creeper",
            "dolphin", "donkey", "drowned", "elder_guardian", "enderman", "endermite",
            "evoker", "fox", "frog", "ghast", "glow_squid", "goat",
            "guardian", "hoglin", "horse", "husk", "iron_golem", "llama",
            "magma_cube", "mooshroom", "mule", "ocelot", "panda", "parrot",
            "phantom", "pig", "piglin", "piglin_brute", "pillager", "polar_bear",
            "pufferfish", "rabbit", "ravager", "salmon", "sheep", "shulker",
            "silverfish", "skeleton", "skeleton_horse", "slime", "sniffer", "snow_golem",
            "spider", "squid", "stray", "strider", "tadpole", "tropical_fish",
            "turtle", "vex", "vindicator", "warden", "witch", "wither_skeleton",
            "wolf", "zoglin", "zombie", "zombie_horse", "zombie_villager", "zombified_piglin");

    private MobChunkLimit() {}

    static boolean listed(String namespace, String path) {
        return "minecraft".equals(namespace) && TYPES.contains(path);
    }

    private static boolean protectedMob(Mob mob) {
        return mob.hasCustomName() || mob.getTags().contains("coint_mob_keep")
                || mob.isPersistenceRequired() || mob.isLeashed() || mob.isPassenger() || mob.isVehicle()
                || mob instanceof Saddleable mount && mount.isSaddled()
                || mob instanceof Bucketable caught && caught.fromBucket()
                || mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null
                || mob instanceof TamableAnimal pet && pet.isTame()
                || mob instanceof AbstractHorse horse && horse.isTamed()
                || mob instanceof Raider raider && raider.hasActiveRaid()
                || mob.getType().is(Tags.EntityTypes.BOSSES)
                || mob.getType() == EntityType.WARDEN || mob.getType() == EntityType.ELDER_GUARDIAN;
    }

    private record Group(long chunk, EntityType<?> type) {}

    static final class Counts {
        int counted, protectedCount, over, excess, removed, max;

        void scan(ServerLevel level, int limit, boolean apply) {
            if (level.dimension().location().getNamespace().equals("runeveilduels")) return;
            var groups = new HashMap<Group, Integer>();
            var extras = new ArrayList<Mob>();
            // Iterate the live collection only while reading it. Never load a chunk to do a census.
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof Mob mob) || !mob.isAlive()) continue;
                var id = EntityType.getKey(mob.getType());
                if (!listed(id.getNamespace(), id.getPath())) continue;
                if (protectedMob(mob)) {
                    protectedCount++;
                    continue;
                }
                counted++;
                var key = new Group(mob.chunkPosition().toLong(), mob.getType());
                int n = groups.merge(key, 1, Integer::sum);
                max = Math.max(n, max);
                if (n == limit + 1) over++;
                if (n > limit) {
                    excess++;
                    if (apply) extras.add(mob);
                }
            }
            for (Mob mob : extras) {
                if (mob.level() != level || !mob.isAlive() || protectedMob(mob)) continue;
                mob.discard();
                if (mob.isRemoved()) removed++;
            }
        }

        Component message(int limit) {
            return Component.literal("Лимит " + limit + " на вид в чанке · учтено " + counted
                    + " · защищено " + protectedCount + " · групп сверх лимита " + over
                    + " · максимум " + max + " · лишних до очистки " + excess + " · удалено " + removed);
        }
    }

    static void clean(ServerLevel level, int limit) {
        Counts result = new Counts();
        try {
            result.scan(level, limit, true);
            if (result.removed > 0) LOG.info("[GTO] Removed {} excess mobs in {} ({} groups)",
                    result.removed, level.dimension().location(), result.over);
        } catch (RuntimeException error) {
            LOG.error("[GTO] Mob limit scan failed in {}", level.dimension().location(), error);
        }
    }
}
