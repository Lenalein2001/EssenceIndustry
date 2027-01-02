package com.neolena.essenceindustry.wireless;

import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Short-lived server-side slot access. Never retain a stack or an online player between ticks. */
final class InventoryCharging {
    private static final int PERIOD = 5;
    private static final int SLOTS = Inventory.SLOT_OFFHAND + 1;

    static int group(int slot) {
        if (slot < 9) return 1;
        if (slot < Inventory.INVENTORY_SIZE) return 2;
        return slot == Inventory.SLOT_OFFHAND ? 8 : 4;
    }

    static void find(MinecraftServer server, PowerNetwork network, int tick, List<Target> targets) {
        var online = server.getPlayerList().getPlayers();
        if (online.isEmpty()) return;
        // Stagger players, rotate the first item, and skip completely empty slots.
        for (int i = 0; i < online.size(); i++) {
            var player = online.get(Math.floorMod(tick / PERIOD + i, online.size()));
            if (Math.floorMod(player.getUUID().hashCode() + tick, PERIOD) != 0
                    || !player.isAlive() || player.isSpectator()) continue;
            int mask = network.charging.getOrDefault(player.getUUID().toString(), 0);
            if (mask == 0 || !network.trusted(player.getUUID())) continue;
            for (int index = 0; index < SLOTS; index++) {
                int slot = Math.floorMod(tick / PERIOD + index, SLOTS);
                if ((mask & group(slot)) == 0 || player.getInventory().getItem(slot).isEmpty()) continue;
                var handler = item(player, slot);
                if (handler == null) continue;
                try (var probe = Transaction.open(null)) {
                    int wanted = handler.insert(Integer.MAX_VALUE, probe);
                    if (wanted > 0) targets.add(new Target(player, slot, wanted));
                }
            }
        }
    }

    private static EnergyHandler item(ServerPlayer player, int slot) {
        return ItemAccess.forPlayerSlot(player, slot).getCapability(Capabilities.Energy.ITEM);
    }

    record Target(ServerPlayer player, int slot, int demand) {
        void charge(PowerNetwork network, int tick, long available) {
            if (available <= 0 || !network.trusted(player.getUUID()) || !player.isAlive()
                    || (network.charging.getOrDefault(player.getUUID().toString(), 0) & group(slot)) == 0) return;
            var handler = item(player, slot);
            if (handler == null) return;
            int offered = (int)Math.min(available, demand);
            try (var tx = Transaction.open(null)) {
                int accepted = handler.insert(offered, tx);
                if (accepted <= 0 || accepted > offered) return;
                network.account(tick, false, accepted, tx);
                tx.commit();
            }
        }
    }
    private InventoryCharging() {}
}
