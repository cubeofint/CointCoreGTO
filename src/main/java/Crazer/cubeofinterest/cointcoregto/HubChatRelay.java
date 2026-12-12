package Crazer.cubeofinterest.cointcoregto;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** One single-writer node per Hub ID and node ID. No JDBC work runs on the tick thread. */
final class HubChatRelay implements AutoCloseable {
    enum Channel { GLOBAL, TRADE }
    record Message(Channel channel, UUID sender, String plain, String json) {}
    private record Pending(UUID id, long queuedAt, Message message) {}
    interface Database { Connection open() throws SQLException; }

    private final String hub;
    private final String node;
    private final Set<String> peers;
    private final Database database;
    private final Consumer<Message> receive;
    private final Consumer<Exception> warn;
    private final ArrayBlockingQueue<Pending> queue = new ArrayBlockingQueue<>(128);
    private final Map<String, Long> cursors = new HashMap<>();
    private final Thread worker;
    private volatile boolean closed;
    private volatile boolean ready;
    private long nextCleanup;
    private long nextWarning;

    HubChatRelay(String hub, String node, Set<String> nodes, Database database,
                 Consumer<Message> receive, Consumer<Exception> warn) {
        this.hub = hub;
        this.node = node;
        if (!nodes.contains(node) || !nodes.contains(hub)) throw new IllegalArgumentException("Invalid Hub chat group");
        this.peers = nodes.stream().filter(id -> !id.equals(node)).collect(java.util.stream.Collectors.toUnmodifiableSet());
        this.database = database;
        this.receive = receive;
        this.warn = warn;
        worker = new Thread(this::run, "Coint-HubChat-" + node);
        worker.setDaemon(true);
    }

    void start() {
        worker.start();
    }

    boolean ready() {
        return ready;
    }

    boolean publish(Message message) {
        if (closed || message.plain().isBlank() || message.plain().length() > 8192) return false;
        // Very large item NBT must never keep later messages from reaching other nodes.
        if (message.json() != null && message.json().length() > 65536) {
            message = new Message(message.channel(), message.sender(), message.plain(), null);
        }
        return queue.offer(new Pending(UUID.randomUUID(), System.nanoTime(), message));
    }

    private void run() {
        while (!closed) {
            try (Connection db = database.open()) {
                initialize(db);
                ready = true;
                while (!closed) {
                    for (int n = 0; n < 32 && !queue.isEmpty(); n++) {
                        Pending pending = queue.element();
                        if (System.nanoTime() - pending.queuedAt() < TimeUnit.SECONDS.toNanos(15)) {
                            insert(db, pending);
                        }
                        queue.remove();
                    }
                    for (String peer : peers) read(db, peer);
                    if (System.currentTimeMillis() >= nextCleanup) {
                        nextCleanup = System.currentTimeMillis() + 60000L;
                        try (PreparedStatement sql = db.prepareStatement("""
                                DELETE FROM coint_gto_hub_chat WHERE hub_id = ?
                                AND created_at < CURRENT_TIMESTAMP(3) - INTERVAL 2 MINUTE LIMIT 4096
                                """)) {
                            sql.setString(1, hub);
                            sql.executeUpdate();
                        }
                    }
                    if (queue.isEmpty()) Thread.sleep(300);
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            } catch (SQLException | RuntimeException failure) {
                ready = false;
                if (closed) return;
                if (System.currentTimeMillis() >= nextWarning) {
                    nextWarning = System.currentTimeMillis() + 30000L;
                    warn.accept(failure);
                }
                try {
                    Thread.sleep(2000L);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    return;
                }
            } finally {
                ready = false;
            }
        }
    }

    private void initialize(Connection db) throws SQLException {
        try (Statement sql = db.createStatement()) {
            sql.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_chat (
                        seq BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                        hub_id VARCHAR(64) NOT NULL,
                        origin_node VARCHAR(64) NOT NULL,
                        message_id CHAR(36) NOT NULL UNIQUE,
                        channel VARCHAR(8) NOT NULL,
                        sender CHAR(36) NOT NULL,
                        plain_text TEXT NOT NULL,
                        component_json MEDIUMTEXT,
                        created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        INDEX chat_peer (hub_id, origin_node, seq),
                        INDEX chat_cleanup (hub_id, created_at)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
        }
        // Start at the current tail once. A transient reconnect keeps our previous positions.
        if (!cursors.isEmpty()) return;
        try (PreparedStatement sql = db.prepareStatement("SELECT COALESCE(MAX(seq),0) FROM coint_gto_hub_chat WHERE hub_id=?")) {
            sql.setString(1, hub);
            try (ResultSet rs = sql.executeQuery()) {
                rs.next();
                long tail = rs.getLong(1);
                for (String peer : peers) cursors.put(peer, tail);
            }
        }
    }

    private void insert(Connection db, Pending pending) throws SQLException {
        // Retrying an insert after a lost acknowledgement must not create another line in chat.
        try (PreparedStatement sql = db.prepareStatement("""
                INSERT INTO coint_gto_hub_chat (hub_id, origin_node, message_id, channel, sender, plain_text, component_json)
                VALUES (?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE message_id=message_id
                """)) {
            Message message = pending.message();
            sql.setString(1, hub);
            sql.setString(2, node);
            sql.setString(3, pending.id().toString());
            sql.setString(4, message.channel().name());
            sql.setString(5, message.sender().toString());
            sql.setString(6, message.plain());
            sql.setString(7, message.json());
            sql.executeUpdate();
        }
    }

    private void read(Connection db, String peer) throws SQLException {
        // Different nodes can commit auto-increment IDs in different orders.
        try (PreparedStatement sql = db.prepareStatement("""
                SELECT seq, channel, sender, plain_text, component_json FROM coint_gto_hub_chat
                WHERE hub_id=? AND origin_node=? AND seq>?
                  AND created_at >= CURRENT_TIMESTAMP(3) - INTERVAL 30 SECOND ORDER BY seq LIMIT 64
                """)) {
            sql.setString(1, hub);
            sql.setString(2, peer);
            sql.setLong(3, cursors.get(peer));
            try (ResultSet rs = sql.executeQuery()) {
                while (!closed && rs.next()) {
                    cursors.put(peer, rs.getLong(1));
                    String channel = rs.getString(2);
                    if (!"GLOBAL".equals(channel) && !"TRADE".equals(channel)) continue;
                    UUID sender;
                    try {
                        sender = UUID.fromString(rs.getString(3));
                    } catch (IllegalArgumentException invalid) {
                        continue;
                    }
                    receive.accept(new Message(Channel.valueOf(channel), sender, rs.getString(4), rs.getString(5)));
                }
            }
        }
    }

    @Override public void close() {
        closed = true;
        worker.interrupt();
    }
}
