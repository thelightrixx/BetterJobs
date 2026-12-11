package de.lightrixx.betterjobs.economy;

import de.lightrixx.betterjobs.storage.PayoutJournal;
import de.lightrixx.betterjobs.storage.PayoutJournal.Payment;
import org.slf4j.Logger;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PayoutService {
    private final PayoutJournal journal;
    private final EconomyGateway economy;
    private final Executor database;
    private final Executor server;
    private final Logger log;
    private final AtomicBoolean running = new AtomicBoolean();

    public PayoutService(PayoutJournal journal, EconomyGateway economy, Executor database, Executor server, Logger log) {
        this.journal = journal;
        this.economy = economy;
        this.database = database;
        this.server = server;
        this.log = log;
    }

    public void poll() {
        if (!running.compareAndSet(false, true)) return;
        try {
            database.execute(() -> {
                try {
                    var payments = journal.reserve(Instant.now());
                    if (payments.isEmpty()) {
                        running.set(false);
                        return;
                    }
                    server.execute(() -> CompletableFuture.allOf(payments.stream()
                            .map(this::credit).toArray(CompletableFuture[]::new))
                            .whenComplete((ignored, failure) -> {
                                running.set(false);
                                if (failure != null) log.error("Buchungsstatus bleibt bis zur Wiederholung offen.", failure);
                            }));
                } catch (Exception failure) {
                    running.set(false);
                    log.error("Offene BetterJobs-Buchungen konnten nicht abgerufen werden.", failure);
                }
            });
        } catch (RejectedExecutionException full) {
            running.set(false);
            log.debug("Auszahlungen wegen voller Warteschlange verschoben.", full);
        }
    }

    private CompletableFuture<Void> credit(Payment payment) {
        CompletableFuture<EconomyGateway.CreditResult> result;
        try {
            result = economy.credit(payment.transaction(), payment.player(), payment.name(), payment.amount(), "Berufslohn");
        } catch (RuntimeException failure) {
            result = CompletableFuture.failedFuture(failure);
        }
        return result.orTimeout(15, TimeUnit.SECONDS).handleAsync((status, failure) -> {
            if (failure != null) {
                log.warn("EconomySystem-Buchung {} unklar. Wiederholung mit gleicher Kennung.", payment.transaction(), failure);
                status = EconomyGateway.CreditResult.FAILED;
            } else if (status != EconomyGateway.CreditResult.CREDITED && status != EconomyGateway.CreditResult.ALREADY_PROCESSED) {
                log.warn("Buchung {} bleibt offen. EconomySystem meldet {}.", payment.transaction(), status);
            }
            try {
                journal.finish(payment, status, Instant.now());
            } catch (Exception error) {
                log.error("Ergebnis der Buchung {} konnte nicht gespeichert werden.", payment.transaction(), error);
            }
            return null;
        }, database);
    }
}
