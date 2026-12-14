package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class HubProtocol {
    public static final String VERSION = "1";
    public static final ResourceLocation MARKER = channel("hub_lobby");
    private static final ResourceLocation NATIVE_COSMETICS = ResourceLocation.tryParse("coint_cosmetics:main");
    // Builders can use WorldEdit and the two tested decor mods. Factory Blocks requires Architectury.
    private static final Set<String> LOBBY_MODS = Set.of("minecraft", "mcp", "forge", CointCoreGTO.MODID, "worldedit",
            "xtonesreworked", "factory_blocks", "architectury");
    private static final Set<String> REQUIRED_MODS = Set.of("minecraft", "forge", CointCoreGTO.MODID);
    private static final Map<ResourceLocation, String> LOBBY_CHANNELS = Map.of(
            MARKER, VERSION, channel("hub"), "1", channel("hub_transfer"), "1",
            channel("world_travel"), "1", channel("cards"), "1");
    private static final Set<String> LOADER_NAMESPACES = Set.of("minecraft", "forge", "fml");

    private HubProtocol() {}

    private static ResourceLocation channel(String name) {
        return ResourceLocation.tryParse(CointCoreGTO.MODID + ":" + name);
    }

    public static void registerMarker() {
        NetworkRegistry.newEventChannel(MARKER, () -> VERSION, HubProtocol::acceptsMarker, HubProtocol::acceptsMarker);
    }

    private static boolean acceptsMarker(String version) {
        return VERSION.equals(version) || NetworkRegistry.ABSENT.version().equals(version);
    }

    public static boolean isLobbyConnection(boolean fromTravel, Collection<String> mods, Map<ResourceLocation, String> channels) {
        return fromTravel && matchesLobby(mods, channels);
    }

    private static boolean matchesLobby(Collection<String> mods, Map<ResourceLocation, String> channels) {
        return mods.containsAll(REQUIRED_MODS) && LOBBY_MODS.containsAll(mods)
                && channels.entrySet().containsAll(LOBBY_CHANNELS.entrySet());
    }

    // The client registers MARKER too. A singleplayer or LAN server in that JVM
    // can advertise it alongside the real Coint_UI network. Never swallow its C2S.
    public static boolean routesWardrobeToLobby(boolean local, Collection<String> mods, Map<ResourceLocation, String> channels) {
        return !local && VERSION.equals(channels.get(MARKER)) && !channels.containsKey(NATIVE_COSMETICS)
                && matchesLobby(mods, channels);
    }

    public static Map<ResourceLocation, String> matchLobbyChannels(
            Map<ResourceLocation, String> channels, Map<ResourceLocation, String> mismatches) {
        Map<ResourceLocation, String> remaining = new LinkedHashMap<>(mismatches);
        // Gameplay channels can be absent while the client is visiting the dedicated lobby.
        remaining.keySet().removeIf(id -> !channels.containsKey(id) && !LOADER_NAMESPACES.contains(id.getNamespace()));
        return remaining;
    }
}
