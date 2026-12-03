package de.lightrixx.betterjobs.economy;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface EconomyGateway {
    enum CreditResult { CREDITED, ALREADY_PROCESSED, BALANCE_LIMIT, READ_ONLY, INVALID, FAILED }

    /**
     * Die Kennung muss vor dem Aufruf dauerhaft zum Anspruch gespeichert sein.
     * v0.1.0 löst noch keine Auszahlungen aus.
     */
    CompletableFuture<CreditResult> credit(UUID transaction, UUID player, String name,
                                           BigDecimal amount, String reason);

    String format(BigDecimal amount);
}
