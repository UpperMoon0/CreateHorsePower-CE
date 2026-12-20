# Create Horse Power — Community Edition

**New in 1.3.0** — Drive a mill or mechanical press with up to four animals on the Horse Gin. The Horse Crank still uses one worker.

Craft the gin in a 5 × 5 Mechanical Crafter layout. Leave four blocks of headroom over an 11 × 11 walking area and surround the central output shaft with eight sturdy supports. Connect a vertical shaft beneath the center of the gin. See the [machine guide](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/MACHINES.md) for the crafting layout, operating clearances and pack settings.

**Create Horse Power CE** brings animal-powered rotational generation to Create. Attach an eligible worker to a Horse Crank, build a valid circular path, and power early Create machines without advanced generators.

**Upgrading an existing server:** The new mixed-path behavior accepts unsupported *solid, safely walkable* blocks as zero-efficiency tiles; holes, liquids, narrow supports, damaging blocks and obstructed tracks still stop the crank. Workers can join from beside the crank without paving its interior, but their landing position and subsequent orbit must remain safe. Existing server configs keep `minimumCoverage = 1.0`, so **set it to `0.0` in the server config** to allow partial recognized coverage. New configs start at `0.0`. All path evaluation modes now penalize unsupported tiles rather than granting full power.

This is an independent, community-maintained fork of [SteamPunkNation's Create Horse Power](https://github.com/SteamPunkNation/CreateHorsePower). CE retains the original `createhorsepower` mod ID for world compatibility. **Do not install the original mod and CE together.**

## Installation and compatibility

CE offers **Forge** and **NeoForge** builds. Install the file matching your Minecraft version and mod loader, alongside the compatible version of Create. Required Java, loader, and Create versions vary by release; consult the selected CurseForge file's dependencies and [GitHub Releases](https://github.com/UpperMoon0/CreateHorsePower-CE/releases). Never mix Forge and NeoForge jars.

Core Horse Crank gameplay is available on both loaders. Optional integrations include:

- **TerraFirmaCraft:** built-in worker defaults for supported livestock and path defaults for common ground types; TFC is not required.
- **Icy's Better Horses:** supported breeds work as crank workers while respecting ownership, trusted-player, recall and transport rules. See the [Icy integration contract](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/icy-better-horses.md).
- **Create: Bionics:** an assembled, fueled **Oxhauler** can act as a draft worker, with fuel consumption and safety checks handled by the integration. Bionics is optional. See the [Bionics integration contract](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/create-bionics.md) and the applicable release notes for precise qualification status; headless server GameTests are **not** proof of graphical-client multiplayer behavior.
- **Jade:** optional HUD diagnostics on both loaders.
- **KubeJS and Ponder** are integrated on both loaders. Data Maps are specific to NeoForge.

See the [feature compatibility matrix](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/COMPATIBILITY.md) for loader-specific details.

## Using the Horse Crank

1. Place a Horse Crank and prepare a walkable circular path. Mixed recognized materials use their own terrain multipliers. **In 1.3.0**, unrecognized but safely walkable solid tiles contribute zero output; missing floor, liquid or hazardous tiles stop the crank. Existing configs with a strict `minimumCoverage` setting must be adjusted to opt in.
2. Attach an eligible worker with a supported attachment item (a vanilla lead works by default).
3. Connect the crank to your Create kinetic network. Output depends on the worker, terrain, configuration and active redstone mode.

Sneak-use a Create wrench to cycle the crank's `HIGH_STOPS`, `HIGH_RUNS` and `IGNORE` redstone modes. Engineer's Goggles, optional Jade integration and `/createhorsepower` diagnostics help explain worker and path eligibility, RPM and stress output. Visual walking speed stays bounded independently of mechanical RPM.

## Flexible animal-power framework

- Configure worker RPM, stress capacity, movement radius, attribute scaling, eligibility and machine-specific overrides.
- Evaluate paths with weighted-average, worst-block or legacy behavior and tune terrain multipliers.
- Use shared JSON or KubeJS on both loaders to adjust workers. NeoForge also supports Data Maps.
- Use vanilla leads, work harnesses and draft yokes or add your own attachment profiles.
- Integrate eligible modded workers through documented optional integrations without requiring their mods for ordinary gameplay.

See the [Packmaker and Modder Guide](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/PACKMAKERS.md) for schemas, examples, configuration and precedence.

## Persistence and reliability

CE tracks crank instances and worker ownership across chunk unloads and world reloads. Deferred detach and orphan-leash recovery avoid reclaiming a worker already assigned elsewhere. Workers recover their prior AI state when crank control ends. Movement, facing and kinetic output update through the server-authoritative system, with opt-in transition-based debug logs instead of per-tick spam.

## Updating and support

Back up worlds and configurations before upgrading. **Migration notes, exact dependency pins, and release-specific test evidence belong to the relevant [versioned changelog](https://github.com/UpperMoon0/CreateHorsePower-CE/tree/main/changelog/)** rather than this general description. Optional compatibility varies by the release you install.

Report issues and browse the source at [UpperMoon0/CreateHorsePower-CE](https://github.com/UpperMoon0/CreateHorsePower-CE).

## Credits

Original concept and mod by SteamPunkNation. Community Edition is maintained by UpperMoon0 with contributions from community developers.
