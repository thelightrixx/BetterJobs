package de.lightrixx.betterjobs.economy;

import de.Minefalo.economySystem.api.BuchungsErgebnis;
import de.Minefalo.economySystem.api.EconomyApi;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EconomySystemAdapterTest {
    private final Server server = mock(Server.class);
    private final Plugin plugin = mock(Plugin.class);
    private final PluginManager plugins = mock(PluginManager.class);
    private final ServicesManager services = mock(ServicesManager.class);
    private final EconomyApi api = mock(EconomyApi.class);
    private EconomySystemAdapter adapter;

    @BeforeEach void setup() throws ReflectiveOperationException {
        when(server.getPluginManager()).thenReturn(plugins);
        when(plugins.getPlugin("EconomySystem")).thenReturn(plugin);
        when(plugin.isEnabled()).thenReturn(true);
        when(server.getServicesManager()).thenReturn(services);
        when(services.load(EconomyApi.class)).thenReturn(api);
        adapter = new EconomySystemAdapter(server);
    }

    @ParameterizedTest
    @CsvSource({"OK,CREDITED", "DUPLIKAT,ALREADY_PROCESSED", "MAXIMUM,BALANCE_LIMIT",
            "NICHT_ERLAUBT,READ_ONLY", "UNGUELTIGER_BETRAG,INVALID", "FEHLER,FAILED", "KEIN_GELD,FAILED"})
    void oeffentlicheErgebnisseUndBuchungsparameterBleibenErhalten(BuchungsErgebnis upstream,
                                                                 EconomyGateway.CreditResult expected) {
        var transaction = UUID.randomUUID();
        var player = UUID.randomUUID();
        var amount = new BigDecimal("12.34");
        when(api.erstatten(transaction, player, "Spieler", amount, "BetterJobs", "Job miner"))
                .thenReturn(CompletableFuture.completedFuture(upstream));
        assertEquals(expected, adapter.credit(transaction, player, "Spieler", amount, "Job miner").join());
        verify(api).erstatten(transaction, player, "Spieler", amount, "BetterJobs", "Job miner");
        verifyNoMoreInteractions(api);
    }

    @Test void apiFehlerUndFehlenderServiceWerdenNichtAlsErfolgGemeldet() {
        var failure = new IllegalStateException("Speicherfehler");
        when(api.erstatten(any(), any(), anyString(), any(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(failure));
        var result = adapter.credit(UUID.randomUUID(), UUID.randomUUID(), "Name", BigDecimal.ONE, "Grund");
        assertSame(failure, assertThrows(CompletionException.class, result::join).getCause());
        when(services.load(EconomyApi.class)).thenReturn(null);
        assertFalse(adapter.available());
        assertThrows(IllegalStateException.class, () -> new EconomySystemAdapter(server));
        assertThrows(CompletionException.class,
                () -> adapter.credit(UUID.randomUUID(), UUID.randomUUID(), "Name", BigDecimal.ONE, "Grund").join());
    }

    @Test void waehrungsformatierungKommtAusEconomySystem() {
        var amount = new BigDecimal("12.34");
        when(api.formatiere(amount)).thenReturn("12,34 €");
        assertEquals("12,34 €", adapter.format(amount));
    }
}
