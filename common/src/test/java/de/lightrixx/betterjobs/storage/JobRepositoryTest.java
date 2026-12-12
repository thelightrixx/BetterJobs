package de.lightrixx.betterjobs.storage;

import de.lightrixx.betterjobs.economy.EconomyGateway.CreditResult;
import de.lightrixx.betterjobs.model.ActivityType;
import de.lightrixx.betterjobs.model.JobCatalogue;
import de.lightrixx.betterjobs.model.JobDefinition;
import de.lightrixx.betterjobs.model.Work;
import org.h2.jdbcx.JdbcDataSource;
import com.mysql.cj.jdbc.MysqlDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    private final JobCatalogue jobs = new JobCatalogue(List.of(
            new JobDefinition("miner", "Bergarbeiter", "Erze", true, Set.of(ActivityType.BREAK_ORE)),
            new JobDefinition("old", "Alt", "Inaktiv", false, Set.of(ActivityType.BREAK_LOG)),
            new JobDefinition("explorer", "Entdecker", "Gebiete", true, Set.of(ActivityType.EXPLORE))));
    private final Work ore = new Work(ActivityType.BREAK_ORE);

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

    @Test void nurPassendeMitgliederVerdienenUndBehaltenFortschrittNachWiedereintritt() throws SQLException {
        var player = UUID.randomUUID();
        repository.join(player, "old", 2);
        assertTrue(repository.work(player, "Alex", jobs, List.of(ore, new Work(ActivityType.BREAK_LOG))).isEmpty());
        assertEquals(0, repository.journal().pending());
        repository.join(player, "miner", 2);
        repository.work(player, "Alex", jobs, List.of(ore, ore));
        repository.leave(player, "miner");
        repository.join(player, "miner", 2);
        var miner = repository.list(player).stream().filter(m -> m.job().equals("miner")).findFirst().orElseThrow();
        assertEquals(20, miner.xp());
        assertEquals(new BigDecimal("2.00"), miner.earned());
        assertEquals(List.of(new JobRepository.Ranking("Alex", 20)), repository.top("miner"));
        assertEquals(1, repository.journal().pending());
    }

    @Test void menueTrenntFrueherenFortschrittVonMitgliedschaftenUndFremdenSpielern() throws SQLException {
        var player = UUID.randomUUID();
        repository.join(player, "miner", 2);
        repository.join(player, "removed", 2);
        repository.work(player, "Alex", jobs, List.of(ore, ore));
        assertTrue(repository.menu(player, jobs).previousXp().isEmpty());
        repository.leave(player, "miner");
        var menu = repository.menu(player, jobs);
        assertEquals(List.of("removed"), menu.memberships().stream().map(JobRepository.Membership::job).toList());
        assertEquals(Map.of("miner", 20L), menu.previousXp());
        assertTrue(repository.menu(UUID.randomUUID(), jobs).previousXp().isEmpty());
        var paused = new JobDefinition("miner", "Bergarbeiter", "Erze", false, Set.of(ActivityType.BREAK_ORE));
        assertTrue(repository.menu(player, new JobCatalogue(List.of(paused))).previousXp().isEmpty());
        assertTrue(repository.menu(player, new JobCatalogue(List.of(jobs.find("explorer").orElseThrow()))).previousXp().isEmpty());
        assertEquals(JobRepository.JoinResult.JOINED, repository.join(player, "miner", 2));
        assertTrue(repository.menu(player, jobs).previousXp().isEmpty());
    }

    @Test void journalfehlerRolltAuchErkundungUndXpZurueck() throws SQLException {
        var player = UUID.randomUUID();
        repository.join(player, "explorer", 2);
        var region = new Work(ActivityType.EXPLORE, new Work.Region(UUID.randomUUID(), -1, 0));
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("ALTER TABLE bj_payouts ADD CONSTRAINT test_payment CHECK (player_name <> 'Reject')");
        }
        assertThrows(SQLException.class, () -> repository.work(player, "Reject", jobs, List.of(region)));
        assertEquals(0, repository.list(player).getFirst().xp());
        repository.work(player, "Alex", jobs, List.of(region, region));
        assertTrue(repository.work(player, "Alex", jobs, List.of(region)).isEmpty());
        assertEquals(5, repository.list(player).getFirst().xp());
    }

    @Test void verlaufUnterscheidetWartendeReservierteUndAbgeschlosseneBuchungen() throws SQLException {
        var player = UUID.randomUUID();
        repository.join(player, "miner", 1);
        repository.work(player, "Alex", jobs, List.of(ore));
        var journal = repository.journal();
        var queued = journal.history(player).getFirst();
        assertEquals(0, queued.attempts());
        assertNull(queued.lastResult());
        assertEquals(queued.created(), queued.retryAt());
        var now = queued.created().plusSeconds(1);
        var first = journal.reserve(now).getFirst();
        var reserved = journal.history(player).getFirst();
        assertEquals(1, reserved.attempts());
        assertNull(reserved.lastResult());
        assertEquals(now.plusSeconds(60), reserved.retryAt());
        journal.finish(first, CreditResult.BALANCE_LIMIT, now);
        var waiting = journal.history(player).getFirst();
        assertFalse(waiting.paid());
        assertEquals("BALANCE_LIMIT", waiting.lastResult());
        assertEquals(now.plusSeconds(30), waiting.retryAt());
        var retry = journal.reserve(waiting.retryAt()).getFirst();
        assertEquals(queued.transaction(), retry.transaction());
        journal.finish(retry, CreditResult.CREDITED, waiting.retryAt());
        var paid = journal.history(player).getFirst();
        assertTrue(paid.paid());
        assertNull(paid.retryAt());
        assertTrue(journal.history(UUID.randomUUID()).isEmpty());
    }

    @Test void neustartTimeoutUndVerspaeteteAntwortVerwendenDieselbeKennung() throws SQLException {
        var player = UUID.randomUUID();
        repository.join(player, "miner", 1);
        repository.work(player, "Alex", jobs, List.of(ore));
        var journal = repository.journal();
        var now = Instant.now().plusSeconds(1);
        var first = journal.reserve(now).getFirst();
        var other = new JobRepository(source).journal();
        assertTrue(other.reserve(now.plusSeconds(59)).isEmpty());
        var retry = other.reserve(now.plusSeconds(60)).getFirst();
        assertEquals(first.transaction(), retry.transaction());
        assertEquals(first.amount(), retry.amount());
        assertFalse(other.finish(retry, CreditResult.BALANCE_LIMIT, now.plusSeconds(61)));
        assertTrue(journal.reserve(now.plusSeconds(120)).isEmpty());
        var last = journal.reserve(now.plusSeconds(121)).getFirst();
        assertEquals(first.transaction(), last.transaction());
        assertTrue(journal.finish(last, CreditResult.ALREADY_PROCESSED, now.plusSeconds(122)));
        assertFalse(journal.finish(first, CreditResult.FAILED, now.plusSeconds(123)));
        assertTrue(other.history(player).getFirst().paid());
        assertEquals(0, other.pending());
        assertTrue(other.reserve(now.plusSeconds(5000)).isEmpty());
    }

    @Test void paralleleArbeitVerliertKeineXpUndBuchtDenAufstiegNurEinmal() throws Exception {
        var player = UUID.randomUUID();
        repository.join(player, "miner", 1);
        try (var executor = Executors.newFixedThreadPool(4)) {
            var tasks = new ArrayList<Callable<BigDecimal>>();
            for (int i = 0; i < 12; i++) {
                tasks.add(() -> new JobRepository(source).work(player, "Alex", jobs, List.of(ore)).getFirst().amount());
            }
            var total = BigDecimal.ZERO;
            for (var future : executor.invokeAll(tasks)) total = total.add(future.get());
            assertEquals(new BigDecimal("12.10"), total);
        }
        assertEquals(120, repository.list(player).getFirst().xp());
        assertEquals(10, repository.journal().history(player).size());
        assertEquals(12, repository.journal().pending());
    }

    @Test void upgradeVonSchemaEinsBehaeltMitgliedschaftenAuchBeiWiederholung() throws SQLException {
        var player = UUID.randomUUID();
        repository.join(player, "miner", 2);
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("DROP TABLE bj_progress");
            statement.executeUpdate("DROP TABLE bj_regions");
            statement.executeUpdate("DROP TABLE bj_payouts");
            statement.executeUpdate("UPDATE bj_schema SET version = 1");
        }
        repository.initialize();
        assertEquals("miner", repository.list(player).getFirst().job());
        repository.work(player, "Alex", jobs, List.of(ore));
        repository.initialize();
        assertEquals(10, repository.list(player).getFirst().xp());
        assertEquals(1, repository.journal().pending());
    }

    @Test void paralleleServerReservierenJedeBuchungNurEinmal() throws Exception {
        var player = UUID.randomUUID();
        repository.join(player, "miner", 1);
        for (int i = 0; i < 17; i++) repository.work(player, "Alex", jobs, List.of(ore));
        var now = Instant.now().plusSeconds(1);
        var ids = new java.util.HashSet<UUID>();
        try (var executor = Executors.newFixedThreadPool(3)) {
            var tasks = new ArrayList<Callable<List<PayoutJournal.Payment>>>();
            for (int i = 0; i < 3; i++) tasks.add(() -> new JobRepository(source).journal().reserve(now));
            for (var future : executor.invokeAll(tasks)) {
                var reserved = future.get();
                assertTrue(reserved.size() <= 16);
                for (var payment : reserved) assertTrue(ids.add(payment.transaction()));
            }
        }
        for (var payment : repository.journal().reserve(now)) assertTrue(ids.add(payment.transaction()));
        assertEquals(17, ids.size());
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
