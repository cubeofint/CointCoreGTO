package Crazer.cubeofinterest.cointcoregto.cosmetic;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.google.gson.Gson;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.rcon.RconConsoleSource;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CosmeticCommands {
    private static final Gson JSON = new Gson();
    private static final List<String> FIELDS = List.of("prefix", "prefix_color", "name_color", "chat_color");

    private CosmeticCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cointcosmetic").requires(CosmeticCommands::trusted)
                .then(Commands.literal("get").then(Commands.argument("uuid", StringArgumentType.word())
                        .executes(context -> show(context.getSource(), StringArgumentType.getString(context, "uuid")))))
                .then(Commands.argument("uuid", StringArgumentType.word())
                        .then(Commands.argument("field", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(FIELDS, builder))
                                .then(Commands.argument("value", StringArgumentType.word())
                                        .executes(context -> set(context.getSource(), StringArgumentType.getString(context, "uuid"),
                                                StringArgumentType.getString(context, "field"), StringArgumentType.getString(context, "value")))))));
    }

    private static boolean trusted(CommandSourceStack source) {
        return source.getEntity() == null && (source.source == source.getServer() || source.source instanceof RconConsoleSource);
    }

    static String decode(String encoded) throws CharacterCodingException {
        if (encoded == null || encoded.length() > 128) throw new IllegalArgumentException("Слишком длинное значение оформления.");
        if (encoded.equals("reset")) return "reset";
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Base64.getDecoder().decode(encoded))).toString();
    }

    private static int set(CommandSourceStack source, String rawUuid, String field, String encoded) {
        if (!trusted(source)) return 0;
        try {
            UUID uuid = UUID.fromString(rawUuid);
            Cosmetics.set(uuid, field, decode(encoded));
            source.sendSuccess(() -> Component.literal("Оформление сохранено. Отображается только с действующим правом привилегии."), false);
            return 1;
        } catch (Exception error) {
            source.sendFailure(Component.literal("Оформление не сохранено: " + error.getMessage()));
            return 0;
        }
    }

    private static int show(CommandSourceStack source, String rawUuid) {
        if (!trusted(source)) return 0;
        try {
            UUID uuid = UUID.fromString(rawUuid);
            JsonObject response = new JsonObject();
            response.addProperty("api", 1);
            response.addProperty("uuid", uuid.toString());
            response.add("selection", JSON.toJsonTree(Cosmetics.selection(uuid)));
            var player = source.getServer().getPlayerList().getPlayer(uuid);
            response.addProperty("online", player != null);
            if (player == null) response.add("allowed", JsonNull.INSTANCE);
            else {
                JsonObject rights = new JsonObject();
                for (String field : FIELDS) rights.addProperty(field, Cosmetics.allowed(player, field));
                response.add("allowed", rights);
            }
            source.sendSuccess(() -> Component.literal(JSON.toJson(response)), false);
            return 1;
        } catch (IllegalArgumentException error) {
            source.sendFailure(Component.literal("Некорректный UUID."));
            return 0;
        }
    }
}
