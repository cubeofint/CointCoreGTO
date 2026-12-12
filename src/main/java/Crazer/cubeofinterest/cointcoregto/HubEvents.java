package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HubEvents {
    private static final Set<String> TOGGLES = Set.of("fly", "god", "nv");
    private static final Set<ServerPlayer> LABELLED = Collections.newSetFromMap(new WeakHashMap<>());

    private HubEvents() {}

    static void refreshLabel(ServerPlayer player) {
        boolean changed = HubService.hasEvents(player) ? LABELLED.add(player) : LABELLED.remove(player);
        if (!changed) return;
        player.refreshDisplayName();
        player.refreshTabListName();
        player.server.getCommands().sendCommands(player);
    }

    static void forget(ServerPlayer player) {
        LABELLED.remove(player);
    }

    private static Component label(Component name) {
        return Component.empty().append(Component.literal("[Ивенты] ").withStyle(ChatFormatting.DARK_BLUE)).append(name);
    }

    @SubscribeEvent
    public static void name(PlayerEvent.NameFormat event) {
        if (event.getEntity() instanceof ServerPlayer player && HubService.isLobby(player.server)
                && HubService.hasEvents(player)) {
            event.setDisplayname(label(event.getDisplayname()));
        }
    }

    @SubscribeEvent
    public static void tab(PlayerEvent.TabListNameFormat event) {
        if (event.getEntity() instanceof ServerPlayer player && HubService.isLobby(player.server)
                && HubService.hasEvents(player)) {
            Component name = event.getDisplayName();
            event.setDisplayName(label(name == null ? player.getName() : name));
        }
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("events")
                .requires(source -> source.getEntity() instanceof ServerPlayer player && HubService.hasEvents(player));
        for (String command : TOGGLES) {
            root.then(Commands.literal(command).executes(ctx ->
                    HubProtection.toggleComfort(ctx.getSource().getPlayerOrException(), command)));
        }
        var mode = Commands.literal("gm").requires(source -> HubService.isLobby(source.getServer()));
        for (String value : new String[]{"0", "1", "survival", "creative"}) {
            mode.then(Commands.literal(value).executes(ctx ->
                    HubProtection.eventMode(ctx.getSource().getPlayerOrException(), value.equals("1") || value.equals("creative"))));
        }
        event.getDispatcher().register(root.then(mode));
    }

    // Only the exact self aliases, without changing permissions on vanilla or FTB command trees.
    static String alias(String input, boolean lobby) {
        return switch (input) {
            case "gm 1", "gamemode 1", "gamemode creative", "gm creative" -> lobby ? "creative" : "";
            case "gm 0", "gamemode 0", "gamemode survival", "gm survival" -> lobby ? "survival" : "";
            default -> !lobby && TOGGLES.contains(input) ? input : "";
        };
    }

    @SubscribeEvent
    public static void selfCommand(CommandEvent event) {
        var parsed = event.getParseResults();
        if (!(parsed.getContext().getSource().getEntity() instanceof ServerPlayer player)
                || !HubService.hasEvents(player)) return;
        String command = alias(parsed.getReader().getString().strip(), HubService.isLobby(player.server));
        if (command.isEmpty()) return;
        event.setCanceled(true);
        if (TOGGLES.contains(command)) HubProtection.toggleComfort(player, command);
        else HubProtection.eventMode(player, command.equals("creative"));
    }
}
