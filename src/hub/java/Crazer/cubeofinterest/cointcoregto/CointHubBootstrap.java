package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.cards.CardTableRegistry;
import Crazer.cubeofinterest.cointcoregto.invview.InvViewNetwork;
import Crazer.cubeofinterest.cointcoregto.invview.InvViewRegistry;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.minecraft.commands.Commands;
import net.minecraft.network.protocol.game.ClientboundRecipePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerNegotiationEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.List;

@Mod(CointCoreGTO.MODID)
public final class CointHubBootstrap {
    private static final String RECIPE_BOOK_FILTER = "coint_hub_recipe_book";

    public CointHubBootstrap() {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER) {
            throw new IllegalStateException("Install CointCoreGTO Hub on a dedicated lobby server");
        }
        CardTableRegistry.register(FMLJavaModLoadingContext.get().getModEventBus());
        InvViewRegistry.register(FMLJavaModLoadingContext.get().getModEventBus());
        InvViewNetwork.register();
        HubResonanceTool.register(FMLJavaModLoadingContext.get().getModEventBus());
        HubOrbitDecor.register(FMLJavaModLoadingContext.get().getModEventBus());
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, HubConfig.SPEC, HubConfig.FILE);
        ClusterTransferGuard.register();
        HubChatLobby chat = new HubChatLobby();
        HubChat.bind(chat::receive);
        MinecraftForge.EVENT_BUS.register(chat);
        MinecraftForge.EVENT_BUS.register(new HubLobbyDiscord());
        MinecraftForge.EVENT_BUS.addListener(CointHubBootstrap::registerCommands);
        MinecraftForge.EVENT_BUS.addListener(CointHubBootstrap::skipRecipeBookSync);
        HubProtocol.registerMarker();
    }

    private static void skipRecipeBookSync(PlayerNegotiationEvent event) {
        var pipeline = event.getConnection().channel().pipeline();
        if (pipeline.get(RECIPE_BOOK_FILTER) != null) return;

        // The adventure lobby has no recipe book progression. Pack clients can add
        // recipe book types and expect more flags than the lobby's packet contains.
        pipeline.addAfter("encoder", RECIPE_BOOK_FILTER, new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
                if (message instanceof ClientboundRecipePacket) {
                    promise.setSuccess();
                } else {
                    context.write(message, promise);
                }
            }
        });
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("worlds")
                .requires(source -> source.getEntity() instanceof ServerPlayer && HubService.isLobby(source.getServer()))
                .executes(context -> HubService.open(context.getSource().getPlayerOrException())));
        for (String command : List.of("fly", "god", "nv")) {
            event.getDispatcher().register(Commands.literal(command)
                    .requires(source -> source.getEntity() instanceof ServerPlayer player && HubProtection.hasComfort(player))
                    .executes(context -> HubProtection.toggleComfort(context.getSource().getPlayerOrException(), command)));
        }
    }
}
