package com.neolena.essenceindustry.wireless;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WirelessConfig {
    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.IntValue MAX_NETWORKS_PER_PLAYER;

    static {
        var builder = new ModConfigSpec.Builder();
        MAX_NETWORKS_PER_PLAYER = builder.comment(
                "How many wireless power networks each player can own, including Home.",
                "Joining a network does not count. Lowering the limit keeps existing networks.")
                .defineInRange("maxNetworksPerPlayer", 10, 1, 512);
        SPEC = builder.build();
    }

    private WirelessConfig() {}
}
