let chpSeenbeforeAttach = false
HorsePowerEvents.beforeAttach(event => { if (!chpSeenbeforeAttach) {chpSeenbeforeAttach = true; console.info("CHP_PROBE beforeAttach")} })
let chpSeenworkerAttached = false
HorsePowerEvents.workerAttached(event => { if (!chpSeenworkerAttached) {chpSeenworkerAttached = true; console.info("CHP_PROBE workerAttached")} })
let chpSeenworkerDetached = false
HorsePowerEvents.workerDetached(event => { if (!chpSeenworkerDetached) {chpSeenworkerDetached = true; console.info("CHP_PROBE workerDetached")} })
let chpSeenbeforeWorkStart = false
HorsePowerEvents.beforeWorkStart(event => { if (!chpSeenbeforeWorkStart) {chpSeenbeforeWorkStart = true; console.info("CHP_PROBE beforeWorkStart")} })
let chpSeenworkStarted = false
HorsePowerEvents.workStarted(event => { if (!chpSeenworkStarted) {chpSeenworkStarted = true; console.info("CHP_PROBE workStarted")} })
let chpSeenworkStopped = false
HorsePowerEvents.workStopped(event => { if (!chpSeenworkStopped) {chpSeenworkStopped = true; console.info("CHP_PROBE workStopped")} })
let chpSeenoutputCalculated = false
HorsePowerEvents.outputCalculated(event => { if (!chpSeenoutputCalculated) {chpSeenoutputCalculated = true; console.info("CHP_PROBE outputCalculated")} })
let chpSeenpathEvaluated = false
HorsePowerEvents.pathEvaluated(event => { if (!chpSeenpathEvaluated) {chpSeenpathEvaluated = true; console.info("CHP_PROBE pathEvaluated")} })
