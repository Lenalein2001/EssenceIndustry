package com.neolena.essenceindustry.fusion;

import com.neolena.essenceindustry.process.*;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** Fuel-machine adapter around the shared executor. Public pipe capacity excludes the held batch. */
public final class FusionFuelWork {
    public record View(long water, long lithium, long energy, long output, int progress,
                       long paid, boolean held, long completed) {}
    private final FusionFuelBatch.Kind kind;
    private final ProcessResource water = ProcessResource.fluid(FluidResource.of(Fluids.WATER));
    private final ProcessResource lithium = ProcessResource.item(ItemResource.of(FusionFuelProcessing.LITHIUM.get()));
    private final ProcessResource output;
    private final OwnedBatch<ProcessResource> work;
    private String reason = "Supply ingredients";

    public FusionFuelWork(FusionFuelBatch.Kind kind) {
        this.kind = java.util.Objects.requireNonNull(kind);
        output = ProcessResource.fluid(FluidResource.of(FusionFluids.fluid(kind == FusionFuelBatch.Kind.SEPARATOR ? "deuterium" : "tritium")));
        // Old machines could refill their free buffer while a separate batch was held.
        // Keep room for both here; transfer methods still expose exactly the old free capacity.
        work = new OwnedBatch<>(kind == FusionFuelBatch.Kind.SEPARATOR
                ? Map.of(water, FusionFuelBatch.WATER_CAPACITY * 2)
                : Map.of(lithium, FusionFuelBatch.LITHIUM_CAPACITY * 2),
                Map.of(output, FusionFuelBatch.OUTPUT_CAPACITY), FusionFuelBatch.ENERGY_CAPACITY);
    }
    public FusionFuelBatch.Kind kind() { return kind; }
    public String reason() { return reason; }
    public int duration() { return work.snapshot().job() != null ? work.snapshot().job().plan().clock().duration() : kind == FusionFuelBatch.Kind.SEPARATOR ? 200 : 400; }
    public long outputPerBatch() { return kind == FusionFuelBatch.Kind.SEPARATOR ? 10 : 1000; }
    public long cost() { return kind == FusionFuelBatch.Kind.SEPARATOR ? 400_000 : kind == FusionFuelBatch.Kind.ACTIVATOR ? 2_000_000 : 0; }
    public View snapshot() {
        var state = work.snapshot(); var job = state.job();
        return new View(state.inputs().getOrDefault(water, 0L), state.inputs().getOrDefault(lithium, 0L),
                state.energy(), state.outputs().getOrDefault(output, 0L), job == null ? 0 : job.clock().progress(),
                job == null ? 0 : job.clock().paid(), job != null, state.completed());
    }
    public OwnedBatch.Snapshot<ProcessResource> processSnapshot() { return work.snapshot(); }
    public void restore(OwnedBatch.Snapshot<ProcessResource> state) {
        // Public buffers remain bounded independently from escrow; corrupt saves stay recoverable.
        if (state.inputs().getOrDefault(water, 0L) > FusionFuelBatch.WATER_CAPACITY
                || state.inputs().getOrDefault(lithium, 0L) > FusionFuelBatch.LITHIUM_CAPACITY)
            throw new IllegalArgumentException("Fuel free buffer exceeds capacity");
        if (state.job() != null && !compatible(state.job().plan()))
            throw new IllegalArgumentException("Process does not fit fuel machine");
        if (state.job() != null) {
            var catalysts = state.job().plan().catalysts();
            if (catalysts.getOrDefault(water, 0L) > FusionFuelBatch.WATER_CAPACITY - state.inputs().getOrDefault(water, 0L)
                    || catalysts.getOrDefault(lithium, 0L) > FusionFuelBatch.LITHIUM_CAPACITY - state.inputs().getOrDefault(lithium, 0L))
                throw new IllegalArgumentException("No return space for fuel catalyst");
        }
        work.restore(state);
    }
    public boolean empty() { var s = work.snapshot(); return s.inputs().isEmpty() && s.outputs().isEmpty() && s.energy() == 0 && s.job() == null && s.completed() == 0; }
    public long addWater(long amount) { return insert(water, amount, kind == FusionFuelBatch.Kind.SEPARATOR ? FusionFuelBatch.WATER_CAPACITY : 0); }
    public long addLithium(long amount) { return insert(lithium, amount, kind == FusionFuelBatch.Kind.SEPARATOR ? 0 : FusionFuelBatch.LITHIUM_CAPACITY); }
    private long insert(ProcessResource key, long amount, long capacity) {
        if (amount < 0) throw new IllegalArgumentException("Negative transfer");
        long retained = work.snapshot().job() == null ? 0 : work.snapshot().job().plan().catalysts().getOrDefault(key, 0L);
        return work.insert(key, Math.min(amount, capacity - work.snapshot().inputs().getOrDefault(key, 0L) - retained));
    }
    public long takeLithium(long amount) { return work.extractInput(lithium, amount); }
    public long takeOutput(long amount) { return work.extractOutput(output, amount); }
    public long addEnergy(long amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative transfer");
        return kind == FusionFuelBatch.Kind.IRRADIATOR ? 0 : work.insertEnergy(amount);
    }
    public void tick(ServerLevel level, boolean irradiated) {
        Set<String> requirements = irradiated ? Set.of("operating_fission") : Set.of();
        if (kind == FusionFuelBatch.Kind.IRRADIATOR && !irradiated) { reason = "Place against an operating fission reactor"; return; }
        if (work.snapshot().job() == null) {
            if (work.snapshot().completed() == Long.MAX_VALUE) { reason = "Batch counter limit reached"; return; }
            var candidate = ProcessRecipes.find(level, machine(), work.snapshot().inputs(), requirements, level.getRandom(),
                    this::outputFits, payment -> work.snapshot().energy() >= payment);
            if (candidate.isEmpty()) { reason = "Supply matching ingredients, FE and output space"; return; }
            if (!compatible(candidate.get())) { reason = "Recipe does not fit this machine's ports"; return; }
            var admission = work.accept(candidate.get(), requirements);
            if (admission != OwnedBatch.Admission.ACCEPTED) { reason = admission.name(); return; }
        }
        reason = switch (work.tick(requirements)) {
            case PROCESSING -> "Processing";
            case COMPLETE -> "Batch complete";
            case NEEDS_ENERGY -> "Supply FE";
            case OUTPUT_BLOCKED -> "Extract " + (kind == FusionFuelBatch.Kind.SEPARATOR ? "deuterium" : "tritium");
            case REQUIREMENT_BLOCKED -> "Place against an operating fission reactor";
        };
    }
    private boolean outputFits(Map<ProcessResource, Long> products) {
        for (var e : products.entrySet())
            if (!e.getKey().equals(output) || e.getValue() > FusionFuelBatch.OUTPUT_CAPACITY - work.snapshot().outputs().getOrDefault(output, 0L)) return false;
        return true;
    }
    private boolean compatible(ProcessPlan<ProcessResource> plan) {
        var input = kind == FusionFuelBatch.Kind.SEPARATOR ? water : lithium;
        long capacity = kind == FusionFuelBatch.Kind.SEPARATOR ? FusionFuelBatch.WATER_CAPACITY : FusionFuelBatch.LITHIUM_CAPACITY;
        if (!plan.requirements().stream().allMatch(r -> r.equals("operating_fission"))) return false;
        if (!plan.consumed().keySet().stream().allMatch(input::equals) || !plan.catalysts().keySet().stream().allMatch(input::equals)) return false;
        if (plan.consumed().getOrDefault(input, 0L) > capacity - plan.catalysts().getOrDefault(input, 0L)) return false;
        return plan.outputs().entrySet().stream().allMatch(e -> e.getKey().equals(output) && e.getValue() <= FusionFuelBatch.OUTPUT_CAPACITY);
    }
    public String machine() { return "essenceindustry:" + switch (kind) { case SEPARATOR -> "isotope_separator"; case ACTIVATOR -> "neutron_activator"; case IRRADIATOR -> "lithium_irradiator"; }; }

