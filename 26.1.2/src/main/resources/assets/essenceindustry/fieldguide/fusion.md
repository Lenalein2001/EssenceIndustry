---
navigation:
  title: Fusion reactors
  position: 155
item_ids:
- essenceindustry:tokamak_controller
- essenceindustry:stellarator_controller
- essenceindustry:stellarator_support
- essenceindustry:stellarator_chamber
- essenceindustry:stellarator_coil
- essenceindustry:stellarator_service
- essenceindustry:stellarator_injector
- essenceindustry:stellarator_thermal_port
- essenceindustry:stellarator_igniter
- essenceindustry:tokamak_injector
- essenceindustry:tokamak_thermal_port
- essenceindustry:tokamak_igniter
- essenceindustry:isotope_separator
- essenceindustry:neutron_activator
- essenceindustry:lithium_irradiator
- essenceindustry:lithium_feedstock
---

# Fusion reactors

The tokamak turns **deuterium and tritium into heat**, then uses water to make steam. Send that steam to a [turbine](turbine.md) to generate electricity. The reactor itself consumes support power; its ignition connection does not output FE.

## Build a Stellarator

Place the **Stellarator Controller** two blocks above the lowest layer. Leave 18 blocks to your right and 20 to your left as you face the console, one in front and 38 behind it. The frame is 39 by 40 blocks and 15 high. Leave another three blocks clear around it for the housing and stairs.

Open **Build** and select **Check**. The plan lists all 2,249 blocks, including the controller. You can place upright frames yourself or use the [construction planner](multiblock_planner.md) with ME supply. The vessel twists into shape when the last part is in place.

<Recipe id="essenceindustry:stellarator_controller" />

Facing the screen, connect the four sockets below it from left to right. Amber takes FE, violet takes deuterium and tritium, and both blue sockets accept water and output steam and helium. Filter the two outputs separately.

At default settings, charge **128,192,000 FE** or more and select **Start**. After 15 seconds at 20 TPS, full power uses 192,000 FE per tick and 3 mB of each fuel per second. It makes up to **2,560,000 mB of steam per tick**. Run several turbines or lower the target if the steam buffer fills. Server fusion multipliers also apply to this reactor.

## Prepare the Tokamak components

Tokamak construction uses batch recipes: chamber, coil and support recipes produce **8 blocks**, while service blocks and ports produce **4**. The controller is crafted individually. This keeps repeated construction affordable while concentrating advanced materials in the magnetic and control equipment.

**Superconducting Windings** upgrade ordinary Induction Windings with copper blocks and Quantum Alloy. Four windings and a control circuit make eight Tokamak Coil blocks. **Field Control Processors** combine Quantum Circuits, Quantum Alloy and Industrial Control Circuits; they are used for the controller and service connections. The controller additionally requires a Quantum Core.

<Recipe id="essenceindustry:superconducting_winding" />
<Recipe id="essenceindustry:field_control_processor" />
<Recipe id="essenceindustry:tokamak_coil" />
<Recipe id="essenceindustry:tokamak_controller" />

The Quantum Alloy, Circuit and Core recipes use Advanced AE and ExtendedAE materials when those mods are installed. Their existing fallback recipes keep the progression obtainable without those addons. JEI shows the active recipes for your installation. Use the planner's material list for the exact structure quantities, and keep spare output from batch recipes for repairs or additional reactors.

## Build and connect the Tokamak

Place a Tokamak Controller and open **Build**. The construction plan supplies the curved vessel, coils, supports and straight service sections. This is an authored circular structure, not a rectangular reactor with freely adjustable dimensions. Rotate the controller to rotate the whole plan.

Use **Check**, supply the listed materials, and select **Build**. The [construction guide](multiblock_planner.md) explains stored materials and ME supply. A complete structure assembles its vessel housing automatically. The controller reports the first missing part if construction is incomplete.

| Connection | Supply | Extract |
| --- | --- | --- |
| Fuel injector | Deuterium and tritium | Nothing |
| Thermal connection | Water | Steam and helium |
| Ignition assembly | FE | Nothing |

Fuel tanks are separate. Use fluid filters to send steam to turbines and helium to an exhaust tank through the thermal connection. These connections accept ordinary compatible pipes and cables. Their roles are fixed, so there is no energy direction menu to configure.

## Make the fuels

**Deuterium:** pump water and FE into an Isotope Separator. One batch consumes **1,000 mB water and 400,000 FE** over **200 ticks**, producing **10 mB deuterium**.

**Tritium:** prepare Lithium Feedstock, then choose either route:

| Route | Placement and supply | One batch |
| --- | --- | --- |
| Neutron Activator | Feedstock and FE | 1 feedstock + 2,000,000 FE -> 1,000 mB tritium in 400 ticks |
| Lithium Irradiator | Feedstock; directly touching an operating fission reactor | 1 feedstock -> 1,000 mB tritium in 400 ticks |

