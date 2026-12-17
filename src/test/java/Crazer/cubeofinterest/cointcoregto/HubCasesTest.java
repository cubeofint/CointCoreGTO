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
             {"id":"industrial","pool":[]},{"id":"extra","name":"Empty","pool":[]},
             {"id":"epoch","name":"Эпохальный Куб","image":"elite","grade":"epic",
              "pool":[{"item":"minecraft:diamond","min":1,"max":2,"weight":42,"nbt":"private"}]},
             {"id":"winter-1","image":"../bad","hidden":true,"pool":[]},
             {"id":"bad.key","pool":[{"item":"minecraft:stone","min":1,"max":1,"weight":1}]},
             {"id":"advanced","pool":[{"item":"unknown","min":5,"max":2,"weight":1}]}]}
            """;

    @Test
    void discoversExistingCaseCardsButOnlyPublishesValidPools() {
        var report = HubCases.snapshot(CASES, List.of(), List.of());
        var pools = report.catalog();
        assertEquals(Set.of("scrap", "epoch"), pools.keySet());
        assertEquals(new HubCases.Drop("minecraft:iron_ingot", 1, 8, 9), pools.get("scrap").get(0));
        assertEquals(new HubCases.Card("Эпохальный Куб", "epic", "elite", false, false), report.definitions().get("epoch"));
        assertTrue(report.definitions().get("extra").empty());
        assertTrue(report.definitions().get("winter-1").hidden());
        assertEquals("basic", report.definitions().get("winter-1").image());
        assertFalse(report.definitions().containsKey("bad.key"));
        assertFalse(HubCases.JSON.toJson(report).contains("private"));
        assertEquals(report, HubCases.JSON.fromJson(HubCases.JSON.toJson(report), HubCases.Report.class));
        var previous = HubCases.JSON.fromJson("{\"catalog\":{},\"players\":[],\"saved\":[]}", HubCases.Report.class);
        assertNull(previous.definitions());
    }

    @Test
    void rejectsUnknownDestinationsAndInvalidAmounts() {
        UUID id = UUID.randomUUID();
        for (int count : List.of(-1, 0, 65)) {
            assertThrows(IllegalArgumentException.class, () -> new HubCases.Order(id, id, "normal", "elite", count));
        }
        assertThrows(IllegalArgumentException.class, () -> new HubCases.Order(id, id, "hub", "scrap", 1));
        assertDoesNotThrow(() -> new HubCases.Order(id, id, "expert", "epoch", 1));
        for (String bad : List.of("bad.key", "../secret", "x".repeat(33), "EPOCH", "")) {
            assertThrows(IllegalArgumentException.class, () -> new HubCases.Order(id, id, "expert", bad, 1));
        }
    }

    @Test
    void relaysOnlyThroughTheAuthenticatedAzLinkEndpoint() throws Exception {
        UUID player = UUID.randomUUID();
        UUID saved = UUID.randomUUID();
        var report = HubCases.snapshot(CASES, List.of(player), List.of(saved));
        var answer = new HubCases.Reply(List.of(new HubCases.Order(UUID.randomUUID(), player, "expert", "epoch", 3)),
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
