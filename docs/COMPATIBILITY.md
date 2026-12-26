# Feature Compatibility Matrix

This matrix describes supported loader **families**, not a promise that every upstream dependency release is compatible. "Full" means the documented behavior is implemented for that loader, subject to the dependencies selected for each CE release. See the [release history](../changelog/) and [central Jenkins pipeline](https://github.com/UpperMoon0/NsTut-CICD/tree/main/jenkins/minecraft-mods/createhorsepower-ce) for exact supported artifacts and verified builds.

| Feature | NeoForge | Forge |
|---|---|---|
| Sable moving decks and projected beam selection | [Tested versions below](#sable-on-minecraft-1211) | No matching Sable build |
| Horse Crank block + block entity (attach/detach/wrench/comparator) | Full | Full |
| Horse Gin, four independent reservations and shared output | Full | Full |
| Gin structural base, animated collision/selection, native protection and perimeter signal control | Full | Full |
| Work Harness / Draft Yoke selection, captured RPM/SU bonuses and optional durability | Full | Full |
| Machine traits, optional fatigue/rest/feeding and welfare | Full | Full |
| Create Display Link and comparator modes | Full | Full |
| Worker resolution (shared JSON + built-ins/tags/config; optional Data Maps on NeoForge) | Full | Full |
| Shared worker-profile JSON (`createhorsepower/worker_profiles`) | Full | Full |
| Path evaluation (WEIGHTED_AVERAGE / WORST_BLOCK / LEGACY) | Full | Full |
| Per-animal stat scaling | Full | Full |
| Believable visual gait decoupled from mechanical RPM | Full | Full |
| Redstone modes (`HIGH_STOPS`, `HIGH_RUNS`, `IGNORE`) | Full | Full |
| Worker / attachment / leash datapack tags | Full | Full |
| Data-driven attachment/harness profiles and backend-safe recovery | Full | Full |
| Machine-specific worker profile overrides | Full | Full |
| Reusable animal-power engine / bounded worker assignments | Full | Full |
| Durable unloaded-worker detach + orphan leash recovery | Full | Full |
| Optional TerraFirmaCraft worker + terrain defaults | Full (shared registry-ID/path fallback; explicit Data Maps/KubeJS can override) | Full (shared registry-ID/path fallback; legacy config can override) |
| Optional Icy's Better Horses integration | Full within the [integration contract](icy-better-horses.md) | Full within the [integration contract](icy-better-horses.md) |
| Optional Create: Bionics Oxhauler integration | [Server behavior and real multipart part interactions tested; client raycast/packet acceptance is separate](create-bionics.md) | [Server Oxhauler behavior exercised by a real-mod test suite; binary provenance tracked per release](create-bionics.md) |
| Optional DragN's Overhauled Livestock horse/cow | [Real registry workers and restart acceptance](OPTIONAL-INTEGRATION-ACCEPTANCE.md) | [Real registry workers and restart acceptance](OPTIONAL-INTEGRATION-ACCEPTANCE.md) |
| Optional Create Tiers receiver integration | [Native tier/limit and restart acceptance](OPTIONAL-INTEGRATION-ACCEPTANCE.md) | [Native tier/limit and restart acceptance](OPTIONAL-INTEGRATION-ACCEPTANCE.md) |
| `/createhorsepower` diagnostics commands | Full | Full |
| Transition-based `diagnostics.debugLogging` | Full | Full |
| Create Goggles tooltips | Full | Full |
| Shared behavioral tests (JUnit) | Full | Full |
| Real-game lifecycle coverage (GameTest) | Full | Full |
| Worker/path Data Maps (`createhorsepower:worker_stats`, `path_stats`) | Full (explicit pack overrides; CE bundled defaults are not shipped as Data Maps) | Not available on Forge; shared worker JSON provides exact worker/machine authoring, while paths use tags/config/bundled fallback |
| Jade HUD integration | Full | Full |
| KubeJS startup profiles and lifecycle events | [Actual semantic fixture](examples/kubejs_semantic/README.md) | [Actual semantic fixture](examples/kubejs_semantic/README.md) |
| Horse Crank and Horse Gin Ponder scenes, equipment item entry | Real graphical tutorial playback exercised; see release evidence | Real graphical tutorial playback exercised; see release evidence |
| Datagen (recipes, loot tables, tags) | Full | Full |
| NeoForge Data Map datagen | Full | Not applicable (Forge has no Data Map API) |

TerraFirmaCraft is never a required runtime dependency. CE only activates its built-in TFC defaults for registry IDs that actually exist. Those defaults are shared bundled fallbacks rather than NeoForge Data Map entries; shared worker JSON can override them on both loaders, with KubeJS providing additional layers on both loaders and Data Maps available on NeoForge only, according to documented precedence.

The [historical validation record](VALIDATION-1.3.md) describes earlier event smoke probes. The [semantic fixture](examples/kubejs_semantic/README.md) exercises real registration, cancellation and output changes; graphical Ponder is verified separately using the actual client. The [optional integration acceptance guide](OPTIONAL-INTEGRATION-ACCEPTANCE.md) identifies exact tested DragN and Create Tiers dependencies and fixture limitations.

Rule: advertise a feature as supported for a loader only when the implementation and relevant tests justify it. Use the loader build configurations and [central CI](https://github.com/UpperMoon0/NsTut-CICD/tree/main/jenkins/minecraft-mods/createhorsepower-ce) receipts to establish release-specific verification and pinned dependencies; the [versioned release notes](../changelog/) describe player-facing changes. Real server-side checks do not imply successful graphical-client multiplayer interaction or visual QA.

## Sable on Minecraft 1.21.1

Sable is optional. Use the NeoForge file matching your Create version. The [Sable release list](https://modrinth.com/mod/sable/changelog) also contains Fabric files, which do not run on either CE loader.

| Sable versions tested | Create version used |
| --- | --- |
| 1.0.4, 1.0.5, 1.0.6, 1.1.1, 1.1.3 | 6.0.9-215 |
| 1.2.1, 1.2.2, 2.0.0 through 2.0.7 | 6.0.10-280 |

Build the walking floor on the deck, place the machine, then select the animal with a Work Harness and click the machine. Keep the full walking ring clear. A worker cannot safely join a path through a wall or across a missing landing.

### Regression coverage

The integration suite uses real Sable sublevels. Three failure tests simulate a missing machine, a different arm generation or mismatched equipment at the end of assembly.

| Test | What it checks |
| --- | --- |
| `projectedRay` | A projected block and a Gin beam exchange priority when the ray reverses. |
| `mountedGin`, `mountedCrank` | A player selects a cow and pays for a harness. The worker advances in deck coordinates and generates power. The Gin also checks a short ray ending above the deck and rejection outside reach. |
| `mountedBeamFilters` | Short beam rays honor disabled projection, ignored plots and predicate filters. Mixed world and plot coordinates work in either direction. |
| `mountedLead` | Two cows share a vanilla knot. Releasing one after landing leaves the other tethered and generating power. |
| `blockedDeckResumes` | An obstructed worker stays attached and supplies zero RPM. Removing the wall allows movement and power to resume. |
| `mountedTeam` | Four cows using alternating harnesses and yokes retain four working assignments at quarter-turn intervals after landing. |
| `assembleWorkingGin`, `assembleLeashedGin` | A complete, already running Gin transfers to the deck. The original hub disappears, the worker keeps driving, the ownership marker moves and no extra equipment drops. The lead must point to the new knot. |
| `assemblePendingLead` | A worker loaded from saved data moves before vanilla restores its knot. The lead binds to the new hub and a harnessed partner keeps its unrelated leash. |
| `missingAssemblyDestination`, `replacedAssemblyDestination`, `mismatchedAssemblyEquipment` | If the original machine disappears without a replacement matching both the arm generation and equipment, the loaded worker recovers its AI and refunds one paid harness, even if recovery runs twice. |
| `bankedDeck` | A deck starts at a 45-degree bank with angular velocity. Its axis must rotate while the worker advances on the tilted track. |

One Sable 1.2.1 run left a single team member idle after landing while the other three kept supplying power. Repeated team tests and the final matrix run passed. The cause of that intermittent stop remains unconfirmed.

The landing checks allow a normal blocked-step retry after impact. They check recovery rather than uninterrupted RPM through a collision. Assembly covers a loaded worker and a complete machine moved within one dimension. Long voyages, cross-dimension transfers, partial structures, unloaded workers and network latency remain outside these tests.

### Running the server tests

Choose the Create version from the table. For the older group, also pass `"-Pcreate_version=6.0.9-215"`. The test classes and mod jars stay out of the release artifact. Use `gradlew.bat` on Windows.

```sh
./gradlew :neoforge-1.21.1:runGameTestServer -PchpSableJar=/path/to/sable.jar
```

For Aeronautics 1.3.3, use NeoForge 21.1.247, Create 6.0.10-280 and Sable 2.0.7. The extra test connects a wooden propeller to the Gin through a vertical shaft. The propeller must start stationary, match the running Gin's speed and report finite, nonzero thrust. This verifies a propulsion component. It does not measure vehicle acceleration or payload capacity.

```sh
./gradlew :neoforge-1.21.1:runGameTestServer "-Pneo_version=21.1.247" -PchpSableJar=/path/to/sable.jar -PchpAeronauticsJar=/path/to/create-aeronautics-bundled.jar
```

### Two-client synchronization

The optional client probe uses an integrated server bound to `127.0.0.1:35492` and a second client process. Both must run on the same computer. The isolated development server uses local development identities. The observer sees the worker through Minecraft's network connection. The processes share a fixture ID and progress markers for test coordination.

1. Make a disposable flat world for this check. Copy only its `level.dat` into a fresh `neoforge-1.21.1/build/sable-network/host/saves/probe-world/` folder. The probe creates blocks and animals in that test world. Keep the source save separate.
2. Run the host command below. Keep it unpaused. Wait for `CHP_NETWORK_READY` in the log, then run the observer command in another terminal.
3. Require both `CHP_NETWORK_MOVING` and `CHP_NETWORK_PASS detached` in the observer log. The observer must see the correct cow UUID at the working radius, nonzero shaft speed and a changing sweep angle. Only then does the host release the worker. Both clients close after the observer sees no assignment and zero speed.

```sh
./gradlew :neoforge-1.21.1:runClient -PchpSableJar=/path/to/sable.jar -PchpSableNetwork=host
./gradlew :neoforge-1.21.1:runClient -PchpSableJar=/path/to/sable.jar -PchpSableNetwork=observer
```
