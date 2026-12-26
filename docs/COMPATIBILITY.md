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

The server tests assemble a deck with Sable, place a Gin or Crank on it, attach a cow through the equipment interaction, and check its movement and generated speed. They also check that the nearer of a projected block and a Gin beam wins, and that brief rays ending above the deck respect player reach. These tests cover a short fall. They do not establish sustained operation on steeply tilted craft, transfers of running machines during assembly, multiplayer latency, or every add-on that uses Sable.

For a local regression run with the repository's default Create version, pass a matching NeoForge Sable jar to Gradle. For the older group, also pass `-Pcreate_version=6.0.9-215`. The test classes and Sable jar stay out of the release artifact.

```sh
./gradlew :neoforge-1.21.1:runGameTestServer -PchpSableJar=/path/to/sable.jar
```
