package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.HubProtocol;
import Crazer.cubeofinterest.cointcoregto.client.ClientHubLogin;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.HandshakeHandler;
import net.minecraftforge.network.HandshakeMessages;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Map;
import java.util.function.Supplier;

@Mixin(value = HandshakeHandler.class, remap = false)
public abstract class HubForgeHandshakeMixin {
    @Unique
    private volatile boolean coint$keepClientRegistryEntries;

    @ModifyVariable(method = "handleServerModListOnClient", at = @At("STORE"), index = 3, require = 1, remap = false)
    private Map<ResourceLocation, String> coint$checkLobbyChannels(Map<ResourceLocation, String> mismatches,
            HandshakeMessages.S2CModList lobby, Supplier<NetworkEvent.Context> context) {
        boolean fromTravel = ClientHubLogin.fromTravel(context.get().getNetworkManager());
        if (!HubProtocol.isLobbyConnection(fromTravel, lobby.getModList(), lobby.getChannels())) return mismatches;
        Map<ResourceLocation, String> remaining = HubProtocol.matchLobbyChannels(lobby.getChannels(), mismatches);
        coint$keepClientRegistryEntries = remaining.isEmpty();
        return remaining;
    }

    @ModifyArg(method = "lambda$handleRegistryLoading$9", index = 1, require = 1, remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/registries/GameData;injectSnapshot(Ljava/util/Map;ZZ)Lcom/google/common/collect/Multimap;"))
    private boolean coint$keepLocalEntries(boolean injectFrozenData) {
        // Forge keeps the server's IDs and adds registered client-only entries from the frozen registry.
        return injectFrozenData || coint$keepClientRegistryEntries;
    }
}
