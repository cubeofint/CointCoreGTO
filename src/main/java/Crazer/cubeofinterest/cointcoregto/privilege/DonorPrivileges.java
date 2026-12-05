package Crazer.cubeofinterest.cointcoregto.privilege;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.mojang.brigadier.tree.CommandNode;
import net.luckperms.api.LuckPermsProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DonorPrivileges {
    private static final String KEY = "cointcoregto_donor_privileges";
    private static final Logger LOG = LogManager.getLogger("CointCoreGTO:DonorPrivileges");
    private static final Map<FailureKey, String> WARNINGS = new HashMap<>();
    private static final Map<UUID, Long> SAFE_LANDING = new HashMap<>();
    private static long ticks;

    private DonorPrivileges() {}

    /** Called by the LP/FTB bridge only after a successful authoritative LP snapshot and rank sync. */
    public static void observe(ServerPlayer player, String donorTier) {
        int current = DonorRevocation.mask(donorTier);
        DonorRevocation.State previous = read(player);
        // Never-donor players, including admin-given flight, remain outside this mechanism.
        if (previous == null && current == 0) return;
        write(player, previous == null ? new DonorRevocation.State(current, 0) : previous.observe(current));
        process(player);
    }

    private static DonorRevocation.State read(ServerPlayer player) {
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(KEY, Tag.TAG_COMPOUND)) return null;
        CompoundTag data = persistent.getCompound(KEY);
        if (!data.contains("entitled", Tag.TAG_INT) || !data.contains("pending", Tag.TAG_INT))
            throw new IllegalStateException("Invalid persisted donor privilege state");
        return new DonorRevocation.State(data.getInt("entitled"), data.getInt("pending"));
    }

    private static void write(ServerPlayer player, DonorRevocation.State state) {
        CompoundTag persistent = player.getPersistentData();
        if (state.empty()) persistent.remove(KEY);
        else {
            CompoundTag next = new CompoundTag();
            next.putInt("entitled", state.entitled());
            next.putInt("pending", state.pending());
            if (!next.equals(persistent.get(KEY))) persistent.put(KEY, next);
        }
    }

    private static void process(ServerPlayer player) {
        DonorRevocation.State state = read(player);
        if (state == null || state.pending() == 0) return;
        DonorRevocation.State next = DonorRevocation.drain(state, new DonorRevocation.Effects() {
            @Override
            public boolean active(DonorRevocation.Feature feature) throws Exception {
                return NativeDonorEffects.active(player, feature);
            }

            @Override
            public boolean permitted(DonorRevocation.Feature feature) {
                if (feature.preserveInCreative && (player.isCreative() || player.isSpectator())) return true;
                // A missing LP provider is uncertainty, not a reason to clear existing state.
                LuckPermsProvider.get().getPlayerAdapter(ServerPlayer.class).getUser(player);
                CommandSourceStack source = player.createCommandSourceStack();
                for (String command : feature.commands) {
                    CommandNode<CommandSourceStack> node = player.server.getCommands().getDispatcher().getRoot().getChild(command);
                    if (node != null && node.canUse(source)) return true;
                }
                return false;
            }

            @Override
            public void disable(DonorRevocation.Feature feature) throws Exception {
                boolean flying = feature == DonorRevocation.Feature.FLY && player.getAbilities().flying;
                NativeDonorEffects.disable(player, feature);
                if (flying && !NativeDonorEffects.active(player, feature)) {
                    SAFE_LANDING.put(player.getUUID(), ticks + 20 * 30);
                    player.fallDistance = 0;
                }
            }

            @Override
            public void failed(DonorRevocation.Feature feature, Throwable failure) {
                warn(player, feature, failure);
            }
        });
        write(player, next);
        for (DonorRevocation.Feature feature : DonorRevocation.Feature.values())
            if ((next.pending() & feature.bit) == 0) WARNINGS.remove(new FailureKey(player.getUUID(), feature));
    }

    private static void warn(ServerPlayer player, DonorRevocation.Feature feature, Throwable failure) {
        FailureKey key = new FailureKey(player.getUUID(), feature);
        String message = failure.getClass().getName() + ": " + failure.getMessage();
        if (!message.equals(WARNINGS.put(key, message)))
            LOG.warn("Cannot revoke donor {} for {} yet; retaining state for retry: {}", feature, player.getUUID(), message);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ticks++;
        if (ticks % 20 != 0) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            try { process(player); }
            catch (RuntimeException | LinkageError failure) { warn(player, null, failure); }
            Long until = SAFE_LANDING.get(player.getUUID());
            if (until != null && (until < ticks || player.onGround() || player.isCreative() || player.isSpectator()))
                SAFE_LANDING.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void landed(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Long until = SAFE_LANDING.remove(player.getUUID());
        if (until != null && ticks <= until) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void cloned(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        CompoundTag previous = event.getOriginal().getPersistentData();
        if (previous.contains(KEY, Tag.TAG_COMPOUND)) player.getPersistentData().put(KEY, previous.getCompound(KEY).copy());
        SAFE_LANDING.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        WARNINGS.keySet().removeIf(key -> key.player.equals(uuid));
        SAFE_LANDING.remove(uuid);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        WARNINGS.clear();
        SAFE_LANDING.clear();
        ticks = 0;
    }

    private record FailureKey(UUID player, DonorRevocation.Feature feature) {}
}
