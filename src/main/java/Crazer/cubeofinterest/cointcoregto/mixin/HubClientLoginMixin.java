package Crazer.cubeofinterest.cointcoregto.mixin;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubLogin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.time.Duration;
import java.util.function.Consumer;

@Mixin(ClientHandshakePacketListenerImpl.class)
public abstract class HubClientLoginMixin {
    // A server can send the same translation key as a local timeout. Respect its decision.
    @Inject(method = {"handleDisconnect", "m_5800_"}, at = @At("HEAD"), remap = false, require = 1)
    private void coint$explicitDisconnect(ClientboundLoginDisconnectPacket packet, CallbackInfo callback) {
        ClientHubLogin.serverDeclined(this);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void coint$attachTravelIntent(Connection connection, Minecraft minecraft, ServerData target, Screen parent,
                                          boolean newWorld, Duration duration, Consumer<Component> status, CallbackInfo callback) {
        ClientHubLogin.attach(connection, target);
    }
}
