# Testing a custom pack

The example `horse_gin.json` sets a two-worker minimum, diminishing returns, a maximum-health trait, feeding, rest and worker-count comparator output. Put it in `data/createhorsepower/createhorsepower/machines/` inside a test datapack. Use the correct pack format for your version. The server reads machine rules on resource reload. See [machine rules](../MACHINES.md).

## Optional KubeJS event smoke test

Use fresh development run directories. Copy the example `kubejs` folder into each loader's `run/` folder. Keep other scripts out of this smoke test and use the default machine settings. The probes log the first observation of each event. They do not change profiles, veto attachments or alter output.

Run `gradlew.bat -PchpKubeRuntime=true --no-parallel verify` from the repository root. The optional property adds KubeJS 6, Rhino and Architectury to the Forge development runtime. NeoForge includes its own KubeJS development runtime. Normal jars do not bundle these dependencies.

For each loader, check the log for ten distinct `CHP_PROBE` lines. The startup events are workerProfiles and pathProfiles. The server events are beforeAttach, workerAttached, workerDetached, beforeWorkStart, workStarted, workStopped, outputCalculated and pathEvaluated. A successful server boot alone cannot prove that listeners fired.
