package Crazer.cubeofinterest.cointcoregto;

import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.zip.Deflater;

/** Build a public title-screen snapshot on the server thread. A ping only reads the cached string. */
final class HubReactorMenu {
    private record Snapshot(UUID run, String marker) {}
    private volatile Snapshot current;
    private HubReactorShell shell;
    private int[] order;
    private String geometry;
    private BitSet last;
    private String payload;

    String marker(UUID run) {
        Snapshot snapshot = current;
        return snapshot != null && snapshot.run.equals(run) ? snapshot.marker : null;
    }

    // Only non-air cells, in Y/Z/X order. Geometry is independent of build order, rotation and XTones.
    private static int key(HubReactorBlueprint.Part p) {
        return (p.y() * 64 + p.z() + 32) * 64 + p.x() + 32;
    }

    void publish(UUID run, HubReactorBuildView view) {
        var layout = HubReactorShell.saved(view.layout());
        if (layout == null) {
            current = null;
            return;
        }
        if (layout != shell) {
            shell = layout;
            order = IntStream.range(0, shell.parts.size()).boxed()
                    .sorted(Comparator.comparingInt(i -> key(shell.parts.get(i))))
                    .mapToInt(Integer::intValue).toArray();
            int[] keys = Arrays.stream(order).map(i -> key(shell.parts.get(i))).toArray();
            geometry = Integer.toHexString(Arrays.hashCode(keys));
            last = null;
        }
        var owned = view.owned();
        if (!owned.equals(last)) {
            var visible = new BitSet(order.length);
            for (int i = 0; i < order.length; i++) if (owned.get(order[i])) visible.set(i);
            payload = pack(visible);
            last = owned;
        }
        String state = switch (view.phase()) {
            case ONLINE -> "live";
            case ASSEMBLED, IGNITION -> "waiting";
            case PAUSED -> "paused";
            case REMOVING -> "removing";
            default -> "building";
        };
        current = new Snapshot(run, "coint:reactor:2:" + geometry + ":" + state
                + (view.demo() ? ":demo:" : ":full:") + payload);
    }

    private static String pack(BitSet blocks) {
        byte[] raw = blocks.toByteArray();
        var zip = new Deflater(Deflater.BEST_SPEED);
        try {
            zip.setInput(raw);
            zip.finish();
            // The largest supported hull has 23,955 cells (2,995 bytes before compression).
            byte[] result = new byte[raw.length + 64];
            int length = zip.deflate(result);
            if (!zip.finished()) throw new IllegalStateException("Oversized reactor mask");
            return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(result, length));
        } finally {
            zip.end();
        }
    }
}
