HorsePowerEvents.workerProfiles(event => {
  event.add("minecraft:parrot", {rpm: 7, stress: 432, requiresTamed: false, machines: {"createhorsepower:horse_gin": {rpm: 9}}})
})
HorsePowerEvents.pathProfiles(event => {
  event.add("minecraft:emerald_block", {speedMultiplier: 1.25, stressMultiplier: 1.5})
  try {
    event.add("minecraft:diamond_block", {unknownProperty: 1})
  } catch (expected) {
    console.info("CHP semantic fixture rejected unknown path property")
  }
})
