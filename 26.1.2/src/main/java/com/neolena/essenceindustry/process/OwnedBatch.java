package com.neolena.essenceindustry.process;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** One machine-owned batch. All mutations replace one immutable snapshot, including cancellation.
 * External handlers must journal snapshot/restore in their transaction; this class never queries
 * external inventories and does not claim atomic disk saves across multiple owners.
 */
public final class OwnedBatch<K> {
    public record Job<K>(ProcessPlan<K> plan, BatchClock.State clock) {
        public Job {
            Objects.requireNonNull(plan);
            BatchClock.validate(plan.clock(), Objects.requireNonNull(clock));
        }
    }
    public record Snapshot<K>(int version, Map<K, Long> inputs, Map<K, Long> outputs,
            long energy, Job<K> job, long completed) {
        public Snapshot {
            if (version != 1 || energy < 0 || completed < 0)
                throw new IllegalArgumentException("Invalid process snapshot");
            inputs = ProcessPlan.quantities(inputs);
            outputs = ProcessPlan.quantities(outputs);
        }
    }
    public enum Admission { ACCEPTED, BUSY, MISSING_INPUT, OUTPUT_BLOCKED, REQUIREMENT_BLOCKED, COUNTER_LIMIT }

    private final Map<K, Long> inputCapacity, outputCapacity;
    private final long energyCapacity;
    private Snapshot<K> state = new Snapshot<>(1, Map.of(), Map.of(), 0, null, 0);

    public OwnedBatch(Map<K, Long> inputCapacity, Map<K, Long> outputCapacity, long energyCapacity) {
        this.inputCapacity = ProcessPlan.quantities(inputCapacity);
        this.outputCapacity = ProcessPlan.quantities(outputCapacity);
        if (energyCapacity < 0) throw new IllegalArgumentException("Negative energy capacity");
        this.energyCapacity = energyCapacity;
    }
    public Snapshot<K> snapshot() { return state; }
    public Map<K, Long> inputCapacities() { return inputCapacity; }
    public Map<K, Long> outputCapacities() { return outputCapacity; }
    public long energyCapacity() { return energyCapacity; }

