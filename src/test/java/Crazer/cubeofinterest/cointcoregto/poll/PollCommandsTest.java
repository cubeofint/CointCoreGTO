package Crazer.cubeofinterest.cointcoregto.poll;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PollCommandsTest {
    @Test
    void namedDraftsStayInsideThePollDirectoryAndOldPathStillWorks() {
        Path root = Path.of("server").toAbsolutePath();
        assertEquals(root.resolve("cointcore/poll.json"), PollCommands.draftFile(root, null));
        assertEquals(root.resolve("cointcore/polls/01-update-wipe.json"), PollCommands.draftFile(root, "01-update-wipe"));
        for (String invalid : List.of("", ".", "..", "../poll", "..\\poll", "C:\\poll", "/poll", "poll/name", "x".repeat(49)))
            assertThrows(IllegalArgumentException.class, () -> PollCommands.draftFile(root, invalid), invalid);
    }
}
