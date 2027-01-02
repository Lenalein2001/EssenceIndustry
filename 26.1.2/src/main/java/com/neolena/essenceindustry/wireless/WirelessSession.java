package com.neolena.essenceindustry.wireless;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

import static com.neolena.essenceindustry.wireless.WirelessView.*;

/** Clients only send edits. No packet can specify a world position, owner or energy amount to credit. */
final class WirelessSession {
    private final String token = UUID.randomUUID().toString();
    private final ServerPlayer player;
    private final PowerGrid grid;
    private final PowerNode local;
    private PowerNode selected;
    private String filter = "", message = "";
    private int page, lastTick, edits;
    private WirelessSession(ServerPlayer player, PowerNode node) {
        this.player = player;
        local = selected = node;
        grid = PowerGrid.get(player.level().getServer());
    }

    private boolean valid() {
        var world = player.level();
        var pos = local.getBlockPos();
        return player.isAlive() && !player.isSpectator() && player.getUUID().equals(local.owner)
                && world == local.getLevel() && !local.isRemoved() && world.hasChunkAt(pos)
                && player.isWithinBlockInteractionRange(pos, 1.0) && world.getBlockEntity(pos) == local
                && world.mayInteract(player, pos);
    }

    static void open(ServerPlayer player, PowerNode node) {
        var session = new WirelessSession(player, node);
        if (!session.valid()) {
            player.sendOverlayMessage(Component.literal("Only the player who placed this block can open it."));
            return;
        }
        session.grid.sessions.put(player.getUUID(), session);
        session.publish(true);
    }

    boolean refresh(MinecraftServer server) {
        if (server.getPlayerList().getPlayer(player.getUUID()) != player) return false;
        if (!valid()) { Wireless.dismiss(player); return false; }
        publish(false);
        return true;
    }

    static void receive(ServerPlayer player, Wireless.Command packet) {
        var grid = PowerGrid.get(player.level().getServer());
        var s = grid.sessions.get(player.getUUID());
        if (s == null || s.player != player || !s.token.equals(packet.session())) return;
        if ("close".equals(packet.action()) || !s.valid()) {
            if (!"close".equals(packet.action())) Wireless.dismiss(player);
            grid.sessions.remove(player.getUUID());
            return;
        }
        int tick = player.level().getServer().getTickCount();
        if (s.lastTick != tick) { s.lastTick = tick; s.edits = 0; }
        if (++s.edits > 8) return;
        try {
            s.edit(packet.action(), packet.target(), packet.value().strip());
        } catch (IllegalArgumentException ex) {
            s.message = "Check that value and try again.";
        }
        s.publish(false);
    }

    private boolean editable(PowerNode node) {
        return node != null && !node.isRemoved() && player.getUUID().equals(node.owner)
                && node.getLevel() instanceof ServerLevel world && world.hasChunkAt(node.getBlockPos())
                && world.getBlockEntity(node.getBlockPos()) == node && world.mayInteract(player, node.getBlockPos());
    }

    private static int number(String value, int min, int max) {
        int n = Integer.parseInt(value);
        if (n < min || n > max) throw new IllegalArgumentException();
        return n;
    }

    private static String text(String value, int max) {
        if (value.length() > max || value.codePoints().anyMatch(c -> c == 167 || Character.isISOControl(c)))
            throw new IllegalArgumentException();
        return value;
    }

