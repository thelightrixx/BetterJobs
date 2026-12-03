package de.lightrixx.betterjobs;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import de.lightrixx.betterjobs.command.FamilienBefehle;
import de.lightrixx.betterjobs.command.JobsCommand;
import de.lightrixx.betterjobs.config.Settings;
import de.lightrixx.betterjobs.economy.EconomySystemAdapter;
import de.lightrixx.betterjobs.storage.JobRepository;
import de.lightrixx.betterjobs.update.PluginUpdater;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class BetterJobsPlugin extends JavaPlugin implements Listener {
    private volatile Settings settings;
    private EconomySystemAdapter economy;
    private PluginUpdater updater;
    private ThreadPoolExecutor databaseTasks;
    private volatile JobRepository repository;
    private HikariDataSource pool;
    private volatile boolean stopping;
    private String databaseState = "wird verbunden";

    @Override public void onEnable() {
        try {
            settings = Settings.load(this);
            economy = new EconomySystemAdapter(getServer());
            var executor = new JobsCommand(this);
            var command = Objects.requireNonNull(getCommand("betterjobs"), "Hauptbefehl fehlt.");
            command.setExecutor(executor);
            command.setTabCompleter(executor);
            updater = PluginUpdater.starten(this, getFile().toPath(), "betterjobs", "betterjobs.update");
            FamilienBefehle.registrieren(this, (sender, key, values) -> settings.send(sender, key, values));
            getServer().getPluginManager().registerEvents(this, this);
            databaseTasks = new ThreadPoolExecutor(settings.database().poolSize(), settings.database().poolSize(),
                    0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), task -> {
                var thread = new Thread(task, "BetterJobs-MySQL");
                thread.setDaemon(true);
                return thread;
            });
            var database = settings.database();
            databaseTasks.execute(() -> connect(database));
            getSLF4JLogger().info("BetterJobs {} aktiviert; MySQL wird im Hintergrund verbunden. Tätigkeiten zahlen noch kein Geld aus.",
                    getPluginMeta().getVersion());
        } catch (Exception failure) {
            getSLF4JLogger().error("BetterJobs konnte nicht aktiviert werden. Konfiguration und EconomySystem prüfen.", failure);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void connect(Settings.Database database) {
        HikariDataSource candidate = null;
        boolean installed = false;
        try {
            var config = new HikariConfig();
            config.setPoolName("BetterJobs");
            config.setJdbcUrl(database.jdbcUrl());
            config.setUsername(database.username());
            config.setPassword(database.password());
            config.setDriverClassName("com.mysql.cj.jdbc.Driver");
            config.setMaximumPoolSize(database.poolSize());
            config.setMinimumIdle(1);
            config.setConnectionTimeout(database.connectionTimeout());
            config.setInitializationFailTimeout(1);
            config.addDataSourceProperty("connectTimeout", database.connectionTimeout());
            config.addDataSourceProperty("socketTimeout", 10000);
            candidate = new HikariDataSource(config);
            var storage = new JobRepository(candidate);
            storage.initialize();
            synchronized (this) {
                if (stopping) return;
                pool = candidate;
                repository = storage;
                installed = true;
            }
            onServer(() -> {
                databaseState = "bereit";
                getSLF4JLogger().info("BetterJobs-MySQL ist bereit; Schemaversion 1.");
            });
        } catch (Exception failure) {
            getSLF4JLogger().error("BetterJobs-MySQL konnte nicht initialisiert werden. Zugang, TLS und Datenbankrechte prüfen; danach neu starten.", failure);
            onServer(() -> databaseState = "nicht verfügbar");
        } finally {
            if (!installed && candidate != null) candidate.close();
        }
    }

    public Settings settings() {
        return settings;
    }

    public void send(CommandSender sender, String key) {
        settings.send(sender, key, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, String> values) {
        settings.send(sender, key, values);
    }

    @FunctionalInterface
    public interface StorageTask<T> {
        T run(JobRepository repository) throws Exception;
    }

    public <T> void storage(CommandSender sender, String operation, StorageTask<T> task, Consumer<T> success) {
        JobRepository storage = repository;
        if (storage == null) {
            send(sender, databaseState.equals("wird verbunden") ? "starting" : "unavailable");
            return;
        }
        try {
            databaseTasks.execute(() -> {
                try {
                    T result = task.run(storage);
                    onServer(() -> success.accept(result));
                } catch (Exception failure) {
                    getSLF4JLogger().error("BetterJobs-Datenbankauftrag fehlgeschlagen: {}", operation, failure);
                    onServer(() -> {
                        databaseState = "Verbindung gestört";
                        send(sender, "storage-error");
                    });
                }
            });
        } catch (RejectedExecutionException full) {
            send(sender, "busy");
        }
    }

    public void reloadSettings(CommandSender sender) {
        try {
            Settings next = Settings.load(this);
            var update = updater.vorbereiten();
            if (!next.database().equals(settings.database())) {
                throw new IllegalArgumentException("Die Datenbankverbindung wurde geändert; ein Neustart ist erforderlich.");
            }
            updater.uebernehmen(update);
            settings = next;
            send(sender, "reloaded");
        } catch (Exception failure) {
            getSLF4JLogger().warn("BetterJobs-Reload abgebrochen. Die bisherigen Werte bleiben aktiv.", failure);
            send(sender, "reload-error");
        }
    }

    public void diagnostics(CommandSender sender) {
        send(sender, "diagnostics", Map.of(
                "version", getPluginMeta().getVersion(), "economy", economy.available() ? "verbunden" : "nicht verfügbar",
                "database", databaseState, "count", Integer.toString(settings.catalogue().available().size()),
                "limit", Integer.toString(settings.maxActive())));
        if (repository != null) {
            storage(sender, "Verbindungsdiagnose", storage -> {
                storage.ping();
                return true;
            }, ignored -> {
                databaseState = "bereit";
                send(sender, "database-ok");
            });
        }
    }

    private void onServer(Runnable callback) {
        if (stopping) return;
        try {
            getServer().getScheduler().runTask(this, () -> {
                if (!stopping) callback.run();
            });
        } catch (IllegalPluginAccessException shutdown) {
            getSLF4JLogger().debug("BetterJobs-Rückmeldung beim Abschalten verworfen.", shutdown);
        }
    }

    @EventHandler public void economyDisabled(PluginDisableEvent event) {
        if (event.getPlugin().getName().equals("EconomySystem") && !stopping) {
            getSLF4JLogger().warn("EconomySystem wurde deaktiviert; BetterJobs wird ebenfalls beendet.");
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override public void onDisable() {
        HikariDataSource close;
        synchronized (this) {
            stopping = true;
            repository = null;
            close = pool;
            pool = null;
        }
        if (updater != null) updater.beenden();
        if (databaseTasks != null) databaseTasks.shutdownNow();
        if (close != null) close.close();
    }
}
