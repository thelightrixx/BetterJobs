package de.lightrixx.betterjobs.config;

import de.lightrixx.betterjobs.model.ActivityType;
import de.lightrixx.betterjobs.model.JobCatalogue;
import de.lightrixx.betterjobs.model.JobDefinition;
import de.lightrixx.betterjobs.model.Reward;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record Settings(Database database, int maxActive, JobCatalogue catalogue, Map<String, String> messages) {
    private static final int MAX_FILE = 524288;
    private static final MiniMessage MM = MiniMessage.builder().strict(true).build();
    private static final List<String> PLACEHOLDERS = List.of(
            "befehl", "seite", "seiten", "eingabe", "version", "paper", "java", "limit",
            "name", "job", "description", "activities", "state", "count", "economy", "database",
            "xp", "level", "next", "wage", "increase", "earned", "amount", "rank", "date", "id", "page");

    public Settings {
        Objects.requireNonNull(database);
        Objects.requireNonNull(catalogue);
        if (maxActive < 1 || maxActive > 100) throw new IllegalArgumentException("jobs.max-active muss zwischen 1 und 100 liegen.");
        messages = Map.copyOf(messages);
    }

    public record Database(String host, int port, String name, String username, String password,
                           boolean tls, int poolSize, int connectionTimeout) {
        public Database {
            if (!Objects.requireNonNull(host).matches("[A-Za-z0-9._-]{1,253}")) throw new IllegalArgumentException("Ungültiger MySQL-Host.");
            if (!Objects.requireNonNull(name).matches("[A-Za-z0-9_]{1,64}")) throw new IllegalArgumentException("Ungültiger MySQL-Datenbankname.");
            if (Objects.requireNonNull(username).isBlank() || username.length() > 128) throw new IllegalArgumentException("Ungültiger MySQL-Nutzer.");
            Objects.requireNonNull(password);
            if (port < 1 || port > 65535 || poolSize < 1 || poolSize > 16 || connectionTimeout < 1000 || connectionTimeout > 30000) {
                throw new IllegalArgumentException("MySQL-Port, Poolgröße oder Verbindungszeitlimit ist ungültig.");
            }
        }

        public String jdbcUrl() {
            return "jdbc:mysql://" + host + ":" + port + "/" + name
                    + "?sslMode=" + (tls ? "VERIFY_IDENTITY" : "DISABLED")
                    + "&allowPublicKeyRetrieval=false";
        }

        @Override public String toString() {
            return "Database[Verbindungsdaten ausgeblendet]";
        }
    }

    public static Settings load(JavaPlugin plugin) throws IOException {
        var defaults = new LinkedHashMap<String, String>();
        var values = new LinkedHashMap<String, String>();
        for (String name : List.of("general", "jobs", "messages")) {
            String relative = "config/" + name + ".yml";
            try (var input = plugin.getResource(relative)) {
                if (input == null) throw new IOException("Standardkonfiguration fehlt: " + relative);
                byte[] bytes = input.readNBytes(MAX_FILE + 1);
                if (bytes.length > MAX_FILE) throw new IOException("Standardkonfiguration ist zu groß: " + relative);
                defaults.put(name, new String(bytes, StandardCharsets.UTF_8));
                var path = plugin.getDataFolder().toPath().resolve(relative);
                Files.createDirectories(path.getParent());
                if (!Files.exists(path)) Files.write(path, bytes, StandardOpenOption.CREATE_NEW);
                if (Files.size(path) > MAX_FILE) throw new IOException("Konfiguration ist größer als 512 KiB: " + relative);
                values.put(name, Files.readString(path));
            }
        }
        return parse(values.get("general"), values.get("jobs"), values.get("messages"),
                defaults.get("general"), defaults.get("messages"));
    }

    static Settings parse(String general, String jobs, String messages, String defaultGeneral, String defaultMessages) {
        var generalValues = merge(yaml(defaultGeneral), yaml(general));
        var db = map(generalValues.get("database"), "database");
        var database = new Database(text(db, "host"), integer(db, "port"), text(db, "name"),
                text(db, "username"), text(db, "password"), bool(db, "tls"), integer(db, "pool-size"),
                integer(db, "connection-timeout-ms"));
        int maximum = integer(map(generalValues.get("jobs"), "jobs"), "max-active");
        var definitions = map(yaml(jobs).get("jobs"), "jobs");
        var catalogue = new ArrayList<JobDefinition>();
        for (var entry : definitions.entrySet()) {
            var value = map(entry.getValue(), "jobs." + entry.getKey());
            Object raw = value.get("activities");
            if (!(raw instanceof List<?> list) || list.isEmpty()) throw new IllegalArgumentException("Tätigkeiten fehlen: " + entry.getKey());
            var activities = EnumSet.noneOf(ActivityType.class);
            for (Object activity : list) {
                if (!(activity instanceof String type)) throw new IllegalArgumentException("Tätigkeiten müssen Text sein.");
                if (!activities.add(ActivityType.valueOf(type))) throw new IllegalArgumentException("Doppelte Tätigkeit: " + type);
            }
            Reward fallback = Reward.defaults(entry.getKey());
            var reward = new Reward(value.containsKey("xp") ? integer(value, "xp") : fallback.xp(),
                    money(value, "wage", fallback.base()), money(value, "per-level", fallback.increase()));
            catalogue.add(new JobDefinition(entry.getKey(), text(value, "name"), text(value, "description"),
                    bool(value, "enabled"), activities, reward));
        }
        var standard = yaml(defaultMessages);
        var custom = yaml(messages);
        var texts = new LinkedHashMap<String, String>();
        var resolver = TagResolver.resolver(PLACEHOLDERS.stream()
                .map(key -> Placeholder.unparsed(key, "Test")).toArray(TagResolver[]::new));
        for (String key : standard.keySet()) {
            Object raw = custom.containsKey(key) ? custom.get(key) : standard.get(key);
            if (!(raw instanceof String value) || value.length() > 8192 || (!key.equals("prefix") && value.isBlank())) {
                throw new IllegalArgumentException("Ungültiger Spieltext: " + key);
            }
            if (key.equals("diagnostics")) {
                value = value.replace("<newline>Auszahlungen: noch nicht implementiert", "");
            }
            MM.deserialize(value, resolver);
            texts.put(key, value);
        }
        return new Settings(database, maximum, new JobCatalogue(catalogue), texts);
    }

    private static Map<String, Object> merge(Map<String, Object> defaults, Map<String, Object> actual) {
        var result = new LinkedHashMap<>(defaults);
        actual.forEach((key, value) -> {
            if (value instanceof Map<?, ?> && defaults.get(key) instanceof Map<?, ?>) {
                result.put(key, merge(map(defaults.get(key), key), map(value, key)));
            } else {
                result.put(key, value);
            }
        });
        return result;
    }

    private static Map<String, Object> yaml(String text) {
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_FILE) throw new IllegalArgumentException("Konfiguration ist zu groß.");
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(20);
        options.setCodePointLimit(MAX_FILE);
        try {
            return map(new Yaml(new SafeConstructor(options)).load(text), "Konfiguration");
        } catch (org.yaml.snakeyaml.error.MarkedYAMLException invalid) {
            // SnakeYAML hängt den Quelltext an die Ausnahme an, auch bei Zugangsdaten.
            var mark = invalid.getProblemMark();
            throw new IllegalArgumentException("Ungültiges YAML" + (mark == null ? "." :
                    " in Zeile " + (mark.getLine() + 1) + ", Spalte " + (mark.getColumn() + 1) + "."));
        }
    }

    private static Map<String, Object> map(Object raw, String field) {
        if (!(raw instanceof Map<?, ?> values)) throw new IllegalArgumentException(field + " muss eine Zuordnung sein.");
        var result = new LinkedHashMap<String, Object>();
        values.forEach((key, value) -> {
            if (!(key instanceof String name)) throw new IllegalArgumentException(field + " braucht Textschlüssel.");
            result.put(name, value);
        });
        return result;
    }

    private static String text(Map<String, Object> values, String key) {
        if (!(values.get(key) instanceof String value)) throw new IllegalArgumentException(key + " muss Text sein.");
        return value;
    }

    private static BigDecimal money(Map<String, Object> values, String key, BigDecimal fallback) {
        if (!values.containsKey(key)) return fallback;
        String amount = text(values, key);
        if (!amount.matches("[0-9]{1,7}(\\.[0-9]{1,2})?")) {
            throw new IllegalArgumentException(key + " braucht einen Dezimalbetrag mit höchstens zwei Nachkommastellen.");
        }
        return new BigDecimal(amount);
    }

    private static int integer(Map<String, Object> values, String key) {
        if (!(values.get(key) instanceof Integer value)) throw new IllegalArgumentException(key + " muss eine ganze Zahl sein.");
        return value;
    }

    private static boolean bool(Map<String, Object> values, String key) {
        if (!(values.get(key) instanceof Boolean value)) throw new IllegalArgumentException(key + " muss true oder false sein.");
        return value;
    }

    public Component render(String key, Map<String, String> values) {
        return render(key, values, true);
    }

    public Component render(String key, Map<String, String> values, boolean prefix) {
        String text = messages.get(key);
        if (text == null) throw new IllegalArgumentException("Unbekannter Spieltext: " + key);
        var resolver = TagResolver.resolver(values.entrySet().stream()
                .map(value -> Placeholder.unparsed(value.getKey(), value.getValue())).toArray(TagResolver[]::new));
        return MM.deserialize((prefix ? messages.get("prefix") : "") + text, resolver);
    }

    public void send(CommandSender sender, String key, Map<String, String> values) {
        sender.sendMessage(render(key, values));
    }
}
