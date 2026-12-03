package de.Minefalo.economySystem.api;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Reine Test-Fassade des öffentlichen Vertrags, geprüft gegen EconomySystem 1e2a110. */
public interface EconomyApi {
    CompletableFuture<BigDecimal> guthaben(UUID player);
    CompletableFuture<BuchungsErgebnis> abbuchen(UUID transaction, UUID player, String name,
                                                BigDecimal amount, String source, String reason);
    CompletableFuture<BuchungsErgebnis> erstatten(UUID transaction, UUID player, String name,
                                                 BigDecimal amount, String source, String reason);
    String formatiere(BigDecimal amount);
}
