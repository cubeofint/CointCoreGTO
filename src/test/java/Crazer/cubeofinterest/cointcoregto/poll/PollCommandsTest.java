package Crazer.cubeofinterest.cointcoregto.poll;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PollCommandsTest {
    @ParameterizedTest
    @ValueSource(strings = {"01-update-wipe", "02-difficulty", "03-expert-access"})
    void realCommandTreeAcceptsNamedDraftsForHvAndThreeDays(String draft) {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        PollCommands.register(new RegisterCommandsEvent(dispatcher, null, null));
        var source = new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, 2,
                "Console", Component.literal("Console"), null, null);
        String command = "poll start hv 3d " + draft;
        var parsed = dispatcher.parse(command, source);
        assertTrue(parsed.getExceptions().isEmpty(), () -> parsed.getExceptions().toString());
        assertFalse(parsed.getReader().canRead(), () -> "Stopped at " + parsed.getReader().getCursor());
        var context = parsed.getContext().build(command);
        assertNotNull(context.getCommand());
        assertEquals("hv", StringArgumentType.getString(context, "tier"));
        assertEquals("3d", StringArgumentType.getString(context, "duration"));
        assertEquals(draft, StringArgumentType.getString(context, "draft"));
    }

    @Test
    void namedDraftsStayInsideThePollDirectoryAndOldPathStillWorks() {
        Path root = Path.of("server").toAbsolutePath();
        assertEquals(root.resolve("cointcore/poll.json"), PollCommands.draftFile(root, null));
        assertEquals(root.resolve("cointcore/polls/01-update-wipe.json"), PollCommands.draftFile(root, "01-update-wipe"));
        for (String invalid : List.of("", ".", "..", "../poll", "..\\poll", "C:\\poll", "/poll", "poll/name", "x".repeat(49)))
            assertThrows(IllegalArgumentException.class, () -> PollCommands.draftFile(root, invalid), invalid);
    }
}
