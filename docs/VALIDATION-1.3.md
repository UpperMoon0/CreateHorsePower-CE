# Horse Gin 1.3.0 validation

## Scope

Based on PR #35 at `ddd928902a80cf87640c13699f1e25128ce0ca23`, including the merged mixed-path and onboarding work from PR #34. Tests exercised the development environments on Forge 1.20.1 and NeoForge 1.21.1. The release jars were also inspected independently.

| Case | Evidence | Remaining uncertainty |
| --- | --- | --- |
| Empty crank inspection | The Discord log stops after the no-worker line. The old format string applied integer conversion to a float. InspectTest covers empty and fractional values. | No original pack or physical player command run. |
| [Stationary horse or cow, #33](https://github.com/UpperMoon0/CreateHorsePower-CE/issues/33) | CrankLeashScenario exercises a cow on a dirt path stepping up onto full blocks, checks a second worker is rejected, and checks rotational power. Horse movement cases exercise full laps, initial overlap and collision recovery. | Original pack interactions and saved coverage settings are unknown. |
| Leads detaching | Crank-specific knot survival with the fence tag missing, a vanilla unsupported control, shaft power and explicit cleanup after 100 ticks. Yoke tested beside vanilla leads. | The reporter also saw lead failures away from the crank. The responsible external mod has not been established. |
| Gin | Create recipe grid including a missing-bearing control, vertical shaft power, support and sweep obstruction recovery, worker render packet identity, fourth and fifth attachment, independent owner identity, NBT round trip, yoke state, partial stress reduction, remaining workers continuing, removal cleanup. | Recipe matching used Createâ€™s grid handler. Physical crafter routing and a powered crafting wall were not playtested. In-memory NBT round trip. A fresh-JVM gin restart with partial chunk loading remains untested. |
| Pack settings | Unit cases cover defaults, crank hard limit, weight/rank math, missing traits, clamp behavior and invalid limits. | A custom pack running a full shift and feeding cycle still needs playtesting. |
| Optional integrations | Framework API compilation, packaged plugin and Ponder classes, shared probes for KubeJS. | Dragn, Replete, Icy and Oxhauler were not tested in a live optional-mod matrix for this build. |
| Client | Packaged geometry, angle limits, item texture references, recipes, attachment profiles, loot and registration classes checked by scripts/verify_compat_jar.py. | The Forge 1.20.1 capture world confirmed that Flywheel rendered the base alone before the fix and the full assembly with four moving horses after it. The capture used a separate development fixture. NeoForge visuals, Flywheel disabled, Ponder playback, localization and Jade still need client checks. |

## Overhead sweep rendering

The stationary bed and spindle, the inventory miniature and the 18 additional partial models use integer UV rectangles. The packaged check matches the dimensions of every face to its UV rectangle, including quarter-turn texture rotation. The local texture check also sampled all 876 face rectangles against Minecraft and Create on each loader and found no transparent texels. The small inventory representation is a separate model because the full assembly exceeds the vanilla JSON element bounds.

For client acceptance, compare rendering with Flywheel enabled and disabled. Attach one worker on each side, watch for drift over two laps, then detach the first worker. Confirm that its crossbar disappears, the other traces remain connected, and the assembly stays visible with only a tip on screen. Test both the 3 and 6 block custom radii. The earlier model preview uses four crossbars with example trace lengths. The gallery images are in-game captures with actual workers.

## Regression suite

51 matching scenario and helper methods moved from duplicated platform bodies into HorsePowerGameScenarios and HorsePowerLifecycleGameScenarios. The air-gap scenario and its floor check were also consolidated into shared code after a split-loader run exposed a disappearing gap on Forge. Its isolated structure now houses the full walking ring. Both loader-specific GameTest registrations remain. The obstructed-worker case uses an isolated full-sized structure, a controlled movement envelope and the original collision, retry and recovery assertions. Its first tick also checks preservation of the attached worker profile. Similar tests with different game APIs or recovery sequences remain separate.

Run `gradlew.bat --no-parallel verify` for the shared checks, builds, unit and game suites. See [event smoke tests](examples/README.md) for the optional runtime. Run `python scripts/verify_compat_jar.py --forge <forge-jar> --neoforge <neoforge-jar>` to check packaged resources. Use a disposable world for client tests. This is a local development build.

The final local verify run with KubeJS enabled passed 81 unit tests and 101 required GameTests on Forge, plus 87 unit tests and 105 required GameTests on NeoForge. Both loaders logged all ten distinct probe events.


### Restart checks

Run `python scripts/run_restart_probe.py --project forge-1.20.1 --icy false` and repeat with `--icy true` and with `--project neoforge-1.21.1`. Each run uses an isolated world and two server processes. The probe waits for both horses to tick at least 60 times before sampling, subject to a 600-server-tick deadline. The evidence in `build/restart-evidence` records the server and worker clocks separately. The probe checks AI suppression, orbit displacement, live output and restoration of both original AI states on detach.
