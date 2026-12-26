# Create Horse Power CE

Create Horse Power Community Edition adds animal-powered rotational generation to Create. Turn a horse, cow, or other eligible worker into a source of mechanical power for workshops, mills, presses and early automation.

This is an independent, community-maintained fork of [SteamPunkNation/CreateHorsePower](https://github.com/SteamPunkNation/CreateHorsePower). It retains the `createhorsepower` mod ID for saved-world compatibility. **Do not install CE and the original mod together.**

## Machines and gameplay

| Machine | Workers | What it does |
|---|---|---|
| Horse Crank | One | A compact generator with a walking ring, side cogwheel and bottom shaft. |
| Horse Gin | Up to four | A larger 3x3 structural base and rotating overhead sweeps. The team shares its slowest active RPM; by default the Gin multiplies combined worker stress capacity by 2.5. |

Build a safe circular walking path, attach eligible animals, and connect the output to a Create kinetic network. The Gin is assembled in a 5x5 Mechanical Crafter layout; clear its eight neighboring base cells, give its supports and walking ring room, and connect the vertical shaft below. Its visible rigid structure has matching collision and selection geometry. Exact setup, recipes and clearances are in the [machine guide](docs/MACHINES.md).

![Horse Gin above a mechanical press and millstone on a timber platform](docs/gallery/gin-workshop.png)

*The shaft beneath the Gin turns the large cogwheel, powering the press and millstone below.*

### Attachments and controls

- **Lead:** attach a leashed animal by clicking the machine; normal vanilla leads work without additional equipment.
- **Work Harness:** right-click an animal, then a compatible machine with the Harness. Its default bonus is +10% individual stress capacity (SU), without changing RPM. Works on either machine.
- **Draft Yoke:** use the same two-click selection on a Gin; its default bonus is +15% individual RPM and SU.
- An empty-hand click releases a worker; the Gin releases the nearest loaded worker. Normal survival release returns consumed equipment where its profile allows it. The lead, Harness and Yoke have distinct tether visuals.
- Right-click with a Create wrench to cycle `HIGH_STOPS`, `HIGH_RUNS` and `IGNORE`. Redstone controls, comparators and Display Links can use the outside faces of the Gin's structural base; its power output remains below the center.
- Hold W over the Horse Crank, Horse Gin, Work Harness or Draft Yoke in inventory for illustrated Ponder tutorials. Use Engineer's Goggles, optional Jade, a Display Link or diagnostic commands to inspect operation. Jade shows actual per-worker attachment bonuses on both machines; Gin goggles also show those bonuses.

![Overhead view of four horses yoked to the Gin’s timber sweeps on a stone walking ring](docs/gallery/four-horses.png)

*Each horse has its own sweep. Keep the full walking ring clear so all four can work together.*

### Terrain and worker behavior

Mixed path materials are supported; recognized blocks contribute their own speed and stress multipliers. Unsupported but safely walkable blocks contribute zero efficiency, and holes, liquids, unsafe supports and obstructions stop affected work. The server's `minimumCoverage` setting controls the required recognized coverage. Visual walking pace is independent of mechanical RPM.

Workers and attachment ownership persist across chunk unloads and world reloads; the machine recovers valid saved assignments without force-loading workers or stealing another machine's worker. Configurable shift lengths, fatigue, feeding and welfare checks are opt-in. Attachment rules are captured at attach time; reattach a worker after changing its equipment profile.

## Compatibility and installation

CE offers **Forge** and **NeoForge** builds. Both require Create. Install the file matching your Minecraft version and loader and its declared dependencies on the client/server as applicable. Do not mix loader artifacts. Find exact release requirements and downloads in [GitHub Releases](https://github.com/UpperMoon0/CreateHorsePower-CE/releases) or [CurseForge](https://www.curseforge.com/minecraft/mc-mods/create-horse-power-ce).

Runtime metadata declares supported minimum dependency versions without an arbitrary upper ceiling; newer dependency versions are allowed to load but are not automatically certified compatible.

Optional integrations include:

- **TerraFirmaCraft:** worker and ground-type defaults for supported registry entries.
- **Icy's Better Horses:** eligible breeds, respecting the mod's ownership and transport rules ([integration contract](docs/icy-better-horses.md)).
- **Create: Bionics:** eligible assembled, fueled Oxhaulers ([integration contract](docs/create-bionics.md)).
- **DragN's Overhauled Livestock:** built-in horse and cow profiles, including the actual custom entities.
- **Create Tiers:** tested native kinetic receiver integration, subject to the receiver's configured limits.
- **Jade and KubeJS:** optional HUD diagnostics and script customization on both loaders. NeoForge additionally supports Data Maps.

See the [loader compatibility matrix](docs/COMPATIBILITY.md) and [optional-mod acceptance guide](docs/OPTIONAL-INTEGRATION-ACCEPTANCE.md) for precise scope. Optional mods are not required for ordinary play or bundled with CE.

## Packmakers and modders

The [Packmaker and Modder Guide](docs/PACKMAKERS.md) covers shared worker/attachment datapacks, path rules, machine-specific overrides, custom tethers and durability, trait/scaling channels, welfare and rest/feeding rules, and loader-specific Data Map and KubeJS APIs. Built-in profiles are fallbacks, not forced pack overrides.

Look at the Crank or any Gin structural base cell and use `/createhorsepower inspect`, `/createhorsepower worker <entity_type>` and `/createhorsepower path <block>` to diagnose effective behavior. Enable `diagnostics.debugLogging` for opt-in transition logging.

For upgrades, back up the world and config and read the relevant [versioned changelogs](changelog/). Historical migration notes and exact dependency qualification belong there, not in this feature overview.

## Building and testing

This is a multi-platform Gradle workspace. Shared logic is in `common/`; loader project directories hold bootstrap code and API adapters. It does not use Architectury.

```sh
./gradlew buildAll
./gradlew testAllVersions
./gradlew verifySharedSources
./gradlew verifySharedResources
./gradlew runtimeSmokeAll
./gradlew verify
```

On Windows use `gradlew.bat` in place of `./gradlew`. Jars are generated in the appropriate loader project's `build/libs/`; the mod version is defined in the root `gradle.properties` and supported dependency versions are maintained in loader project metadata.

CI runs through [central NsTut-CICD Jenkins](https://github.com/UpperMoon0/NsTut-CICD/tree/main/jenkins/minecraft-mods/createhorsepower-ce). The reviewed pipeline runs both loader GameTests, real KubeJS semantic checks, Icy's Better Horses, Create: Bionics, DragN's Overhauled Livestock and Create Tiers integration, and isolated restart probes before creating a verifiable release bundle. Releases are requested explicitly through the central host-only publisher; source pushes do not upload JARs. Real server integration acceptance does **not** substitute for multiplayer graphical-client testing.

## Credits, license and support

Original concept and mod by SteamPunkNation. Community Edition is maintained by UpperMoon0 with contributions from the community.

Licensed under the [MIT License](LICENSE). Report bugs in the [issue tracker](https://github.com/UpperMoon0/CreateHorsePower-CE/issues).

- [Join the Discord community](https://discord.gg/4vD9WuT2As)
