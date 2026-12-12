package de.lightrixx.betterjobs.storage;

import de.lightrixx.betterjobs.economy.EconomyGateway.CreditResult;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PayoutJournal {
    public record Payment(UUID transaction, UUID player, String name, BigDecimal amount, int attempts) { }
    public record Entry(UUID transaction, Instant created, BigDecimal amount, boolean paid,
                        int attempts, String lastResult, Instant retryAt) {
        public Entry(UUID transaction, Instant created, BigDecimal amount, boolean paid) {
            this(transaction, created, amount, paid, 0, null, null);
        }
    }

    private final DataSource source;

    PayoutJournal(DataSource source) {
        this.source = source;
    }

    void initialize(Statement statement) throws SQLException {
        statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS bj_payouts (
                    transaction_id VARCHAR(36) PRIMARY KEY,
                    player_id VARCHAR(36) NOT NULL,
                    player_name VARCHAR(64) NOT NULL,
                    amount DECIMAL(30,2) NOT NULL,
                    created_at BIGINT NOT NULL,
                    retry_at BIGINT,
                    attempts INT NOT NULL,
                    last_result VARCHAR(32),
                    paid_at BIGINT,
                    INDEX bj_due (retry_at, transaction_id),
                    INDEX bj_history (player_id, created_at)
                ) ENGINE=InnoDB
                """);
    }

    void create(Connection connection, UUID player, String name, BigDecimal amount) throws SQLException {
        try (var insert = connection.prepareStatement("""
                INSERT INTO bj_payouts (transaction_id, player_id, player_name, amount, created_at, retry_at, attempts)
                VALUES (?, ?, ?, ?, ?, ?, 0)
                """)) {
            long now = System.currentTimeMillis();
            insert.setString(1, UUID.randomUUID().toString());
            insert.setString(2, player.toString());
            insert.setString(3, name);
            insert.setBigDecimal(4, amount);
            insert.setLong(5, now);
            insert.setLong(6, now);
            insert.executeUpdate();
        }
    }

    // Die Reservierung läuft bei einem Absturz ab. Der Economy-Aufruf hält keine SQL-Sperre.
    public List<Payment> reserve(Instant now) throws SQLException {
        try (var connection = source.getConnection(); var select = connection.prepareStatement("""
                SELECT transaction_id, player_id, player_name, amount, attempts FROM bj_payouts
                WHERE retry_at <= ? ORDER BY retry_at, transaction_id LIMIT 16
                """); var claim = connection.prepareStatement("""
                UPDATE bj_payouts SET retry_at = ?, attempts = attempts + 1
                WHERE transaction_id = ? AND retry_at <= ? AND attempts = ?
                """)) {
            var candidates = new ArrayList<Payment>();
            select.setLong(1, now.toEpochMilli());
            try (var rows = select.executeQuery()) {
                while (rows.next()) candidates.add(read(rows));
            }
            var reserved = new ArrayList<Payment>();
            for (var payment : candidates) {
                claim.setLong(1, now.plusSeconds(60).toEpochMilli());
                claim.setString(2, payment.transaction().toString());
                claim.setLong(3, now.toEpochMilli());
                claim.setInt(4, payment.attempts() - 1);
                if (claim.executeUpdate() == 1) reserved.add(payment);
            }
            return List.copyOf(reserved);
        }
    }

    private Payment read(ResultSet rows) throws SQLException {
        return new Payment(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)),
                rows.getString(3), rows.getBigDecimal(4), rows.getInt(5) + 1);
    }

    public boolean finish(Payment payment, CreditResult result, Instant now) throws SQLException {
        boolean paid = result == CreditResult.CREDITED || result == CreditResult.ALREADY_PROCESSED;
        try (var connection = source.getConnection(); var update = connection.prepareStatement(paid
                ? "UPDATE bj_payouts SET last_result = ?, paid_at = ?, retry_at = NULL WHERE transaction_id = ? AND paid_at IS NULL"
                : "UPDATE bj_payouts SET last_result = ?, retry_at = ? WHERE transaction_id = ? AND paid_at IS NULL AND attempts = ?")) {
            update.setString(1, result.name());
            if (paid) {
                update.setLong(2, now.toEpochMilli());
            } else {
                long delay = Math.min(3600L, 30L << Math.min(7, payment.attempts() - 1));
                update.setLong(2, now.plusSeconds(delay).toEpochMilli());
                update.setInt(4, payment.attempts());
            }
            update.setString(3, payment.transaction().toString());
            return update.executeUpdate() == 1 && paid;
        }
    }

    public long pending() throws SQLException {
        try (var connection = source.getConnection(); var query = connection.createStatement();
             var rows = query.executeQuery("SELECT COUNT(*) FROM bj_payouts WHERE retry_at IS NOT NULL")) {
            rows.next();
            return rows.getLong(1);
        }
    }

    public List<Entry> history(UUID player) throws SQLException {
        try (var connection = source.getConnection(); var query = connection.prepareStatement("""
                SELECT transaction_id, created_at, amount, paid_at, attempts, last_result, retry_at FROM bj_payouts
                WHERE player_id = ? ORDER BY created_at DESC, transaction_id DESC LIMIT 10
                """)) {
            query.setString(1, player.toString());
            var entries = new ArrayList<Entry>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    Long retry = rows.getObject(7, Long.class);
                    entries.add(new Entry(UUID.fromString(rows.getString(1)), Instant.ofEpochMilli(rows.getLong(2)),
                            rows.getBigDecimal(3), rows.getObject(4) != null, rows.getInt(5), rows.getString(6),
                            retry == null ? null : Instant.ofEpochMilli(retry)));
                }
            }
            return List.copyOf(entries);
        }
    }
}