    private void edit(String action, String target, String value) {
        var id = player.getUUID();
        var net = local.network;
        if (!local.controller() && !"join".equals(action) && (local.station() || !switch (action) {
            case "label", "priority", "limit", "redstone", "copy", "paste" -> true;
            default -> false;
        })) {
            message = "Use a Wireless Power Controller for that.";
            return;
        }
        if ("page".equals(action)) {
            page = number(target, 0, Integer.MAX_VALUE / 5);
            filter = text(value, 48).toLowerCase(Locale.ROOT);
            return;
        }
        if ("create".equals(action) || "join".equals(action)) {
            PowerNetwork next;
            if ("create".equals(action)) {
                if (text(value, 32).isBlank()) throw new IllegalArgumentException();
                int initialColor = target.isEmpty() ? 0x45DCCA : number(target, 0, 0xFFFFFF);
                next = grid.create(id, value);
                if (next == null) {
                    message = "Network limit reached (" + WirelessConfig.MAX_NETWORKS_PER_PLAYER.get() + ").";
                    return;
                }
                next.color = initialColor;
            } else next = grid.networks.get(target);
            if (next == null || !next.permits(id)) { message = "You no longer have access."; return; }
            if (next.owner.equals(id)) next.ownerName = player.getGameProfile().name();
            local.join(next);
            selected = local;
            filter = "";
            page = 0;
            return;
        }
        if ("select".equals(action)) {
            selected = target.isEmpty() || net == null ? local : net.nodes.getOrDefault(target, local);
            if (!id.equals(selected.owner)) selected = local;
            return;
        }
        if ("charge".equals(action)) {
            if (net == null || !net.id.equals(target) || !net.trusted(id)) {
                message = "Ask the owner to invite you first."; return;
            }
            int mask = number(value, 0, 15);
            for (var other : grid.networks.values()) other.charging.remove(id.toString());
            if (mask != 0) net.charging.put(id.toString(), mask);
            grid.setDirty();
            return;
        }
        if (Set.of("rename", "color", "open", "invite", "remove", "manager", "transfer").contains(action)) {
            if (net == null || !net.id.equals(target) || !net.manages(id)) {
                message = "You don't manage this network."; return;
            }
            boolean owner = net.owner.equals(id);
            if (!owner && Set.of("open", "manager", "transfer").contains(action)) {
                message = "Only the network owner can do that."; return;
            }
            switch (action) {
                case "rename" -> {
                    if (text(value, 32).isBlank()) throw new IllegalArgumentException();
                    net.name = value;
                }
                case "color" -> net.color = number(value, 0, 0xFFFFFF);
                case "open" -> { net.open = Boolean.parseBoolean(value); net.revoke(); }
                case "invite" -> {
                    var guest = player.level().getServer().getPlayerList().getPlayerByName(text(value, 16));
                    if (guest == null) { message = "That player needs to be online."; return; }
                    if (net.owner.equals(guest.getUUID())) { message = "That player owns the network."; return; }
                    if (net.members.entrySet().stream().anyMatch(e -> e.getValue().equalsIgnoreCase(value)
                            && !e.getKey().equals(guest.getUUID().toString()))) {
                        message = "Remove the previous member with this name first."; return;
                    }
                    if (net.members.size() >= 128) { message = "The member list is full."; return; }
                    net.members.put(guest.getUUID().toString(), guest.getGameProfile().name());
                }
                case "remove", "manager", "transfer" -> {
                    var member = net.members.entrySet().stream().filter(e -> value.equalsIgnoreCase(e.getValue()))
                            .map(Map.Entry::getKey).findFirst().orElse(null);
                    if (member == null) { message = "That member is no longer listed."; return; }
                    if (!owner && net.managers.contains(member)) { message = "Only the owner can remove managers."; return; }
                    if ("manager".equals(action)) {
                        if (!net.managers.remove(member)) net.managers.add(member);
                    } else if ("transfer".equals(action)) {
                        var next = UUID.fromString(member);
                        if (grid.atLimit(next)) {
                            message = "That player reached the network limit (" + WirelessConfig.MAX_NETWORKS_PER_PLAYER.get() + ").";
                            return;
                        }
                        net.ownerName = net.members.remove(member);
                        net.members.put(id.toString(), player.getGameProfile().name());
                        net.owner = next;
                        net.revoke();
                    } else {
                        net.members.remove(member);
                        net.revoke();
                    }
                }
            }
            grid.setDirty();
            return;
        }

        if (selected == null || selected.station() || !selected.handle.equals(target) || !editable(selected)
                || (selected != local && (net == null || net.nodes.get(target) != selected))) {
            message = "This node is unavailable or belongs to someone else.";
            return;
        }
        var config = selected.settings();
        int priority = config.priority(), limit = config.limit(), redstone = config.redstone();
        switch (action) {
            case "label" -> { selected.label = text(value, 32); selected.setChanged(); return; }
            case "copy" -> { grid.clipboard.put(id, config); message = "Node settings copied."; return; }
            case "paste" -> {
                var copy = grid.clipboard.get(id);
                if (copy == null) { message = "Copy settings from a node first."; return; }
                selected.configure(copy);
                message = "Settings applied.";
                return;
            }
            case "priority" -> priority = number(value, -100, 100);
            case "limit" -> limit = number(value, 0, Integer.MAX_VALUE);
            case "redstone" -> redstone = number(value, 0, 2);
            default -> { return; }
        }
        selected.configure(new PowerNode.Settings(priority, limit, redstone));
    }

