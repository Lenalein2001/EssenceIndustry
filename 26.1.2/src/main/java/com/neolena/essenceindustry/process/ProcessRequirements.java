package com.neolena.essenceindustry.process;

import java.util.*;

/** Thresholds are requirements, not consumed resources. They remain explicit in recipe JSON. */
public final class ProcessRequirements {
    private static final String PREFIX = "minimum:";
    public static Set<String> encode(Set<String> flags, Map<String,Long> minimums) {
        for(var flag:flags)if(flag.isBlank()||flag.startsWith(PREFIX))throw new IllegalArgumentException("Invalid named requirement");
        var result = new HashSet<>(flags);
        minimums.forEach((key,value) -> {
            if (key.isBlank() || key.contains("=") || value < 0) throw new IllegalArgumentException("Invalid minimum requirement");
            result.add(PREFIX + key + "=" + value);
        });
        return Set.copyOf(result);
    }
    public static Set<String> satisfied(Set<String> required, Set<String> flags, Map<String,Long> environment) {
        var result = new HashSet<String>();
        for (var token : required) {
            if (!token.startsWith(PREFIX)) { if (flags.contains(token)) result.add(token); continue; }
            int separator = token.lastIndexOf('=');
            if (separator <= PREFIX.length()) continue;
            try {
                long minimum = Long.parseLong(token.substring(separator+1));
                var value = environment.get(token.substring(PREFIX.length(),separator));
                if (minimum >= 0 && value != null && value >= minimum) result.add(token);
            } catch (NumberFormatException ignored) { /* Invalid stored requirement remains unsatisfied. */ }
        }
        return Set.copyOf(result);
    }
    private ProcessRequirements() {}
}
