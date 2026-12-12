package de.lightrixx.betterjobs.storage;

import de.lightrixx.betterjobs.model.JobCatalogue;
import de.lightrixx.betterjobs.model.JobDefinition;
import de.lightrixx.betterjobs.model.Work;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Jede Instanz darf denselben MySQL-Bestand verwenden; das Limit wird unter einer Zeilensperre geprüft. */
public final class JobRepository {
    public enum JoinResult { JOINED, ALREADY_JOINED, LIMIT_REACHED }
    public record Membership(String job, Instant joinedAt, long xp, BigDecimal earned) { }
    public record MenuData(List<Membership> memberships, Map<String, Long> previousXp) {
        public MenuData {
            memberships = List.copyOf(memberships);
            previousXp = Map.copyOf(previousXp);
        }
    }
    public record Ranking(String name, long xp) { }
    public record Award(String job, long previousXp, long totalXp, BigDecimal amount) { }

    private final DataSource source;
    private final PayoutJournal journal;

    public JobRepository(DataSource source) {
        this.source = Objects.requireNonNull(source);
        journal = new PayoutJournal(source);
    }

    public PayoutJournal journal() {
        return journal;
    }

    public void initialize() throws SQLException {
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS bj_schema (schema_key INT PRIMARY KEY, version INT NOT NULL)");
            statement.executeUpdate("INSERT IGNORE INTO bj_schema (schema_key, version) VALUES (1, 1)");
            try (var result = statement.executeQuery("SELECT version FROM bj_schema WHERE schema_key = 1")) {
                if (!result.next() || result.getInt(1) < 1 || result.getInt(1) > 2) {
                    throw new SQLException("BetterJobs unterstützt Schemaversion 1 oder 2. Vorhandene Daten bleiben erhalten.");
                }
            }
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS bj_players (player_id VARCHAR(36) PRIMARY KEY) ENGINE=InnoDB");
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS bj_memberships (
                        player_id VARCHAR(36) NOT NULL,
                        job_id VARCHAR(48) NOT NULL,
                        joined_at BIGINT NOT NULL,
                        PRIMARY KEY (player_id, job_id),
                        FOREIGN KEY (player_id) REFERENCES bj_players(player_id)
                    ) ENGINE=InnoDB
                    """);
            // MySQL bestätigt DDL einzeln. Nach einem Abbruch sind alle Schritte wiederholbar.
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS bj_progress (
                        player_id VARCHAR(36) NOT NULL,
                        job_id VARCHAR(48) NOT NULL,
                        player_name VARCHAR(64) NOT NULL,
                        xp BIGINT NOT NULL,
                        earned DECIMAL(30,2) NOT NULL,
                        PRIMARY KEY (player_id, job_id),
                        INDEX bj_ranking (job_id, xp, player_id)
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS bj_regions (
                        player_id VARCHAR(36) NOT NULL,
                        world_id VARCHAR(36) NOT NULL,
                        region_x INT NOT NULL,
                        region_z INT NOT NULL,
                        PRIMARY KEY (player_id, world_id, region_x, region_z)
                    ) ENGINE=InnoDB
                    """);
            journal.initialize(statement);
            statement.executeUpdate("UPDATE bj_schema SET version = 2 WHERE schema_key = 1 AND version = 1");
        }
    }

    public List<Membership> list(UUID player) throws SQLException {
        Objects.requireNonNull(player);
        try (var connection = source.getConnection()) {
            return list(connection, player);
        }
    }

    public MenuData menu(UUID player, JobCatalogue catalogue) throws SQLException {
        try (var connection = source.getConnection()) {
            var memberships = list(connection, player);
            var active = memberships.stream().map(Membership::job).toList();
            var candidates = catalogue.available().stream().map(JobDefinition::id)
                    .filter(id -> !active.contains(id)).toList();
            if (candidates.isEmpty()) return new MenuData(memberships, Map.of());

            // Nur die IDs des aktuellen Katalogs abfragen, auch nach vielen Jobwechseln.
            String placeholders = String.join(", ", Collections.nCopies(candidates.size(), "?"));
            try (var query = connection.prepareStatement(
                    "SELECT job_id, xp FROM bj_progress WHERE player_id = ? AND job_id IN (" + placeholders + ")")) {
                query.setString(1, player.toString());
                for (int i = 0; i < candidates.size(); i++) query.setString(i + 2, candidates.get(i));
                var previous = new HashMap<String, Long>();
                try (var rows = query.executeQuery()) {
                    while (rows.next()) previous.put(rows.getString(1), rows.getLong(2));
                }
                return new MenuData(memberships, previous);
            }
        }
    }

    private List<Membership> list(Connection connection, UUID player) throws SQLException {
        try (var statement = connection.prepareStatement(
                """
                SELECT m.job_id, m.joined_at, COALESCE(p.xp, 0), COALESCE(p.earned, 0)
                FROM bj_memberships m LEFT JOIN bj_progress p
                    ON m.player_id = p.player_id AND m.job_id = p.job_id
                WHERE m.player_id = ? ORDER BY m.joined_at, m.job_id
                """)) {
            statement.setString(1, player.toString());
            try (var result = statement.executeQuery()) {
                var memberships = new ArrayList<Membership>();
                while (result.next()) {
                    memberships.add(new Membership(result.getString(1), Instant.ofEpochMilli(result.getLong(2)),
                            result.getLong(3), result.getBigDecimal(4)));
                }
                return List.copyOf(memberships);
            }
        }
    }

    public JoinResult join(UUID player, String job, int maximum) throws SQLException {
        JobDefinition.requireId(job);
        if (maximum < 1 || maximum > 100) throw new IllegalArgumentException("Joblimit muss zwischen 1 und 100 liegen.");
        return withPlayer(player, connection -> {
            var memberships = list(connection, player);
            if (memberships.stream().anyMatch(value -> value.job().equals(job))) return JoinResult.ALREADY_JOINED;
            if (memberships.size() >= maximum) return JoinResult.LIMIT_REACHED;
            try (var statement = connection.prepareStatement(
                    "INSERT INTO bj_memberships (player_id, job_id, joined_at) VALUES (?, ?, ?)")) {
                statement.setString(1, player.toString());
                statement.setString(2, job);
                statement.setLong(3, Instant.now().toEpochMilli());
                statement.executeUpdate();
            }
            return JoinResult.JOINED;
        });
    }

    public boolean leave(UUID player, String job) throws SQLException {
        JobDefinition.requireId(job);
        return withPlayer(player, connection -> {
            try (var statement = connection.prepareStatement(
                    "DELETE FROM bj_memberships WHERE player_id = ? AND job_id = ?")) {
                statement.setString(1, player.toString());
                statement.setString(2, job);
                return statement.executeUpdate() == 1;
            }
        });
    }

    public List<Ranking> top(String job) throws SQLException {
        JobDefinition.requireId(job);
        try (var connection = source.getConnection(); var query = connection.prepareStatement("""
                SELECT player_name, xp FROM bj_progress WHERE job_id = ?
                ORDER BY xp DESC, player_id DESC LIMIT 10
                """)) {
            query.setString(1, job);
            var ranking = new ArrayList<Ranking>();
            try (var result = query.executeQuery()) {
                while (result.next()) ranking.add(new Ranking(result.getString(1), result.getLong(2)));
            }
            return List.copyOf(ranking);
        }
    }

    public List<Award> work(UUID player, String name, JobCatalogue catalogue, List<Work> actions) throws SQLException {
        if (actions.isEmpty() || actions.size() > 64 || name.isBlank() || name.length() > 64) {
            throw new IllegalArgumentException("Ungültiger Arbeitsauftrag.");
        }
        return withPlayer(player, connection -> {
            var memberships = list(connection, player);
            var counts = new int[memberships.size()];
            for (Work action : actions) {
                // Bei überlappenden Berufen zählt die älteste passende Mitgliedschaft.
                for (int i = 0; i < memberships.size(); i++) {
                    var job = catalogue.find(memberships.get(i).job()).orElse(null);
                    if (job == null || !job.enabled() || !job.activities().contains(action.type())) continue;
                    if (action.region() == null || discover(connection, player, action.region())) counts[i]++;
                    break;
                }
            }
            var awards = new ArrayList<Award>();
            BigDecimal amount = BigDecimal.ZERO;
            for (int i = 0; i < counts.length; i++) {
                if (counts[i] == 0) continue;
                var member = memberships.get(i);
                var reward = catalogue.find(member.job()).orElseThrow().reward();
                var gain = reward.apply(member.xp(), counts[i]);
                try (var update = connection.prepareStatement("""
                        INSERT INTO bj_progress (player_id, job_id, player_name, xp, earned) VALUES (?, ?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE player_name = ?, xp = ?, earned = ?
                        """)) {
                    update.setString(1, player.toString());
                    update.setString(2, member.job());
                    update.setString(3, name);
                    update.setLong(4, gain.totalXp());
                    update.setBigDecimal(5, member.earned().add(gain.amount()));
                    update.setString(6, name);
                    update.setLong(7, gain.totalXp());
                    update.setBigDecimal(8, member.earned().add(gain.amount()));
                    update.executeUpdate();
                }
                amount = amount.add(gain.amount());
                awards.add(new Award(member.job(), member.xp(), gain.totalXp(), gain.amount()));
            }
            if (amount.signum() > 0) journal.create(connection, player, name, amount);
            return List.copyOf(awards);
        });
    }

    private boolean discover(Connection connection, UUID player, Work.Region region) throws SQLException {
        try (var insert = connection.prepareStatement("""
                INSERT IGNORE INTO bj_regions (player_id, world_id, region_x, region_z) VALUES (?, ?, ?, ?)
                """)) {
            insert.setString(1, player.toString());
            insert.setString(2, region.world().toString());
            insert.setInt(3, region.x());
            insert.setInt(4, region.z());
            return insert.executeUpdate() == 1;
        }
    }

    private <T> T withPlayer(UUID player, Transaction<T> transaction) throws SQLException {
        Objects.requireNonNull(player);
        try (var connection = source.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // Das Upsert nimmt auch bei vorhandenen Spielern eine exklusive Sperre.
                // INSERT IGNORE würde bei parallelen Beitritten Sperraufwertungen erzwingen.
                try (var insert = connection.prepareStatement(
                        "INSERT INTO bj_players (player_id) VALUES (?) ON DUPLICATE KEY UPDATE player_id = player_id")) {
                    insert.setString(1, player.toString());
                    insert.executeUpdate();
                }
                try (var lock = connection.prepareStatement("SELECT player_id FROM bj_players WHERE player_id = ? FOR UPDATE")) {
                    lock.setString(1, player.toString());
                    try (var row = lock.executeQuery()) {
                        if (!row.next()) throw new SQLException("Die Spielersperre konnte nicht erstellt werden.");
                    }
                }
                T result = transaction.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollback) {
                    failure.addSuppressed(rollback);
                }
                throw failure;
            }
        }
    }

    public void ping() throws SQLException {
        try (var connection = source.getConnection(); var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT 1")) {
            if (!result.next() || result.getInt(1) != 1) throw new SQLException("Ungültige MySQL-Diagnoseantwort.");
        }
    }

    @FunctionalInterface
    private interface Transaction<T> {
        T run(Connection connection) throws SQLException;
    }
}
