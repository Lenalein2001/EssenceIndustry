package com.neolena.essenceindustry.nuclear;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;

/**
 * Display-only snapshot. Progress is batch completion or remaining reactor fuel
 * in thousandths. Energy is buffered FE for plants and net FE/t or mB/t for reactors.
 */
public record PanelReading(boolean formed, boolean running, int progress, int energy, int status) {
    void write(CompoundTag tag) {
        tag.putBoolean("formed", formed);
        tag.putBoolean("running", running);
        tag.putInt("progress", progress);
        tag.putInt("energy", energy);
        tag.putInt("status", status);
    }

    static PanelReading read(ValueInput input) {
        return new PanelReading(input.getBooleanOr("formed", false), input.getBooleanOr("running", false),
                Math.clamp(input.getIntOr("progress", 0), 0, 1000), Math.max(0, input.getIntOr("energy", 0)),
                input.getIntOr("status", 0));
    }
}
