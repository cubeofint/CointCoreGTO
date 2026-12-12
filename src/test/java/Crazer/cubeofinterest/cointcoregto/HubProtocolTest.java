package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HubProtocolTest {
    private static final List<String> LOBBY = List.of("minecraft", "forge", "cointcoregto");
    private static final ResourceLocation GAME_CHANNEL = id("gtolib:configuration");

    @Test
    void acceptsMissingGameplayChannelsOnATravelConnectionToTheLobby() {
        assertTrue(HubProtocol.isLobbyConnection(true, LOBBY, channels()));
        assertEquals(Map.of(), HubProtocol.matchLobbyChannels(channels(), Map.of(GAME_CHANNEL, "ABSENT")));
    }

    @Test
    void acceptsBuilderLobbyWithWorldEditAndRosterOnlyOnTheHubRoute() {
        List<String> mods = List.of("minecraft", "mcp", "forge", "cointcoregto", "worldedit");
        Map<ResourceLocation, String> channels = channels();
        channels.put(id("cointcoregto:hub_roster"), "1");
        assertTrue(HubProtocol.isLobbyConnection(true, mods, channels));
        assertFalse(HubProtocol.isLobbyConnection(false, mods, channels));
        assertFalse(HubProtocol.isLobbyConnection(true,
                List.of("minecraft", "forge", "worldedit", "cointcoregto", "gtocore"), channels));
        channels.put(HubProtocol.MARKER, "2");
        assertFalse(HubProtocol.isLobbyConnection(true, mods, channels));
        channels.remove(HubProtocol.MARKER);
        assertFalse(HubProtocol.isLobbyConnection(true, mods, channels));
    }

    @Test
    void preservesRequiredLoaderChannelsAndVersionsAdvertisedByTheLobby() {
        ResourceLocation loader = id("fml:handshake");
        ResourceLocation present = id("cointcoregto:present");
        Map<ResourceLocation, String> channels = channels();
        channels.put(present, "2");
        assertEquals(Map.of(loader, "ABSENT", present, "2"), HubProtocol.matchLobbyChannels(
                channels, Map.of(GAME_CHANNEL, "ABSENT", loader, "ABSENT", present, "2")));
    }

    @Test
    void leavesOrdinaryConnectionsAndIncompleteLobbyHandshakesToForge() {
        assertFalse(HubProtocol.isLobbyConnection(false, LOBBY, channels()));
        assertFalse(HubProtocol.isLobbyConnection(true,
                List.of("minecraft", "forge", "cointcoregto", "gtocore"), channels()));
        Map<ResourceLocation, String> noCards = channels();
        noCards.remove(id("cointcoregto:cards"));
        assertFalse(HubProtocol.isLobbyConnection(true, LOBBY, noCards));
    }

    private static Map<ResourceLocation, String> channels() {
        return new HashMap<>(Map.of(HubProtocol.MARKER, "1", id("cointcoregto:hub"), "1",
                id("cointcoregto:hub_transfer"), "1", id("cointcoregto:world_travel"), "1", id("cointcoregto:cards"), "1"));
    }

    private static ResourceLocation id(String value) {
        return ResourceLocation.tryParse(value);
    }
}
