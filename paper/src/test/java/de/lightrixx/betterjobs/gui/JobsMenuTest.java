package de.lightrixx.betterjobs.gui;

import de.lightrixx.betterjobs.config.Settings;
import de.lightrixx.betterjobs.model.ActivityType;
import de.lightrixx.betterjobs.model.JobCatalogue;
import de.lightrixx.betterjobs.model.JobDefinition;
import de.lightrixx.betterjobs.storage.JobRepository.Membership;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class JobsMenuTest {
    @Test void nurPassendeKlicksLoesenBefehleAusAuchBeiEntferntenJobs() {
        var job = new JobDefinition("miner", "Bergarbeiter", "Erze", true, Set.of(ActivityType.BREAK_ORE));
        var settings = new Settings(mock(Settings.Database.class), 2, new JobCatalogue(List.of(job)), Map.of());
        var member = new Membership("removed", Instant.EPOCH, 0, BigDecimal.ZERO);
        var menu = new JobsMenu.Session(UUID.randomUUID(), settings, List.of(member), 0, 2);
        menu.jobs.put(12, "removed");
        menu.jobs.put(13, "miner");
        assertNull(JobsMenu.action(menu, 12, ClickType.LEFT));
        assertNull(JobsMenu.action(menu, 12, ClickType.SHIFT_LEFT));
        assertEquals("leave removed", JobsMenu.action(menu, 12, ClickType.RIGHT));
        assertEquals("join miner", JobsMenu.action(menu, 13, ClickType.LEFT));
        assertEquals("top miner", JobsMenu.action(menu, 13, ClickType.SHIFT_LEFT));
        assertNull(JobsMenu.action(menu, 13, ClickType.RIGHT));
        assertNull(JobsMenu.action(menu, 13, ClickType.NUMBER_KEY));
        assertNull(JobsMenu.action(menu, 45, ClickType.LEFT));
        assertNull(JobsMenu.action(menu, 67, ClickType.LEFT));
        assertEquals("page", JobsMenu.action(menu, 53, ClickType.LEFT));
    }
}
