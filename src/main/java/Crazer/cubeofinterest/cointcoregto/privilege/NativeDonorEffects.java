package Crazer.cubeofinterest.cointcoregto.privilege;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

/** Uses provider APIs; does not edit Vanishmod's NBT, caches, player lists or packets. */
final class NativeDonorEffects {
    private NativeDonorEffects() {}

    static boolean active(ServerPlayer player, DonorRevocation.Feature feature) throws Exception {
        if (feature == DonorRevocation.Feature.VANISH) return Vanish.get().active(player);
        requireEssentials();
        return Essentials.active(player, feature);
    }

    static void disable(ServerPlayer player, DonorRevocation.Feature feature) throws Exception {
        if (feature == DonorRevocation.Feature.VANISH) {
            Vanish.get().disable(player);
            return;
        }
        requireEssentials();
        Essentials.disable(player, feature);
    }

    private static void requireEssentials() {
        if (!ModList.get().isLoaded("ftbessentials")) throw new IllegalStateException("FTB Essentials unavailable");
    }

    private static final class Essentials {
        static boolean active(ServerPlayer player, DonorRevocation.Feature feature) {
            var data = dev.ftb.mods.ftbessentials.util.FTBEPlayerData.getOrCreate(player)
                    .orElseThrow(() -> new IllegalStateException("FTB Essentials player data unavailable"));
            return feature == DonorRevocation.Feature.FLY ? data.canFly() : data.isGod();
        }

        static void disable(ServerPlayer player, DonorRevocation.Feature feature) {
            if (!active(player, feature)) return; // Native commands toggle, so never call on an inactive effect.
            if (feature == DonorRevocation.Feature.FLY) dev.ftb.mods.ftbessentials.command.CheatCommands.fly(player);
            else dev.ftb.mods.ftbessentials.command.CheatCommands.god(player);
        }
    }

    private record Vanish(Method isVanished, Method toggle, Method isTracing, Method setTracing) {
        private static Vanish cached;

        static Vanish get() throws ReflectiveOperationException {
            if (!ModList.get().isLoaded("vmod")) throw new IllegalStateException("Vanishmod unavailable");
            if (cached == null) {
                ClassLoader loader = NativeDonorEffects.class.getClassLoader();
                Class<?> util = Class.forName("redstonedubstep.mods.vanishmod.VanishUtil", false, loader);
                Class<?> handler = Class.forName("redstonedubstep.mods.vanishmod.VanishingHandler", false, loader);
                Class<?> trace = Class.forName("redstonedubstep.mods.vanishmod.misc.TraceHandler", false, loader);
                cached = new Vanish(util.getMethod("isVanished", Player.class), handler.getMethod("toggleVanish", ServerPlayer.class),
                        trace.getMethod("isTracing", Player.class), trace.getMethod("setTracing", ServerPlayer.class, boolean.class));
            }
            return cached;
        }

        boolean active(ServerPlayer player) throws ReflectiveOperationException {
            return (boolean) isVanished.invoke(null, player);
        }

        void disable(ServerPlayer player) throws ReflectiveOperationException {
            if (!active(player)) return;
            if ((boolean) isTracing.invoke(null, player)) setTracing.invoke(null, player, false);
            toggle.invoke(null, player);
        }
    }
}
