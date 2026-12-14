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
    void wardrobeUsesTheRealLobbyIncludingWorldEdit() {
        var remote = channels();
        remote.put(id("cointcoregto:hub_wardrobe"), "1");
        assertTrue(HubProtocol.routesWardrobeToLobby(false, LOBBY, remote));
        assertTrue(HubProtocol.routesWardrobeToLobby(false,
                List.of("minecraft", "forge", "mcp", "worldedit", "cointcoregto"), remote));
        assertFalse(HubProtocol.routesWardrobeToLobby(true, LOBBY, remote));
    }

    @Test
    void nativeWardrobeWinsEvenIfBothNetworksAppearInTheHandshake() {
        var remote = channels();
        remote.put(id("cointcoregto:hub_wardrobe"), "1");
        var game = List.of("minecraft", "forge", "cointcoregto", "coint_ui", "gtocore");
        assertFalse(HubProtocol.routesWardrobeToLobby(false, game, remote));
        remote.put(id("coint_cosmetics:main"), "3");
        assertFalse(HubProtocol.routesWardrobeToLobby(false, LOBBY, remote));
        assertFalse(HubProtocol.routesWardrobeToLobby(false, game, remote));
        assertFalse(HubProtocol.routesWardrobeToLobby(true, game, remote));
        remote.remove(HubProtocol.MARKER);
        assertFalse(HubProtocol.routesWardrobeToLobby(false, game, remote));
    }

    @Test
    void wardrobeDoesNotRedirectOnAnUnverifiedMarker() {
        assertFalse(HubProtocol.routesWardrobeToLobby(false, LOBBY, Map.of(HubProtocol.MARKER, "1")));
        assertFalse(HubProtocol.routesWardrobeToLobby(false, List.of(), channels()));
        var remote = channels();
        remote.put(HubProtocol.MARKER, "2");
        assertFalse(HubProtocol.routesWardrobeToLobby(false, LOBBY, remote));
    }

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
    void decorWorksOnVerifiedHubConnectionsAndDoesNotRedirectOtherServers() {
        var minimal=List.of("minecraft","forge","cointcoregto","xtonesreworked");
        var decorated=List.of("minecraft","forge","mcp","cointcoregto","worldedit","xtonesreworked","factory_blocks","architectury");
        for(var mods:List.of(minimal,decorated)){
            var channels=channels();
            assertTrue(HubProtocol.isLobbyConnection(true,mods,channels));
            assertTrue(HubProtocol.routesWardrobeToLobby(false,mods,channels));
            assertFalse(HubProtocol.isLobbyConnection(false,mods,channels));
            assertFalse(HubProtocol.routesWardrobeToLobby(true,mods,channels));
            var game=new java.util.ArrayList<>(mods);
            game.add("gtocore");
            assertFalse(HubProtocol.isLobbyConnection(true,game,channels));
            channels.remove(HubProtocol.MARKER);
            assertFalse(HubProtocol.isLobbyConnection(true,mods,channels));
        }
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
