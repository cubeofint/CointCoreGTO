package Crazer.cubeofinterest.cointcoregto;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HubChatRelayTest {
    @Test void immediateCountdownDoesNotRepeatOnTheFirstTick() {
        var sent = new RestartWarnings();
        var minutes = List.of(5, 1);
        for (int initial : new int[]{300, 60, 59, 30, 10, 5}) {
            sent.clear();
            assertTrue(sent.due(initial, 10, minutes, true));
            assertFalse(sent.due(initial, 10, minutes, false));
        }
        sent.clear();
        assertTrue(sent.due(299, 10, minutes, false));
        assertFalse(sent.due(298, 10, minutes, false));
        assertFalse(sent.due(10, 0, minutes, false));
        assertFalse(sent.due(0, 10, minutes, false));
    }

    @Test void immediateShutdownFlushesDiscordNoticesOnceInOrder() {
        var delivered = new CopyOnWriteArrayList<String>();
        var failures = new CopyOnWriteArrayList<Exception>();
        var chat = new HubChatRelay("hub", "normal", Set.of("normal", "hub", "expert"),
                () -> recordingDatabase(delivered), m -> fail(), d -> fail(), failures::add);
        var notices = new ArrayList<String>();
        notices.add(HubDiscordFeed.serverStatus(true));
        var sent = new RestartWarnings();
        for (int seconds = 301; seconds > 0; seconds--) {
            if (!sent.due(seconds, 10, List.of(5, 1), false)) continue;
            String time = seconds < 60 ? seconds + " сек." : seconds / 60 + " мин.";
            notices.add(HubDiscordFeed.restartWarning(time));
        }
        assertEquals(13, notices.size());
        assertEquals("⚠ Рестарт сервера через **5 мин.**!", notices.get(1));
        assertEquals("⚠ Рестарт сервера через **1 мин.**!", notices.get(2));
        assertEquals("⚠ Рестарт сервера через **1 сек.**!", notices.get(12));
        notices.add(HubDiscordFeed.RESTARTING);
        notices.add(HubDiscordFeed.serverStatus(false));
        for (String line : notices) assertTrue(chat.publish(HubDiscordFeed.announcement("[Normal] ", line)));
        chat.start();
        chat.close();
        assertTrue(failures.isEmpty(), failures::toString);
        assertEquals(notices.stream().map(s -> "normal ANNOUNCE [Normal] " + s).toList(), delivered);
        assertFalse(chat.publish(HubDiscordFeed.announcement("[Normal] ", "late")));
    }

    // Run the real relay worker without a live Minecraft server, MySQL or Discord.
    private static Connection recordingDatabase(List<String> sent) {
        return stub(Connection.class, (method, args) -> switch (method) {
            case "createStatement" -> stub(Statement.class, (name, values) -> 0);
            case "prepareStatement" -> {
                String sql = (String) args[0];
                String[] params = new String[8];
                yield stub(PreparedStatement.class, (op, values) -> switch (op) {
                    case "setString" -> params[(int) values[0]] = (String) values[1];
                    case "executeQuery" -> stub(ResultSet.class, (key, ignored) -> switch (key) {
                        case "getLong" -> 0L;
                        case "next" -> sql.contains("MAX(seq)");
                        default -> null;
                    });
                    case "executeUpdate" -> {
                        if (sql.contains("INSERT INTO coint_gto_hub_chat"))
                            sent.add(params[2] + " " + params[4] + " " + params[6]);
                        yield 1;
                    }
                    default -> null;
                });
            }
            default -> null;
        });
    }

    private static <T> T stub(Class<T> type, java.util.function.BiFunction<String, Object[], Object> invoke) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> invoke.apply(method.getName(), args)));
    }
}
