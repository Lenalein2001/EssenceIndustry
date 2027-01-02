# 0.9.16

Wireless power now connects machines across dimensions, with optional energy storage and inventory charging.

## Before you update

- Back up your world and install the same JAR on the server and every client.
- Use Minecraft 26.1.2, Java 25 and NeoForge 26.1.2.126 or later in the 26.1.2 series. Keep GuideME 26.1.15-beta or later, Mystical Agriculture 9.x and Cucumber Library installed.
- Keep experimental saves on their experimental build. This release excludes the orbital station, orbital weapons, Antimatter and Dark Energy reactors.

## Added

- Place a Collector against a power source and a Supplier against a machine. They find energy connections on all six sides and share a private Home network. Both ends need to stay loaded.
- Craft a Supplier or Collector by itself to switch between the two. Set priorities, transfer limits and redstone behavior on each node.
- Use a Wireless Power Controller to manage access, transfer ownership, check usage and charge your gear. Keep a Controller loaded for charging. Machines get power first.
- Add Wireless Power Storage for 1 billion FE of reserve capacity per loaded block. Stored energy stays with the network when you move the block.
- Players can own 10 networks by default, including Home. Joining another player’s network doesn’t use a slot. Server owners can change `maxNetworksPerPlayer` in `config/essenceindustry-wireless-server.toml`. Lowering the limit keeps existing networks.

## Changed

- With Productive Farming installed, eligible crops on Vitalized Farmland and seeds from the Crop Simulator get a second chance to improve a trait when the first roll misses.

# 0.9.15

Essence & Industry 0.9.15 adds solar and wind power, brings the Tokamak and Stellarator to the stable release, and puts live readings on reactor and fuel plant controllers. Tested with All the Mods 11 (ATM 11) 1.0.0.

## Before you update

- Back up your world. Replace the old JAR on the server and every client with this release.
- Use Minecraft 26.1.2, Java 25 and NeoForge 26.1.2.126 or later in the 26.1.2 series. Install GuideME 26.1.15-beta or later, Mystical Agriculture 9.x and Cucumber Library.
- Check your autocrafting patterns for crop machines, upgrades, the Model Copier, Celestial Controller, fuel processors and conveyor beds. Existing machines can stay in place.
- Keep experimental saves on their experimental build. This release excludes the orbital station, orbital weapons, Antimatter and Dark Energy reactors. Opening those saves with this build can remove blocks.

## Added

- Connect solar panels into larger arrays or build a wind turbine. Connect the power cable to the copper socket on the turbine base.
- Build a Tokamak or Stellarator, prepare fusion fuel and send steam to a turbine. The Field Guide includes layouts and connections.
- Read job progress, stored FE and pause reasons directly on fuel plants. The fission controller shows fuel level and output. Larger readings appear at a distance.
- Store more planting materials in the Seed Library, including carrots, potatoes, berries, cocoa beans and nether wart.
- Smelt or blast eligible GeOre blocks for the combined yield of their four shards.

## Changed

- The Enricher, Reprocessor and Fabricator have distinct drive assemblies, cooling banks and press frames. One conveyor recipe makes all five beds for a Fabricator.
- Workshop recipes share windings and control circuits. Related items are grouped together in the creative inventory and supported JEI sorting modes.
- Turbine controls separate rotor speed, steam flow, valve position and generator engagement.
- The project now uses Apache License 2.0. Earlier MIT releases retain their original license.

## Fixed

- Servers running this release report the required mod version when a player joins with a mismatched client.
- Conveyor collision follows the belt direction when you rotate a Fabricator.

# 0.9.14 Beta

Essence & Industry 0.9.14 Beta adds two fusion reactors and is compatible with **All the Mods 11 (ATM 11) 1.0.0**. We tested both reactors with two players on a dedicated server running NeoForge 26.1.2.130, with Complementary Unbound r5.10.1 and Euphoria Patches 1.11.7 on one client and shaders off on the other.

## Before you update

- Back up your world. Replace the old Essence & Industry jar on the server and every client.
- Use Minecraft 26.1.2, Java 25 and NeoForge 26.1.2.126 or later in the 26.1.2 series. If youâ€™re upgrading from 0.9.13 on NeoForge 26.1.2.109 through 26.1.2.125, update NeoForge first.
- Install GuideME 26.1.15-beta or later, Mystical Agriculture 9.x and Cucumber.
- Keep experimental saves on their experimental build. This public beta excludes the space station, orbital weapons, Antimatter and Dark Energy reactors. Opening an experimental save with this jar can remove blocks and make the orbit dimension inaccessible.

## Added

- Build a Tokamak or Stellarator and send its steam to a turbine to generate power. The controller checks the structure and shows where parts belong.
- Separate deuterium from water. Make tritium from lithium feedstock in a Neutron Activator or use a Lithium Irradiator next to an operating fission reactor.
- Find the layouts and fuel connections in the Field Guide under **Fusion reactors**.

## Changed

- Fusion chambers, coils and supports have distinct materials. Animated plasma and status lights show when a reactor is running.
- The turbine screen now lets you adjust target rotor speed and steam flow separately, open or close the steam valve, and engage the generator coils.
- The fission reactor screen shows how much steam is venting so you can spot a bottleneck in the steam output.
- This version uses the Apache License 2.0. Earlier MIT releases keep their original license.
