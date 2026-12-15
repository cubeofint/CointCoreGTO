package Crazer.cubeofinterest.cointcoregto;

import java.nio.ByteBuffer;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.UUID;

/** One transient display row per hub. The authoritative mask and all block writes stay in SavedData. */
final class HubReactorBuildStore {
    static final int TTL_MS=14_000, MAX_BYTES=5100;
    private static final byte COMPACT=1, WIDE=2;
    static final int HEADER_BYTES=29+4*Integer.BYTES, MAX_HEADER_BYTES=29+4*Long.BYTES;

    // Replays embed the same versioned header, followed by cell deltas instead of a mask.
    static int headerBytes(byte version) {
        return switch (version) {
            case COMPACT -> HEADER_BYTES;
            case WIDE -> MAX_HEADER_BYTES;
            default -> throw new IllegalArgumentException("Invalid construction payload version");
        };
    }

    record Sample(HubReactorBuildView view,long ageMs) {}
    private final String hub;
    private final HubReactorStore.Connections connections;
    private boolean ready;

    HubReactorBuildStore(String hub,HubReactorStore.Connections connections) {
        this.hub=hub;
        this.connections=connections;
    }

    private void initialize(Connection db) throws SQLException {
        if (ready) return;
        try (var s=db.createStatement()) {
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_project_build_view (
                        hub_id VARCHAR(64) PRIMARY KEY, run_id CHAR(36) NOT NULL,
                        payload VARBINARY(5100) NOT NULL,
                        updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                    ) ENGINE=InnoDB
                    """);
        }
        ready=true;
    }

    static byte[] encode(HubReactorBuildView view) {
        byte[] mask=view.owned().toByteArray();
        // Keep small frames byte-for-byte compatible: a single replay can have 1,800 of them.
        byte version=compact(view.normalSupply()) && compact(view.expertSupply()) ? COMPACT : WIDE;
        ByteBuffer b=ByteBuffer.allocate(headerBytes(version)+mask.length);
        b.put(version).putInt(view.layout()).put((byte)view.phase().ordinal()).put((byte)(view.demo()?1:0))
                .putLong(view.now()).putShort((short)view.normal()).putShort((short)view.expert()).putShort((short)view.funded());
        for (int target:view.targets()) b.putShort((short)(target+1));
        writeSupplies(b,version,view.normalSupply());
        writeSupplies(b,version,view.expertSupply());
        return b.put(mask).array();
    }

    private static boolean compact(HubReactorBuildView.Supplies data) {
        return data.items()<=Integer.MAX_VALUE && data.fluid()<=Integer.MAX_VALUE;
    }

    private static void writeSupplies(ByteBuffer b,byte version,HubReactorBuildView.Supplies data) {
        if (version==COMPACT) b.putInt(Math.toIntExact(data.items())).putInt(Math.toIntExact(data.fluid()));
        else b.putLong(data.items()).putLong(data.fluid());
    }

    static HubReactorBuildView decode(byte[] payload) {
        if (payload.length==0 || payload.length>MAX_BYTES || payload.length<headerBytes(payload[0]))
            throw new IllegalArgumentException("Invalid construction payload");
        var b=ByteBuffer.wrap(payload);
        byte version=b.get();
        int layout=b.getInt(), phase=Byte.toUnsignedInt(b.get()), demo=Byte.toUnsignedInt(b.get());
        var phases=HubReactorBuildView.Phase.values();
        if (phase>=phases.length || demo>1) throw new IllegalArgumentException("Invalid build phase");
        long now=b.getLong();
        int normal=b.getShort(), expert=b.getShort(), funded=Short.toUnsignedInt(b.getShort());
        var targets=new ArrayList<Integer>(4);
        for (int i=0;i<4;i++) targets.add(Short.toUnsignedInt(b.getShort())-1);
        var a=readSupplies(b,version);
        var e=readSupplies(b,version);
        return new HubReactorBuildView(layout,phases[phase],demo!=0,now,normal,expert,funded,BitSet.valueOf(b),targets,a,e);
    }

    private static HubReactorBuildView.Supplies readSupplies(ByteBuffer b,byte version) {
        return version==COMPACT ? new HubReactorBuildView.Supplies(b.getInt(),b.getInt())
                : new HubReactorBuildView.Supplies(b.getLong(),b.getLong());
    }

    void publish(UUID run,HubReactorBuildView view,long capturedNanos) throws SQLException {
        try (var db=connections.open()) {
            initialize(db);
            try (var p=db.prepareStatement("""
                    INSERT INTO coint_gto_project_build_view (hub_id,run_id,payload,updated_at)
                    VALUES (?,?,?,TIMESTAMPADD(MICROSECOND,?,CURRENT_TIMESTAMP(3)))
                    ON DUPLICATE KEY UPDATE run_id=VALUES(run_id),payload=VALUES(payload),updated_at=VALUES(updated_at)
                    """)) {
                long delay=Math.max(0,(System.nanoTime()-capturedNanos)/1_000_000);
                if (delay>=5000) return;
                p.setString(1,hub);
                p.setString(2,run.toString());
                p.setBytes(3,encode(view));
                p.setLong(4,-1000L*delay);
                p.executeUpdate();
            }
        }
    }

    Sample read(UUID run) throws SQLException {
        try (var db=connections.open()) {
            initialize(db);
            try (var p=db.prepareStatement("""
                    SELECT payload,TIMESTAMPDIFF(MICROSECOND,updated_at,CURRENT_TIMESTAMP(3)) DIV 1000
                    FROM coint_gto_project_build_view WHERE hub_id=? AND run_id=?
                    """)) {
                p.setString(1,hub);
                p.setString(2,run.toString());
                try (var r=p.executeQuery()) {
                    if (!r.next()) return null;
                    long age=r.getLong(2);
                    if (age<0 || age>=TTL_MS) return null;
                    try { return new Sample(decode(r.getBytes(1)),age); }
                    catch (IllegalArgumentException invalid) { return null; }
                }
            }
        }
    }
}
