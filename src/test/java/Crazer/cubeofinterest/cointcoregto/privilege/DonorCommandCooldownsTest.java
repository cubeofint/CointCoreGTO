package Crazer.cubeofinterest.cointcoregto.privilege;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DonorCommandCooldownsTest {
    @ParameterizedTest
    @ValueSource(strings = {"feed", "heal"})
    void wrapsBothActionsAndPreservesTheirBrigadierPermissions(String command) throws Exception {
        Command<CommandSourceStack> self = context -> 1;
        Command<CommandSourceStack> targeted = context -> 2;
        var root = LiteralArgumentBuilder.<CommandSourceStack>literal(command)
                .requires(source -> source.hasPermission(1))
                .executes(self)
                .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("player", StringArgumentType.word())
                        .requires(source -> source.hasPermission(2))
                        .executes(targeted));

        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        var registered = dispatcher.register(DonorCommandCooldowns.wrap(root));

        assertNotSame(self, registered.getCommand());
        assertNotSame(targeted, registered.getChild("player").getCommand());
        assertEquals(1, dispatcher.execute(command, console(1)));
        assertEquals(2, dispatcher.execute(command + " player", console(2)));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(command, console(0)));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(command + " player", console(1)));
    }

    @Test
    void wrapsRepairAllWhileKeepingItsOwnActionAndPermission() throws Exception {
        Command<CommandSourceStack> repairHeld = context -> 1;
        Command<CommandSourceStack> repairAll = context -> 2;
        var root = LiteralArgumentBuilder.<CommandSourceStack>literal("repair")
                .requires(source -> source.hasPermission(1))
                .executes(repairHeld)
                .then(LiteralArgumentBuilder.<CommandSourceStack>literal("all")
                        .requires(source -> source.hasPermission(2))
                        .executes(repairAll));

        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        var registered = dispatcher.register(DonorCommandCooldowns.wrap(root));

        assertNotSame(repairHeld, registered.getCommand());
        assertNotSame(repairAll, registered.getChild("all").getCommand());
        assertEquals(1, dispatcher.execute("repair", console(1)));
        assertEquals(2, dispatcher.execute("repair all", console(2)));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("repair", console(0)));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("repair all", console(1)));
    }

    @Test
    void leavesUnrelatedFtbEssentialsActionsAlone() {
        Command<CommandSourceStack> action = context -> 1;
        var root = LiteralArgumentBuilder.<CommandSourceStack>literal("fly").executes(action);

        assertSame(action, DonorCommandCooldowns.wrap(root).getCommand());
    }

    private static CommandSourceStack console(int permission) {
        return new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, permission,
                "Console", Component.literal("Console"), null, null);
    }
}
