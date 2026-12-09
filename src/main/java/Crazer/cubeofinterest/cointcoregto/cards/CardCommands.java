package Crazer.cubeofinterest.cointcoregto.cards;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CardCommands {
    private CardCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cards")
                .requires(source -> source.getEntity() instanceof ServerPlayer)
                .executes(context -> {
                    CardTables.list(context.getSource().getPlayerOrException());
                    return 1;
                })
                .then(Commands.literal("watch").then(Commands.argument("table", StringArgumentType.greedyString())
                        .executes(context -> {
                            CardTables.watch(context.getSource().getPlayerOrException(), StringArgumentType.getString(context, "table"));
                            return 1;
                        }))));
    }
}
