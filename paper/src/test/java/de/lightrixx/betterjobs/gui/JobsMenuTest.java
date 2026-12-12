package de.lightrixx.betterjobs.gui;

import de.lightrixx.betterjobs.BetterJobsPlugin;
import de.lightrixx.betterjobs.config.Settings;
import de.lightrixx.betterjobs.model.ActivityType;
import de.lightrixx.betterjobs.model.JobCatalogue;
import de.lightrixx.betterjobs.model.JobDefinition;
import de.lightrixx.betterjobs.model.Reward;
import de.lightrixx.betterjobs.storage.JobRepository.Membership;
import de.lightrixx.betterjobs.storage.JobRepository.MenuData;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobsMenuTest {
    @Test void nurPassendeKlicksLoesenBefehleAusAuchBeiEntferntenJobs() {
        var job = new JobDefinition("miner", "Bergarbeiter", "Erze", true, Set.of(ActivityType.BREAK_ORE));
        var settings = new Settings(mock(Settings.Database.class), 2, new JobCatalogue(List.of(job)), Map.of());
        var member = new Membership("removed", Instant.EPOCH, 0, BigDecimal.ZERO);
        var data = new MenuData(List.of(member), Map.of("miner", 100L));
        var menu = new JobsMenu.Session(UUID.randomUUID(), settings, data, 0, 2);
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

    @Test void wiedereinstiegNutztDenAktuellenTarifUndDasGespeicherteLevel() {
        var plugin = mock(BetterJobsPlugin.class);
        when(plugin.settings()).thenReturn(new Settings(mock(Settings.Database.class), 2, new JobCatalogue(List.of()),
                Map.of("menu-return", "Level <level> · <xp> XP · <wage>")));
        when(plugin.format(new BigDecimal("2.50"))).thenReturn("2,50 Taler");
        var reward = new Reward(10, new BigDecimal("2.00"), new BigDecimal("0.25"));
        var line = new JobsMenu(plugin).returning(reward, 310);
        assertEquals("Level 3 · 310 XP · 2,50 Taler", PlainTextComponentSerializer.plainText().serialize(line));
    }
}
