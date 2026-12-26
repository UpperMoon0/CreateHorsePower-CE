# Horse Crank and Horse Gin · 1.3.2

## First installation

Both machines work without a datapack, scripting or other animal mods. Use the jar matching your loader and Minecraft version with Create. Keep a backup before opening an existing world. Leave the server's redstone mode unpowered for the default HIGH_STOPS setting.

| Machine | Workers | Walking radius | Speed | Available stress |
| --- | --- | --- | --- | --- |
| Horse Crank | Exactly one slot | From worker, capped by attachment | Individual | Individual |
| Horse Gin | One to four | 4.5 blocks | Slowest active absolute RPM | Sum of active contributions × 2.5 |

1. For a first gin, lay an 11 × 11 flat walking floor of recognized path blocks such as polished andesite. Keep four blocks of headroom clear across the floor. Put eight full, sturdy support blocks around the shaft in the middle 3 × 3 of the floor. Place the gin in the center **on top of** the floor. Leave the eight cells directly around the hub at its own height empty (air), including any plants or fluids; the machine will occupy them as its structural base. Larger workers may need more space. Connect a vertical Create shaft under the center.
2. Right-click an eligible nearby animal with a work harness or draft yoke, then right-click the compatible hub with the same item. The action bar names the selected worker; clicking it again cancels selection. Rejected, reloaded-profile or now-unavailable explicit selections stay blocked on repeated hub clicks rather than switching to another led animal; select another eligible worker, or explicitly cancel to return to ordinary lead attachment. If a reload removes direct selection or switches the same item to lead-only mode, an equipment click on another animal cancels the old selection without attaching anything. A lead is optional with equipment: use one to bring a distant animal closer, or use the normal vanilla lead and click the hub to attach it. If using an existing player-held lead with equipment, the lead is returned and the machine takes over tethering. No selection item is consumed until attachment succeeds. A survival player spends one attachment. Normal release returns it. Creative attachment does not duplicate items.
3. Empty-hand use releases the nearest loaded gin worker to you. The crank has only one reservation. Wrench the hub to cycle the machine-wide mode (IGNORE, HIGH_STOPS, HIGH_RUNS); the defaultRedstoneMode server configuration applies to newly placed cranks and gins. Every Gin sweep uses the same saved controller mode. Breaking the hub releases all reservations with existing deferred recovery for unloaded workers.
4. Look at the hub and run `/createhorsepower inspect`. Check worker names, UUIDs, state, trait multipliers, path efficiency and combined output. The detailed profile and leash section describes every occupied sweep. Goggles, Jade and Create Display Links show the team. Looking at any loaded Gin base cell in Jade shows the same hub, workers, attachment bonuses and aggregate output; an unavailable owner is not loaded just to inspect it. A small display may truncate long names.

Open the Gin Ponder tutorial (hold W on the Gin or Draft Yoke; the Work Harness links to both machine tutorials) for the illustrated foundation, shaft, walking track, lead/harness/yoke and four-worker setup, obstruction recovery, redstone modes and release. The Crank tutorial also demonstrates its single worker, side cogwheel and bottom shaft.

The gin has one placeable hub. Its roughly 9.6-block span and four-block height include a timber mast, brass-pinned crown wheel and four diagonal braces. Its eight structural base blocks form at hub height, on top of the eight floor supports. The central floor socket can stay empty until the output shaft is installed. The hub never replaces existing neighboring blocks. Breaking the hub or any structural base part with its owner loaded dismantles the assembly and leaves your floor supports intact. Normal player removal of a proxy waits for its owner chunk to load. If a command, explosion or other mod directly deletes an outer proxy while the owner chunk is unavailable, Gin neither force-loads nor schedules destruction by coordinate against an unknown machine generation. Once the current owner becomes available, it safely reforms a vacant missing proxy; an occupied cell instead blocks operation until cleared. The physical base and hub are nonreplaceable: raw replacement or destruction from another item's captured placement transaction is refused before any worker/loot mutation, including proxy ownership-offset changes. Normal native mining still dismantles the assembly. Create's captured sneak-wrench pickup is declined before inventory loot is granted; use normal mining to pick up the machine. Ordinary wrench redstone-mode changes remain supported.

