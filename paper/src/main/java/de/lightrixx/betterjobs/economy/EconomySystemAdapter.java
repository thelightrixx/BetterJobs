package de.lightrixx.betterjobs.economy;

import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Nutzt ausschließlich den öffentlichen Bukkit-Service; EconomySystem wird nicht mitgeliefert. */
public final class EconomySystemAdapter implements EconomyGateway {
    private final Server server;
    private final Plugin economy;
    private final Class<?> contract;
    private final Object api;
    private final Method credit;
    private final Method format;

    public EconomySystemAdapter(Server server) throws ReflectiveOperationException {
        this.server = Objects.requireNonNull(server);
        economy = server.getPluginManager().getPlugin("EconomySystem");
        if (economy == null || !economy.isEnabled()) throw new IllegalStateException("EconomySystem ist nicht aktiv.");
        contract = Class.forName("de.Minefalo.economySystem.api.EconomyApi", false, economy.getClass().getClassLoader());
        api = server.getServicesManager().load(contract);
        if (api == null) throw new IllegalStateException("EconomySystem hat keine öffentliche EconomyApi registriert.");
        credit = contract.getMethod("erstatten", UUID.class, UUID.class, String.class, BigDecimal.class, String.class, String.class);
        format = contract.getMethod("formatiere", BigDecimal.class);
    }

    public boolean available() {
        return economy.isEnabled() && server.getServicesManager().load(contract) == api;
    }

    @Override
    public CompletableFuture<CreditResult> credit(UUID transaction, UUID player, String name,
                                                  BigDecimal amount, String reason) {
        Objects.requireNonNull(transaction);
        Objects.requireNonNull(player);
        Objects.requireNonNull(name);
        Objects.requireNonNull(reason);
        if (Objects.requireNonNull(amount).signum() <= 0) throw new IllegalArgumentException("Der Betrag muss positiv sein.");
        if (!available()) return CompletableFuture.failedFuture(new IllegalStateException("Der EconomySystem-Service ist nicht mehr verfügbar."));
        try {
            Object value = credit.invoke(api, transaction, player, name, amount, "BetterJobs", reason);
            if (!(value instanceof CompletableFuture<?> future)) {
                return CompletableFuture.failedFuture(new IllegalStateException("EconomyApi lieferte kein CompletableFuture."));
            }
            return future.thenApply(result -> {
                if (!(result instanceof Enum<?> code)) throw new IllegalStateException("Ungültiges EconomyApi-Ergebnis.");
                return switch (code.name()) {
                    case "OK" -> CreditResult.CREDITED;
                    case "DUPLIKAT" -> CreditResult.ALREADY_PROCESSED;
                    case "MAXIMUM" -> CreditResult.BALANCE_LIMIT;
                    case "NICHT_ERLAUBT" -> CreditResult.READ_ONLY;
                    case "UNGUELTIGER_BETRAG" -> CreditResult.INVALID;
                    case "FEHLER", "KEIN_GELD" -> CreditResult.FAILED;
                    default -> throw new IllegalStateException("Unbekanntes EconomyApi-Ergebnis: " + code.name());
                };
            });
        } catch (InvocationTargetException failure) {
            return CompletableFuture.failedFuture(failure.getCause());
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    @Override
    public String format(BigDecimal amount) {
        try {
            Object value = format.invoke(api, Objects.requireNonNull(amount));
            if (!(value instanceof String text)) throw new IllegalStateException("Ungültige EconomyApi-Formatierung.");
            return text;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Währungsformatierung fehlgeschlagen.", failure);
        }
    }
}
