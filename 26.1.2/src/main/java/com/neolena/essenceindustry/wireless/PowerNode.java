package com.neolena.essenceindustry.wireless;

import net.minecraft.core.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import java.util.*;
import static com.neolena.essenceindustry.wireless.PowerNodeBlock.*;

final class PowerNode extends BlockEntity {
    // A fresh handle on every load prevents stale remote edits after a block is replaced.
    final String handle = UUID.randomUUID().toString();
    UUID owner;
    String networkId = "", label = "";
    int priority, limit, redstone;
    PowerNetwork network;
    final Meter meter = new Meter();
    final List<Port> ports = new ArrayList<>(6);
    // Keep an old preview collector's direction when its save used the shared block ID.
    private boolean legacyCollector;
    boolean collector() { return getBlockState().getBlock() instanceof PowerNodeBlock b && (legacyCollector || b.collector); }
    boolean station() { return getBlockState().getBlock() instanceof PowerStationBlock; }
    boolean controller() { return getBlockState().getBlock() instanceof PowerStationBlock b && b.controller; }
    boolean storage() { return getBlockState().getBlock() instanceof PowerStationBlock b && !b.controller; }
    private boolean enabled = true, live;

    PowerNode(BlockPos pos, BlockState state) { super(Wireless.TYPE.get(), pos, state); }

    void place(UUID player) {
        if (owner != null) return;
        // NeoForge can defer onLoad until the next level tick. A freshly placed socket
        // must already be visible to adjacent cables in setPlacedBy.
        live = true;
        owner = player;
        join(PowerGrid.get(((ServerLevel)level).getServer()).home(player));
    }

    void join(PowerNetwork target) {
        if (!target.permits(owner)) return;
        networkId = target.id;
        reconnect(target.grid);
        setChanged();
    }

    void reconnect(PowerGrid grid) {
        detach();
        if (!live || owner == null) return;
        var target = grid.networks.get(networkId);
        if (target != null && target.permits(owner)) {
            network = target;
            network.add(this);
            if (!station()) rebuild();
        } else {
            updateModel();
        }
        invalidateCapabilities();
    }