Workers walk under the ends of the arms. Bring them from different sides so the nearest available sweep is within reach. The team matches its slowest walking pace and makes gradual spacing corrections. On a Crank, a vanilla lead remains the ordinary native rope and the Work Harness renders two leather traces to the fixed housing. The Gin arm assembly follows the workers while the spindle follows Create network speed. A vanilla lead renders as a single native rope from its sweep arm to the animal, while the original hub knot remains authoritative for ownership and saving. The Work Harness has two thinner leather traces from the arm; the Draft Yoke adds a rigid wooden crossbar and two heavier traces. Custom virtual tethers render a single thin trace. Unoccupied arms have no hanging equipment.

An occupied hub checks its supports, crown space and the sweep disk at height three every ten ticks. The rotating beam tips also need the corresponding annulus at height two clear; fitted rigid Draft Yokes extend this lower annulus according to their actual model. Flexible lead and harness traces add no rigid sweep clearance. A solid obstruction or missing support pauses work. Check the goggles for the reason, remove the obstruction or replace the support and wait for the next inspection. The rigid parts have collision and selection geometry matching their animated positions; flexible leads and traces are non-solid. For a custom radius R, clear a square of side 2 × ceil(R + 0.5) + 1. Each sweep is assembled from whole pixels, rounding its visual reach to the nearest sixteenth of a block. The walking radius retains its configured precision.

### Crafting

Read rows top to bottom. A dot is an empty slot.

| Result | Pattern | Ingredients |
| --- | --- | --- |
| Horse Gin | `.BWB. / .GSG. / WWCWW / .GMG. / .AAA.` | 5 × 5 Mechanical Crafter matrix below |
| Work Harness | `L.L / IRI / L.L` | L leather, I iron nugget, R lead |
| Draft Yoke | `WWW / BHB` | W oak planks, B brass ingot, H Work Harness |

**Mechanical crafting only for the gin.** Face the crafters toward you and arrange 17 occupied positions in this 5 × 5 footprint. Direct the left and right halves of each row into the middle column. Route the middle column down to a single output. The center of the third row upgrades an existing Horse Crank. The other two equipment recipes use a normal crafting grid.

```text
. B W B .
. G S G .
W W C W W
. G M G .
. A A A .
```

Use 2 brass sheets (B), 5 logs from the Minecraft logs tag (W), 4 large cogwheels (G), 1 shaft (S), 1 Horse Crank (C), 1 mechanical bearing (M) and 3 andesite casings (A). The recipe yields one gin. For recipe overrides use the ID `createhorsepower:horse_gin` under `data/createhorsepower/recipes/` on Forge or `data/createhorsepower/recipe/` on NeoForge.

The Work Harness works on both machines. By default it multiplies its individual worker's base stress capacity by 1.10 without changing RPM. The Draft Yoke accepts only a Gin and multiplies its individual worker's base RPM and stress by 1.15. Ordinary leads are supported on both. Override the built-in `work_harness.json` or `yoke.json` under `data/createhorsepower/createhorsepower/attachment_profiles/` to customize those rules. Profile data is captured when attaching. Detach and reattach after changing attachment rules, or when upgrading an existing previously attached stock harness from the old no-bonus version. Older saved shared multipliers retain their original captured behavior.

## Customizing a pack

If the Gin refuses a worker, check the slot count and the equipment's maximum radius in the action bar. After a radius change, inspect paused workers with goggles before replacing equipment. Resting workers show their remaining time.