The irradiator must touch a block belonging to a formed, running fission reactor along one of its six faces. Diagonal contact does not count. The fission reactor must be enabled, not tripped, have rod insertion below 100%, and have all its chunks loaded. The irradiator consumes no FE.

These processors accept their resources through any face. Right-click one to see its current status. Missing power, missing irradiation, or a full output pauses a batch without losing the held ingredients or progress.

Lithium Feedstock has a base recipe, so fusion does not require another mod to supply lithium. When a mod supplies the `c:ingots/lithium` tag, those ingots can also be converted to feedstock.

<Recipe id="essenceindustry:lithium_feedstock" />

## Start the reactor

1. Fill both fuel tanks and supply water.
2. Connect steam and helium extraction.
3. Charge the ignition reserve, then keep a continuous FE supply connected.
4. Open the controller and select **Start**. At 20 TPS, the Tokamak warms up in 10 seconds and the Stellarator in 15.
5. Set the target intensity with **+** and **-**. A normal click changes it by 1%; hold Shift for 10%.

The Overview separates incoming supplies, stored heat, and outgoing fluids. A disabled Start button has a reason. Protective pauses resume automatically when the missing supply or blocked output is resolved; press **Stop** to cancel the request to run.

Stop immediately prevents further fuel reactions. Already stored heat can still make steam until it is removed. Keep water and steam extraction connected while cooling down.

## Calculate the default demand

At **100% intensity** and 20 TPS, one tokamak uses:

- **0.1 mB deuterium and 0.1 mB tritium per tick**, or 2 mB of each per second.
- **128,000 FE per reaction tick**, plus **64,000,000 FE** once each time ignition starts.
- Up to **1,280,000 mB water per tick**, converted into the same amount of steam when sufficient heat and output room exist.

Each full-intensity reaction produces **128,000,000 HU**. The boiler uses **100 HU per mB steam**, so the default thermal limit is `128,000,000 / 100 = 1,280,000 mB steam/t`. Heat is not FE: turbine throughput, coils and efficiency determine the electrical output.

For a target fraction `f = intensity / 100`, multiply average fuel use, reaction heat and running support FE by `f`. The boiler retains its own throughput limit and can continue converting stored heat after the intensity drops or reactions stop. At low intensity the reactor schedules fewer full reactions; it does not round small fuel amounts away.

With the default recipes, **two continuously supplied Isotope Separators** provide the 2 mB/s deuterium needed by a Tokamak at 100%. Use three for a Stellarator. One tritium processor supplies 50 mB/s at 20 TPS, more than one tokamak requires. Pipes, fuel production and turbines must also remain loaded.

### Example: two advanced-coil turbines

A loaded-tick benchmark of the production reactor and turbine simulation measured approximately **127.6 million FE/t net** at 100% intensity, after subtracting confinement power and average fuel-processing power. The setup used **two turbines**, each with a 7-block width, 8 blade stages, 32 advanced coils, a target of 1,800 RPM, and an equal share of the steam. Two continuously operating separators supplied deuterium; one Neutron Activator ran only when more tritium was needed.

This is a steady-operation example after the turbines spin up. Initial ignition also costs 64 million FE. The benchmark supplied and removed fluids directly: it does not establish that a particular pipe can carry the required throughput. Coil selection, blade capacity, turbine speed, transport, loaded chunks and server settings change the result.

### Server settings

The world's `serverconfig/essenceindustry-fusion-server.toml` contains these settings under `[tokamak]`:

- `outputMultiplier`: scales thermal output and boiler throughput together. It does not raise turbine coil ratings.
- `fuelEfficiencyMultiplier`: scales fuel lifetime. For example, `2.0` halves D/T use at unchanged thermal output; the internal smallest fuel unit can introduce rounding.

Both default to `1.0` and accept values from `0.25` to `8.0`. Stop the server or close the single-player world before editing, then reopen it. Controllers capture these settings when they load; changing the file does not immediately rebalance controllers that are already loaded. The controller's plasma-panel tooltip shows its active ignition, support and thermal values. The figures above describe defaults.

## When operation pauses

- **Supply deuterium / tritium:** check the corresponding injector feed.
- **Supply cooling water:** refill the thermal connection.
- **Export steam to a turbine:** the steam buffer is full. Increase transport or turbine capacity.
- **Extract helium exhaust:** provide an output destination for helium.
- **Supply confinement power:** restore FE to the ignition assembly.
- **Cool stored reactor heat:** restore boiler cooling and steam extraction.
- **Waiting for reactor chunks:** keep the whole footprint loaded.

Fuel, fluids and heat are retained during a protective pause. Unloaded time does not produce fuel, heat or steam. Breaking the structure stops reactions; repair it and check the controller before starting again.
