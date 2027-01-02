package com.neolena.essenceindustry.wireless;

import java.util.*;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.*;
import com.neolena.essenceindustry.wireless.PowerNode.Port;

final class PowerNetwork {
    final PowerGrid grid;
    final String id;
    UUID owner;
    String ownerName;
    final Set<String> managers;
    final Map<String,Integer> charging;
    private final List<InventoryCharging.Target> targets = new ArrayList<>();
    final Set<PowerNode> models = new HashSet<>();
    final Map<String,String> members;
    final Map<String, PowerNode> nodes = new LinkedHashMap<>();
    private final Set<PowerNode> stations = new HashSet<>();
    int controllers, storageBlocks;
    final Bank bank = new Bank();
    String name;
    int color;
    boolean open, dirty = true, refresh = true, wake = true, routing;
    private Group[] inputs = {}, outputs = {};
    private int nextTick, idleRounds;
    private long reserved;
    private final IdentityHashMap<EnergyHandler, Boolean> directions = new IdentityHashMap<>();

    PowerNetwork(PowerGrid grid, PowerGrid.Entry entry) {
        this.grid = grid;
        id = entry.id();
        owner = UUID.fromString(entry.owner());
        ownerName = entry.ownerName();
        managers = new HashSet<>(entry.managers());
        managers.retainAll(entry.members().keySet());
        charging = new LinkedHashMap<>(entry.charging());
        name = entry.name();
        color = entry.color();
        open = entry.open();
        members = new LinkedHashMap<>(entry.members());
        bank.stored = entry.stored();
    }
    PowerGrid.Entry save() {
        return new PowerGrid.Entry(id, owner.toString(), name, color, open, Map.copyOf(members), bank.stored,
                ownerName, List.copyOf(managers), Map.copyOf(charging));
    }
    boolean permits(UUID player) { return open || owner.equals(player) || members.containsKey(player.toString()); }
    boolean trusted(UUID player) { return owner.equals(player) || members.containsKey(player.toString()); }
    boolean manages(UUID player) { return owner.equals(player) || managers.contains(player.toString()); }
    void prepareCharging(net.minecraft.server.MinecraftServer server, int tick) {
        InventoryCharging.find(server, this, tick, targets);
        if (!targets.isEmpty()) wake = true;
    }
    void revoke() {
        managers.retainAll(members.keySet());
        charging.keySet().removeIf(key -> !key.equals(owner.toString()) && !members.containsKey(key));
        for (var station : List.copyOf(stations)) if (!permits(station.owner)) station.reconnect(grid);
        for (var node : List.copyOf(nodes.values())) if (!permits(node.owner)) node.reconnect(grid);
    }
    void add(PowerNode node) {
        if (node.station()) {
            if (!stations.add(node)) return;
            if (node.controller()) controllers++;
            else storageBlocks++;
            wake = true;
        } else {
            nodes.put(node.handle, node);
            dirty = true;
        }
        if ((!nodes.isEmpty() || controllers > 0) && grid.active.add(this)) grid.changed = true;
    }
    void remove(PowerNode node) {
        if (stations.remove(node)) {
            if (node.controller()) controllers--;
            else storageBlocks--;
            wake = true;
        } else {
            nodes.remove(node.handle);
            dirty = true;
            models.remove(node);
        }
        if (nodes.isEmpty()) {
            if (controllers == 0 && grid.active.remove(this)) grid.changed = true;
            inputs = outputs = new Group[0];
            directions.clear();
            reserved = 0;
        }
    }

    // Only installed storage requests a reserve. Existing FE always belongs to the network.
    long bufferCapacity() { return storageBlocks * 1_000_000_000L; }

    // Transit room scales with ports. Breaking or unloading nodes never truncates an existing balance.
    long capacity() { return Math.max(bank.stored, bufferCapacity() + Math.max(1L, nodes.size() * 6L) * Integer.MAX_VALUE); }

    static final class Balance {
        long stored, input, output;
        int tick;
    }
    final class Bank extends SnapshotJournal<Balance> {
        long stored, input, output;
        int tick;
        private Balance spare;
        @Override protected Balance createSnapshot() {
            Balance b = spare == null ? new Balance() : spare;
            spare = null;
            b.stored = stored;
            b.tick = tick;
            b.input = input;
            b.output = output;
            return b;
        }
        @Override protected void releaseSnapshot(Balance b) { spare = b; }
        @Override protected void revertToSnapshot(Balance b) {
            stored = b.stored; tick = b.tick; input = b.input; output = b.output;
        }
        @Override protected void onRootCommit(Balance before) {
            if (before.stored != stored) grid.setDirty();
            wake = true;
        }
    }

