package com.neolena.essenceindustry.process;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Resolved, immutable execution snapshot. K must be an immutable, component-sensitive resource key.
 * Tags and chance outputs are resolved before acceptance, never during a running operation.
 * Quantities use the key's native unit (items or mB); energy is FE.
 */
public record ProcessPlan<K>(int version, String recipeId, long generation,
        BatchClock.Definition clock, Map<K, Long> consumed, Map<K, Long> catalysts,
        Map<K, Long> outputs, Set<String> requirements) {
    public ProcessPlan {
        if (version != 1 || recipeId == null || recipeId.isBlank() || generation < 0)
            throw new IllegalArgumentException("Invalid process identity");
        Objects.requireNonNull(clock);
        consumed = quantities(consumed);
        catalysts = quantities(catalysts);
        outputs = quantities(outputs);
        requirements = Set.copyOf(requirements);
        if (requirements.stream().anyMatch(String::isBlank))
            throw new IllegalArgumentException("Empty requirement");
        for (var entry : consumed.entrySet())
            Math.addExact(entry.getValue(), catalysts.getOrDefault(entry.getKey(), 0L));
    }

    static <K> Map<K, Long> quantities(Map<K, Long> source) {
        var copy = Map.copyOf(source);
        if (copy.values().stream().anyMatch(n -> n <= 0))
            throw new IllegalArgumentException("Quantities must be positive");
        return copy;
    }
}