Start from [the example profile](examples/horse_gin.json) and [event probes](examples/README.md). Use the exact paths below inside a datapack. A repeated `createhorsepower` is intentional. Use `/reload` and check the server log. Minecraft selects the highest-priority file at each path. Omitted fields use the defaults in the table. Delete the override and reload to restore defaults. This does not rewrite saved world settings.

- `data/createhorsepower/createhorsepower/machines/horse_gin.json`
- `data/createhorsepower/createhorsepower/machines/horse_crank.json`

For example, this gin requires two workers, reduces each additional contribution, caps speed bonuses from max health and enables feeding during breaks.

```json
{
  "minimum": 2,
  "retention": 0.8,
  "traits": [
    {"attribute": "minecraft:generic.max_health", "reference": 20, "rpm": 0.2, "min": 0.9, "max": 1.15}
  ],
  "work_ticks": 6000,
  "rest_ticks": 1200,
  "food": "minecraft:wheat",
  "feed_ticks": 400,
  "comparator": "workers"
}
```

| Field | Default | Effect |
| --- | --- | --- |
| `slots` | 4 gin, 1 crank | Gin admission limit 1–4. Lowering it keeps existing workers reserved. Release excess workers manually. No setting expands a crank. |
| `minimum` | 1 | Required concurrent workers, 1 through slots. Below this number the machine provides zero power. |
| `radius` | 4.5 gin | Gin ring radius 3–6. Use an attachment rated for that radius. Cranks use the worker profile. |
| `speed` | 1 on both | Mechanical speed multiplier 0.01–8. It does not force workers to sprint. |
| `stress` | 2.5 gin, 1 crank | Stress multiplier 0.01–32. |
| `weights` | [1,1,1,1] | Up to four physical gin slot multipliers, each greater than 0 and at most 8. Missing weights are 1. |
| `retention` | 1 | Gin multiplier per additional active contributor, 0.01–1. |
| `coverage` | 0 | Extra minimum fraction of recognized tiles, 0–1. World path rules still apply. |
| `min_health` | 0 | Minimum remaining fraction of max health, 0–1. |
| `avoid_fire`, `require_dry` | false | Stop burning workers or workers in water. Physical path and compatibility restrictions still apply. |
| `work_ticks` | 0 | Zero disables shifts. Maximum 10,000,000 ticks. Each active tick adds one. Idle time recovers one per loaded tick. |
| `fatigue_start` | 0.5 | Fraction of the trait-adjusted shift where optional capacity fatigue begins (0–0.99). |
| `fatigue_min_stress` | 1 | Capacity multiplier at the end of the shift, 0.01–1. One disables the curve; RPM does not change. |
| `rest_ticks` | 1200 | Mandatory break at the limit, 1–10,000,000 loaded ticks. Shift state belongs to the attachment and resets on detachment. |
| `food`, `feed_ticks` | minecraft:wheat, 0 | Right-click the hub with that item to reduce the first resting slot's break by up to 10,000,000 ticks. Zero disables feeding. Use a distinct item from tools or attachments. |
| `speed_to_stress`, `health_to_rpm` | 0 | Cross-scale the existing worker speed and health bonuses, −4 through 4. Negative effective output clamps to zero. |
| `traits` | [] | Up to eight attribute mappings, defined below. |
| `comparator` | efficiency | Choices are efficiency, workers, working, rpm and rest. |

For gin output, rank active positive contributions in physical slot order, starting at zero. Each adds `worker SU × path modifier × stress × slot weight × retention^rank`. Two 400 SU workers on a neutral track give 2,000 SU by default or 1,800 SU with retention 0.8. Four identical 400 SU workers give 4,000 SU at the same RPM as one crank. This equals ten identical cranks in stress capacity. Create receives combined SU divided by absolute generated RPM as its capacity coefficient. Zero RPM contributes zero power.

