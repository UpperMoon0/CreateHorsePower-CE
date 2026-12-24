function requireHiddenJavaBridge(event, signature) {
  let exposed = false
  try {
    exposed = typeof event[signature] === "function"
  } catch (expected) {
    // Both an absent property and a Rhino "member not found" error are hidden.
  }
  if (exposed) {
    throw new Error("Released Java bridge unexpectedly participates in JS overload ranking: " + signature)
  }
}
HorsePowerEvents.workerProfiles(event => {
  requireHiddenJavaBridge(event, "add(java.lang.String,java.util.Map)")
  requireHiddenJavaBridge(event, "add(java.lang.String,net.steampn.createhorsepower.content.stats.WorkerStats)")
  event.add("minecraft:parrot", {rpm: 7, stress: 432, requiresTamed: false, machines: {"createhorsepower:horse_gin": {rpm: 9}}})
})
HorsePowerEvents.pathProfiles(event => {
  for (const method of ["add", "addTag"]) {
    requireHiddenJavaBridge(event, method + "(java.lang.String,java.util.Map)")
    requireHiddenJavaBridge(event, method + "(java.lang.String,net.steampn.createhorsepower.content.stats.PathStats)")
  }
  event.add("minecraft:emerald_block", {speedMultiplier: 1.25, stressMultiplier: 1.5})
  try {
    event.add("minecraft:diamond_block", {unknownProperty: 1})
  } catch (expected) {
    console.info("CHP semantic fixture rejected unknown path property")
  }
})
