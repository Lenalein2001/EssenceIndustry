package com.neolena.essenceindustry.item;

import com.neolena.essenceindustry.EssenceIndustry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTab.TabVisibility;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

/** JEI's creative-menu sort follows the vanilla tabs. Keep optional content and
 * stack variants exactly as registered, including their original visibility. */
public final class IndustryOrdering {
    private static final Map<String, Integer> ORDER = new HashMap<>();
    static {
        String catalog = """
                field_guide multiblock_planner quantum_builder
                photovoltaic_cell solar_panel advanced_solar_panel wind_blade wind_turbine wireless_power_collector wireless_power_node wireless_power_controller wireless_power_storage
                induction_winding industrial_control_circuit superconducting_winding field_control_processor
                seed_library seed_crafter enhanced_harvesting_pylon crop_simulator crop_speed_upgrade crop_yield_upgrade
                essence_converter essence_pattern_manager bulk_cell bulk_disk_manager quantum_wireless_booster
                block_accelerator block_accelerator_part model_copier
                processing_array array_casing array_glass array_rack array_pattern_hatch array_output_port
                array_speed_upgrade array_capacity_upgrade array_efficiency_upgrade
                reactor_controller reactor_casing reactor_frame reactor_glass reactor_roof_window reactor_pressure_panel
                reactor_reflector reactor_moderator reactor_fuel_assembly reactor_cooling_channel reactor_coolant_in
                reactor_coolant_out reactor_energy_out reactor_fuel_input reactor_waste_output
                turbine_controller turbine_foot turbine_shaft turbine_bearing turbine_blade turbine_condenser turbine_light
                turbine_coil_copper turbine_coil_uranium turbine_coil_enriched turbine_coil_plutonium turbine_coil_mox turbine_coil_advanced
                fuel_enricher fuel_fabricator fuel_reprocessor reactor_centrifuge reactor_actuator
                reactor_fabrication_bed reactor_fabrication_head reactor_treatment_vessel
                uranium_fuel enriched_uranium_fuel thorium_fuel plutonium_fuel mox_fuel advanced_nuclear_fuel
                spent_uranium_fuel spent_enriched_uranium_fuel spent_thorium_fuel spent_plutonium_fuel spent_mox_fuel spent_advanced_nuclear_fuel
                depleted_uranium recovered_fissile_material recovered_plutonium nuclear_waste
                lithium_feedstock lithium_irradiator neutron_activator isotope_separator
                tokamak_controller tokamak_chamber tokamak_support tokamak_coil tokamak_injector tokamak_igniter tokamak_thermal_port tokamak_service
                stellarator_controller stellarator_chamber stellarator_support stellarator_coil stellarator_injector stellarator_igniter stellarator_thermal_port stellarator_service
                quantum_alloy quantum_circuit quantum_core quantum_module_chassis quantum_staff quantum_sword
                """;
        for (String id : catalog.trim().split("\\s+")) ORDER.put(id, ORDER.size());
    }

    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, IndustryOrdering::group);
    }

    private static void group(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab().getType() != CreativeModeTab.Type.CATEGORY ||
                !event.getTabKey().identifier().getNamespace().equals("minecraft")) return;
        arrange(event, event.getParentEntries(), TabVisibility.PARENT_TAB_ONLY);
        arrange(event, event.getSearchEntries(), TabVisibility.SEARCH_TAB_ONLY);
    }

    private static int rank(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (id.startsWith("array_") && id.contains("_upgrade_")) id = id.substring(0, id.lastIndexOf('_'));
        return ORDER.getOrDefault(id, Integer.MAX_VALUE);
    }

    private static void arrange(BuildCreativeModeTabContentsEvent event, Collection<ItemStack> entries, TabVisibility visibility) {
        var ours = new ArrayList<ItemStack>();
        ItemStack after = null;
        for (var stack : entries) {
            if (BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(EssenceIndustry.MOD_ID))
                ours.add(stack);
            else if (!ours.isEmpty() && after == null) after = stack;
        }
        if (ours.size() < 2) return;
        for (var stack : ours) event.remove(stack, visibility);
        ours.sort(Comparator.comparingInt(IndustryOrdering::rank));
        for (var stack : ours) {
            if (after == null) event.accept(stack, visibility);
            else event.insertBefore(after, stack, visibility);
        }
    }

    private IndustryOrdering() {}
}
