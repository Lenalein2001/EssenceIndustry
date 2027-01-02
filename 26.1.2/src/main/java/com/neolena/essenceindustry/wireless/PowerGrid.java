package com.neolena.essenceindustry.wireless;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.neolena.essenceindustry.EssenceIndustry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import java.util.*;

/** One overworld ledger per server. Never serialize live levels, caches or viewers. */
final class PowerGrid extends SavedData {
    record Entry(String id, String owner, String name, int color, boolean open, Map<String,String> members, long stored,
                 String ownerName, List<String> managers, Map<String,Integer> charging) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Entry::id),
                Codec.STRING.fieldOf("owner").forGetter(Entry::owner),
                Codec.STRING.fieldOf("name").forGetter(Entry::name),
                Codec.INT.fieldOf("color").forGetter(Entry::color),
                Codec.BOOL.fieldOf("public").forGetter(Entry::open),
                Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("members").forGetter(Entry::members),
                Codec.LONG.validate(n -> n >= 0 ? com.mojang.serialization.DataResult.success(n)
                        : com.mojang.serialization.DataResult.error(() -> "Negative wireless FE")).fieldOf("stored").forGetter(Entry::stored),
                Codec.STRING.optionalFieldOf("ownerName","").forGetter(Entry::ownerName),
                Codec.STRING.listOf().optionalFieldOf("managers",List.of()).forGetter(Entry::managers),
                Codec.unboundedMap(Codec.STRING,Codec.intRange(1,15)).optionalFieldOf("charging",Map.of()).forGetter(Entry::charging)
        ).apply(i, Entry::new));
    }
    static final Codec<PowerGrid> CODEC = Entry.CODEC.listOf().fieldOf("networks_v1").codec()
            .xmap(PowerGrid::new, g -> g.networks.values().stream().map(PowerNetwork::save).toList());
    static final SavedDataType<PowerGrid> TYPE = new SavedDataType<>(EssenceIndustry.id("wireless_power"), PowerGrid::new, CODEC);
    final Map<String, PowerNetwork> networks = new LinkedHashMap<>();
    final Map<UUID, WirelessSession> sessions = new HashMap<>();
    final Map<UUID, PowerNode.Settings> clipboard = new HashMap<>();
    final Set<PowerNetwork> active = new LinkedHashSet<>();
    private PowerNetwork[] ticking = {};
    boolean changed;

    PowerGrid() {}
    PowerGrid(List<Entry> entries) {
        for (var entry : entries) networks.put(entry.id, new PowerNetwork(this, entry));
    }
    static PowerGrid get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }
    // Only check ownership on creation and transfer. Existing networks, including
    // those above a newly lowered limit, stay available to their owners.
    boolean atLimit(UUID player) {
        int remaining = WirelessConfig.MAX_NETWORKS_PER_PLAYER.get();
        for (var n : networks.values()) if (n.owner.equals(player) && --remaining == 0) return true;
        return false;
    }
    PowerNetwork create(UUID player, String name) {
        if (atLimit(player)) return null;
        return addNetwork(player, name);
    }
    private PowerNetwork addNetwork(UUID player, String name) {
        String id = UUID.randomUUID().toString();
        var network = new PowerNetwork(this, new Entry(id, player.toString(), name, 0x45DCCA, false, Map.of(), 0, "", List.of(), Map.of()));
        networks.put(id, network);
        setDirty();
        return network;
    }
    PowerNetwork home(UUID player) {
        for (var n : networks.values()) if (n.owner.equals(player)) return n;
        // The loop established zero owned networks. The configured minimum is one.
        return addNetwork(player, "Home");
    }
    void tick(MinecraftServer server) {
        if (changed) {
            ticking = active.toArray(PowerNetwork[]::new);
            changed = false;
        }
        int tick = server.getTickCount();
        for (var network : ticking) {
            if (network.controllers > 0 && !network.charging.isEmpty()) network.prepareCharging(server, tick);
            network.tick(tick);
        }
        if (tick % 10 == 0 && !sessions.isEmpty())
            sessions.values().removeIf(session -> !session.refresh(server));
        if (tick % 600 == 0 && !clipboard.isEmpty())
            clipboard.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
    }
}
