package de.lightrixx.betterjobs.economy;

import de.lightrixx.betterjobs.storage.PayoutJournal;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PayoutServiceTest {
    @Test void ausstehendeBuchungBlockiertWeitereAbrufeBisZumDauerhaftenErgebnis() throws Exception {
        var database = new ArrayDeque<Runnable>();
        var server = new ArrayDeque<Runnable>();
        var journal = mock(PayoutJournal.class);
        var economy = mock(EconomyGateway.class);
        var service = new PayoutService(journal, economy, database::add, server::add, mock(Logger.class));
        var payment = new PayoutJournal.Payment(UUID.randomUUID(), UUID.randomUUID(), "Alex", BigDecimal.TEN, 1);
        when(journal.reserve(any(Instant.class))).thenReturn(List.of(payment));
        var response = new CompletableFuture<EconomyGateway.CreditResult>();
        when(economy.credit(payment.transaction(), payment.player(), "Alex", BigDecimal.TEN, "Berufslohn"))
                .thenReturn(response).thenReturn(CompletableFuture.completedFuture(EconomyGateway.CreditResult.ALREADY_PROCESSED));

        service.poll();
        service.poll();
        assertEquals(1, database.size());
        database.remove().run();
        verifyNoInteractions(economy);
        server.remove().run();
        service.poll();
        assertTrue(database.isEmpty());
        response.completeExceptionally(new IllegalStateException("Rückmeldung fehlt"));
        database.remove().run();
        verify(journal).finish(eq(payment), eq(EconomyGateway.CreditResult.FAILED), any());
        service.poll();
        database.remove().run();
        server.remove().run();
        database.remove().run();
        verify(economy, times(2)).credit(payment.transaction(), payment.player(), "Alex", BigDecimal.TEN, "Berufslohn");
        verify(journal).finish(eq(payment), eq(EconomyGateway.CreditResult.ALREADY_PROCESSED), any());
    }
}
