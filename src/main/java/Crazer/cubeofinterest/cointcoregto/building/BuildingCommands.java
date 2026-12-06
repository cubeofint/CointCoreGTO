package Crazer.cubeofinterest.cointcoregto.building;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "cointcoregto", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BuildingCommands {
    private BuildingCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(root("dset"));
        // Minecraft strips the first slash; a literal starting with '/' implements //dset.
        event.getDispatcher().register(root("/dset"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> root(String name) {
        return Commands.literal(name)
                .requires(source -> source.getEntity() instanceof ServerPlayer player
                        && BuildingConfig.enabled() && BuildingAccess.hasPermission(player))
                .executes(context -> run(context.getSource(), player -> {
                    if (!BuildingNetwork.open(player)) {
                        context.getSource().sendSuccess(() -> Component.literal(
                                "//dset pos1 | pos2 | <block[state]> | undo | cancel. Только ваши FTB-приваты."), false);
                    }
                }))
                .then(Commands.literal("pos1").executes(context -> run(context.getSource(), player -> BuildingService.select(player, true))))
                .then(Commands.literal("pos2").executes(context -> run(context.getSource(), player -> BuildingService.select(player, false))))
                .then(Commands.literal("undo").executes(context -> run(context.getSource(), BuildingService::undo)))
                .then(Commands.literal("cancel").executes(context -> run(context.getSource(), BuildingService::cancel)))
                .then(Commands.argument("block", StringArgumentType.greedyString()).executes(context -> run(context.getSource(),
                        player -> BuildingService.start(player, DecorativePolicy.parse(StringArgumentType.getString(context, "block"))))));
    }

    private static int run(CommandSourceStack source, Action action) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        try {
            BuildingAccess.require(BuildingAccess.hasPermission(player), "Нет permission " + BuildingAccess.PERMISSION);
            action.run(player);
            return 1;
        } catch (BuildingAccess.Denied | IllegalArgumentException rejected) {
            source.sendFailure(Component.literal(rejected.getMessage()));
            return 0;
        }
    }

    @FunctionalInterface
    private interface Action { void run(ServerPlayer player) throws CommandSyntaxException; }
}
