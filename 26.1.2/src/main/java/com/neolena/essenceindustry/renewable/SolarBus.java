package com.neolena.essenceindustry.renewable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** One output view per panel. Only the individual buffers are stored in the save. */
final class SolarBus implements EnergyHandler {
    private final GeneratorTile owner;
    private Group group;

    private static final class Group {
        final List<GeneratorTile> members = new ArrayList<>();
        long capacity;
        boolean valid = true;
    }

    SolarBus(GeneratorTile owner) { this.owner = owner; }

    void invalidate() {
        if (group != null) {
            group.valid = false;
            group.members.clear();
            group = null;
        }
    }

    // Only walk loaded blocks after the topology changes, never on a render or generation tick.
    private Group network() {
        if (owner.isRemoved() || !(owner.getLevel() instanceof ServerLevel world)
                || !world.hasChunkAt(owner.getBlockPos()) || world.getBlockEntity(owner.getBlockPos()) != owner)
            return null;
        if (group != null && group.valid) return group;
        var found = new Group();
        var seen = new HashSet<GeneratorTile>();
        seen.add(owner);
        found.members.add(owner);
        for (int i = 0; i < found.members.size(); i++) {
            var tile = found.members.get(i);
            found.capacity += tile.output.getCapacityAsLong();
            for (var side : Direction.Plane.HORIZONTAL) {
                var next = tile.getBlockPos().relative(side);
                if (world.hasChunkAt(next) && SolarPanel.connects(tile.getBlockState(), world.getBlockState(next))
                        && world.getBlockEntity(next) instanceof GeneratorTile other && !other.isRemoved() && seen.add(other))
                    found.members.add(other);
            }
        }
        for (var tile : found.members) {
            tile.bus.invalidate();
            tile.bus.group = found;
        }
        return found;
    }

    @Override public long getAmountAsLong() {
        var current = network();
        long sum = 0;
        if (current != null) for (var tile : current.members) sum += tile.output.getAmountAsLong();
        return sum;
    }

    @Override public long getCapacityAsLong() {
        var current = network();
        return current == null ? 0 : current.capacity;
    }

    @Override public int insert(int amount, TransactionContext tx) { return 0; }

    @Override public int extract(int amount, TransactionContext tx) {
        var current = network();
        if (current == null) return 0;
        int remaining = amount;
        for (var tile : current.members) {
            if (remaining <= 0) break;
            remaining -= tile.output.extract(remaining, tx);
        }
        return amount - remaining;
    }

    int transferLimit() {
        return (int)Math.min(Integer.MAX_VALUE, getCapacityAsLong() / 50);
    }

    int size() {
        var current = network();
        return current == null ? 0 : current.members.size();
    }

    long rate() {
        var current = network();
        long sum = 0;
        if (current != null) for (var tile : current.members) sum += tile.rate;
        return sum;
    }
}
