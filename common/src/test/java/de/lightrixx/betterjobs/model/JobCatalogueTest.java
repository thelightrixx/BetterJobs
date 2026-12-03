package de.lightrixx.betterjobs.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JobCatalogueTest {
    @Test void deaktivierteBerufeBleibenNachschlagbarSindAberNichtBeitretbar() {
        var enabled = new JobDefinition("miner", "Bergarbeiter", "Erze abbauen.", true, Set.of(ActivityType.BREAK_ORE));
        var disabled = new JobDefinition("woodcutter", "Holzfäller", "Holz sammeln.", false, Set.of(ActivityType.BREAK_LOG));
        var catalogue = new JobCatalogue(List.of(enabled, disabled));
        assertEquals(List.of(enabled), catalogue.available());
        assertEquals(disabled, catalogue.find("woodcutter").orElseThrow());
        assertTrue(catalogue.displayName("removed").contains("Definition entfernt"));
        assertThrows(IllegalArgumentException.class, () -> new JobCatalogue(List.of(enabled, enabled)));
        assertThrows(IllegalArgumentException.class, () -> new JobDefinition("../miner", "Name", "Text", true, Set.of(ActivityType.BREAK_ORE)));
    }
}
