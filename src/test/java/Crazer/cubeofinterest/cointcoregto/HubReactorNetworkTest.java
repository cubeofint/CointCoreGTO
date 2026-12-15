package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class HubReactorNetworkTest {
    private final UUID id = UUID.randomUUID();

    private Frame frame(int side, boolean paused, boolean online) {
        var rows = new ArrayList<Row>();
        for (var m : Material.values()) rows.add(new Row(m.goal(false) - 1, 0, m == Material.STEEL ? 2 : 120));
        return new Frame(id, 3, true, side, false, paused, online, rows, "", "Проверка");
    }

    @Test void frameWireFormatAndServerLimits() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var normal = frame(0, false, true);
            normal.encode(buffer);
            assertEquals(normal, Frame.decode(buffer));
            assertEquals(0, buffer.readableBytes());
            assertEquals(1, normal.limit(0));
            assertEquals(64, frame(1, false, true).limit(0));
            assertEquals(2, frame(1, false, true).limit(Material.STEEL.ordinal()));
            assertEquals(0, frame(-1, false, true).limit(0));
            assertEquals(0, frame(0, true, true).limit(0));
            assertEquals(0, frame(0, false, false).limit(0));
            var request = new Action(id, 18, 3, 64);
            request.encode(buffer);
            assertEquals(request, Action.decode(buffer));
        } finally { buffer.release(); }
    }

    @Test void displayMatchesUnevenServerProgress() {
        var plan = new HubReactorPlan(Site.gui(id, false, false), "normal", "expert");
        for (var m : Material.values()) plan.credit("normal", m, plan.goal(m)-1);
        assertEquals(plan.overall(), frame(0, false, true).overall());
        assertTrue(plan.overall() < 5000);
    }

    @Test void onlyOneDebitPerWindowSequence() {
        var window = new Window(id);
        window.expires = 200;
        var request = new Action(window.token, 0, 0, 3);
        assertFalse(window.consume(new Action(UUID.randomUUID(), 0, 0, 3), 5));
        assertTrue(window.consume(request, 5));
        assertFalse(window.consume(request, 45));
        assertFalse(window.consume(new Action(window.token, 2, 0, 1), 46));
        assertTrue(window.consume(new Action(window.token, 1, -1, 0), 47));
        assertFalse(window.consume(new Action(window.token, 1, -1, 0), 48));
        assertTrue(window.consume(new Action(window.token, 1, 1, 1), 70));
        assertFalse(window.consume(new Action(window.token, 2, 1, 1), 470));
    }

    @Test void rejectsInvalidQuantitiesAndIndexes() {
        assertThrows(DecoderException.class, () -> new Action(id, -1, 0, 1));
        assertThrows(DecoderException.class, () -> new Action(id, 0, 0, 0));
        assertThrows(DecoderException.class, () -> new Action(id, 0, -1, 64));
        assertThrows(DecoderException.class, () -> new Action(id, 0, 3, 65));
        assertDoesNotThrow(() -> new Action(id, 0, HubReactorMaterial.TOTAL_LIMIT - 1, 1));
        assertThrows(DecoderException.class, () -> new Action(id, 0, HubReactorMaterial.TOTAL_LIMIT, 1));
    }
}
