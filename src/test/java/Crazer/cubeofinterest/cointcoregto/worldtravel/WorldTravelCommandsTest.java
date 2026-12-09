package Crazer.cubeofinterest.cointcoregto.worldtravel;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldTravelCommandsTest {
    @Test
    void questCommandAcceptsANamespacedDimensionAndTheEntireExpression() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        WorldTravelCommands.register(new RegisterCommandsEvent(dispatcher, null, null));
        var source = new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, 2,
                "Console", Component.literal("Console"), null, null);

        String expression = "A1 & B2 | C3";
        String command = "worldsadmin quest ad_astra:moon " + expression;
        var parsed = dispatcher.parse(command, source);
        assertTrue(parsed.getExceptions().isEmpty(), () -> parsed.getExceptions().toString());
        assertFalse(parsed.getReader().canRead());
        var context = parsed.getContext().build(command);
        assertNotNull(context.getCommand());
        assertEquals("ad_astra:moon", ResourceLocationArgument.getId(context, "dimension").toString());
        assertEquals(expression, StringArgumentType.getString(context, "condition"));
    }
}
