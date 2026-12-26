# Create Horse Power - Community Edition

Give your Create workshop a living power source. Create Horse Power CE turns eligible horses, cows and other animals into mechanical generators, providing an alternative to advanced machinery for early automation.

## Two animal-powered machines

- **Horse Crank:** a compact, single-worker generator with a side cogwheel and bottom shaft.
- **Horse Gin:** a larger generator with a real 3x3 structural base and four rotating overhead sweeps. Supports up to four workers, using their slowest active RPM and, by default, 2.5 times their combined stress capacity.

Craft the Gin in a 5x5 Mechanical Crafter arrangement. Prepare a safe walking ring with adequate headroom and foundation support, leave the eight base cells clear, and connect a vertical shaft below its center. The visible rigid parts have matching collision and selection outlines. Find exact recipes and setup in the [machine guide](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/MACHINES.md).

![Horse Gin above a mechanical press and millstone on a timber platform](https://media.forgecdn.net/attachments/2497/885/gin-workshop-png.png)

*The shaft beneath the Gin turns the large cogwheel, powering the press and millstone below.*

## Harness your workers

- **Vanilla lead:** attach a leashed animal to either machine.
- **Work Harness:** right-click an animal and then the machine with the Harness. Provides +10% individual stress capacity (SU), without changing RPM.
- **Draft Yoke:** attach the same way to the Horse Gin. Provides +15% individual RPM and SU.
- Release workers with an empty hand. Leads, Harnesses and Yokes have distinct visual tethers; unused Gin arms have no hanging equipment. A normal release returns consumed equipment where its profile allows it.

![Overhead view of four horses yoked to the Gin’s timber sweeps on a stone walking ring](https://media.forgecdn.net/attachments/2497/886/four-horses-png.png)

*Each horse has its own sweep. Keep the full walking ring clear so all four can work together.*

The integrated Ponder tutorials explain both machines, their supports and walking areas, attachments, redstone control and release. Hold W over the Horse Crank, Horse Gin, Work Harness or Draft Yoke in inventory to open them.

## Power and automation

Recognized walking surfaces contribute configurable RPM and stress multipliers. Mixed safe terrain is supported, including unsupported but walkable tiles contributing zero efficiency. Holes, liquids, unsafe supports and obstructions stop work.

Right-click with a Create wrench to cycle `HIGH_STOPS`, `HIGH_RUNS` and `IGNORE`. The Gin accepts redstone, comparators and Display Links on its outer structural faces. Engineer's Goggles and optional Jade show worker status, track efficiency and output. Jade displays actual per-worker attachment bonuses for both machines; Gin goggles also show those bonuses. Visual walking pace remains independent of mechanical RPM.

Worker assignments and ownership persist across chunk unloads and world reloads, with deferred recovery and restored prior AI when control ends. The machine does not force-load missing workers.

## Flexible packmaker framework

- Customize worker profiles, terrain multipliers, machine-specific output and eligibility.
- Define your own attachment items, independent RPM/stress factors, radius limits, equipment wear or virtual tethers.
- Set optional shift lengths, fatigue, rests, feeding, team minimums and welfare rules.
- Use shared JSON or KubeJS on both loaders, with Data Maps available on NeoForge.

See the [Packmaker and Modder Guide](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/PACKMAKERS.md) for schemas, configuration and examples.

## Compatibility and installation

Both Forge and NeoForge are supported. Install the matching Minecraft/loader file with its declared Create dependency. Select compatible files for client and server; do not mix loader jars.

Optional integrations include TerraFirmaCraft, Icy's Better Horses, Create: Bionics Oxhaulers, DragN's Overhauled Livestock, Create Tiers receivers, Jade and KubeJS. They are optional, and specific behavior is detailed in the [compatibility matrix](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/COMPATIBILITY.md). Compatibility with arbitrary upstream releases is not guaranteed.

This is an independent community-maintained fork of [SteamPunkNation's Create Horse Power](https://github.com/SteamPunkNation/CreateHorsePower). CE retains the `createhorsepower` mod ID for world compatibility. **Do not install CE and the original mod together.**

## Support and updates

Back up worlds and configuration before updating; use the relevant [versioned changelog](https://github.com/UpperMoon0/CreateHorsePower-CE/tree/main/changelog/) for migration notes and release-specific details. Report issues at [UpperMoon0/CreateHorsePower-CE](https://github.com/UpperMoon0/CreateHorsePower-CE/issues).

- [Join the Discord community](https://discord.gg/4vD9WuT2As)

Original concept and mod by SteamPunkNation. Community Edition is maintained by UpperMoon0 with contributions from the community. Licensed under MIT.