    int move(Port port, int tick, int amount, TransactionContext tx) {
        int n = (int)Math.min(Math.min(amount, port.remaining(tick)),
                port.collect ? capacity() - bank.stored : bank.stored);
        if (n <= 0) return 0;
        account(tick, port.collect, n, tx);
        port.node.meter.add(tick, port.collect, n, tx);
        return n;
    }

    void account(int tick, boolean collect, int n, TransactionContext tx) {
        bank.updateSnapshots(tx);
        recordTransfer(tick, collect, n);
    }

    private void recordTransfer(int tick, boolean collect, int n) {
        if (bank.tick != tick) { bank.tick = tick; bank.input = bank.output = 0; }
        if (collect) { bank.stored += n; bank.input += n; }
        else { bank.stored -= n; bank.output += n; }
    }

    // Only the router owns these root transactions. Validate before changing
    // anything, then publish both counters before the peer's commit callbacks.
    // External capability calls still use move() with full nested rollback.
    private boolean commitTransfer(Port p, int tick, int amount, int offer, Transaction tx) {
        if (amount <= 0 || amount > offer || !p.ready() || amount > p.remaining(tick)
                || amount > (p.collect ? capacity() - bank.stored : bank.stored)) return false;
        recordTransfer(tick, p.collect, amount);
        p.node.meter.recordTransfer(tick, p.collect, amount);
        wake = true;
        grid.setDirty();
        tx.commit();
        p.accepted();
        return true;
    }

    int pullBudget(Port p, int tick) {
        var meter = p.withdrawals;
        long used = meter != null && meter.tick == tick ? meter.output : 0;
        if (p.granted > 0) return (int)Math.max(0, p.granted - used);
        return (int)Math.min(Integer.MAX_VALUE, Math.max(0, bank.stored - reserved));
    }

    /** Sorted once per topology/settings change. Split each priority band independently. */
    static final class Group {
        final Port[] ports;
        final Port[] retries;
        int start, waiting, postponed;
        Group(List<Port> list) {
            ports = list.toArray(Port[]::new);
            retries = ports[0].collect ? null : new Port[ports.length];
        }
        Port at(int i) {
            int index = i + start;
            return ports[index < ports.length ? index : index - ports.length];
        }
        void rotate() { if (++start == ports.length) start = 0; }
    }

    private Group[] groups(boolean collect) {
        var byPriority = new TreeMap<Integer,List<Port>>(Comparator.reverseOrder());
        for (var node : nodes.values()) for (var p : node.ports) if (p.collect == collect && (p.connected || p.request > 0))
            byPriority.computeIfAbsent(node.priority, ignored -> new ArrayList<>()).add(p);
        return byPriority.values().stream().map(Group::new).toArray(Group[]::new);
    }

    private void refreshPeers() {
        refresh = false;
        directions.clear();
        for (var node : nodes.values()) for (var p : node.ports) {
            p.discover();
                // TRUE = input only, FALSE = one output, null = multiple outputs.
                // Shared handlers must receive their ordinary per-face callbacks.
                if (!p.connected || p.loop) continue;
                if (!directions.containsKey(p.peer)) directions.put(p.peer, p.collect);
                else if (!p.collect) directions.put(p.peer, Boolean.TRUE.equals(directions.get(p.peer)) ? Boolean.FALSE : null);
        }
        // Never pull from the same handler we feed, even through two different node blocks.
        for (var node : nodes.values()) {
            for (var p : node.ports) {
                if (!p.connected || p.loop) continue;
                var direction = directions.get(p.peer);
                if (p.collect && !Boolean.TRUE.equals(direction)) p.loop = true;
                p.unique = Boolean.FALSE.equals(direction);
            }
            node.updateModel();
        }
        directions.clear();
    }

    private static boolean due(Port p, int tick) {
        return p.connected && (p.retry == 0 || tick - p.retry >= 0);
    }

    // When all available FE is already in transit, an optimistic offer cannot
    // cause a withdrawal. Respect the same backoff and limits as collect().
    private boolean bufferedOnly(int tick) {
        if (bank.stored == 0) return false;
        for (var group : inputs) for (var p : group.ports) {
            if (!due(p, tick) || p.loop || !p.ready() || p.remaining(tick) == 0) continue;
            if (!p.storedOnly || p.peer.getAmountAsLong() != 0) return false;
        }
        return true;
    }

    private static int offerDemand(Port p, int tick, int limit, boolean buffered) {
        // An optimistic offer is safe only when it cannot cause a withdrawal.
        if (buffered && p.delivered) return limit;
        int wanted;
        if (p.readOnlyProbe) {
            long room = p.peer.getCapacityAsLong() - p.peer.getAmountAsLong();
            wanted = (int)Math.clamp(room, 0, limit);
        } else try (var probe = Transaction.open(null)) {
            int accepted = p.peer.insert(limit, probe);
            wanted = accepted > 0 && accepted <= limit ? accepted : 0;
        }
        if (wanted == 0) p.idle(tick);
        return wanted;
    }

