package Crazer.cubeofinterest.cointcoregto.poll.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.poll.PollDefinition;
import Crazer.cubeofinterest.cointcoregto.poll.PollNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PollClient {
    private static final long MAX_AGE_MS = 20_000;
    private static Offer active;

    private PollClient() {}

    public static void receive(Connection connection, PollDefinition definition, long timeLeftMillis) {
        if (!onConnection(connection) || timeLeftMillis <= 0) return;
        if (!matches(connection, definition.id())) active = new Offer(connection, definition);
        active.timeLeft = timeLeftMillis;
        active.receivedAt = System.nanoTime();
    }

    public static void reply(Connection connection, String id, PollNetwork.Outcome outcome) {
        if (!matches(connection, id)) return;
        if (outcome == PollNetwork.Outcome.RETRY) {
            active.voting = false;
            active.retry = true;
        } else {
            active = null;
            Minecraft mc = Minecraft.getInstance();
            if (outcome == PollNetwork.Outcome.SAVED && onConnection(connection) && mc.player != null) {
                mc.player.displayClientMessage(Component.translatable("cointcoregto.poll.saved"), false);
            }
        }
    }

    private static boolean matches(Connection connection, String id) {
        return active != null && active.connection == connection && active.definition.id().equals(id);
    }

    static boolean onConnection(Connection connection) {
        Minecraft mc = Minecraft.getInstance();
        return mc.getConnection() != null && mc.getConnection().getConnection() == connection && connection.isConnected();
    }

    static boolean isActive(Offer offer) {
        return active == offer && onConnection(offer.connection);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (active != null && (!onConnection(active.connection)
                || active.ageMillis() >= MAX_AGE_MS || active.remainingMillis() <= 0)) active = null;
        if (mc.screen instanceof PollScreen screen && screen.offer != active) mc.setScreen(null);
        if (active != null && mc.screen == null && mc.player != null && mc.player.isAlive()) {
            mc.setScreen(new PollScreen(active));
        }
    }

    static final class Offer {
        final Connection connection;
        final PollDefinition definition;
        long timeLeft, receivedAt, sentAt;
        boolean voting, retry;

        Offer(Connection connection, PollDefinition definition) {
            this.connection = connection;
            this.definition = definition;
        }

        long ageMillis() {
            return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - receivedAt);
        }

        long remainingMillis() {
            return Math.max(0, timeLeft - ageMillis());
        }
    }
}
