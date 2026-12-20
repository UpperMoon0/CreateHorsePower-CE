package net.steampn.createhorsepower.compat.kubejs;


import dev.latvian.mods.kubejs.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.ScriptType;

public class HorsePowerKubeJSPlugin extends KubeJSPlugin {
    @Override
    public void registerEvents() {
        HorsePowerKubeEvents.GROUP.register();
    }

    @Override
    public void initStartup() {
        KubeJSProfileRegistry.clear();
        HorsePowerKubeEvents.WORKER_PROFILES.post(ScriptType.STARTUP, new WorkerProfilesKubeEvent());
        HorsePowerKubeEvents.PATH_PROFILES.post(ScriptType.STARTUP, new PathProfilesKubeEvent());
    }
}
