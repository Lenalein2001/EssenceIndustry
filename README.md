# Essence & Industry

Minecraft machinery, nuclear power, resource crops, storage utilities and automation.

## Versions

- `26.1.2/` — Minecraft 26.1.2, NeoForge 26.1.2.126, Java 25.

Each Minecraft port lives in its own top-level version folder. This repository contains runtime source, assets, in-game guides and build files. Development captures, test fixtures and prototypes are maintained separately.

## Build

From `26.1.2/`, run `./gradlew build` (Windows: `gradlew.bat build`).

Integration API jars are compile-only dependencies and are not redistributed here. Place the matching Minecraft 26.1.2 mod jars in `26.1.2/libs/`, or pass `-Plocal_mods_dir=/path/to/mods`. The required jar patterns are listed in `build.gradle`; nested AdvancedAE/EnderIO API jars are extracted automatically. Use the matching versions listed in `26.1.2/DEPENDENCIES.md`. Gradle downloads NeoForge and its normal dependencies.

The jar is written to `26.1.2/build/libs/`. Install GuideME 26.1.15-beta or later, Mystical Agriculture 9.x and Cucumber alongside it; other integrations require their respective mods.

## Wireless power

Place a Collector on an energy source and a Supplier on a machine. Your first blocks join Home automatically. Open the Field Guide for recipes, cross-dimensional connections, Storage and the Controller.

The server setting `maxNetworksPerPlayer` in `config/essenceindustry-wireless-server.toml` defaults to 10 and accepts 1 through 512. Home counts toward the limit. Membership in other players’ networks is free. Lowering the limit preserves all existing networks. Players at or above the limit can still use them and transfer them away, but they can’t create or receive another network until they have room.

## Compatibility

Runtime migration aliases and conversion recipes preserve existing worlds. They are active compatibility code, not abandoned prototypes.

## License and attribution

Free to use, modify and share under [Apache License 2.0](LICENSE).
Original creator: **Lena (Lenalein2001)**. Redistributed versions must preserve
the relevant attribution in [NOTICE](NOTICE); modified files must identify
their changes. See [credits](CREDITS.md) for third-party assets and dependencies.
Earlier published MIT releases retain their original license files.
