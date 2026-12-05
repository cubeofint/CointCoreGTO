package Crazer.cubeofinterest.cointcoregto.cosmetic;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GtoChatAppearanceTest {
    private static final UUID PLAYER = UUID.fromString("feaaffaa-d621-4577-b49f-0d6214f86e8b");
    private static final UUID OTHER = UUID.fromString("d66935b0-f5bc-4e84-9d4a-42ac6a0d4c61");
    private static final String RESPONSE = """
            {"colors":[{"player_uuid":"%s","prefix_color":"a","name_color":"b","chat_color":"0"},
                        {"player_uuid":"%s","prefix_color":null,"name_color":"§ka","chat_color":"z"}]}
            """.formatted(PLAYER, OTHER);

    @Test
    void websiteColorsUseDonorRanksAndPreserveLocalSettings() {
        CosmeticSelection local = new CosmeticSelection("Custom", "e", "9", "f");
        var saved = GtoChatAppearance.readChoices(RESPONSE, Set.of(PLAYER, OTHER));

        var singularity = saved.get(PLAYER).forGroups(List.of("epoch_5", "singularity")).applyTo(local);
        assertEquals(new CosmeticSelection("Custom", "a", "b", "0"), singularity);
        assertEquals("§6[Epoch] §c[Staff] §a[Custom]§r §bPlayer§r", CosmeticFormat.identity(
                "§6[Epoch] ", "§c[Staff] ", "Player", "§d[Singularity] ", singularity,
                new CosmeticFormat.Rights(true, true, true, true)));

        assertEquals(new CosmeticSelection("Custom", "e", "9", "0"),
                saved.get(PLAYER).forGroups(List.of("fusion")).applyTo(local));
        assertEquals(local, saved.get(PLAYER).forGroups(List.of("epoch_5")).applyTo(local));
        assertEquals(local, saved.get(OTHER).forGroups(List.of("singularity")).applyTo(local));
    }

    @Test
    void customWebsitePrefixIsSingularityOnlyAndCanRestoreRankLabel() {
        var local = new CosmeticSelection("Local", "e", "9", "f");
        String payload = """
                {"colors":[{"player_uuid":"%s","prefix":"Мастер","prefix_color":"c","name_color":"d","chat_color":"3"}]}
                """.formatted(PLAYER);
        var choices = GtoChatAppearance.readChoices(payload, Set.of(PLAYER)).get(PLAYER);
        var singularity = choices.forGroups(List.of("singularity")).applyTo(local);
        assertEquals(new CosmeticSelection("Мастер", "c", "d", "3"), singularity);
        assertEquals(new CosmeticSelection("Local", "e", "9", "3"), choices.forGroups(List.of("fusion")).applyTo(local));

        var cleared = GtoChatAppearance.readChoices(payload.replace("Мастер", ""), Set.of(PLAYER)).get(PLAYER);
        assertEquals("", cleared.forGroups(List.of("singularity")).applyTo(local).prefix());

        var invalid = GtoChatAppearance.readChoices(payload.replace("Мастер", "A&B"), Set.of(PLAYER)).get(PLAYER);
        assertEquals(new CosmeticSelection("Local", "c", "d", "3"), invalid.applyTo(local));
    }

    @Test
    void pullsUsingAzLinkHeaderAndAcceptsOnlyRequestedUuids() throws Exception {
        AtomicBoolean requestMatched = new AtomicBoolean(false);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String path = "/api/shop/azlink/v1/gto/appearance";
        server.createContext(path, exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requestMatched.set(exchange.getRequestMethod().equals("POST")
                    && "test-gto".equals(exchange.getRequestHeaders().getFirst("Azuriom-Link-Token"))
                    && body.contains(PLAYER.toString()) && !body.contains(OTHER.toString()));
            byte[] data = RESPONSE.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, data.length);
            try (var stream = exchange.getResponseBody()) {
                stream.write(data);
            }
        });
        server.start();
        try {
            Class<?> siteClass = Class.forName(GtoChatAppearance.class.getName() + "$Site");
            var constructor = siteClass.getDeclaredConstructor(URI.class, String.class);
            constructor.setAccessible(true);
            Object site = constructor.newInstance(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path), "test-gto");
            Method load = GtoChatAppearance.class.getDeclaredMethod("load", siteClass, List.class);
            load.setAccessible(true);
            var result = (Map<?, ?>) ((CompletableFuture<?>) load.invoke(null, site, List.of(PLAYER))).get(8, TimeUnit.SECONDS);
            assertTrue(requestMatched.get());
            assertEquals(Map.of(PLAYER, new GtoChatAppearance.Choices(null, "a", "b", "0")), result);
        } finally {
            server.stop(0);
        }
    }
}
