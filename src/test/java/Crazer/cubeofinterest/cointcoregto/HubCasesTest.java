package Crazer.cubeofinterest.cointcoregto;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class HubCasesTest {
    private static final String CASES = """
            {"cases":[{"id":"scrap","pool":[{"item":"minecraft:iron_ingot","min":1,"max":8,"weight":9}]},
             {"id":"industrial","pool":[]},{"id":"extra","pool":[]},
             {"id":"advanced","pool":[{"item":"unknown","min":5,"max":2,"weight":1}]}]}
            """;

    @Test
    void onlySupportedCasesWithValidPoolsCanBeSold() {
        var pools = HubCases.pools(CASES);
        assertEquals(Set.of("scrap"), pools.keySet());
        assertEquals(new HubCases.Drop("minecraft:iron_ingot", 1, 8, 9), pools.get("scrap").get(0));
    }

    @Test
    void rejectsUnknownDestinationsAndInvalidAmounts() {
        UUID id = UUID.randomUUID();
        for (int count : List.of(-1, 0, 65)) {
            assertThrows(IllegalArgumentException.class, () -> new HubCases.Order(id, id, "normal", "elite", count));
        }
        assertThrows(IllegalArgumentException.class, () -> new HubCases.Order(id, id, "hub", "scrap", 1));
        assertThrows(IllegalArgumentException.class, () -> new HubCases.Order(id, id, "expert", "other", 1));
    }

    @Test
    void relaysOnlyThroughTheAuthenticatedAzLinkEndpoint() throws Exception {
        UUID player = UUID.randomUUID();
        UUID saved = UUID.randomUUID();
        var report = new HubCases.Report(HubCases.pools(CASES), List.of(player), List.of(saved));
        var answer = new HubCases.Reply(List.of(new HubCases.Order(UUID.randomUUID(), player, "expert", "scrap", 3)),
                List.of(saved));
        AtomicBoolean valid = new AtomicBoolean();
        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext(HubCases.ENDPOINT, exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            valid.set("POST".equals(exchange.getRequestMethod())
                    && "local-test".equals(exchange.getRequestHeaders().getFirst("Azuriom-Link-Token"))
                    && body.equals(HubCases.JSON.toJson(Map.of("modes", Map.of("expert", report)))));
            byte[] data = HubCases.JSON.toJson(answer).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, data.length);
            try (var stream = exchange.getResponseBody()) {
                stream.write(data);
            }
        });
        stub.start();
        try {
            var site = new HubAzLinkSite(URI.create("http://127.0.0.1:" + stub.getAddress().getPort() + HubCases.ENDPOINT), "local-test");
            assertEquals(answer, HubCases.request(site, Map.of("expert", report)).get(9, TimeUnit.SECONDS));
            assertTrue(valid.get());
        } finally {
            stub.stop(0);
        }
    }
}
