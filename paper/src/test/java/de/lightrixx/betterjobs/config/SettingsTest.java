package de.lightrixx.betterjobs.config;

import de.lightrixx.betterjobs.BetterJobsPlugin;
import de.lightrixx.betterjobs.gui.JobsMenu;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SettingsTest {
    private String resource(String name) throws IOException {
        try (var stream = getClass().getResourceAsStream("/config/" + name + ".yml")) {
            assertNotNull(stream);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private Settings load(String general, String jobs, String messages) throws IOException {
        return Settings.parse(general, jobs, messages, resource("general"), resource("messages"));
    }

    @Test void vorgabenUndFehlendeSchluesselWerdenOhneUeberschreibenGelesen() throws IOException {
        var settings = load("jobs:\n  max-active: 3", resource("jobs"), "prefix: ''");
        assertEquals(3, settings.maxActive());
        assertEquals(9, settings.catalogue().available().size());
        assertTrue(settings.database().tls());
        assertEquals("", settings.messages().get("prefix"));
        assertTrue(settings.messages().containsKey("joined"));
        assertFalse(settings.database().toString().contains("localhost"));
    }

    @Test void aufstiegErscheintMitAltenTextdateienImProfilUndImMenue() throws IOException {
        var settings = load(resource("general"), resource("jobs"), "prefix: 'Jobs » '");
        var plugin = mock(BetterJobsPlugin.class);
        when(plugin.settings()).thenReturn(settings);
        when(plugin.format(new BigDecimal("1.05"))).thenReturn("1,05 Taler");
        var menu = new JobsMenu(plugin);
        var miner = settings.catalogue().find("miner").orElseThrow().reward();
        var plain = PlainTextComponentSerializer.plainText();
        assertEquals("Jobs » Noch 3 Aktionen bis Level 2 · danach 1,05 Taler je Aktion",
                plain.serialize(menu.advancement(miner, 70, true).orElseThrow()));
        assertEquals("Noch eine Aktion bis Level 2 · danach 1,05 Taler je Aktion",
                plain.serialize(menu.advancement(miner, 90, false).orElseThrow()));
        assertTrue(menu.advancement(miner, 122500, true).isEmpty());
    }

    @Test void alterKatalogBleibtLesbarUndGeldWirdNurAlsDezimaltextAkzeptiert() throws IOException {
        String old = """
                jobs:
                  miner:
                    name: Bergarbeiter
                    description: Erze abbauen
                    enabled: true
                    activities: [BREAK_ORE]
                """;
        var catalogue = load(resource("general"), old, resource("messages")).catalogue();
        assertEquals(1, catalogue.available().size());
        assertEquals("1.05", catalogue.find("miner").orElseThrow().reward().wage(100).toPlainString());
        for (String invalid : new String[]{"wage: 0.1", "wage: '-1'", "per-level: '0.001'", "xp: 0"}) {
            assertThrows(IllegalArgumentException.class, () -> load(resource("general"),
                    old + "    " + invalid, resource("messages")));
        }
    }

    @Test void fehlerhafteTypenIdsUndDoppelteSchluesselWerdenAbgelehnt() throws IOException {
        String jobs = resource("jobs");
        String messages = resource("messages");
        assertThrows(IllegalArgumentException.class, () -> load("jobs:\n  max-active: '2'", jobs, messages));
        assertThrows(IllegalArgumentException.class, () -> load("jobs:\n  max-active: 0", jobs, messages));
        assertThrows(RuntimeException.class, () -> load("jobs:\n  max-active: 2\n  max-active: 3", jobs, messages));
        assertThrows(IllegalArgumentException.class, () -> load(resource("general"), jobs.replace("BREAK_LOG", "UNKNOWN"), messages));
        assertThrows(IllegalArgumentException.class, () -> load(resource("general"), jobs.replace("woodcutter:", "../bad:"), messages));
        assertThrows(IllegalArgumentException.class, () -> load(resource("general"), jobs, "joined: 12"));
    }

    @Test void deaktivierenEntferntKeineDefinitionUndPlatzhalterInterpretierenKeinMarkup() throws IOException {
        var settings = load(resource("general"), resource("jobs").replace("enabled: true", "enabled: false"), resource("messages"));
        assertTrue(settings.catalogue().available().isEmpty());
        assertTrue(settings.catalogue().find("miner").isPresent());
        String rendered = PlainTextComponentSerializer.plainText().serialize(
                settings.render("joined", Map.of("name", "<red>Spielertext</red>")));
        assertTrue(rendered.contains("<red>Spielertext</red>"));
    }

    @Test void alterDiagnosehinweisUndFehlerhafteVerbindungsdatenWerdenNichtAusgegeben() throws IOException {
        var settings = load(resource("general"), resource("jobs"),
                "diagnostics: '<gray>MySQL: <database><newline>Auszahlungen: noch nicht implementiert</gray>'");
        assertEquals("<gray>MySQL: <database></gray>", settings.messages().get("diagnostics"));
        var error = assertThrows(IllegalArgumentException.class, () -> load("database:\n  password: [Testwert",
                resource("jobs"), resource("messages")));
        assertFalse(error.toString().contains("Testwert"));
        assertNull(error.getCause());
    }
}
