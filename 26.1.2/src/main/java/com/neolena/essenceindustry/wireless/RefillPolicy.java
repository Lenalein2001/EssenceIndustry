package com.neolena.essenceindustry.wireless;

import com.neolena.essenceindustry.EssenceIndustry;
import com.neolena.essenceindustry.wireless.PowerNode.Port;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;

/** Surplus-only scheduling. This module never inserts, extracts or reserves FE. */
final class RefillPolicy {
    private static final int LEARN_AFTER = 8;
    private static final int PERIOD = 8; // power of two
    private static final int MAX_GAP = 256;
    private static final int MIN_STORED = 1024;
    private static final TagKey<Block> BUFFERED = TagKey.create(Registries.BLOCK,
            EssenceIndustry.id("wireless_buffered_processors"));
    private static final TagKey<Block> CONTINUOUS = TagKey.create(Registries.BLOCK,
            EssenceIndustry.id("wireless_continuous_power"));

    private RefillPolicy() {}

    static boolean hasReserve(long balance, int nodes) {
        return balance >= 2048L * nodes;
    }

    static int phase(net.minecraft.core.BlockPos pos) {
        return (int)(net.minecraft.util.Mth.getSeed(pos) & (PERIOD - 1));
    }

    // Only untagged receivers seen near full need this state. No allocation
    // for the other five faces of a typical node, or for collectors.
    static final class History {
        private int sampleTick, lastRoom, refillRate, samples;
        private long sampleCapacity;
        private final boolean processor;

        History(Port p) {
            var inventory = p.world.getCapability(Capabilities.Item.BLOCK, p.pos, p.side.getOpposite());
            if (inventory == null || inventory.size() < 2)
                inventory = p.world.getCapability(Capabilities.Item.BLOCK, p.pos, null);
            processor = inventory != null && inventory.size() >= 2;
        }

        void reset() {
            samples = lastRoom = 0;
        }

        boolean steady(int tick, int room, long capacity) {
            if (!processor || room == 0) {
                reset();
                return false;
            }
            int drain = room - lastRoom;
            // Allow rounding of fractional FE/t, but offer immediately if a
            // machine stops, its load changes or an observation was missed.
            if (sampleTick != tick - 1 || sampleCapacity != capacity || drain <= 0
                    || Math.abs(drain - refillRate) > 1) {
                samples = 0;
                refillRate = drain > 0 ? drain : room;
            }
            sampleTick = tick;
            sampleCapacity = capacity;
            lastRoom = room;
            return samples >= LEARN_AFTER;
        }

        void confirm(Port p, int tick, int sent) {
            if (sampleTick != tick || lastRoom == 0 || !p.connected || p.peer == null) return;
            if (sent == lastRoom && p.peer.getAmountAsLong() == sampleCapacity) {
                lastRoom = 0;
                if (samples < LEARN_AFTER) samples++;
            } else reset();
        }
    }

    static boolean defer(Port p, int tick) {
        if (!p.delivered || p.node.limit != 0 || p.node.priority != 0 || p.observed == null
                || p.readOnlyProbe || p.observed.defaultBlockState().is(CONTINUOUS)) {
            p.resetHistory();
            return false;
        }
        // Check tags live so pack reloads apply to existing connections.
        boolean tagged = p.observed.defaultBlockState().is(BUFFERED);
        long capacity = p.peer.getCapacityAsLong();
        long stored = p.peer.getAmountAsLong();
        if (stored >= 0 && stored < capacity) p.refillRoom = (int)Math.min(Integer.MAX_VALUE, capacity - stored);
        long bound = Math.min(MAX_GAP, capacity / 64);
        History h = p.history;
        // A scheduled refill can cross the threshold by one tick's usage.
        // Send it now, but keep the history if the load is still steady.
        boolean catchingUp = !tagged && h != null && h.samples >= LEARN_AFTER && h.lastRoom > 0;
        if (stored < MIN_STORED || stored > capacity || capacity - stored > (catchingUp ? 2 * bound : bound)) {
            p.resetHistory();
            return false;
        }
        boolean scheduled = ((tick + p.refillPhase) & (PERIOD - 1)) == 0;
        if (tagged) {
            p.resetHistory();
            return !scheduled;
        }
        if (h == null) {
            if (p.refillRoom == 0) return false;
            p.history = h = new History(p);
        }
        return h.steady(tick, p.refillRoom, capacity) && p.refillRoom <= bound && !scheduled;
    }
}
