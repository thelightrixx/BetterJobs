package de.lightrixx.betterjobs.config;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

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
        assertEquals(2, settings.catalogue().available().size());
        assertTrue(settings.database().tls());
        assertEquals("", settings.messages().get("prefix"));
        assertTrue(settings.messages().containsKey("joined"));
        assertFalse(settings.database().toString().contains("localhost"));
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
}
