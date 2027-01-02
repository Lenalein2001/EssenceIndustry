package com.neolena.essenceindustry.wireless;

import net.neoforged.neoforge.transfer.energy.EnergyHandler;

/**
 * Resolve optional integrations once per energy capability binding.
 * Never link an optional mod class, scan the registry or dispatch adapters per FE offer.
 */
enum EnergyCompatibility {
    STANDARD, STORED_SOURCE, READ_ONLY_PROBE, IMMEDIATE_BANK, JOURNALED;

    // These implementations only update their own snapshots during insert.
    // Their block updates run on root commit. Recheck that contract on upgrades.
    private static boolean version(String id, String expected) {
        return net.neoforged.fml.ModList.get().getModContainerById(id)
                .map(m -> m.getModInfo().getVersion().toString().equals(expected)).orElse(false);
    }

    private static final boolean EP = version("energizedpower", "3.0.13+26.1.x-neoforge");
    private static final boolean IRON = version("ironfurnaces", "4.4.2");
    private static final boolean ORITECH = version("oritech", "2.0.0-exp17");

    private static final boolean IMMEDIATE_BANKS = net.neoforged.fml.ModList.get()
            .getModContainerById("enderio").map(m -> m.getModInfo().getVersion().toString()
                    .equals("9.0.8-alpha")).orElse(false);

    static EnergyCompatibility resolve(EnergyHandler peer, boolean collect) {
        return switch (peer.getClass().getName()) {
            case "net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler" -> JOURNALED;
            case "me.jddev0.ep.block.entity.base.WorkerFluidMachineBlockEntity$2" -> EP ? JOURNALED : STANDARD;
            case "ironfurnaces.tileentity.furnaces.BlockIronFurnaceTileBase$1" -> IRON ? JOURNALED : STANDARD;
            case "rearth.oritech.api.transfer.energy.DynamicEnergyStorage" -> ORITECH ? JOURNALED : STANDARD;
            // Powah 7.0.4-alpha cannot extract more than it reports. A generic
            // handler (including a creative source) can supply FE at zero.
            case "owmii.powah.lib.block.PowahBaseEnergyStorageBlockEntity$ExternalAdapter" ->
                    collect ? STORED_SOURCE : STANDARD;
            // Do not simulate writes on this bank. Only the verified immediate
            // implementation can reuse a root without journaling or callbacks.
            case "com.enderio.enderio.content.machines.capacitor_bank.CapacitorBankEnergyStorage" ->
                    IMMEDIATE_BANKS ? IMMEDIATE_BANK : READ_ONLY_PROBE;
            default -> STANDARD;
        };
    }

    void bind(PowerNode.Port port) {
        port.journaled = !port.collect && this == JOURNALED;
        port.storedOnly = this == STORED_SOURCE;
        port.immediate = this == IMMEDIATE_BANK;
        port.readOnlyProbe = this == READ_ONLY_PROBE || port.immediate;
    }
}
