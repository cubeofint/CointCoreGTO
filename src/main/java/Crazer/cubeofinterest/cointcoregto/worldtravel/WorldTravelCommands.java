package Crazer.cubeofinterest.cointcoregto.worldtravel;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.FTBQuestAccess;
import Crazer.cubeofinterest.cointcoregto.worldtravel.WorldTravelSavedData.Destination;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WorldTravelCommands {
    private static final String ADMIN_PERMISSION = "cointcoregto.command.worldsadmin";

    private WorldTravelCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("worlds")
                .requires(source -> source.getEntity() instanceof ServerPlayer)
                .executes(context -> WorldTravelService.open(context.getSource().getPlayerOrException())));

        event.getDispatcher().register(Commands.literal("worldsadmin")
                .requires(source -> source.hasPermission(2) || source.getEntity() instanceof ServerPlayer player
                        && CointCoreGTO.hasPermissionNode(player, ADMIN_PERMISSION))
                .then(Commands.literal("list").executes(context -> list(context.getSource())))
                .then(Commands.literal("add")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("tier", IntegerArgumentType.integer(0))
                                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                                .executes(context -> add(context.getSource(), context.getSource().getPlayerOrException(),
                                                        StringArgumentType.getString(context, "id"),
                                                        StringArgumentType.getString(context, "name"),
                                                        IntegerArgumentType.getInteger(context, "tier")))))))
                .then(Commands.literal("setpos")
                        .then(destinationId().executes(context -> move(context.getSource(), context.getSource().getPlayerOrException(),
                                StringArgumentType.getString(context, "id")))))
                .then(Commands.literal("remove")
                        .then(destinationId().executes(context -> remove(context.getSource(), StringArgumentType.getString(context, "id")))))
                .then(Commands.literal("quest")
                        .then(Commands.argument("dimension", ResourceLocationArgument.id())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(
                                        context.getSource().levels().stream().map(ResourceKey::location), builder))
                                .then(Commands.argument("condition", StringArgumentType.greedyString())
                                        .executes(context -> quest(context.getSource(),
                                                ResourceLocationArgument.getId(context, "dimension"),
                                                StringArgumentType.getString(context, "condition")))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> destinationId() {
        return Commands.argument("id", StringArgumentType.word()).suggests((context, builder) ->
                SharedSuggestionProvider.suggest(WorldTravelSavedData.get(context.getSource().getServer())
                        .destinations().stream().map(Destination::id), builder));
    }

    private static int add(CommandSourceStack source, ServerPlayer player, String id, String name, int tier) {
        WorldTravelSavedData data = WorldTravelSavedData.get(source.getServer());
        if (data.destination(id) != null) return failure(source, "Точка " + id + " уже существует.");
        try {
            Destination destination = Destination.atPlayer(id, name, tier, player);
            data.put(destination);
            source.sendSuccess(() -> Component.literal("Добавлена точка " + id + " в " + destination.dimension() + "."), false);
            return 1;
        } catch (IllegalArgumentException error) {
            return failure(source, error.getMessage());
        }
    }

    private static int move(CommandSourceStack source, ServerPlayer player, String id) {
        WorldTravelSavedData data = WorldTravelSavedData.get(source.getServer());
        Destination current = data.destination(id);
        if (current == null) return failure(source, "Точка " + id + " не найдена.");

        Destination destination = Destination.atPlayer(id, current.name(), current.tier(), player);
        data.put(destination);
        source.sendSuccess(() -> Component.literal("Точка " + id + " перенесена в " + destination.dimension() + "."), false);
        return 1;
    }

    private static int remove(CommandSourceStack source, String id) {
        if (!WorldTravelSavedData.get(source.getServer()).remove(id)) return failure(source, "Точка " + id + " не найдена.");
        source.sendSuccess(() -> Component.literal("Точка " + id + " удалена из меню."), false);
        return 1;
    }

    private static int quest(CommandSourceStack source, ResourceLocation dimension, String condition) {
        WorldTravelSavedData data = WorldTravelSavedData.get(source.getServer());
        if ("none".equalsIgnoreCase(condition.strip())) {
            data.setRequirement(dimension, null);
            source.sendSuccess(() -> Component.literal("Условие путешествий для " + dimension + " снято."), false);
            return 1;
        }
        if (Level.OVERWORLD.location().equals(dimension))
            return failure(source, "Обычный мир нужен для возврата игроков из закрытых измерений.");
        if (source.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension)) == null)
            return failure(source, "Измерение " + dimension + " не найдено на этом сервере.");

        QuestRequirement requirement;
        try {
            requirement = QuestRequirement.parse(condition);
        } catch (IllegalArgumentException error) {
            return failure(source, error.getMessage());
        }
        for (long id : requirement.quests()) {
            if (!FTBQuestAccess.hasQuest(id)) return failure(source, "Квест " + QuestRequirement.code(id) + " не найден в FTB Quests.");
        }
        data.setRequirement(dimension, requirement);
        source.sendSuccess(() -> Component.literal("Условие доступа в " + dimension + " сохранено."), false);
        return 1;
    }

    private static int list(CommandSourceStack source) {
        WorldTravelSavedData data = WorldTravelSavedData.get(source.getServer());
        var destinations = data.destinations();
        source.sendSuccess(() -> Component.literal("Точек путешествий: " + destinations.size()), false);
        for (Destination destination : destinations) {
            source.sendSuccess(() -> Component.literal(destination.id() + " — " + destination.name()
                    + " (T" + destination.tier() + ", " + destination.dimension() + ")"), false);
        }
        data.requirements().forEach((dimension, requirement) -> source.sendSuccess(
                () -> Component.literal(dimension + " → " + requirement.expression()), false));
        return destinations.size();
    }

    private static int failure(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
        return 0;
    }
}
