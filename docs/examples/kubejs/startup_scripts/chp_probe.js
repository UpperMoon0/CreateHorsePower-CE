let chpSeenworkerProfiles = false
HorsePowerEvents.workerProfiles(event => { if (!chpSeenworkerProfiles) {chpSeenworkerProfiles = true; console.info("CHP_PROBE workerProfiles")} })
let chpSeenpathProfiles = false
HorsePowerEvents.pathProfiles(event => { if (!chpSeenpathProfiles) {chpSeenpathProfiles = true; console.info("CHP_PROBE pathProfiles")} })
