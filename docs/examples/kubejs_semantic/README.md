# Semantic runtime fixture

Protected native CI runs this fixture in the existing vanilla loader job (no additional full suite). The runner installs only new fixture files, passes a unique per-run nonce, requires its success marker in the server log, and removes only its own files afterward.

For a disposable GameTest run only, copy both script directories into the selected loader's `run/kubejs/` directory. Set `CHP_KUBE_SEMANTIC=true` and run the loader's `runGameTestServer` task; Forge requires `-PchpKubeRuntime=true`. NeoForge already declares its KubeJS local runtime. Without the environment switch, this semantic test is not exercised; a normal GameTest pass is not evidence of JavaScript cancellation or output mutation. The separate Display Link GameTest exercises a real adjacent Create Display Link source before attachment, during real rotation and after detach, and checks comparator changes in the same lifecycle.

The fixture checks both unaffected and selected workers, both cancellable hooks, modified output multipliers, absolute path changes and startup profile registration/rejection. It must never be installed in a production server.

API references: [KubeJS 2001 EventJS](https://github.com/kube-mods/kubejs/blob/2001/common/src/main/java/dev/latvian/mods/kubejs/event/EventJS.java), [KubeJS 2101 KubeEvent](https://github.com/kube-mods/kubejs/blob/2101/src/main/java/dev/latvian/mods/kubejs/event/KubeEvent.java), [Forge Create DisplaySource](https://github.com/Creators-of-Create/Create/blob/mc1.20.1/dev/src/main/java/com/simibubi/create/api/behaviour/display/DisplaySource.java), [NeoForge Create DisplaySource](https://github.com/Creators-of-Create/Create/blob/mc1.21.1/dev/src/main/java/com/simibubi/create/api/behaviour/display/DisplaySource.java).

Client Ponder acceptance is separate: launch a disposable graphical client for each target, open the horse crank and horse gin Ponder stories from their item tooltips, play them to completion and capture the rendered scenes and client log. A server-only GameTest cannot prove that playback.