    private void detach() {
        // Invalidate every exported handle even when we immediately rejoin the same network.
        for (var port : ports) port.bound = false;
        if (network != null) network.remove(this);
        network = null;
        ports.clear();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel world) {
            live = true;
            if (network == null) reconnect(PowerGrid.get(world.getServer()));
        }
    }

    @Override public void setRemoved() { live = false; detach(); super.setRemoved(); }
    @Override public void onChunkUnloaded() { live = false; detach(); super.onChunkUnloaded(); }

    private void rebuild() {
        assert ports.isEmpty();
        for (var side : SIDES) ports.add(new Port(this, side, collector()));
        network.dirty = true;
        wake();
    }

    void updateModel() {
        if (station()) return;
        var state = getBlockState();
        for (var side : SIDES) {
            var port = ports.isEmpty() ? null : ports.get(side.ordinal());
            Mode mode = port == null || !port.connected || port.loop || port.rejected ? Mode.OFF
                    : port.collect ? Mode.COLLECT : Mode.SUPPLY;
            state = state.setValue(FACES.get(side.ordinal()), mode);
        }
        if (state != getBlockState() && !isRemoved() && live) level.setBlock(worldPosition, state, 2);
    }

    void neighborChanged() {
        // Plain blocks can expose FE without a block entity. Replacing one need
        // not fire a capability event. Ignore ordinary machine state updates.
        for (var port : ports) {
            if (port.observed != null && port.world.hasChunkAt(port.pos)
                    && port.world.getBlockState(port.pos).getBlock() != port.observed) {
                port.observed = null;
                port.world.invalidateCapabilities(port.pos);
            }
        }
        // A lit-state update can notify thousands of still-bound nodes.
        // Keep delivery confidence only while power gating has not changed.
        if (network == null) return;
        if (redstone != 0 && enabled != ((redstone == 1) == level.hasNeighborSignal(worldPosition))) {
            wake();
            return;
        }
        network.wake = true;
        for (var port : ports) {
            if (!port.delivered || !port.journaled) port.wake();
            else port.resetHistory();
        }
    }

    void wake() {
        if (network == null) return;
        enabled = redstone == 0 || (redstone == 1) == level.hasNeighborSignal(worldPosition);
        for (var port : ports) port.wake();
    }

    EnergyHandler energy(Direction side) {
        if (ports.isEmpty()) return null;
        return ports.get(side == null ? 0 : side.ordinal());
    }

    record Settings(int priority, int limit, int redstone) {}
    Settings settings() { return new Settings(priority, limit, redstone); }
    String faces() {
        if (station()) return "";
        var modes = new StringBuilder(6);
        for (var face : FACES) modes.append(getBlockState().getValue(face).ordinal());
        return modes.toString();
    }

    void configure(Settings config) {
        if (network != null && priority != config.priority) network.dirty = true;
        priority = config.priority;
        limit = config.limit;
        redstone = config.redstone;
        wake();
        setChanged();
    }

    String status(int tick) {
        if (network == null) return "Disconnected";
        if (station()) return "Connected";
        if (!enabled) return "Redstone paused";
        if (meter.recent(tick) && meter.input + meter.output != 0) return "Transferring";
        for (var p : ports) if (p.loop && !(p.peer instanceof Port)) return "Check cable loop";
        for (var p : ports) if (p.connected && !p.rejected) return p.collect ? "Waiting for demand or FE" :
                network.bank.stored == 0 ? "Waiting for power" : "Receiver idle";
        return "No energy connection";
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (owner != null) out.putString("owner", owner.toString());
        out.putString("network", networkId);
        out.putBoolean("legacyCollector", legacyCollector);
        out.putString("label", label);
        out.putInt("priority", priority);
        out.putInt("limit", limit);
        out.putInt("redstone", redstone);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        try { owner = UUID.fromString(in.getStringOr("owner", "")); }
        catch (IllegalArgumentException ex) { owner = null; }
        networkId = in.getStringOr("network", "");
        legacyCollector = in.getBooleanOr("legacyCollector", !networkId.isEmpty() && faces().contains("1") && !faces().contains("2"));
        label = in.getStringOr("label", "");
        priority = Math.clamp(in.getIntOr("priority", 0), -100, 100);
        limit = Math.max(0, in.getIntOr("limit", 0));
        redstone = Math.clamp(in.getIntOr("redstone", 0), 0, 2);
    }

    static final class Port implements EnergyHandler {
        final PowerNode node;
        final Direction side;
        final boolean collect;
        final BlockCapabilityCache<EnergyHandler, Direction> cache;
        final ServerLevel world;
        final BlockPos pos;
        Block observed;
        final PowerNetwork link;
        private boolean bound = true;
        boolean connected, loop, rejected, readOnlyProbe, immediate;
        boolean storedOnly, delivered, journaled, unique;
        RefillPolicy.History history;
        int refillRoom;
        final int refillPhase;
        int retry, failures, demand, pulledAt, request, granted;
        // Each external pull consumes its own face grant. The node-wide cap is separate.
        Meter withdrawals;
        EnergyHandler peer;

        Port(PowerNode node, Direction side, boolean collect) {
            this.node = node;
            this.side = side;
            this.collect = collect;
            world = (ServerLevel)node.level;
            pos = node.worldPosition.relative(side);
            refillPhase = RefillPolicy.phase(pos);
            link = node.network;
            cache = BlockCapabilityCache.create(Capabilities.Energy.BLOCK, world,
                    pos, side.getOpposite(), this::bound, this::invalidate);
        }
        boolean bound() { return bound && node.network == link; }
        boolean ready() { return node.enabled && bound() && !node.isRemoved(); }
        void invalidate() { history = null; peer = null; connected = false; rejected = false; request = granted = 0; link.refresh = true; wake(); }
        void discover() {
            observed = world.hasChunkAt(pos) ? world.getBlockState(pos).getBlock() : null;
            var previous = peer;
            peer = cache.getCapability();
            loop = peer instanceof Port;
            connected = peer != null && !loop;
            if (peer == previous || !connected) return;
            delivered = false;
            history = null;
            EnergyCompatibility.resolve(peer, collect).bind(this);
            if (readOnlyProbe) return;
            // A full sink or empty source is ambiguous. Never hide it merely because
            // it cannot move power right now. Abort probes including any item mutations.
            long amount = peer.getAmountAsLong(), capacity = peer.getCapacityAsLong();
            if (collect ? amount <= 0 : amount >= capacity) return;
            try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.open(null)) {
                rejected = (collect ? peer.extract(1, tx) : peer.insert(1, tx)) == 0;
            }
        }
        void resetHistory() { if (history != null) history.reset(); }
        boolean deferRefill(int tick) { return RefillPolicy.defer(this, tick); }

        void accepted() {
            failures = retry = 0;
            if (rejected) { rejected = false; link.models.add(node); }
        }
        void wake() { delivered = false; resetHistory(); failures = retry = 0; link.wake = true; }
        void idle(int tick) {
            delivered = false;
            resetHistory();
            failures = Math.min(5, failures + 1);
            retry = tick + (1 << (failures - 1)) + (failures >= 4 ? node.worldPosition.hashCode() & 3 : 0);
        }
        int remaining(int tick) {
            return node.meter.remaining(tick, node.limit);
        }
        @Override public long getAmountAsLong() { return ready() ? link.bank.stored : 0; }
        @Override public long getCapacityAsLong() { return ready() ? link.capacity() : 0; }

        @Override public int insert(int amount, TransactionContext tx) {
            TransferPreconditions.checkNonNegative(amount);
            if (!collect || !ready() || loop || link.routing || amount == 0) return 0;
            return link.move(this, world.getServer().getTickCount(), amount, tx);
        }

        @Override public int extract(int amount, TransactionContext tx) {
            TransferPreconditions.checkNonNegative(amount);
            if (collect || !ready() || loop || link.routing || amount == 0) return 0;
            int tick = world.getServer().getTickCount();
            // A probe is a demand hint only. Actual spending and statistics are journaled.
            if (!connected && request == 0) link.dirty = true;
            if (pulledAt != tick) request = 0;
            pulledAt = tick;
            request = Math.max(request, amount);
            link.wake = true;
            int budget = link.pullBudget(this, tick);
            int sent = link.move(this, tick, Math.min(amount, budget), tx);
            if (sent > 0) {
                if (withdrawals == null) withdrawals = new Meter();
                withdrawals.add(tick, false, sent, tx);
            }
            return sent;
        }
    }
}
