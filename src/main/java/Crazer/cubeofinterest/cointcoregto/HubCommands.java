package Crazer.cubeofinterest.cointcoregto;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HubCommands {
    private HubCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        HubMonorail.register(event);
        event.getDispatcher().register(Commands.literal("hub")
                .requires(source -> source.getEntity() instanceof ServerPlayer && HubService.enabled(source.getServer()))
                .executes(context -> HubService.go(context.getSource().getPlayerOrException(), "")));
        event.getDispatcher().register(server("server"));
        event.getDispatcher().register(server("cointserver"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> server(String literal) {
        return Commands.literal(literal)
                .requires(source -> source.getEntity() instanceof ServerPlayer && HubService.enabled(source.getServer()))
                .executes(context -> HubService.open(context.getSource().getPlayerOrException()))
                .then(Commands.literal("home").executes(context -> HubService.go(context.getSource().getPlayerOrException(), "home")))
                .then(Commands.argument("id", StringArgumentType.word()).executes(context ->
                        HubService.go(context.getSource().getPlayerOrException(), StringArgumentType.getString(context, "id"))));
    }
}
