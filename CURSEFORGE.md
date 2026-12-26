# Create Horse Power - Community Edition

Power a mill with one horse on a **Horse Crank**, or put a team of up to four animals to work on a **Horse Gin**. Both machines turn animal movement into rotational power for Create.

## Horse Crank

One animal sets the Crank’s speed and stress capacity. Use the **side cogwheel** to drive machinery beside the walking ring, or connect a **shaft underneath** to keep the floor clear.

![A horse turning a Crank on a platform above a millstone](https://media.forgecdn.net/attachments/2441/973/01-crank-mill-png.png)

*The Crank drives the millstone through a shaft and gears beneath the platform.*

### Setting up the Crank

1. In a crafting table, place an oak fence above a cogwheel in the center column. Fill the bottom row with three stone blocks.
2. Place the Crank at the center of a clear walking ring. The animal and its equipment determine how much room it needs.
3. Lead an eligible animal to the Crank and right-click the machine, or use a Work Harness.

![A cow walking around a Horse Crank on a ring of dirt path and polished andesite](https://media.forgecdn.net/attachments/2441/976/05-mixed-path-png.png)

*A Crank can run on a mixed path. Each recognized surface contributes its own speed and stress multipliers.*

## Horse Gin

The Gin combines the power of **one to four animals**. The slowest active worker sets the speed. By default, the Gin provides **2.5 times the team’s combined stress capacity**.

![A four-horse Gin driving a mechanical press and millstone below the platform](https://media.forgecdn.net/attachments/2497/885/gin-workshop-png.png)

*The shaft beneath the Gin turns the large cogwheel, powering the press and millstone below.*

### Setting up the Gin

1. Assemble the Gin in a 5 × 5 Mechanical Crafter layout using a Horse Crank at the center.
2. For the default radius, prepare an 11 × 11 walking floor with four blocks of headroom. Surround the central shaft with eight sturdy supports. Leave the space above each support empty for the 3 × 3 base.
3. Place the Gin over the shaft. Attach each worker with a lead, Work Harness or Draft Yoke.

![Overhead view of four horses yoked to the Gin’s timber sweeps on a stone walking ring](https://media.forgecdn.net/attachments/2497/886/four-horses-png.png)

*Each horse has its own sweep. Leave room for the rotating beams and fitted yokes as well as the horses.*

## Attachments and controls

- **Vanilla lead** — Lead an animal to either machine and right-click the machine.
- **Work Harness** — Right-click the animal, then the Crank or Gin. By default, the Harness adds 10% stress capacity without changing speed.
- **Draft Yoke** — Use the same steps on the Gin. By default, the Yoke adds 15% speed and stress capacity to that worker.
- **Release** — Right-click with an empty hand to release the Crank’s worker or the Gin’s nearest loaded worker. Normal survival release returns consumed equipment when its profile allows it.

Hold **W** over either machine or either piece of equipment in your inventory for a Ponder tutorial. See the [machine guide](https://github.com/UpperMoon0/CreateHorsePower-CE/blob/main/docs/MACHINES.md) for recipes, clearances and setup details.

## Power and automation

Use a Create wrench on either machine to cycle through `HIGH_STOPS`, `HIGH_RUNS` and `IGNORE`. Connect redstone, comparators and Display Links at the Crank or on the outer faces of the Gin’s base.

Engineer’s Goggles show worker status and output on both machines, plus equipment bonuses on the Gin. With Jade installed, you can see each worker’s bonuses on either machine.

On either machine, safe but unrecognized path blocks contribute zero efficiency. The server’s `minimumCoverage` setting controls how much of the path must be recognized. Holes, liquids, unsafe supports and obstructions can stop work. Walking animations are independent of shaft speed.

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
