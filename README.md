# Create Horse Power CE

Power a mill with one horse on a **Horse Crank**, or put a team of up to four animals to work on a **Horse Gin**. Both machines turn animal movement into rotational power for Create.

This is an independent, community-maintained fork of [SteamPunkNation/CreateHorsePower](https://github.com/SteamPunkNation/CreateHorsePower). It retains the `createhorsepower` mod ID for saved-world compatibility. **Do not install CE and the original mod together.**

## Horse Crank

One animal sets the Crank’s speed and stress capacity. Use the **side cogwheel** to drive machinery beside the walking ring, or connect a **shaft underneath** to keep the floor clear.

![A horse turning a Crank on a platform above a millstone](docs/gallery/crank-mill.png)

*The Crank drives the millstone through a shaft and gears beneath the platform.*

### Setting up the Crank

1. In a crafting table, place an oak fence above a cogwheel in the center column. Fill the bottom row with three stone blocks.
2. Place the Crank at the center of a clear walking ring. The animal and its equipment determine how much room it needs.
3. Lead an eligible animal to the Crank and right-click the machine, or use a Work Harness.

![A cow walking around a Horse Crank on a ring of dirt path and polished andesite](docs/gallery/crank-mixed-path.png)

*A Crank can run on a mixed path. Each recognized surface contributes its own speed and stress multipliers.*

## Horse Gin

The Gin combines the power of **one to four animals**. The slowest active worker sets the speed. By default, the Gin provides **2.5 times the team’s combined stress capacity**.

![A four-horse Gin driving a mechanical press and millstone below the platform](docs/gallery/gin-workshop.png)

*The shaft beneath the Gin turns the large cogwheel, powering the press and millstone below.*

### Setting up the Gin

1. Assemble the Gin in a 5 × 5 Mechanical Crafter layout using a Horse Crank at the center.
2. For the default radius, prepare an 11 × 11 walking floor with four blocks of headroom. Surround the central shaft with eight sturdy supports. Leave the space above each support empty for the 3 × 3 base.
3. Place the Gin over the shaft. Attach each worker with a lead, Work Harness or Draft Yoke.

![Overhead view of four horses yoked to the Gin’s timber sweeps on a stone walking ring](docs/gallery/four-horses.png)

*Each horse has its own sweep. Leave room for the rotating beams and fitted yokes as well as the horses.*

## Attachments and controls

- **Vanilla lead** — Lead an animal to either machine and right-click the machine.
- **Work Harness** — Right-click the animal, then the Crank or Gin. By default, the Harness adds 10% stress capacity without changing speed.
- **Draft Yoke** — Use the same steps on the Gin. By default, the Yoke adds 15% speed and stress capacity to that worker.
- **Release** — Right-click with an empty hand to release the Crank’s worker or the Gin’s nearest loaded worker. Normal survival release returns consumed equipment when its profile allows it.

Hold **W** over either machine or either piece of equipment in your inventory for a Ponder tutorial. See the [machine guide](docs/MACHINES.md) for recipes, clearances and setup details.

## Power and automation

Use a Create wrench on either machine to cycle through `HIGH_STOPS`, `HIGH_RUNS` and `IGNORE`. Connect redstone, comparators and Display Links at the Crank or on the outer faces of the Gin’s base.

Engineer’s Goggles show worker status and output on both machines, plus equipment bonuses on the Gin. With Jade installed, you can see each worker’s bonuses on either machine.

On either machine, safe but unrecognized path blocks contribute zero efficiency. The server’s `minimumCoverage` setting controls how much of the path must be recognized. Holes, liquids, unsafe supports and obstructions can stop work. Walking animations are independent of shaft speed.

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