**Attribute mappings.** Supply an attribute registry ID and optionally `reference` (default 1, 0.00001–1,000,000), `rpm` and `stress` slopes (default 0, −8–8), `min` (0.25, range 0–1), `max` (2, range 1–8) and `required` (false). Each channel multiplies by the clamped value of `1 + slope × (value / reference − 1)`. Factors compound in list order with an 8× ceiling. A missing optional attribute contributes 1. A missing required attribute prevents work. The factors shown beside each worker describe these mappings. Existing speed and health scaling runs first. The output script receives the adjusted values.

Additional trait slopes `efficiency` and `workload` default to zero:
efficiency multiplies both base RPM and SU before the existing output-calculation script hook;
workload scales the mandatory shift limit (clamped from one to 10,000,000 ticks).
Each factor is reported independently from physical-path efficiency. The optional stress
fatigue curve is applied after the script-adjusted output, at 1% capacity resolution, and
requires nonzero `work_ticks` and `fatigue_min_stress < 1`. It does not change RPM, path
efficiency, or the default comparator policy. Work counts actual completed working ticks;
an idle resolved worker recovers one tick, a resolved resting worker counts down the
mandatory break, and an unresolved worker freezes its counters (no wall-clock catch-up).
Feeding applies only to a resolved resting worker. Existing KubeJS output and work
transition hooks continue to run; no additional fatigue-specific script event is provided.

Welfare stops expose the exact enabled failing condition (low health, burning or in water).
These rules are opt-in. Sleeping/sitting, freezing, biome/weather constraints and
mod-specific AI panic predicates are not added here: the existing Icy/Bionics contracts
and physical-path rules remain authoritative for those integrations; additional conditions
require exact supported dependency contracts and dedicated fixtures.

**Comparator modes.** Efficiency retains the existing 10 at 100% for a working track and zero when stopped; for a Gin it averages the actively generating sweeps, not the first reservation. Workers counts reserved slots including unloaded ones. Working gives 15 for nonzero generation. RPM rounds absolute output and saturates at 15. Rest gives 15 during any mandatory break. The Display Link source combines machine type, occupancy, RPM, SU, efficiency, redstone mode and per-worker state. Place redstone controls, a comparator or correctly facing Display Link against any of the twelve outside faces of the Gin's actual 3x3 structural base (three faces on each cardinal side, at the hub's height). The eight structural cells all delegate to one controller: controls share one saved controller mode and comparators report the same aggregate, not duplicate per-sweep outputs. Place a Display Link facing away from the base so that its source is the adjacent structural part; comparator inputs face the base. Only external signals are sampled; the base never feeds its own output. The bottom shaft remains available. Other solid blocks still obstruct the crown. The inspect command reports diagnostics for each occupied sweep.

## Packs and upgrades

- If the gin shows only its foundation and spindle with Flywheel enabled, update the client to 1.3.0. Match the server and client versions. The renderer change requires no new recipe, configuration or world conversion.

