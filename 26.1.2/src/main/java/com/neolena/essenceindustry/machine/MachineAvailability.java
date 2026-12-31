package com.neolena.essenceindustry.machine;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Shared lifecycle gate. Checking a retained handler must never load a chunk. */
public final class MachineAvailability {
    public static boolean liveServer(BlockEntity tile, boolean unloaded) {
        return !unloaded && !tile.isRemoved() && tile.getLevel() instanceof ServerLevel level
                && level.hasChunkAt(tile.getBlockPos()) && level.getChunkAt(tile.getBlockPos()).getBlockEntities().get(tile.getBlockPos()) == tile;
    }
    private MachineAvailability() {}
}
