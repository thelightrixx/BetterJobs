package de.lightrixx.betterjobs.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;

public record Reward(int xp, BigDecimal base, BigDecimal increase) {
    public static final int MAX_LEVEL = 50;

    public Reward {
        if (xp < 1 || xp > 10000) throw new IllegalArgumentException("XP müssen zwischen 1 und 10000 liegen.");
        base = money(base);
        increase = money(increase);
    }

    private static BigDecimal money(BigDecimal amount) {
        if (Objects.requireNonNull(amount).signum() < 0 || amount.compareTo(BigDecimal.valueOf(1000000)) > 0) {
            throw new IllegalArgumentException("Der Lohn muss zwischen 0 und 1000000 liegen.");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    public static Reward defaults(String id) {
        return id.equals("miner")
                ? new Reward(10, new BigDecimal("1.00"), new BigDecimal("0.05"))
                : new Reward(5, new BigDecimal("0.50"), new BigDecimal("0.02"));
    }

    public static int level(long totalXp) {
        if (totalXp < 0) throw new IllegalArgumentException("Erfahrung darf nicht negativ sein.");
        int level = 1;
        while (level < MAX_LEVEL && totalXp >= threshold(level)) level++;
        return level;
    }

    private static long threshold(int level) {
        return 50L * level * (level + 1);
    }

    public static long remaining(long totalXp) {
        int level = level(totalXp);
        return level == MAX_LEVEL ? 0 : threshold(level) - totalXp;
    }

    public BigDecimal wage(long totalXp) {
        return base.add(increase.multiply(BigDecimal.valueOf(level(totalXp) - 1)));
    }

    public record Advancement(long actions, int level, BigDecimal wage) { }

    public Optional<Advancement> nextAdvancement(long totalXp) {
        long missing = remaining(totalXp);
        if (missing == 0) return Optional.empty();
        long actions = Math.ceilDiv(missing, xp);
        // Eine Aktion kann mehrere Level überspringen.
        long after = totalXp + actions * xp;
        return Optional.of(new Advancement(actions, level(after), wage(after)));
    }

    public record Gain(long totalXp, BigDecimal amount) { }

    public Gain apply(long previousXp, int count) {
        if (count < 1 || count > 64) throw new IllegalArgumentException("Ungültige Anzahl an Tätigkeiten.");
        BigDecimal amount = BigDecimal.ZERO;
        long total = previousXp;
        // Auch innerhalb einer Sammelbuchung gilt der neue Lohn ab der nächsten Aktion.
        for (int i = 0; i < count; i++) {
            amount = amount.add(wage(total));
            total = Math.addExact(total, xp);
        }
        return new Gain(total, amount);
    }
}
