package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.HubNetwork.Phase;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/** The lobby tracks routes and heartbeats independently of gameplay transfers. */
final class HubStore {
    static final int MAX_NODES = 64;
    private static final int LEASE_MS = 20_000;
    private static final int ACCESS_LEASE_MS = 90_000;
    private static final int JOIN_MS = 45_000;
    private static final String NOW = "CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000 AS SIGNED)";
    private static final String SELECT_NODE = "SELECT node_id, display_name, address, players, slots, tps10, "
            + "CASE WHEN seen_ms <= " + NOW + " - " + LEASE_MS + " THEN 'OFFLINE' ELSE phase END AS live_phase "
            + "FROM coint_gto_hub_nodes WHERE hub_id = ?";
    private static final String EFFECTIVE_LOOK = "CASE WHEN w.revision > w.applied THEN w.desired ELSE c.worn END";

    record Node(String id, String name, String address, int players, Phase phase, int slots, int tps10) {}
    record Home(String node, boolean waiting) {}
    record View(List<Node> nodes, Map<UUID, Home> homes, Set<UUID> expertAccess) {}
    record Status(Phase phase, int players, int slots, int tps10) {}
    record ExpertGrant(long expiresMs, long reservedUntilMs, long eventsUntilMs) {
        ExpertGrant(long expiresMs, long reservedUntilMs) {
            this(expiresMs, reservedUntilMs, 0);
        }

        boolean eventsAt(long now) {
            return expiresMs > now && eventsUntilMs > now;
        }

        ExpertGrant merge(ExpertGrant other) {
            return new ExpertGrant(Math.max(expiresMs, other.expiresMs), Math.max(reservedUntilMs, other.reservedUntilMs),
                    Math.max(eventsUntilMs, other.eventsUntilMs));
        }
    }
    record Wardrobe(HubWardrobe.Catalog catalog, String look) {}
    record WardrobeEdit(long revision, String look) {}

    static final class Unavailable extends Exception {
        Unavailable(String text) {
            super(text);
        }
    }

    private final ClusterConfig cluster;
    private final HubConfig.Settings settings;
    private final String instance = UUID.randomUUID().toString();
    private boolean initialized;
    private boolean cosmeticsInitialized;
    private boolean rewardsInitialized;
    private boolean casesInitialized;

    HubStore(ClusterConfig cluster, HubConfig.Settings settings) {
        this.cluster = cluster;
        this.settings = settings;
    }

    static Connection connect(ClusterConfig cluster) throws SQLException {
        MysqlDriver.ensureLoaded();
        Properties credentials = new Properties();
        credentials.setProperty("user", cluster.username());
        credentials.setProperty("password", cluster.password());
        credentials.setProperty("connectTimeout", "4000");
        credentials.setProperty("socketTimeout", "6000");
        return DriverManager.getConnection(cluster.jdbcUrl(), credentials);
    }

