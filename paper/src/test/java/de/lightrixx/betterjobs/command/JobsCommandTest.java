package de.lightrixx.betterjobs.command;

import de.lightrixx.betterjobs.BetterJobsPlugin;
import de.lightrixx.betterjobs.config.Settings;
import de.lightrixx.betterjobs.storage.PayoutJournal.Entry;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.*;

class JobsCommandTest {
    private final BetterJobsPlugin plugin = mock(BetterJobsPlugin.class);
    private final CommandSender sender = mock(CommandSender.class);
    private final JobsCommand command = new JobsCommand(plugin);
    private final Instant now = ZonedDateTime.of(2026, 12, 12, 10, 0, 0, 0, ZoneId.systemDefault()).toInstant();

    @Test void offeneBuchungenZeigenLetztesErgebnisUndFruehestenVersuchInServerzeit() {
        var settings = mock(Settings.class);
        when(plugin.settings()).thenReturn(settings);
        when(settings.messages()).thenReturn(Map.of("payment-limit", "Kontolimit", "payment-queued", "Wartet",
                "payment-unconfirmed", "Unbestätigt", "payment-denied", "Abgelehnt", "payment-invalid", "Betrag"));
        when(plugin.format(BigDecimal.ONE)).thenReturn("1,00");
        command.showPayment(sender, new Entry(UUID.randomUUID(), now, BigDecimal.ONE, false, 1,
                "BALANCE_LIMIT", now.plusSeconds(30)), now);
        verify(plugin).send(sender, "payment-wait", Map.of("state", "Kontolimit", "date", "12.12. 10:00:30"));
        command.showPayment(sender, new Entry(UUID.randomUUID(), now, BigDecimal.ONE, false, 0, null, now), now);
        verify(plugin).send(sender, "payment-due", Map.of("state", "Wartet"));
        for (String code : new String[]{null, "FAILED", "UNKNOWN", "READ_ONLY", "INVALID"}) {
            command.showPayment(sender, new Entry(UUID.randomUUID(), now, BigDecimal.ONE, false, 1, code, now), now);
        }
        verify(plugin, times(3)).send(sender, "payment-due", Map.of("state", "Unbestätigt"));
        verify(plugin).send(sender, "payment-due", Map.of("state", "Abgelehnt"));
        verify(plugin).send(sender, "payment-due", Map.of("state", "Betrag"));
    }

    @Test void bestaetigteBuchungZeigtNurDenBisherigenEintrag() {
        var id = UUID.randomUUID();
        when(plugin.format(BigDecimal.ONE)).thenReturn("1,00");
        command.showPayment(sender, new Entry(id, now, BigDecimal.ONE, true), now);
        verify(plugin).send(sender, "payment", Map.of("amount", "1,00", "date", "12.12. 10:00:00",
                "state", "gebucht", "id", id.toString()));
        verify(plugin).format(BigDecimal.ONE);
        verifyNoMoreInteractions(plugin);
    }
}
