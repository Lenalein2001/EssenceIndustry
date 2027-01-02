package com.neolena.essenceindustry.wireless;

import net.neoforged.neoforge.transfer.transaction.*;

/** Per-node limit shared by every side, including pushes and pulls during machine ticks. */
final class Meter extends SnapshotJournal<Meter.Sample> {
    static final class Sample {
        int tick;
        long input, output;
    }
    // A nested transaction must never overwrite the enclosing transaction's snapshot.
    private Sample spare;
    int tick;
    long input, output;
    @Override protected Sample createSnapshot() {
        Sample s = spare == null ? new Sample() : spare;
        spare = null;
        s.tick = tick;
        s.input = input;
        s.output = output;
        return s;
    }
    @Override protected void releaseSnapshot(Sample s) { spare = s; }
    @Override protected void revertToSnapshot(Sample s) { tick = s.tick; input = s.input; output = s.output; }
    boolean recent(int now) { return now - tick >= 0 && now - tick <= 1; }
    int remaining(int now, int limit) {
        if (limit == 0) return Integer.MAX_VALUE;
        return tick == now ? (int)Math.max(0, limit - input - output) : limit;
    }
    void add(int now, boolean collect, int amount, TransactionContext tx) {
        updateSnapshots(tx);
        recordTransfer(now, collect, amount);
    }
    void recordTransfer(int now, boolean collect, int amount) {
        if (tick != now) { tick = now; input = output = 0; }
        if (collect) input += amount;
        else output += amount;
    }
}