    private long demand(int tick, boolean buffered) {
        long total = 0;
        for (var target : targets) total += target.demand();
        // Charging runs every five ticks, shorter than the eight observations
        // needed to learn a processor. Budget it without skipping observations.
        // Only count FE we already have, even if a collector is still filling Storage.
        boolean surplus = (buffered || storageBlocks > 0)
                && RefillPolicy.hasReserve(bank.stored - total, nodes.size());
        long expected = total;
        int deferred = 0;
        for (var group : outputs) {
            group.waiting = group.postponed = 0;
            for (var p : group.ports) {
                p.demand = p.granted = 0;
                if (surplus) p.refillRoom = 0;
                if (p.request != 0 && tick - p.pulledAt > 2) p.request = 0;
                if (!p.ready() || p.loop) continue;
                if (p.request > 0) {
                    p.demand = Math.min(p.request, p.node.limit == 0 ? Integer.MAX_VALUE : p.node.limit);
                } else if (due(p, tick)) {
                    int limit = p.remaining(tick);
                    if (limit <= 0) continue;
                    if (surplus && p.deferRefill(tick)) {
                        // Keep the offer until competing demand is known. A
                        // large new load can exhaust even a substantial reserve.
                        // Distribution has not started yet, so the retry array is free.
                        group.retries[group.postponed++] = p;
                        expected += p.refillRoom;
                        deferred++;
                        continue;
                    }
                    p.demand = offerDemand(p, tick, limit, buffered);
                }
                if (p.demand > 0) group.waiting++;
                total += p.demand;
                if (surplus) expected += p.refillRoom > 0 ? p.refillRoom : p.demand;
            }
        }
        if (deferred > 0) {
            wake = true;
            // A sufficient reserve needs no further work. Otherwise restore
            // just the postponed offers before any receiver can spend the bank.
            if (expected > bank.stored) for (var group : outputs) {
                for (int i = 0; i < group.postponed; i++) {
                    var p = group.retries[i];
                    if (!p.ready() || !p.connected) continue;
                    p.demand = offerDemand(p, tick, p.remaining(tick), buffered);
                    if (p.demand > 0) group.waiting++;
                    total += p.demand;
                }
            }
        }
        return total;
    }

    private void collect(int tick, long wanted) {
        for (var group : inputs) {
            group.rotate();
            for (int i = 0; i < group.ports.length; i++) {
                long need = wanted - bank.stored;
                if (need <= 0) return;
                var p = group.at(i);
                if (!due(p, tick) || p.loop || !p.ready()) continue;
                int limit = (int)Math.min(need, p.remaining(tick));
                if (limit == 0) continue;
                try (var tx = Transaction.open(null)) {
                    int got = p.peer.extract(limit, tx);
                    if (!commitTransfer(p, tick, got, limit, tx)) p.idle(tick);
                }
            }
        }
    }

    private void distribute(int tick) {
        reserved = 0;
        for (var group : outputs) {
            int waiting = group.waiting;
            if (waiting == 0) continue;
            if (bank.stored <= reserved) return;
            // Empty ticks must not advance the turn or periodic pulses can
            // repeatedly select the same receiver.
            group.rotate();
            distributeGroup(group, waiting, tick);
        }
    }

    // The shortfall case commonly gives thousands of independent receivers
    // the same small grant. Reuse a root for a bounded run of exact grants.
    // Each handler still journals and receives its own commit callback.
    private static final int RUN = 32;

    private static boolean canGroup(Port p, int grant) {
        return p.journaled && p.unique && p.delivered && p.request == 0 && p.node.limit == 0
                && p.demand >= grant && p.connected && p.ready();
    }

    private int offerRun(Group group, int start, int count, int grant, int tick) {
        int size = 1;
        while (size < count && canGroup(group.at(start + size), grant)) size++;
        if (size < 2) return 0;
        try (var tx = Transaction.openRoot()) {
            for (int j = 0; j < size; j++) {
                var p = group.at(start + j);
                if (p.peer.insert(grant, tx) != grant) return 0;
            }
            // Until this point an exception or partial acceptance rolls back
            // every participant without touching the bank or the node meters.
            for (int j = 0; j < size; j++)
                if (!canGroup(group.at(start + j), grant)) return 0;
            for (int j = 0; j < size; j++) {
                var p = group.at(start + j);
                p.node.meter.recordTransfer(tick, false, grant);
                p.demand -= grant;
                p.accepted();
            }
            recordTransfer(tick, false, size * grant);
            wake = true;
            grid.setDirty();
            tx.commit();
            return size;
        }
    }