    public void restore(Snapshot<K> saved) {
        Objects.requireNonNull(saved);
        if (saved.energy() > energyCapacity) throw new IllegalArgumentException("Energy exceeds capacity");
        requireFits(saved.inputs(), inputCapacity);
        requireFits(saved.outputs(), outputCapacity);
        if (saved.job() != null) {
            if (saved.completed() == Long.MAX_VALUE)
                throw new IllegalArgumentException("Active process exceeds batch counter limit");
            requireFits(add(saved.inputs(), held(saved.job().plan())), inputCapacity);
            requireFits(add(saved.outputs(), saved.job().plan().outputs()), outputCapacity);
        }
        state = saved;
    }
    public long insert(K key, long amount) {
        Objects.requireNonNull(key); nonnegative(amount);
        long reserved = state.job() == null ? 0 : held(state.job().plan()).getOrDefault(key, 0L);
        long n = Math.min(amount, inputCapacity.getOrDefault(key, 0L) - state.inputs().getOrDefault(key, 0L) - reserved);
        if (n > 0) state = copy(change(state.inputs(), key, n), state.outputs(), state.energy(), state.job(), state.completed());
        return n;
    }
    public long extractInput(K key, long amount) {
        Objects.requireNonNull(key); nonnegative(amount);
        long n = Math.min(amount, state.inputs().getOrDefault(key, 0L));
        if (n > 0) state = copy(change(state.inputs(), key, -n), state.outputs(), state.energy(), state.job(), state.completed());
        return n;
    }
    public long extractOutput(K key, long amount) {
        Objects.requireNonNull(key); nonnegative(amount);
        long n = Math.min(amount, state.outputs().getOrDefault(key, 0L));
        if (n > 0) state = copy(state.inputs(), change(state.outputs(), key, -n), state.energy(), state.job(), state.completed());
        return n;
    }
    public long insertEnergy(long amount) {
        nonnegative(amount);
        long n = Math.min(amount, energyCapacity - state.energy());
        if (n > 0) state = copy(state.inputs(), state.outputs(), state.energy() + n, state.job(), state.completed());
        return n;
    }
    public Admission accept(ProcessPlan<K> plan, Set<String> presentRequirements) {
        Objects.requireNonNull(plan); Objects.requireNonNull(presentRequirements);
        if (state.job() != null) return Admission.BUSY;
        if (state.completed() == Long.MAX_VALUE) return Admission.COUNTER_LIMIT;
        if (!presentRequirements.containsAll(plan.requirements())) return Admission.REQUIREMENT_BLOCKED;
        var held = held(plan);
        for (var e : held.entrySet())
            if (state.inputs().getOrDefault(e.getKey(), 0L) < e.getValue()) return Admission.MISSING_INPUT;
        if (!fitsAddition(state.outputs(), plan.outputs(), outputCapacity)) return Admission.OUTPUT_BLOCKED;
        var inputs = new HashMap<>(state.inputs());
        held.forEach((key, n) -> adjust(inputs, key, -n));
        state = copy(inputs, state.outputs(), state.energy(), new Job<>(plan, new BatchClock.State(0, 0)), state.completed());
        return Admission.ACCEPTED;
    }
    /** No job means no work. The accepted recipe is retained even if its registry entry changes. */
    public BatchClock.Status tick(Set<String> presentRequirements) {
        Objects.requireNonNull(presentRequirements);
        var job = state.job();
        if (job == null) throw new IllegalStateException("No accepted process");
        var plan = job.plan();
        var step = BatchClock.advance(plan.clock(), job.clock(), state.energy(),
                fitsAddition(state.outputs(), plan.outputs(), outputCapacity), presentRequirements.containsAll(plan.requirements()));
        if (step.status() == BatchClock.Status.COMPLETE) {
            state = copy(add(state.inputs(), plan.catalysts()), add(state.outputs(), plan.outputs()),
                    state.energy() - step.energyUsed(), null, Math.addExact(state.completed(), 1));
        } else if (step.status() == BatchClock.Status.PROCESSING) {
            state = copy(state.inputs(), state.outputs(), state.energy() - step.energyUsed(),
                    new Job<>(plan, step.state()), state.completed());
        }
        return step.status();
    }
    /** Return held ingredients and catalysts. Already spent FE is deliberately not refunded. */
    public boolean cancel() {
        if (state.job() == null) return false;
        state = copy(add(state.inputs(), held(state.job().plan())), state.outputs(), state.energy(), null, state.completed());
        return true;
    }
    private Snapshot<K> copy(Map<K, Long> inputs, Map<K, Long> outputs, long energy, Job<K> job, long completed) {
        return new Snapshot<>(1, inputs, outputs, energy, job, completed);
    }
    private static void nonnegative(long amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative transfer");
    }
    private static <K> Map<K, Long> held(ProcessPlan<K> plan) { return add(plan.consumed(), plan.catalysts()); }
    private static <K> Map<K, Long> add(Map<K, Long> a, Map<K, Long> b) {
        var result = new HashMap<>(a); b.forEach((key, n) -> adjust(result, key, n)); return result;
    }
    private static <K> Map<K, Long> change(Map<K, Long> source, K key, long amount) {
        var result = new HashMap<>(source); adjust(result, key, amount); return result;
    }
    private static <K> void adjust(Map<K, Long> values, K key, long amount) {
        long total = Math.addExact(values.getOrDefault(key, 0L), amount);
        if (total < 0) throw new IllegalArgumentException("Negative stored quantity");
        if (total == 0) values.remove(key); else values.put(key, total);
    }
    private static <K> void requireFits(Map<K, Long> values, Map<K, Long> capacities) {
        if (!fitsAddition(Map.of(), values, capacities)) throw new IllegalArgumentException("Resources exceed capacity");
    }
    private static <K> boolean fitsAddition(Map<K, Long> existing, Map<K, Long> added, Map<K, Long> capacities) {
        for (var e : added.entrySet())
            if (e.getValue() > capacities.getOrDefault(e.getKey(), 0L) - existing.getOrDefault(e.getKey(), 0L)) return false;
        return true;
    }
}
