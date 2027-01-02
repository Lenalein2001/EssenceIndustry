package com.neolena.essenceindustry.wireless;

/** A full block with a network binding, no machine ports and no block ticker. */
final class PowerStationBlock extends WirelessBlock {
    final boolean controller;

    PowerStationBlock(Properties props, boolean controller) {
        super(props);
        this.controller = controller;
    }
}