- Before loading a previous beta gin, clear the overhead space and add eight floor supports. Also clear the eight neighboring cells directly above those supports (at the hub's height). If the loaded machine reports `Gin base obstructed`, move any blocking block, plant or fluid and let the structure form automatically. Existing occupants are preserved; the machine never erases them or force-loads neighboring chunks. To retain the previous balance override the gin with `{"radius":4,"speed":0.5,"stress":1.5}`. The foundation and clearance checks still apply.

- Existing saved `minimumCoverage = 1.0` still requires a fully recognized path. Use 0.0 to allow safe mixed tracks. Holes, hazardous tiles and solid obstacles remain invalid. Unsupported walkable tiles add zero. Use `/createhorsepower inspect` to distinguish power and attachment problems.
- See [worker and attachment profiles](PACKMAKERS.md) for precedence and scripting. A worker's `machines` object accepts `createhorsepower:horse_gin` and `createhorsepower:horse_crank`. Gin radius is common to the team. If a reload raises the radius above an attached worker's captured equipment limit, that worker remains attached but pauses; it resumes when the radius is compatible again. Worker profile movement radius applies to cranks. Use a profile with `rpm` and `stress` set to 0 to suppress output on one machine.
- Dragn's `dragnlivestock:o_horse` and `dragnlivestock:o_cow` inherit horse and cow defaults. Missing optional entities need no placeholder entries. See [Bionics compatibility](create-bionics.md) for robot checks.
- For modpacks that break all vanilla leads after a few seconds, use a Work Harness immediately after selecting the worker. This cannot repair a mod that removes the lead before selection. Preserve the full log and record whether a plain fence fails too.
- Crank saves retain the existing first worker format. Gin arms use the main record plus Sweep1 through Sweep3. Each arm tracks its own UUID, last known position, attachment backend and AI state. Do not downgrade a world while a gin or its attachments are in use.

## Design and source references

The overhead axle follows the [Lincolnshire gin description](https://heritage-explorer.lincolnshire.gov.uk/Monument/MLI83183). The [illustrated history of gins](https://www.themininggeeksguide.com/file-downloads/downloads/further-reading-animal-powered-hoists-on-a-whim.pdf#page=3) shows a crown wheel and animal-driven sweep. The four sweeps, bronze-coloured pins, timber arms and proportions are game design choices.

Implementation references include [MC-Modding-Src](https://github.com/UpperMoon0/MC-Modding-Src/tree/2474fa0c367e1393f805dc6157dae207626e9387) under each version's `net/minecraft/world/entity/decoration/LeashFenceKnotEntity.java`, Create's [1.20.1 generator](https://github.com/Creators-of-Create/Create/blob/mc1.20.1/dev/src/main/java/com/simibubi/create/content/kinetics/base/GeneratingKineticBlockEntity.java) and [1.21.1 Display Link sources](https://github.com/Creators-of-Create/Create/blob/mc1.21.1/dev/src/main/java/com/simibubi/create/AllDisplaySources.java), and [Dragn's entity registrations](https://github.com/DragN0007/Overhauled-Livestock-1.20.1/blob/master/src/main/java/com/dragn0007/dragnlivestock/entities/EntityTypes.java).


The matrix test uses Create’s [Forge recipe grid](https://github.com/Creators-of-Create/Create/blob/mc1.20.1/dev/src/main/java/com/simibubi/create/content/kinetics/crafter/RecipeGridHandler.java) and [NeoForge recipe grid](https://github.com/Creators-of-Create/Create/blob/mc1.21.1/dev/src/main/java/com/simibubi/create/content/kinetics/crafter/RecipeGridHandler.java). The original 1.3.0 fixtures followed the crushing wheel examples bundled with Create 6.0.8-289 and 6.0.9-215. The current build baseline uses stable Create 6.0.8-289 (Forge) and 6.0.10-280 (NeoForge); see [the exact NeoForge source](https://github.com/Creators-of-Create/Create/tree/ac0c444d9828da3453ae8cc65338e8de063286fb). The renderer separates Create’s [kinetic spindle](https://github.com/Creators-of-Create/Create/blob/mc1.21.1/dev/src/main/java/com/simibubi/create/content/kinetics/base/KineticBlockEntityRenderer.java) from the animal-driven sweep assembly.

### Isolated native welfare acceptance

Run the dedicated GameTest in a fresh development checkout/process (not on a live
world and not alongside the regular GameTest suite):

```sh
./gradlew :forge-1.20.1:runGameTestServer -PchpWelfareTest=true
./gradlew :neoforge-1.21.1:runGameTestServer -PchpWelfareTest=true
```

The opt-in run uses a separate GameTest namespace and static fixture resources,
not an in-process change to the globally visible datapack rules. It creates a
real horse and crank on a supported path; checks the four trait channels,
low-health stop/diagnostic/resume, extended working shift, reduced stress with
non-zero RPM, mandatory rest without detachment, exact feed consumption, and
recovery. It fails immediately when the fixture rules are missing. The build
rejects release packaging/publication with the fixture flag; clean the test
checkout before other builds.
