# Horse Crank and Horse Gin · 1.3.0-beta.1

## First installation

Both machines work without a datapack, scripting or other animal mods. Use the jar matching your loader and Minecraft version with Create. Keep a backup before opening an existing world. Leave the server's redstone mode unpowered for the default HIGH_STOPS setting.

| Machine | Workers | Walking radius | Speed | Available stress |
| --- | --- | --- | --- | --- |
| Horse Crank | Exactly one slot | From worker, capped by attachment | Individual | Individual |
| Horse Gin | One to four | 4 blocks | Half the slowest active absolute RPM | Sum of active contributions × 1.5 |

1. For a first gin, lay an 11 × 11 flat walking floor of recognized path blocks such as polished andesite. Leave at least three air blocks above the floor for workers. Place the gin in the center **on top of** the floor. Larger workers may need more space. Connect a vertical Create shaft under the center.
2. Bring one eligible animal at a time with a vanilla lead. Use a lead, work harness or draft yoke on the hub. For the harness and yoke the selection lead drops and the machine takes over tethering. These two attachments do not require a surviving fence knot. A survival player spends one attachment. Normal release returns it. Creative attachment does not duplicate items.
3. Empty-hand use releases the nearest loaded gin worker to you. The crank has only one reservation. Wrench the hub to change the redstone mode. Breaking the hub releases all reservations with existing deferred recovery for unloaded workers.
4. Look at the hub and run `/createhorsepower inspect`. Check worker names, UUIDs, state, trait multipliers, path efficiency and combined output. The detailed profile and leash section describes the first occupied slot. Goggles, Jade and Create Display Links show the team. A small display may truncate long names.

The craftable gin is one block with a larger animated model. Keep the space surrounding the axle clear for the sweeps. The gear and arms are visual overhangs. They do not claim neighbouring blocks. A gin needs clear footing around its ring even when using a non-leash attachment.

### Crafting

Read rows top to bottom. A dot is an empty slot.

| Result | Pattern | Ingredients |
| --- | --- | --- |
| Horse Gin | `.W. / GCG / AAA` | W oak log, G large cogwheel, C Horse Crank, A andesite alloy |
| Work Harness | `L.L / IRI / L.L` | L leather, I iron nugget, R lead |
| Draft Yoke | `WWW / BHB` | W oak planks, B brass ingot, H Work Harness |

The harness works on both machines. The yoke accepts only a gin and multiplies its individual worker's base RPM and stress by 1.15. Ordinary leads are supported on both. Override the built-in `work_harness.json` or `yoke.json` under `data/createhorsepower/createhorsepower/attachment_profiles/` to customize those rules. Profile data is captured when attaching. Detach and reattach after changing attachment rules.

## Customizing a pack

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
| `radius` | 4 gin | Gin ring radius 3–6. Use an attachment rated for that radius. Cranks use the worker profile. |
| `speed` | 0.5 gin, 1 crank | Mechanical speed multiplier 0.01–8. It does not force workers to sprint. |
| `stress` | 1.5 gin, 1 crank | Stress multiplier 0.01–32. |
| `weights` | [1,1,1,1] | Up to four physical gin slot multipliers, each greater than 0 and at most 8. Missing weights are 1. |
| `retention` | 1 | Gin multiplier per additional active contributor, 0.01–1. |
| `coverage` | 0 | Extra minimum fraction of recognized tiles, 0–1. World path rules still apply. |
| `min_health` | 0 | Minimum remaining fraction of max health, 0–1. |
| `avoid_fire`, `require_dry` | false | Stop burning workers or workers in water. Physical path and compatibility restrictions still apply. |
| `work_ticks` | 0 | Zero disables shifts. Maximum 10,000,000 ticks. Each active tick adds one. Idle time recovers one per loaded tick. |
| `rest_ticks` | 1200 | Mandatory break at the limit, 1–10,000,000 loaded ticks. Shift state belongs to the attachment and resets on detachment. |
| `food`, `feed_ticks` | minecraft:wheat, 0 | Right-click the hub with that item to reduce the first resting slot's break by up to 10,000,000 ticks. Zero disables feeding. Use a distinct item from tools or attachments. |
| `speed_to_stress`, `health_to_rpm` | 0 | Cross-scale the existing worker speed and health bonuses, −4 through 4. Negative effective output clamps to zero. |
| `traits` | [] | Up to eight attribute mappings, defined below. |
| `comparator` | efficiency | Choices are efficiency, workers, working, rpm and rest. |