    Connection open() throws SQLException {
        Connection connection = connect(cluster);
        if (initialized) return connection;
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_nodes (
                        hub_id VARCHAR(64) NOT NULL,
                        node_id VARCHAR(64) NOT NULL,
                        display_name VARCHAR(64) NOT NULL,
                        address VARCHAR(255) NOT NULL,
                        instance_id CHAR(36) NOT NULL,
                        phase VARCHAR(12) NOT NULL,
                        players INT NOT NULL,
                        slots INT NOT NULL DEFAULT 0,
                        tps10 INT NOT NULL DEFAULT 0,
                        seen_ms BIGINT NOT NULL,
                        PRIMARY KEY (hub_id, node_id)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            addColumn(connection, statement, "coint_gto_hub_nodes", "slots", "INT NOT NULL DEFAULT 0");
            addColumn(connection, statement, "coint_gto_hub_nodes", "tps10", "INT NOT NULL DEFAULT 0");
            addColumn(connection, statement, "coint_gto_hub_nodes", "tab_json", "MEDIUMTEXT NULL");
            addColumn(connection, statement, "coint_gto_hub_nodes", "tab_ms", "BIGINT NOT NULL DEFAULT 0");
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_homes (
                        hub_id VARCHAR(64) NOT NULL,
                        player_uuid CHAR(36) NOT NULL,
                        node_id VARCHAR(64) NOT NULL,
                        waiting TINYINT NOT NULL,
                        PRIMARY KEY (hub_id, player_uuid)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_expert_access (
                        hub_id VARCHAR(64) NOT NULL,
                        player_uuid CHAR(36) NOT NULL,
                        expires_ms BIGINT NOT NULL,
                        reserved_until_ms BIGINT NOT NULL DEFAULT 0,
                        events_until_ms BIGINT NOT NULL DEFAULT 0,
                        PRIMARY KEY (hub_id, player_uuid)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            addColumn(connection, statement, "coint_gto_hub_expert_access", "reserved_until_ms", "BIGINT NOT NULL DEFAULT 0");
            addColumn(connection, statement, "coint_gto_hub_expert_access", "events_until_ms", "BIGINT NOT NULL DEFAULT 0");
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_arrivals (
                        hub_id VARCHAR(64) NOT NULL,
                        player_uuid CHAR(36) NOT NULL,
                        node_id VARCHAR(64) NOT NULL,
                        expires_ms BIGINT NOT NULL,
                        PRIMARY KEY (hub_id, player_uuid)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_expert_snapshot (
                        hub_id VARCHAR(64) NOT NULL PRIMARY KEY,
                        expires_ms BIGINT NOT NULL
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            HubTeamHistoryStore.initialize(statement);
            HubLoginStore.initialize(statement);
            initialized = true;
            return connection;
        } catch (SQLException failure) {
            try { connection.close(); } catch (SQLException close) { failure.addSuppressed(close); }
            throw failure;
        }
    }

    private static void addColumn(Connection connection, Statement statement, String table, String name, String definition)
            throws SQLException {
        try (ResultSet columns = connection.getMetaData().getColumns(connection.getCatalog(), null, table, name)) {
            if (columns.next()) return;
        }
        try {
            statement.executeUpdate("ALTER TABLE " + table + " ADD COLUMN " + name + " " + definition);
        } catch (SQLException simultaneousMigration) {
            if (!"42S21".equals(simultaneousMigration.getSQLState())) throw simultaneousMigration;
        }
    }

    private void initializeCosmetics(Connection connection) throws SQLException {
        if (cosmeticsInitialized) return;
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_cosmetics (
                        hub_id VARCHAR(64) NOT NULL,
                        player_uuid CHAR(36) NOT NULL,
                        node_id VARCHAR(64) NOT NULL,
                        worn VARCHAR(4096) NOT NULL,
                        PRIMARY KEY (hub_id, player_uuid, node_id)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_wardrobe (
                        hub_id VARCHAR(64) NOT NULL,
                        player_uuid CHAR(36) NOT NULL,
                        node_id VARCHAR(64) NOT NULL,
                        catalog MEDIUMTEXT NOT NULL,
                        desired VARCHAR(4096),
                        revision BIGINT NOT NULL DEFAULT 0,
                        applied BIGINT NOT NULL DEFAULT 0,
                        PRIMARY KEY (hub_id, player_uuid, node_id)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
        }
        cosmeticsInitialized = true;
    }

    void publishCosmetics(Map<UUID, String> changes) throws SQLException {
        if (changes.isEmpty()) return;
        try (Connection connection = open()) {
            initializeCosmetics(connection);
            writeCosmetics(connection, changes);
        }
    }

    private void writeCosmetics(Connection connection, Map<UUID, String> changes) throws SQLException {
        try (PreparedStatement write = connection.prepareStatement("""
                INSERT INTO coint_gto_hub_cosmetics (hub_id, player_uuid, node_id, worn)
                VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE worn = VALUES(worn)
                """)) {
            for (var entry : changes.entrySet()) {
                wardrobeKey(write, entry.getKey(), settings.node());
                write.setString(4, entry.getValue());
                write.addBatch();
            }
            write.executeBatch();
        }
    }

    Map<UUID, String> readCosmetics(Map<UUID, String> profiles) throws SQLException {
        if (profiles.isEmpty()) return Map.of();
        String marks = String.join(",", Collections.nCopies(profiles.size(), "?"));
        Map<UUID, String> worn = new HashMap<>();
        try (Connection connection = open()) {
            initializeCosmetics(connection);
            try (PreparedStatement read = connection.prepareStatement("""
                    SELECT player_uuid, node_id, %s FROM coint_gto_hub_cosmetics c
                    LEFT JOIN coint_gto_hub_wardrobe w USING (hub_id, player_uuid, node_id)
                    WHERE hub_id = ? AND player_uuid IN (%s)
                    """.formatted(EFFECTIVE_LOOK, marks))) {
                read.setString(1, settings.hub());
                int index = 2;
                for (UUID uuid : profiles.keySet()) read.setString(index++, uuid.toString());
                try (ResultSet rows = read.executeQuery()) {
                    while (rows.next()) {
                        UUID uuid = UUID.fromString(rows.getString(1));
                        if (rows.getString(2).equals(profiles.get(uuid))) {
                            worn.put(uuid, rows.getString(3));
                        }
                    }
                }
            }
        }
        return worn;
    }

    void publishWardrobes(Map<UUID, String> catalogs) throws SQLException {
        if (catalogs.isEmpty()) return;
        try (Connection connection = open()) {
            initializeCosmetics(connection);
            try (PreparedStatement write = connection.prepareStatement("""
                    INSERT INTO coint_gto_hub_wardrobe (hub_id, player_uuid, node_id, catalog)
                    VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE catalog = VALUES(catalog)
                    """)) {
                for (var entry : catalogs.entrySet()) {
                    wardrobeKey(write, entry.getKey(), settings.node());
                    write.setString(4, entry.getValue());
                    write.addBatch();
                }
                write.executeBatch();
            }
        }
    }

    Wardrobe wardrobe(UUID player, String profile, HubWardrobeNetwork.Request request,
                      HubRewardAccess.Snapshot rewards) throws SQLException, Unavailable {
        Map<String, HubWardrobe.Choice> purchased = rewards.cosmetics(player, System.currentTimeMillis());
        try (Connection connection = open()) {
            initializeCosmetics(connection);
            String node = requestedGameDestination(settings, homes(connection, Set.of(player)).get(player), "home", profile,
                    activeAccess(connection, Set.of(player)).contains(player));
            boolean edit = request.action() != HubWardrobeNetwork.Action.OPEN && request.action() != HubWardrobeNetwork.Action.REFRESH;
            if (edit) connection.setAutoCommit(false);
            try {
                Wardrobe wardrobe = readWardrobe(connection, player, node, edit);
                boolean first = wardrobe == null;
                if (!purchased.isEmpty()) {
                    if (first) wardrobe = new Wardrobe(HubWardrobe.Catalog.EMPTY, HubCosmeticLook.EMPTY);
                    Map<String, HubWardrobe.Choice> all = new HashMap<>(purchased);
                    all.putAll(wardrobe.catalog().choices());
                    wardrobe = new Wardrobe(new HubWardrobe.Catalog(wardrobe.catalog().medals(), all), wardrobe.look());
                }
                if (!edit) return wardrobe;
                if (wardrobe == null) {
                    throw new Unavailable("Зайдите на игровой сервер этого профиля, чтобы загрузить коллекцию косметики.");
                }
                String look = wardrobe.catalog().edit(wardrobe.look(), request);
                if (!look.equals(wardrobe.look())) {
                    if (first) {
                        try (PreparedStatement create = connection.prepareStatement("""
                                INSERT INTO coint_gto_hub_wardrobe (hub_id, player_uuid, node_id, catalog)
                                VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE catalog = catalog
                                """)) {
                            wardrobeKey(create, player, node);
                            create.setString(4, HubWardrobe.Catalog.EMPTY.encode());
                            create.executeUpdate();
                        }
                    }
                    try (PreparedStatement update = connection.prepareStatement("""
                            UPDATE coint_gto_hub_wardrobe SET revision = revision + 1, desired = ?
                            WHERE hub_id = ? AND player_uuid = ? AND node_id = ?
                            """)) {
                        update.setString(1, look);
                        update.setString(2, settings.hub());
                        update.setString(3, player.toString());
                        update.setString(4, node);
                        update.executeUpdate();
                    }
                }
                connection.commit();
                return new Wardrobe(wardrobe.catalog(), look);
            } catch (SQLException | Unavailable | RuntimeException error) {
                if (edit) {
                    try { connection.rollback(); } catch (SQLException rollback) { error.addSuppressed(rollback); }
                }
                throw error;
            }
        }
    }

    HubCases.Exchange exchangeCases(String mode, HubCases.Report report, boolean relay) throws SQLException {
        try (Connection connection = open()) {
            if (!casesInitialized) {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("""
                            CREATE TABLE IF NOT EXISTS coint_gto_hub_case_mail (
                                hub_id VARCHAR(64) NOT NULL,
                                channel VARCHAR(12) NOT NULL,
                                payload MEDIUMTEXT NOT NULL,
                                seen_ms BIGINT NOT NULL,
                                PRIMARY KEY (hub_id, channel)
                            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                            """);
                }
                casesInitialized = true;
            }
            writeCaseMail(connection, mode, report);
            Map<String, HubCases.Report> modes = new HashMap<>();
            HubCases.Reply reply = null;
            try (PreparedStatement read = connection.prepareStatement(
                    "SELECT channel, payload FROM coint_gto_hub_case_mail WHERE hub_id = ? AND seen_ms > "
                            + NOW + " - 45000" + (relay ? "" : " AND channel = 'reply'"))) {
                read.setString(1, settings.hub());
                try (ResultSet rows = read.executeQuery()) {
                    while (rows.next()) {
                        String channel = rows.getString(1);
                        if ("reply".equals(channel)) {
                            reply = HubCases.JSON.fromJson(rows.getString(2), HubCases.Reply.class);
                        } else if ("normal".equals(channel) || "expert".equals(channel)) {
                            modes.put(channel, HubCases.JSON.fromJson(rows.getString(2), HubCases.Report.class));
                        }
                    }
                }
            }
            return new HubCases.Exchange(modes, reply);
        }
    }

    void publishCases(HubCases.Reply reply) throws SQLException {
        try (Connection connection = open()) {
            writeCaseMail(connection, "reply", reply);
        }
    }

    private void writeCaseMail(Connection connection, String channel, Object payload) throws SQLException {
        try (PreparedStatement write = connection.prepareStatement(
                "INSERT INTO coint_gto_hub_case_mail (hub_id, channel, payload, seen_ms) VALUES (?, ?, ?, " + NOW
                        + ") ON DUPLICATE KEY UPDATE payload = VALUES(payload), seen_ms = VALUES(seen_ms)")) {
            write.setString(1, settings.hub());
            write.setString(2, channel);
            write.setString(3, HubCases.JSON.toJson(payload));
            write.executeUpdate();
        }
    }

    HubRewardAccess.Snapshot rewardSnapshot(String revision) throws SQLException {
        try (Connection connection = open()) {
            initializeRewards(connection);
            try (PreparedStatement read = connection.prepareStatement("""
                    SELECT revision, payload FROM coint_gto_hub_reward_access WHERE hub_id = ? AND revision <> ?
                    """)) {
                read.setString(1, settings.hub());
                read.setString(2, revision);
                try (ResultSet row = read.executeQuery()) {
                    return row.next() ? HubRewardAccess.Snapshot.decode(row.getString(1), row.getString(2)) : null;
                }
            }
        }
    }

    HubRewardAccess.Snapshot publishRewardSnapshot(String payload) throws Exception {
        String revision = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(payload.getBytes(StandardCharsets.UTF_8)));
        HubRewardAccess.Snapshot snapshot = HubRewardAccess.Snapshot.decode(revision, payload);
        try (Connection connection = open()) {
            initializeRewards(connection);
            try (PreparedStatement write = connection.prepareStatement("""
                    INSERT INTO coint_gto_hub_reward_access (hub_id, revision, payload) VALUES (?, ?, ?)
                    ON DUPLICATE KEY UPDATE payload = IF(revision = VALUES(revision), payload, VALUES(payload)),
                    revision = VALUES(revision)
                    """)) {
                write.setString(1, settings.hub());
                write.setString(2, revision);
                write.setString(3, payload);
                write.executeUpdate();
            }
        }
        return snapshot;
    }

    private void initializeRewards(Connection connection) throws SQLException {
        if (rewardsInitialized) return;
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS coint_gto_hub_reward_access (
                        hub_id VARCHAR(64) NOT NULL PRIMARY KEY,
                        revision CHAR(64) NOT NULL,
                        payload LONGTEXT NOT NULL
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
        }
        rewardsInitialized = true;
    }

    private Wardrobe readWardrobe(Connection connection, UUID player, String node, boolean lock) throws SQLException {
        try (PreparedStatement read = connection.prepareStatement("""
                SELECT w.catalog, COALESCE(%s, '{}') FROM coint_gto_hub_wardrobe w
                LEFT JOIN coint_gto_hub_cosmetics c USING (hub_id, player_uuid, node_id)
                WHERE hub_id = ? AND player_uuid = ? AND node_id = ?
                """.formatted(EFFECTIVE_LOOK) + (lock ? "FOR UPDATE" : ""))) {
            wardrobeKey(read, player, node);
            try (ResultSet rows = read.executeQuery()) {
                if (rows.next()) return new Wardrobe(HubWardrobe.Catalog.decode(rows.getString(1)), rows.getString(2));
            }
        }
        return null;
    }

    WardrobeEdit readWardrobeEdit(UUID player, long localRevision) throws SQLException {
        try (Connection connection = open()) {
            initializeCosmetics(connection);
            try (PreparedStatement read = connection.prepareStatement("""
                    SELECT revision, desired FROM coint_gto_hub_wardrobe
                    WHERE hub_id = ? AND player_uuid = ? AND node_id = ?
                        AND (revision > ? OR (revision = ? AND applied < revision))
                    """)) {
                wardrobeKey(read, player, settings.node());
                read.setLong(4, localRevision);
                read.setLong(5, localRevision);
                try (ResultSet rows = read.executeQuery()) {
                    return rows.next() ? new WardrobeEdit(rows.getLong(1), rows.getString(2)) : null;
                }
            }
        }
    }

    void completeWardrobe(UUID player, long revision, String look) throws SQLException {
        try (Connection connection = open()) {
            initializeCosmetics(connection);
            connection.setAutoCommit(false);
            try (PreparedStatement write = connection.prepareStatement("""
                    UPDATE coint_gto_hub_wardrobe SET applied = ?, desired = ?
                    WHERE hub_id = ? AND player_uuid = ? AND node_id = ? AND revision = ?
                    """)) {
                write.setLong(1, revision);
                write.setString(2, look);
                write.setString(3, settings.hub());
                write.setString(4, player.toString());
                write.setString(5, settings.node());
                write.setLong(6, revision);
                if (write.executeUpdate() > 0) writeCosmetics(connection, Map.of(player, look));
                connection.commit();
            } catch (SQLException error) {
                try { connection.rollback(); } catch (SQLException rollback) { error.addSuppressed(rollback); }
                throw error;
            }
        }
    }

    private void wardrobeKey(PreparedStatement statement, UUID player, String node) throws SQLException {
        statement.setString(1, settings.hub());
        statement.setString(2, player.toString());
        statement.setString(3, node);
    }

    void heartbeat(Status status) throws SQLException {
        try (Connection connection = open()) {
            heartbeat(connection, status);
        }
    }

    HubRoster exchangeRoster(HubRoster.Node local) throws SQLException {
        try (Connection connection = open(); PreparedStatement write = connection.prepareStatement("""
                UPDATE coint_gto_hub_nodes SET tab_json = ?, tab_ms = %s
                WHERE hub_id = ? AND node_id = ? AND instance_id = ? AND phase <> 'OFFLINE'
                """.formatted(NOW)); PreparedStatement read = connection.prepareStatement("""
                SELECT tab_json FROM coint_gto_hub_nodes WHERE hub_id = ? AND phase <> 'OFFLINE'
                AND LEAST(seen_ms, tab_ms) > %s - %d AND tab_json IS NOT NULL ORDER BY tab_ms DESC, node_id
                """.formatted(NOW, LEASE_MS))) {
            write.setString(1, HubRoster.json(local));
            write.setString(2, settings.hub());
            write.setString(3, settings.node());
            write.setString(4, instance);
            write.executeUpdate();
            read.setString(1, settings.hub());
            List<HubRoster.Node> nodes = new ArrayList<>();
            try (ResultSet rs = read.executeQuery()) {
                while (rs.next()) nodes.add(HubRoster.parse(rs.getString(1)));
            }
            return HubRoster.merge(nodes);
        }
    }

    private void heartbeat(Connection connection, Status status) throws SQLException {
        // A live process keeps its node ID until it stops or its heartbeat expires.
        try (PreparedStatement update = connection.prepareStatement("""
                UPDATE coint_gto_hub_nodes SET display_name = ?, address = ?, instance_id = ?, phase = ?,
                    players = ?, slots = ?, tps10 = ?, seen_ms = GREATEST(seen_ms + 1, %s)
                WHERE hub_id = ? AND node_id = ?
                    AND (instance_id = ? OR phase = 'OFFLINE' OR seen_ms <= %s - %d)
                """.formatted(NOW, NOW, LEASE_MS))) {
            update.setString(1, settings.name());
            update.setString(2, settings.address());
            update.setString(3, instance);
            update.setString(4, status.phase().name());
            update.setInt(5, status.players());
            update.setInt(6, status.slots());
            update.setInt(7, status.tps10());
            update.setString(8, settings.hub());
            update.setString(9, settings.node());
            update.setString(10, instance);
            if (update.executeUpdate() > 0) return;
        }
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT IGNORE INTO coint_gto_hub_nodes
                    (hub_id, node_id, display_name, address, instance_id, phase, players, slots, tps10, seen_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, %s)
                """.formatted(NOW))) {
            insert.setString(1, settings.hub());
            insert.setString(2, settings.node());
            insert.setString(3, settings.name());
            insert.setString(4, settings.address());
            insert.setString(5, instance);
            insert.setString(6, status.phase().name());
            insert.setInt(7, status.players());
            insert.setInt(8, status.slots());
            insert.setInt(9, status.tps10());
            if (insert.executeUpdate() == 0) throw new SQLException("Another running server is using node ID " + settings.node());
        }
    }

    private void requireLease(Connection connection) throws SQLException, Unavailable {
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT 1 FROM coint_gto_hub_nodes
                WHERE hub_id = ? AND node_id = ? AND instance_id = ?
                    AND phase <> 'OFFLINE' AND seen_ms > %s - %d
                """.formatted(NOW, LEASE_MS))) {
            query.setString(1, settings.hub());
            query.setString(2, settings.node());
            query.setString(3, instance);
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) throw new Unavailable("Переход временно недоступен. Попробуйте ещё раз.");
            }
        }
    }

    void offline() throws SQLException {
        if (!initialized) return;
        try (Connection connection = open(); PreparedStatement update = connection.prepareStatement("""
                UPDATE coint_gto_hub_nodes SET phase = 'OFFLINE', players = 0, tab_json = NULL
                WHERE hub_id = ? AND node_id = ? AND instance_id = ?
                """)) {
            update.setString(1, settings.hub());
            update.setString(2, settings.node());
            update.setString(3, instance);
            update.executeUpdate();
        }
    }

    View view(Set<UUID> players) throws SQLException {
        try (Connection connection = open()) {
            Map<UUID, Home> homes = homes(connection, players);
            List<Node> nodes = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(SELECT_NODE + " ORDER BY node_id LIMIT " + MAX_NODES)) {
                statement.setString(1, settings.hub());
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) nodes.add(readNode(result));
                }
            }
            Set<UUID> expertAccess = settings.expert().isEmpty() ? Set.of() : activeAccess(connection, players);
            return new View(List.copyOf(nodes), homes, expertAccess);
        }
    }

    Node toHub(Set<UUID> players, Status status) throws SQLException, Unavailable {
        try (Connection connection = open()) {
            // Going to the lobby is allowed during a restart even if the gameplay cluster is disabled.
            boolean restart = status.phase() == Phase.RESTARTING;
            if (restart) heartbeat(connection, status);
            else requireLease(connection);
            Node target = find(connection, settings.hub());
            if (target == null || target.phase() != Phase.ONLINE) throw new Unavailable("Хаб сейчас недоступен.");
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO coint_gto_hub_homes (hub_id, player_uuid, node_id, waiting) VALUES (?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE node_id = VALUES(node_id), waiting = VALUES(waiting)
                        """)) {
                    for (UUID player : players) {
                        insert.setString(1, settings.hub());
                        insert.setString(2, player.toString());
                        insert.setString(3, settings.node());
                        insert.setBoolean(4, restart);
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
                connection.commit();
            } catch (SQLException failure) {
                try { connection.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
            return target;
        }
    }

    Node fromHub(UUID player, String requested, String profile) throws SQLException, Unavailable {
        try (Connection connection = open()) {
            requireLease(connection);
            var home = homes(connection, Set.of(player)).get(player);
            boolean allowed = settings.expert().isEmpty() || activeAccess(connection, Set.of(player)).contains(player);
            String id = requestedGameDestination(settings, home, requested, profile, allowed);
            Node target = find(connection, id);
            if (target == null || target.phase() != Phase.ONLINE)
                throw new Unavailable("Сервер " + id + " сейчас недоступен. Можно подождать на хабе.");
            if (settings.requireHubEntry()) issueArrival(connection, player, id);
            return target;
        }
    }

    static String gameDestination(HubConfig.Settings settings, Home home) {
        String id = home == null ? settings.defaultGame() : home.node();
        return settings.hub().equals(id) ? "" : id;
    }

    static String profileDestination(HubConfig.Settings settings, Home home, String profile) {
        if (!profile.isEmpty() && (settings.defaultGame().equals(profile) || settings.expertNode(profile))) return profile;
        return gameDestination(settings, home);
    }

    static String requestedGameDestination(HubConfig.Settings settings, Home home, String requested,
                                           String profile, boolean expertAllowed) throws Unavailable {
        String id = profileDestination(settings, home, profile);
        if (!"home".equals(requested) && !id.equals(requested)
                && (settings.expertNode(requested) || settings.defaultGame().equals(requested))) {
            throw new Unavailable("Запустите профиль для сервера " + requested + " через лаунчер.");
        }
        if (id.isEmpty()) throw new Unavailable("Игровой сервер для первого входа ещё не настроен.");
        if (!"home".equals(requested) && !id.equals(requested))
            throw new Unavailable("Ваш игровой сервер — " + id + ". Используйте /cointserver home.");
        if (settings.expertNode(id) && !expertAllowed)
            throw new Unavailable("Для входа в Expert нужна роль SG, проходка или допуск администрации.");
        return id;
    }

    private void issueArrival(Connection connection, UUID player, String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO coint_gto_hub_arrivals (hub_id, player_uuid, node_id, expires_ms) VALUES (?, ?, ?, %s + %d)
                ON DUPLICATE KEY UPDATE node_id = VALUES(node_id), expires_ms = VALUES(expires_ms)
                """.formatted(NOW, JOIN_MS))) {
            statement.setString(1, settings.hub());
            statement.setString(2, player.toString());
            statement.setString(3, id);
            statement.executeUpdate();
        }
    }

    ExpertGrant checkAdmission(UUID player) throws SQLException, Unavailable {
        try (Connection connection = open()) {
            return checkAdmission(connection, player);
        }
    }

    ExpertGrant checkAdmission(Connection connection, UUID player) throws SQLException, Unavailable {
        ExpertGrant grant = null;
        if (settings.expertNode(settings.node())) {
            grant = expertWhitelist(connection, player).get(player);
            if (grant == null) throw new Unavailable("Для входа в Expert нужна роль SG, проходка или допуск администрации.");
        }
        if (!settings.requireHubEntry()) return grant;
        try (PreparedStatement statement = connection.prepareStatement("""
                DELETE FROM coint_gto_hub_arrivals
                WHERE hub_id = ? AND player_uuid = ? AND node_id = ? AND expires_ms > %s
                """.formatted(NOW))) {
            statement.setString(1, settings.hub());
            statement.setString(2, player.toString());
            statement.setString(3, settings.node());
            if (statement.executeUpdate() == 0) throw new Unavailable("Войди через хаб GTO и выбери свой сервер в меню M.");
        }
        return grant;
    }

    Map<UUID, ExpertGrant> expertWhitelist() throws SQLException {
        try (Connection connection = open()) {
            return expertWhitelist(connection, null);
        }
    }

    private Map<UUID, ExpertGrant> expertWhitelist(Connection connection, UUID player) throws SQLException {
        String query = """
                SELECT player_uuid, expires_ms, reserved_until_ms, events_until_ms FROM coint_gto_hub_expert_access
                WHERE hub_id = ? AND expires_ms > %s
                """.formatted(NOW);
        try (PreparedStatement statement = connection.prepareStatement(player == null ? query : query + " AND player_uuid = ?")) {
            statement.setString(1, settings.hub());
            if (player != null) statement.setString(2, player.toString());
            Map<UUID, ExpertGrant> allowed = new HashMap<>();
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    allowed.put(UUID.fromString(result.getString(1)),
                            new ExpertGrant(result.getLong(2), result.getLong(3), result.getLong(4)));
                }
            }
            return allowed;
        }
    }

    void saveHistory(List<HubTeamHistoryStore.Change> changes, boolean initial) throws SQLException, Unavailable {
        try (Connection connection = open()) {
            requireLease(connection);
            HubTeamHistoryStore.save(connection, settings, changes, initial);
        }
    }

    HubNetwork.HistoryPage history(UUID player, String profile, long before) throws SQLException {
        try (Connection connection = open()) {
            String node = settings.lobby()
                    ? profileDestination(settings, homes(connection, Set.of(player)).get(player), profile) : settings.node();
            if (node.isEmpty() || (settings.expertNode(node) && !activeAccess(connection, Set.of(player)).contains(player)))
                return new HubNetwork.HistoryPage("", false, List.of(), false);
            return HubTeamHistoryStore.read(connection, settings.hub(), node, player, before);
        }
    }

    void publishExpertAccess(Map<UUID, ExpertGrant> access) throws SQLException, Unavailable {
        try (Connection connection = open()) {
            requireLease(connection);
            connection.setAutoCommit(false);
            try (PreparedStatement clean = connection.prepareStatement("DELETE FROM coint_gto_hub_expert_access WHERE hub_id = ?");
                 PreparedStatement insert = connection.prepareStatement("""
                         INSERT INTO coint_gto_hub_expert_access (hub_id, player_uuid, expires_ms, reserved_until_ms, events_until_ms)
                         VALUES (?, ?, LEAST(?, %s + %d), LEAST(?, %s + %d), LEAST(?, %s + %d))
                         """.formatted(NOW, ACCESS_LEASE_MS, NOW, ACCESS_LEASE_MS, NOW, ACCESS_LEASE_MS));
                 PreparedStatement snapshot = connection.prepareStatement("""
                         INSERT INTO coint_gto_hub_expert_snapshot (hub_id, expires_ms) VALUES (?, %s + %d)
                         ON DUPLICATE KEY UPDATE expires_ms = VALUES(expires_ms)
                         """.formatted(NOW, ACCESS_LEASE_MS))) {
                clean.setString(1, settings.hub());
                clean.executeUpdate();
                for (var entry : access.entrySet()) {
                    insert.setString(1, settings.hub());
                    insert.setString(2, entry.getKey().toString());
                    insert.setLong(3, entry.getValue().expiresMs());
                    insert.setLong(4, entry.getValue().reservedUntilMs());
                    insert.setLong(5, entry.getValue().eventsUntilMs());
                    insert.addBatch();
                }
                insert.executeBatch();
                snapshot.setString(1, settings.hub());
                snapshot.executeUpdate();
                connection.commit();
            } catch (SQLException failure) {
                try { connection.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }

    private Set<UUID> activeAccess(Connection connection, Set<UUID> players) throws SQLException {
        if (players.isEmpty()) return Set.of();
        String slots = String.join(",", Collections.nCopies(players.size(), "?"));
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT player_uuid FROM coint_gto_hub_expert_access
                WHERE hub_id = ? AND expires_ms > %s AND player_uuid IN (%s)
                """.formatted(NOW, slots))) {
            statement.setString(1, settings.hub());
            int position = 2;
            for (UUID player : players) statement.setString(position++, player.toString());
            Set<UUID> allowed = new HashSet<>();
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) allowed.add(UUID.fromString(result.getString(1)));
            }
            return allowed;
        }
    }

    void arrived(UUID player) throws SQLException {
        try (Connection connection = open(); PreparedStatement update = connection.prepareStatement("""
                INSERT INTO coint_gto_hub_homes (hub_id, player_uuid, node_id, waiting) VALUES (?, ?, ?, 0)
                ON DUPLICATE KEY UPDATE node_id = VALUES(node_id), waiting = 0
                """)) {
            update.setString(1, settings.hub());
            update.setString(2, player.toString());
            update.setString(3, settings.node());
            update.executeUpdate();
        }
    }

    private Node find(Connection connection, String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_NODE + " AND node_id = ?")) {
            statement.setString(1, settings.hub());
            statement.setString(2, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? readNode(result) : null;
            }
        }
    }

    private static Node readNode(ResultSet result) throws SQLException {
        return new Node(result.getString("node_id"), result.getString("display_name"), result.getString("address"),
                result.getInt("players"), Phase.valueOf(result.getString("live_phase")), result.getInt("slots"), result.getInt("tps10"));
    }

    private Map<UUID, Home> homes(Connection connection, Set<UUID> players) throws SQLException {
        if (players.isEmpty()) return Map.of();
        String slots = String.join(",", Collections.nCopies(players.size(), "?"));
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT player_uuid, node_id, waiting FROM coint_gto_hub_homes WHERE hub_id = ? AND player_uuid IN (" + slots + ")")) {
            statement.setString(1, settings.hub());
            int position = 2;
            for (UUID player : players) statement.setString(position++, player.toString());
            try (ResultSet result = statement.executeQuery()) {
                Map<UUID, Home> homes = new HashMap<>();
                while (result.next()) homes.put(UUID.fromString(result.getString(1)), new Home(result.getString(2), result.getBoolean(3)));
                return Map.copyOf(homes);
            }
        }
    }
}