    private void distributeGroup(Group group, int waiting, int tick) {
        // Keep the rotated order even when handlers alternate. Immediate banks
        // leave the root untouched. The first journaled handler always closes
        // it, including on refusal or exception, before another handler runs.
        Transaction pending = null;
        boolean runs = waiting >= RUN && group.postponed == 0 && targets.isEmpty()
                && bank.stored - reserved < 1024L * waiting;
        try {
            // Small loads leave power for other machines. Only revisit ports
            // that could still use it, in the same order as their first offer.
            passes:
            for (int pass = 0; pass < 2 && waiting > 0; pass++) {
                int count = pass == 0 ? group.ports.length : waiting;
                int again = 0;
                for (int i = 0; i < count && waiting > 0; i++) {
                    var p = pass == 0 ? group.at(i) : group.retries[i];
                    if (p.demand == 0) continue;
                    long available = bank.stored - reserved;
                    if (available <= 0) break passes;
                    if (runs && pass == 0 && pending == null && waiting >= 2 && p.journaled) {
                        // Only the leading remainder receivers get the extra FE.
                        // Never cross that boundary or change the rotated order.
                        long share = Math.ceilDiv(available, waiting);
                        if (share <= 1024 && canGroup(p, (int)share)) {
                            int remainder = (int)(available % waiting);
                            int span = Math.min(Math.min(RUN, count - i), remainder == 0 ? waiting : remainder);
                            int sent = offerRun(group, i, span, (int)share, tick);
                            if (sent > 0) {
                                for (int j = 0; j < sent; j++) {
                                    var peer = group.at(i + j);
                                    if (peer.demand > 0) group.retries[again++] = peer;
                                }
                                waiting -= sent;
                                i += sent - 1;
                                continue;
                            }
                            // Avoid repeatedly probing an uncooperative receiver.
                            if (span > 1 && canGroup(group.at(i + 1), (int)share)) runs = false;
                        }
                    }
                    int grant = (int)Math.min(p.demand, Math.ceilDiv(available, waiting--));
                    if (!p.ready()) { p.demand = 0; continue; }
                    if (p.request > 0) {
                        reserved += grant;
                        p.granted += grant;
                        p.demand -= grant;
                    } else {
                        if (!p.connected) { p.demand = 0; continue; }
                        grant = Math.min(grant, p.remaining(tick));
                        if (grant == 0) { p.demand = 0; continue; }
                        int sent;
                        if (pending == null) pending = Transaction.openRoot();
                        if (p.immediate) {
                            sent = p.peer.insert(grant, pending);
                            if (sent > 0 && sent <= grant) {
                                recordTransfer(tick, false, sent);
                                p.node.meter.recordTransfer(tick, false, sent);
                                wake = true;
                                grid.setDirty();
                                p.accepted();
                            } else sent = 0;
                        } else try (var tx = pending) {
                            pending = null;
                            sent = p.peer.insert(grant, tx);
                            if (!commitTransfer(p, tick, sent, grant, tx)) sent = 0;
                        }
                        if (sent > 0) {
                            p.delivered = true;
                            if (p.history != null) p.history.confirm(p, tick, sent);
                            p.demand = sent == grant ? p.demand - sent : 0;
                        } else {
                            p.demand = 0;
                            p.idle(tick);
                        }
                    }
                    if (pass == 0 && p.demand > 0) group.retries[again++] = p;
                }
                waiting = again;
            }
            if (pending != null) pending.commit();
        } finally {
            if (pending != null) pending.close();
        }
    }

    void tick(int tick) {
        if (!dirty && !wake && tick - nextTick < 0) return;
        if (dirty || refresh) {
            dirty = false;
            refreshPeers();
            inputs = groups(true);
            outputs = groups(false);
        }
        wake = false;
        routing = true;
        try {
            boolean buffered = bufferedOnly(tick);
            long wanted = demand(tick, buffered);
            if (!buffered) {
                wanted += bufferCapacity();
                if (wanted > bank.stored) collect(tick, wanted);
            }
            distribute(tick);
            int waiting = targets.size();
            for (var target : targets) {
                long free = bank.stored - reserved;
                if (free <= 0) break;
                target.charge(this, tick, Math.ceilDiv(free, waiting--));
            }
        } finally {
            targets.clear();
            routing = false;
        }
        if (!models.isEmpty()) {
            for (var node : models) node.updateModel();
            models.clear();
        }
        if (bank.tick == tick || wake || reserved > 0) idleRounds = 0;
        else idleRounds = Math.min(4, idleRounds + 1);
        nextTick = tick + (1 << idleRounds);
    }
}