For gin output, rank active positive contributions in physical slot order, starting at zero. Each adds `worker SU × path modifier × stress × slot weight × retention^rank`. Two 400 SU workers on a neutral track give 1,200 SU by default or 1,080 SU with retention 0.8. Create receives combined SU divided by absolute generated RPM as its capacity coefficient. Zero RPM contributes zero power.

**Attribute mappings.** Supply an attribute registry ID and optionally `reference` (default 1, 0.00001–1,000,000), `rpm` and `stress` slopes (default 0, −8–8), `min` (0.25, range 0–1), `max` (2, range 1–8) and `required` (false). Each channel multiplies by the clamped value of `1 + slope × (value / reference − 1)`. Factors compound in list order with an 8× ceiling. A missing optional attribute contributes 1. A missing required attribute prevents work. The factors shown beside each worker describe these mappings. Existing speed and health scaling runs first. The output script receives the adjusted values.

**Comparator modes.** Efficiency retains the existing 10 at 100% for a working track and zero when stopped. Workers counts reserved slots including unloaded ones. Working gives 15 for nonzero generation. RPM rounds absolute output and saturates at 15. Rest gives 15 during any mandatory break. The Display Link source combines machine type, occupancy, RPM, SU, efficiency, redstone mode and per-worker state.

## Packs and upgrades

- Existing saved `minimumCoverage = 1.0` still requires a fully recognized path. Use 0.0 to allow safe mixed tracks. Holes, hazardous tiles and solid obstacles remain invalid. Unsupported walkable tiles add zero. Use `/createhorsepower inspect` to distinguish power and attachment problems.
- See [worker and attachment profiles](PACKMAKERS.md) for precedence and scripting. A worker's `machines` object accepts `createhorsepower:horse_gin` and `createhorsepower:horse_crank`. Gin radius is common to the team. Worker profile movement radius applies to cranks. Use a profile with `rpm` and `stress` set to 0 to suppress output on one machine.
- Dragn's `dragnlivestock:o_horse` and `dragnlivestock:o_cow` inherit horse and cow defaults. Missing optional entities need no placeholder entries. See [Bionics compatibility](create-bionics.md) for robot checks.
- For modpacks that break all vanilla leads after a few seconds, use a Work Harness immediately after selecting the worker. This cannot repair a mod that removes the lead before selection. Preserve the full log and record whether a plain fence fails too.
- Crank saves retain the existing first worker format. Gin arms use the main record plus Sweep1 through Sweep3. Each arm tracks its own UUID, last known position, attachment backend and AI state. Do not downgrade a world while a gin or its attachments are in use.

## Design and source references

The overhead axle follows the [Lincolnshire gin description](https://heritage-explorer.lincolnshire.gov.uk/Monument/MLI83183). The [illustrated history of gins](https://www.themininggeeksguide.com/file-downloads/downloads/further-reading-animal-powered-hoists-on-a-whim.pdf#page=3) shows a crown wheel and animal-driven sweep. The four sweeps, bronze-coloured pins, timber arms and proportions are game design choices.

Implementation references include [MC-Modding-Src](https://github.com/UpperMoon0/MC-Modding-Src/tree/2474fa0c367e1393f805dc6157dae207626e9387) under each version's `net/minecraft/world/entity/decoration/LeashFenceKnotEntity.java`, Create's [1.20.1 generator](https://github.com/Creators-of-Create/Create/blob/mc1.20.1/dev/src/main/java/com/simibubi/create/content/kinetics/base/GeneratingKineticBlockEntity.java) and [1.21.1 Display Link sources](https://github.com/Creators-of-Create/Create/blob/mc1.21.1/dev/src/main/java/com/simibubi/create/AllDisplaySources.java), and [Dragn's entity registrations](https://github.com/DragN0007/Overhauled-Livestock-1.20.1/blob/master/src/main/java/com/dragn0007/dragnlivestock/entities/EntityTypes.java).
