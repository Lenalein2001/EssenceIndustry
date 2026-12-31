package com.neolena.essenceindustry.process;

import com.mojang.serialization.*;
import com.mojang.datafixers.util.Pair;
import java.util.stream.Stream;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;

/** Registry-aware codecs. Decode with registry serialization ops; unknown resources fail closed. */
public final class ProcessCodecs {
    public static final Codec<Long> POSITIVE = Codec.LONG.validate(n -> n > 0 ? DataResult.success(n) : DataResult.error(() -> "Expected positive quantity"));
    public static final Codec<Long> NONNEGATIVE = Codec.LONG.validate(n -> n >= 0 ? DataResult.success(n) : DataResult.error(() -> "Expected nonnegative quantity"));
    public record Quantity(ProcessResource resource, long amount) {}
    public static final Codec<Quantity> QUANTITY = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
            ProcessResource.CODEC.fieldOf("resource").forGetter(Quantity::resource),
            POSITIVE.fieldOf("amount").forGetter(Quantity::amount)).apply(i, Quantity::new)));
    public static final Codec<Map<ProcessResource, Long>> QUANTITIES = QUANTITY.listOf(0, 256).comapFlatMap(list -> {
        var result = new LinkedHashMap<ProcessResource,Long>();
        for (var q : list) if (result.put(q.resource(), q.amount()) != null)
            return DataResult.error(() -> "Duplicate resource key in stored quantities");
        return DataResult.success(Map.copyOf(result));
    }, map -> map.entrySet().stream().map(e -> new Quantity(e.getKey(), e.getValue())).toList());
    public static final Codec<BatchClock.Definition> CLOCK = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("duration").forGetter(BatchClock.Definition::duration),
            NONNEGATIVE.fieldOf("energy").forGetter(BatchClock.Definition::energy)).apply(i, BatchClock.Definition::new)));
    public static final Codec<BatchClock.State> CLOCK_STATE = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0,Integer.MAX_VALUE).fieldOf("progress").forGetter(BatchClock.State::progress),
            NONNEGATIVE.fieldOf("paid").forGetter(BatchClock.State::paid)).apply(i, BatchClock.State::new)));
    public static final Codec<Set<String>> REQUIREMENTS = Codec.STRING.listOf(0,128).xmap(Set::copyOf, ArrayList::new);
    public static final Codec<ProcessPlan<ProcessResource>> PLAN = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1,1).fieldOf("version").forGetter(ProcessPlan::version),
            Codec.STRING.fieldOf("recipe_id").forGetter(ProcessPlan::recipeId),
            NONNEGATIVE.fieldOf("generation").forGetter(ProcessPlan::generation),
            CLOCK.fieldOf("clock").forGetter(ProcessPlan::clock),
            QUANTITIES.fieldOf("consumed").forGetter(ProcessPlan::consumed),
            QUANTITIES.fieldOf("catalysts").forGetter(ProcessPlan::catalysts),
            QUANTITIES.fieldOf("outputs").forGetter(ProcessPlan::outputs),
            REQUIREMENTS.fieldOf("requirements").forGetter(ProcessPlan::requirements)
    ).apply(i, ProcessPlan::new)));
    public static final Codec<OwnedBatch.Job<ProcessResource>> JOB = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
            PLAN.fieldOf("plan").forGetter(OwnedBatch.Job::plan),
            CLOCK_STATE.fieldOf("clock").forGetter(OwnedBatch.Job::clock)).apply(i, OwnedBatch.Job::new)));
    public static final Codec<OwnedBatch.Snapshot<ProcessResource>> SNAPSHOT = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1,1).fieldOf("version").forGetter(OwnedBatch.Snapshot::version),
            QUANTITIES.fieldOf("inputs").forGetter(OwnedBatch.Snapshot::inputs),
            QUANTITIES.fieldOf("outputs").forGetter(OwnedBatch.Snapshot::outputs),
            NONNEGATIVE.fieldOf("energy").forGetter(OwnedBatch.Snapshot::energy),
            JOB.optionalFieldOf("job").forGetter(s -> Optional.ofNullable(s.job())),
            NONNEGATIVE.fieldOf("completed").forGetter(OwnedBatch.Snapshot::completed)
    ).apply(i, (v,in,out,e,j,c) -> new OwnedBatch.Snapshot<>(v,in,out,e,j.orElse(null),c))));
    private ProcessCodecs() {}
}