    private static String location(PowerNode node) {
        var id = node.getLevel().dimension().identifier();
        String dimension = switch (id.toString()) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "The End";
            default -> id.toString();
        };
        return dimension + " " + node.getBlockPos().toShortString();
    }

    private Row row(PowerNode node, int tick) {
        var m = node.meter;
        return new Row(node.handle, displayName(node), location(node),
                node.faces(), node.priority, node.limit, node.redstone,
                m.recent(tick) ? m.input : 0, m.recent(tick) ? m.output : 0, node.status(tick), !node.station() && editable(node), node.collector());
    }

    private static String displayName(PowerNode node) {
        if (node.controller()) return "Controller";
        if (node.storage()) return "Storage";
        return node.label.isBlank() ? (node.collector() ? "Collector" : "Supplier") : node.label;
    }

    private void publish(boolean initial) {
        var n = local.network;
        UUID viewer = player.getUUID();
        boolean admin = local.controller() && n != null && n.owner.equals(viewer);
        boolean manager = local.controller() && n != null && n.manages(viewer);
        if (admin && !n.ownerName.equals(player.getGameProfile().name())) {
            n.ownerName = player.getGameProfile().name();
            grid.setDirty();
        }
        int tick = player.level().getServer().getTickCount();
        if (n == null || selected.network != n || n.nodes.get(selected.handle) != selected) selected = local;
        List<Row> rows = new ArrayList<>(5);
        int total = 0;
        if (local.controller() && n != null) {
            for (var node : n.nodes.values()) {
                // A public network must not publish the locations of other players' bases.
                if (!viewer.equals(node.owner)) continue;
                if (!filter.isEmpty() && !(displayName(node) + " " + location(node))
                        .toLowerCase(Locale.ROOT).contains(filter)) continue;
                if (total++ >= page * 5 && rows.size() < 5) rows.add(row(node, tick));
            }
        }
        if (page > 0 && rows.isEmpty()) { page = Math.max(0, (total - 1) / 5); publish(initial); return; }
        var choices = grid.networks.values().stream().filter(net -> net.permits(viewer))
                .sorted(Comparator.comparing(net -> !net.owner.equals(viewer))).limit(512)
                .map(net -> new Choice(net.id, net.name, net.color)).toList();
        boolean recent = n != null && tick - n.bank.tick <= 1;
        Wireless.show(player, initial, new WirelessView(token, n == null ? "" : n.id,
                n == null ? "Disconnected" : n.name, n == null ? 0x8899AA : n.color, n != null && n.open, admin,
                n == null ? 0 : n.bank.stored, recent ? n.bank.input : 0, recent ? n.bank.output : 0,
                total, page, message, rows, choices, manager ? List.copyOf(n.members.values()) : List.of(), row(selected, tick),
                n == null ? "" : n.ownerName.isBlank() ? n.owner.toString().substring(0,8) : n.ownerName,
                !local.controller() || n == null ? 0 : n.charging.getOrDefault(viewer.toString(), 0),
                local.controller() && n != null && n.trusted(viewer), manager,
                manager ? n.managers.stream().map(n.members::get).filter(Objects::nonNull).toList() : List.of(),
                local.controller(), local.storage(), n == null ? 0 : n.bufferCapacity(),
                n == null ? 0 : n.controllers, n == null ? 0 : n.storageBlocks));
        message = "";
    }
}
