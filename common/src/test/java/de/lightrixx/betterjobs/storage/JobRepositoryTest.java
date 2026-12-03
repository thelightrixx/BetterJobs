package de.lightrixx.betterjobs.storage;

import org.h2.jdbcx.JdbcDataSource;
import com.mysql.cj.jdbc.MysqlDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.sql.DriverManager;
import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class JobRepositoryTest {
    private DataSource source;
    private JobRepository repository;
    private String mysqlSchema;
    private String mysqlAdminUrl;
    private String mysqlUser;
    private String mysqlPassword;

    @BeforeEach void setup() throws SQLException {
        mysqlAdminUrl = System.getenv("BETTERJOBS_TEST_MYSQL_URL");
        if (mysqlAdminUrl == null) {
            var h2 = new JdbcDataSource();
            h2.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
            source = h2;
        } else {
            // Nur eine lokale, ausdrücklich konfigurierte Testinstanz verwenden.
            if (!mysqlAdminUrl.equals("jdbc:mysql://127.0.0.1:3306/")) {
                throw new IllegalArgumentException("MySQL-Tests benötigen die lokale Testinstanz auf Port 3306.");
            }
            mysqlUser = System.getenv("BETTERJOBS_TEST_MYSQL_USER");
            mysqlPassword = System.getenv("BETTERJOBS_TEST_MYSQL_PASSWORD");
            mysqlSchema = "betterjobs_test_" + UUID.randomUUID().toString().replace("-", "");
            try (var admin = DriverManager.getConnection(mysqlAdminUrl + "?sslMode=DISABLED&allowPublicKeyRetrieval=true", mysqlUser, mysqlPassword);
                 var statement = admin.createStatement()) {
                statement.executeUpdate("CREATE DATABASE " + mysqlSchema);
            }
            var mysql = new MysqlDataSource();
            mysql.setURL(mysqlAdminUrl + mysqlSchema + "?sslMode=DISABLED&allowPublicKeyRetrieval=true");
            mysql.setUser(mysqlUser);
            mysql.setPassword(mysqlPassword);
            source = mysql;
        }
        repository = new JobRepository(source);
        repository.initialize();
    }

    @AfterEach void cleanupOwnMysqlSchema() throws SQLException {
        if (mysqlSchema == null) return;
        if (!mysqlSchema.matches("betterjobs_test_[0-9a-f]{32}")) {
            throw new IllegalStateException("Ungültiger Name des selbst erzeugten Testschemas.");
        }
        try (var admin = DriverManager.getConnection(mysqlAdminUrl + "?sslMode=DISABLED&allowPublicKeyRetrieval=true", mysqlUser, mysqlPassword);
             var statement = admin.createStatement()) {
            statement.executeUpdate("DROP DATABASE " + mysqlSchema);
        }
    }

    @Test void mitgliedschaftenBleibenBeiNeuerRepositoryInstanzErhalten() throws SQLException {
        var player = UUID.randomUUID();
        assertEquals(JobRepository.JoinResult.JOINED, repository.join(player, "woodcutter", 2));
        assertEquals(JobRepository.JoinResult.ALREADY_JOINED, repository.join(player, "woodcutter", 2));
        assertEquals(JobRepository.JoinResult.JOINED, repository.join(player, "miner", 2));
        var restarted = new JobRepository(source);
        restarted.initialize();
        assertEquals(2, restarted.list(player).size());
        assertTrue(restarted.list(player).stream().allMatch(value -> value.joinedAt() != null));
        assertTrue(restarted.list(UUID.randomUUID()).isEmpty());
        assertTrue(restarted.leave(player, "woodcutter"));
        assertFalse(restarted.leave(player, "woodcutter"));
        assertEquals(JobRepository.JoinResult.JOINED, restarted.join(player, "explorer", 2));
    }

    @Test void gleichzeitigeBeitritteMehrererInstanzenUeberschreitenDasLimitNicht() throws Exception {
        var player = UUID.randomUUID();
        var other = new JobRepository(source);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(8)) {
            var calls = new ArrayList<Callable<JobRepository.JoinResult>>();
            for (int i = 0; i < 16; i++) {
                int id = i;
                calls.add(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return (id % 2 == 0 ? repository : other).join(player, "job_" + id, 2);
                });
            }
            var futures = calls.stream().map(executor::submit).toList();
            start.countDown();
            long joined = 0;
            for (var future : futures) {
                if (future.get(15, TimeUnit.SECONDS) == JobRepository.JoinResult.JOINED) joined++;
            }
            assertEquals(2, joined);
        }
        assertEquals(2, repository.list(player).size());
    }

    @Test void absenkungUndUnbekannteDefinitionenLoeschenKeineMitgliedschaften() throws SQLException {
        var player = UUID.randomUUID();
        repository.join(player, "removed_definition", 2);
        repository.join(player, "miner", 2);
        assertEquals(JobRepository.JoinResult.LIMIT_REACHED, repository.join(player, "woodcutter", 1));
        assertEquals(2, repository.list(player).size());
        assertTrue(repository.leave(player, "removed_definition"));
        assertTrue(repository.leave(player, "miner"));
        assertEquals(JobRepository.JoinResult.JOINED, repository.join(player, "woodcutter", 1));
    }

    @Test void transaktionsfehlerBestaetigtKeinenBeitrittUndLaesstWiederholungZu() throws SQLException {
        var player = UUID.randomUUID();
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("ALTER TABLE bj_memberships ADD CONSTRAINT test_reject CHECK (job_id <> 'broken')");
        }
        assertThrows(SQLException.class, () -> repository.join(player, "broken", 2));
        assertTrue(repository.list(player).isEmpty());
        assertEquals(JobRepository.JoinResult.JOINED, repository.join(player, "miner", 2));
    }

    @Test void neueresSchemaWirdOhneDatenverlustAbgelehnt() throws SQLException {
        var player = UUID.randomUUID();
        repository.join(player, "miner", 2);
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE bj_schema SET version = 99");
        }
        assertThrows(SQLException.class, repository::initialize);
        assertEquals("miner", repository.list(player).getFirst().job());
    }
}
