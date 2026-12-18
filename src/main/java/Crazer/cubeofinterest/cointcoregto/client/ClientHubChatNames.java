package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubRoster;

import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;

final class ClientHubChatNames {
    private static final Pattern RECIPIENT = Pattern.compile("/(?:pm|msg|tell|w|message) +[^ @]*", Pattern.CASE_INSENSITIVE);

    private ClientHubChatNames() {}

    static Collection<String> merge(Collection<String> local, String input, List<HubRoster.Node> nodes) {
        if (input.startsWith("/") && !RECIPIENT.matcher(input).matches()) return local;
        String prefix = (input.startsWith("!") || input.startsWith("$")) && !input.contains(" ")
                ? input.substring(0, 1) : "";
        var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(local);
        for (var node : nodes) {
            for (var player : node.rows()) names.add(prefix + player.name());
        }
        return names;
    }
}
