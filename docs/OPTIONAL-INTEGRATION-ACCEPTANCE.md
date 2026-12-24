# DragN's Overhauled Livestock and Create Tiers acceptance

The default game-test runtime has neither addon. Dedicated opt-in runs load the
following real published artifacts; a missing registry entry or absent module fails
rather than silently falling back to a vanilla fixture.

| Addon | Forge 1.20.1 | NeoForge 1.21.1 |
| --- | --- | --- |
| DragN's Overhauled Livestock 4.0.2 | [10426185](https://www.curseforge.com/minecraft/mc-mods/dragns-overhauled-livestock/files/10426185) | [10426192](https://www.curseforge.com/minecraft/mc-mods/dragns-overhauled-livestock/files/10426192) |
| Create Tiers 0.4.0 | [10502421](https://www.curseforge.com/minecraft/mc-mods/create-tiers/files/10502421) | [10502424](https://www.curseforge.com/minecraft/mc-mods/create-tiers/files/10502424) |
| Create | 6.0.8-289 | 6.0.10-280 |

Source references:

- [DragN Forge source](https://github.com/DragN0007/Overhauled-Livestock-1.20.1) and
  [NeoForge source](https://github.com/DragN0007/Overhauled-Livestock-1.21.1):
  both register their own `o_horse` and `o_cow` in EntityTypes.java.
  GeckoLib and Patchouli are required runtime dependencies; the test pins follow
  upstream Gradle dependency declarations.
- [Create Tiers 0.4.0 source](https://github.com/UpperMoon0/Create-Tiers/tree/v0.4.0)
  registers native shafts as `shaft_<tier>`. Its example startup script uses
  `CreateTiers.registerTiers`. Both loader metadata files accept Create 6.0+;
  the NeoForge upstream build itself uses 6.0.10-280, matching the CE development pin.
- [Upstream dynamic source tracking](https://github.com/UpperMoon0/Create-Tiers/issues/44).
- [CHP #40](https://github.com/UpperMoon0/CreateHorsePower-CE/issues/40) and
  [CHP #41](https://github.com/UpperMoon0/CreateHorsePower-CE/issues/41).

Run individually with `./gradlew :<loader>:runGameTestServer -PdragnCompatibilityTest=true`
and `./gradlew :<loader>:runGameTestServer -PtiersCompatibilityTest=true`.
The latter uses a separate build/tiers-gametest directory with a startup fixture:
1 RPM/1 SU and 256 RPM/8192 SU. Untiered, native tiered, and low-limit
receivers are tested without installing Create Tiers into the release artifact.
The DragN tests spawn and attach the exact registered adult horse/cow types.
The isolated `build/dragn-gametest` fixture disables only the upstream dynamic
resource cosmetic spawn option: upstream `OHorse.onAddedToWorld/onAddedToLevel`
selects a client-only texture code path when the server is not a
`DedicatedServer`, which is true of Minecraft's native GameTestServer. Both
released 4.0.2 binaries reproduced that error. The normal dedicated-server
restart probe uses its own fresh world and unmodified DragN defaults. This is
not a change to the modpack or a claim that client-dynamic coats are tested.

The optional Jenkins actions also use the existing isolated two-JVM restart probe.
For DragN the restart probe now exercises actual alternating O-Horses and O-Cows:
two independent cranks and a four-worker mixed Gin with vanilla leash, harness,
and yoke attachments. All six worker/arm identities, 17-crafter physical recipe,
partial worker/chunk unloading, restored orbit, stress aggregation and independent
detach are required in both phases. For Tiers the existing probe persists two
single-worker cranks and high-tier receivers, checking actual network source output
after chunk unload/reload and restart. An additional tier shaft is placed beyond the actual Minecraft chunk-holder retention
radius, connected by a real
gearbox and shaft line. Independent source unload must persist at least 40 ticks
with the same receiver block entity loaded; observe any retained Create unloaded
network speed, then require the same receiver to recover real RPM and exact source
network capacity as the source/worker reconstruct. Cold restart must recover both
receivers, and detaching the last source worker must leave zero residual power.

Native CI results must be recorded before declaring either combination accepted.
No additional Minecraft/loader version is claimed.

## Genuine player-driven Gin chunk lifecycle

Run after a successful vanilla fixture from
`python scripts/run_restart_probe.py --project <loader> --icy false`.
Use an interactive desktop with a valid display (or a working software-rendered
display), and point at the printed isolated, completed fixture:

```sh
python scripts/run_natural_player_chunk_probe.py --project <loader> --fixture <loader>/build/restart-evidence/false-<id>
```

Run for `forge-1.20.1` and `neoforge-1.21.1` separately. The script copies the
fixture world without the session lock or persisted forced-chunk data; it
never changes the source world. A real integrated client joins and the native
server-player connection moves it between near and far positions. All forced
chunks must remain absent. The fixture is placed only after the player loads
its neighborhood. Verify actual Gin/shaft block entity invalidation and all
four worker entities disappearing with `UNLOADED_TO_CHUNK` for at least 40 ticks.
After the player returns, require reconstructed entities with the same worker
and arm UUIDs, mixed lead/harness/yoke attachments, active motion over 30 ticks,
unchanged live network RPM and capacity, restored AI/ownership on independent
detach and zero residual power after the last detach. Preserve the native
client log, `natural-player-chunks.properties` and
`natural-player-chunk-summary.json` in the isolated evidence directory.

### Rigid Gin part collision and selection

The same vanilla integrated-player restart launcher also verifies model-aligned hitboxes and secure controller interaction. The rigid geometry is derived from the actual shared model cuboids and renderer offsets; ray intersections use oriented cuboids and collision uses a fine, conservative 1/16-block grid only for intersecting rigid parts. Flexible traces and vanilla leads are not solid, so workers can continue their orbit. The native game tests verify side-on outer-arm selection without traversing the hub cell, empty gaps, foreground occlusion, physical entity motion, owner removal and the neighboring machine's canonical identity. The actual connected-client fixture additionally verifies the rotating arm before and after natural unloading, no stale indexed collision while unloaded, an invalid outlying gap click being rejected, and a valid distant wrench interaction and break reaching the owning controller over the ordinary client packet path. No extra chunk tickets, proxy blocks or persistent helper entities are used. A normal interaction's authorization and range remain unchanged.

The selection outline follows Create's transformed-box RenderHighlightEvent.Block path ([Forge TrackBlockOutline](https://github.com/Creators-of-Create/Create/blob/1a1a9a2819b4f89f78caec41b55ed8cb222fa24b/src/main/java/com/simibubi/create/content/trains/track/TrackBlockOutline.java), [NeoForge TrackBlockOutline](https://github.com/Creators-of-Create/Create/blob/ac0c444d9828da3453ae8cc65338e8de063286fb/src/main/java/com/simibubi/create/content/trains/track/TrackBlockOutline.java)): the client draws one 12-edge oriented box for the picked cuboid in the interpolated frame, not its internal collision grid. The graphical fixture requires an actual loader highlight event on a distant selected part and captures the actual rendered framebuffer before sending the wrench interaction.
