package Crazer.cubeofinterest.cointcoregto;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

import java.util.BitSet;

import static Crazer.cubeofinterest.cointcoregto.HubReactorLaunch.DURATION;

/** Read-only projection of the installed Aurora. No second progress counter to save or migrate. */
public record HubOrbitPower(int circuits, int ignitionMs) {
    public static final HubOrbitPower OFFLINE = new HubOrbitPower(-1, -1);
    public static final HubOrbitPower ONLINE = new HubOrbitPower(9, DURATION);
    public static final int FLASH = 13_000;

    public HubOrbitPower {
        if (circuits < -1 || circuits > 9 || ignitionMs < -1 || ignitionMs > DURATION
                || ignitionMs >= 0 && circuits < 8 || (circuits == 9) != (ignitionMs == DURATION))
            throw new IllegalArgumentException("Invalid station circuit state");
    }

    static HubOrbitPower installed(HubReactorShell shell, BitSet owned, int launch) {
        if (shell != HubReactorShell.AURORA && shell != HubReactorShell.AURORA_INDUSTRIAL) return OFFLINE;
        // The blueprint is ordered by course. A hole in either half holds the whole circuit open.
        int gap = owned.nextClearBit(0);
        if (gap >= shell.parts.size()) return launch >= DURATION ? ONLINE : new HubOrbitPower(8, launch);
        int threshold = shell.parts.get(gap).threshold();
        int count = 0;
        while (count < 8 && threshold > HubReactorPhase.boundary(count + 1)) count++;
        return new HubOrbitPower(count, -1);
    }

    static HubOrbitPower orbit(HubReactorBuildView view, HubReactorPlan reactor) {
        if (view.phase() == HubReactorBuildView.Phase.REMOVING) return OFFLINE;
        int at = switch (view.phase()) {
            case ONLINE -> DURATION;
            case IGNITION -> reactor != null && reactor.launch != null ? Math.max(0, reactor.launch.position()) : 0;
            default -> -1;
        };
        return installed(HubReactorShell.saved(view.layout()), view.owned(), at);
    }

    void encode(FriendlyByteBuf buf) {
        buf.writeByte(circuits).writeShort(ignitionMs);
    }

    static HubOrbitPower decode(FriendlyByteBuf buf) {
        if (buf.readableBytes() != 3) throw new DecoderException("Invalid station power length");
        try { return new HubOrbitPower(buf.readByte(), buf.readShort()); }
        catch (IllegalArgumentException ex) { throw new DecoderException("Invalid station power", ex); }
    }
}
