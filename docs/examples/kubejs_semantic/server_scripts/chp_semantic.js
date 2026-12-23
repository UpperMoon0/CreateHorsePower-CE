let chpProbePos = null
function chpProbeWorker(event) {
  return event.getWorker().getTags().contains("chp_semantic_probe")
}
HorsePowerEvents.beforeAttach(event => {
  if (!chpProbeWorker(event)) return
  chpProbePos = event.getCrankPos()
  event.cancel()
})
HorsePowerEvents.beforeWorkStart(event => {
  if (chpProbeWorker(event)) event.cancel()
})
HorsePowerEvents.outputCalculated(event => {
  if (!chpProbeWorker(event)) return
  event.setRpmMultiplier(1.75)
  event.setStressMultiplier(0.5)
})
HorsePowerEvents.pathEvaluated(event => {
  if (chpProbePos == null || !event.getCrankPos().equals(chpProbePos)) return
  event.setSpeedMultiplier(0.25)
  event.setStressMultiplier(1.25)
})
