package de.lightrixx.betterjobs.storage;

import de.lightrixx.betterjobs.model.JobDefinition;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Jede Instanz darf denselben MySQL-Bestand verwenden; das Limit wird unter einer Zeilensperre geprüft. */
public final class JobRepository {
    public enum JoinResult { JOINED, ALREADY_JOINED, LIMIT_REACHED }
    public record Membership(String job, Instant joinedAt) { }

    private final DataSource source;

    public JobRepository(DataSource source) {
        this.source = Objects.requireNonNull(source);
    }

    public void initialize() throws SQLException {
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS bj_schema (schema_key INT PRIMARY KEY, version INT NOT NULL)");
            statement.executeUpdate("INSERT IGNORE INTO bj_schema (schema_key, version) VALUES (1, 1)");
            try (var result = statement.executeQuery("SELECT version FROM bj_schema WHERE schema_key = 1")) {
                if (!result.next() || result.getInt(1) != 1) {
                    throw new SQLException("BetterJobs benötigt Schemaversion 1; vorhandene Daten bleiben erhalten.");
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
        }
    }

    public List<Membership> list(UUID player) throws SQLException {
        Objects.requireNonNull(player);
        try (var connection = source.getConnection()) {
            return list(connection, player);
        }
    }

    private List<Membership> list(Connection connection, UUID player) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT job_id, joined_at FROM bj_memberships WHERE player_id = ? ORDER BY joined_at, job_id")) {
            statement.setString(1, player.toString());
            try (var result = statement.executeQuery()) {
                var memberships = new ArrayList<Membership>();
                while (result.next()) {
                    memberships.add(new Membership(result.getString(1), Instant.ofEpochMilli(result.getLong(2))));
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
