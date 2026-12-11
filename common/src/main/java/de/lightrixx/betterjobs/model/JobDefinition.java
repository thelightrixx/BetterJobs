package de.lightrixx.betterjobs.model;

import java.util.Objects;
import java.util.Set;

public record JobDefinition(String id, String name, String description, boolean enabled,
                            Set<ActivityType> activities, Reward reward) {
    public JobDefinition(String id, String name, String description, boolean enabled, Set<ActivityType> activities) {
        this(id, name, description, enabled, activities, Reward.defaults(id));
    }

    public JobDefinition {
        requireId(id);
        name = text(name, 64, "Jobname");
        description = text(description, 256, "Jobbeschreibung");
        activities = Set.copyOf(activities);
        Objects.requireNonNull(reward);
        if (activities.isEmpty()) throw new IllegalArgumentException("Ein Job braucht mindestens eine Tätigkeit.");
    }

    public static String requireId(String id) {
        Objects.requireNonNull(id, "Job-ID");
        if (!id.matches("[a-z][a-z0-9_-]{0,47}")) {
            throw new IllegalArgumentException("Job-IDs brauchen 1–48 kleine ASCII-Zeichen, Ziffern, _ oder -.");
        }
        return id;
    }

    private static String text(String value, int maximum, String field) {
        Objects.requireNonNull(value, field);
        value = value.strip();
        if (value.isEmpty() || value.length() > maximum || value.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(field + " ist leer, zu lang oder enthält Steuerzeichen.");
        }
        return value;
    }
}
