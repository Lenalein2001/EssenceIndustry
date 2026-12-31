package com.neolena.essenceindustry.process;

import java.util.Objects;

/** Pure loaded-tick progress and payment calculation; resource ownership remains with the caller. */
public final class BatchClock {
    private BatchClock() {}

    public record Definition(int duration, long energy) {
        public Definition {
            if (duration <= 0 || energy < 0) throw new IllegalArgumentException("Invalid batch definition");
        }
    }

    public record State(int progress, long paid) {
        public State {
            if (progress < 0 || paid < 0) throw new IllegalArgumentException("Invalid batch clock state");
        }
    }

    public enum Status { PROCESSING, COMPLETE, NEEDS_ENERGY, OUTPUT_BLOCKED, REQUIREMENT_BLOCKED }

    public record Step(State state, long energyUsed, Status status) {}

    /** Cumulative floor-rounded payment, without overflowing totalEnergy * progress. */
    public static long due(Definition definition, int progress) {
        Objects.requireNonNull(definition, "definition");
        if (progress < 0 || progress > definition.duration()) {
            throw new IllegalArgumentException("Progress outside batch duration");
        }
        long quotient = definition.energy() / definition.duration();
        long remainder = definition.energy() % definition.duration();
        return quotient * progress + remainder * progress / definition.duration();
    }

    /** Only incomplete states are stored; completion resets the clock. */
    public static void validate(Definition definition, State state) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(state, "state");
        if (state.progress() >= definition.duration() || state.paid() != due(definition, state.progress())) {
            throw new IllegalArgumentException("Batch clock does not match its definition");
        }
    }

    public static Step advance(Definition definition, State state, long availableEnergy,
                               boolean outputReady, boolean requirementReady) {
        validate(definition, state);
        if (availableEnergy < 0) throw new IllegalArgumentException("Negative available energy");
        if (!outputReady) return new Step(state, 0, Status.OUTPUT_BLOCKED);
        if (!requirementReady) return new Step(state, 0, Status.REQUIREMENT_BLOCKED);
        int nextProgress = state.progress() + 1;
        long nextPaid = due(definition, nextProgress);
        long payment = nextPaid - state.paid();
        if (availableEnergy < payment) return new Step(state, 0, Status.NEEDS_ENERGY);
        if (nextProgress == definition.duration()) return new Step(new State(0, 0), payment, Status.COMPLETE);
        return new Step(new State(nextProgress, nextPaid), payment, Status.PROCESSING);
    }
}