    /** Only the old state is interpreted using old constants. Future jobs always use native recipes. */
    public void restoreLegacy(FusionFuelBatch.State old) {
        var validator = new FusionFuelBatch(kind); validator.restore(old);
        var inputs = new HashMap<ProcessResource, Long>();
        if (old.water() > 0) inputs.put(water, old.water());
        if (old.lithium() > 0) inputs.put(lithium, old.lithium());
        OwnedBatch.Job<ProcessResource> job = null;
        if (old.held()) {
            var plan = new ProcessPlan<>(1, machine() + "/legacy", 0,
                    new BatchClock.Definition(kind == FusionFuelBatch.Kind.SEPARATOR ? 200 : 400, cost()),
                    Map.of(kind == FusionFuelBatch.Kind.SEPARATOR ? water : lithium, kind == FusionFuelBatch.Kind.SEPARATOR ? 1000L : 1L),
                    Map.of(), Map.of(output, outputPerBatch()), kind == FusionFuelBatch.Kind.IRRADIATOR ? Set.of("operating_fission") : Set.of());
            job = new OwnedBatch.Job<>(plan, new BatchClock.State(old.progress(), old.paid()));
        }
        restore(new OwnedBatch.Snapshot<>(1, inputs, old.output() == 0 ? Map.of() : Map.of(output, old.output()), old.energy(), job, old.completed()));
    }
}
