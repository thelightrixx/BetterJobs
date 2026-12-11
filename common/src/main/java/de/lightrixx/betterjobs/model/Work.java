package de.lightrixx.betterjobs.model;

import java.util.Objects;
import java.util.UUID;

public record Work(ActivityType type, Region region) {
    public record Region(UUID world, int x, int z) {
        public Region {
            Objects.requireNonNull(world);
        }
    }

    public Work(ActivityType type) {
        this(type, null);
    }

    public Work {
        if ((Objects.requireNonNull(type) == ActivityType.EXPLORE) != (region != null)) {
            throw new IllegalArgumentException("Nur Erkundung benötigt ein Gebiet.");
        }
    }
}
