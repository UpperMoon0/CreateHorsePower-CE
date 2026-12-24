let chpProbePos = null
let chpCommit = null
let chpWork = null
let chpCrossWorker = null
let chpOverflowTeam = null
let chpCrossStop = null
let chpCrossExcluded = null
let chpDetach = null
let chpStale = null
function chpProbeWorker(event) {
  return event.getWorker().getTags().contains("chp_semantic_probe")
}
HorsePowerEvents.beforeAttach(event => {
  const worker = event.getWorker()
  const tags = worker.getTags()
  const level = event.getLevel()
  const pos = event.getCrankPos()
  const Blocks = Java.loadClass("net.minecraft.world.level.block.Blocks")
  const staleTag = tags.contains("chp_stale_remove") ? "chp_stale_remove"
      : tags.contains("chp_stale_replace") ? "chp_stale_replace"
      : tags.contains("chp_stale_stack") ? "chp_stale_stack"
      : tags.contains("chp_stale_move") ? "chp_stale_move"
      : tags.contains("chp_stale_selection") ? "chp_stale_selection" : null
  if (staleTag != null) {
    chpStale = { tag: staleTag, player: event.getEntity(), pos: pos }
    return
  }
  if (tags.contains("chp_overflow_team")) {
    chpOverflowTeam = {worker: worker, pos: pos}
    return
  }
  if (tags.contains("chp_attach_remove")) {
    level.removeBlock(pos, false)
  } else if (tags.contains("chp_attach_stone")) {
    level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState())
  } else if (tags.contains("chp_attach_replace")) {
    const old = level.getBlockState(pos)
    level.removeBlock(pos, false)
    level.setBlockAndUpdate(pos, old)
  } else if (tags.contains("chp_attach_stack")) {
    event.getEntity().getMainHandItem().setCount(1)
  } else if (tags.contains("chp_attach_leash")) {
    worker.dropLeash(false, false)
  } else if (tags.contains("chp_cross_first")) {
    chpCrossWorker = worker
    return
  } else if (tags.contains("chp_cross_excluded")) {
    chpCrossExcluded = worker
    return
  } else if (tags.contains("chp_detach_nested") || tags.contains("chp_detach_rebind")) {
    chpDetach = { worker: worker, player: event.getEntity(), pos: pos }
    return
  } else if (tags.contains("chp_commit_output") || tags.contains("chp_commit_path") || tags.contains("chp_commit_attached") || tags.contains("chp_commit_backend")) {
    chpCommit = { worker: worker, player: event.getEntity(), pos: pos }
    return
  } else {
    if (!chpProbeWorker(event)) return
    chpProbePos = pos
    event.cancel()
    return
  }
  // Witness real uncancelled callback mutation; a script error cannot make
  // the native transaction regression pass accidentally.
  worker.addTag("chp_attach_mutated")
})
HorsePowerEvents.beforeWorkStart(event => {
  const worker = event.getWorker()
  if (worker.getTags().contains("chp_work_before_remove")) {
    event.getLevel().removeBlock(event.getCrankPos(), false)
    worker.addTag("chp_work_mutated")
    return
  }
  if (worker.getTags().contains("chp_cross_second_stop")) {
    chpCrossStop = { worker: worker, pos: event.getCrankPos() }
  }
  if (worker.getTags().contains("chp_cross_second")) {
    chpCrossWorker.dropLeash(false, false)
    worker.removeTag("chp_cross_second")
    worker.addTag("chp_cross_mutated")
    chpCrossWorker = null
  }
  if (worker.getTags().contains("chp_work_stopped_remove")) {
    chpWork = { worker: worker, pos: event.getCrankPos() }
  }
  if (chpProbeWorker(event)) event.cancel()
})
HorsePowerEvents.outputCalculated(event => {
  const worker = event.getWorker()
  if (worker.getTags().contains("chp_overflow_output")) {
    event.setRpmMultiplier(3.4e38)
    return
  }
  if (worker.getTags().contains("chp_overflow_team")) {
    // Each arm's stress stays finite; their sum does not.
    event.setStressMultiplier(2.2e38 / event.getBaseStress())
    worker.addTag("chp_overflow_team_calculated")
    return
  }
  if (worker.getTags().contains("chp_commit_backend")) {
    worker.dropLeash(false, false)
    worker.addTag("chp_commit_mutated")
    chpCommit = null
    return
  }
  if (worker.getTags().contains("chp_commit_output")) {
    const level = event.getLevel()
    const pos = event.getCrankPos()
    const state = level.getBlockState(pos)
    level.removeBlock(pos, false)
    level.setBlockAndUpdate(pos, state.getBlock().defaultBlockState())
    worker.removeTag("chp_commit_output")
    worker.addTag("chp_commit_mutated")
    // After the old paid reservation was detached the same source stack
    // must already be empty. Reentrant selection/attachment cannot reuse it.
    const Selection = Java.loadClass("net.steampn.createhorsepower.content.attachment.AttachmentSelection")
    const Interactions = Java.loadClass("net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions")
    const player = chpCommit.player
    const held = player.getMainHandItem()
    Selection.select(player, worker, held)
    Interactions.attachAt(level, pos, level.getBlockState(pos), player, held)
    worker.addTag("chp_commit_reentered")
    chpCommit = null
    return
  }
  if (!chpProbeWorker(event)) return
  event.setRpmMultiplier(1.75)
  event.setStressMultiplier(0.5)
})
HorsePowerEvents.pathEvaluated(event => {
  if (chpOverflowTeam != null && event.getCrankPos().equals(chpOverflowTeam.pos)
      && chpOverflowTeam.worker.getTags().contains("chp_overflow_team")) {
    event.setSpeedMultiplier(1)
    event.setStressMultiplier(1)
    return
  }
  if (chpCommit != null && chpCommit.worker.getTags().contains("chp_commit_path")
      && event.getCrankPos().equals(chpCommit.pos)) {
    event.getLevel().removeBlock(event.getCrankPos(), false)
    chpCommit.worker.addTag("chp_commit_mutated")
    chpCommit = null
    return
  }
  if (chpProbePos == null || !event.getCrankPos().equals(chpProbePos)) return
  event.setSpeedMultiplier(0.25)
  event.setStressMultiplier(1.25)
})

HorsePowerEvents.workerAttached(event => {
  const worker = event.getWorker()
  if (worker.getTags().contains("chp_commit_output") || worker.getTags().contains("chp_commit_path")
      || worker.getTags().contains("chp_commit_mutated")) {
    worker.addTag("chp_commit_unexpected_attached")
  }
  if (worker.getTags().contains("chp_commit_attached")) {
    worker.addTag("chp_commit_expected_attached")
    event.getLevel().removeBlock(event.getCrankPos(), false)
    worker.addTag("chp_commit_mutated")
    chpCommit = null
  }
})
HorsePowerEvents.workStarted(event => {
  const worker = event.getWorker()
  if (worker.getTags().contains("chp_work_before_remove")) {
    worker.addTag("chp_work_unexpected_started")
  }
  if (worker.getTags().contains("chp_work_discard")) {
    worker.discard()
    worker.addTag("chp_work_mutated")
    return
  }
  if (worker.getTags().contains("chp_cross_second_start")) {
    worker.removeTag("chp_cross_second_start")
    chpCrossWorker.dropLeash(false, false)
    chpCrossWorker = null
    worker.addTag("chp_cross_mutated")
    worker.addTag("chp_cross_start_event")
    return
  }
  if (worker.getTags().contains("chp_cross_mutated")) {
    worker.addTag("chp_cross_second_started")
  }
  if (worker.getTags().contains("chp_work_started_remove")) {
    worker.addTag("chp_work_expected_started")
    event.getLevel().removeBlock(event.getCrankPos(), false)
    worker.addTag("chp_work_mutated")
  }
})
HorsePowerEvents.workStopped(event => {
  if (chpCrossStop != null && event.getCrankPos().equals(chpCrossStop.pos)) {
    const worker = chpCrossStop.worker
    chpCrossStop = null
    worker.removeTag("chp_cross_second_stop")
    chpCrossWorker.dropLeash(false, false)
    chpCrossWorker = null
    worker.addTag("chp_cross_mutated")
    worker.addTag("chp_cross_stop_event")
    return
  }
  if (chpWork != null && event.getCrankPos().equals(chpWork.pos)) {
    const worker = chpWork.worker
    chpWork = null
    event.getLevel().removeBlock(event.getCrankPos(), false)
    worker.addTag("chp_work_mutated")
  }
})
HorsePowerEvents.workerDetached(event => {
  if (event.getWorker() != null && event.getWorker().getTags().contains("chp_stale_notified")) {
    event.getWorker().addTag("chp_stale_duplicate")
    return
  }
  if (chpStale != null && event.getWorker() != null && event.getWorker().getTags().contains(chpStale.tag)
      && event.getCrankPos().equals(chpStale.pos)) {
    const pending = chpStale
    chpStale = null
    const worker = event.getWorker()
    const player = pending.player
    const pos = pending.pos
    const level = event.getLevel()
    const tags = worker.getTags()
    worker.addTag("chp_stale_notified")
    if (tags.contains("chp_stale_remove")) {
      level.removeBlock(pos, false)
    } else if (tags.contains("chp_stale_replace")) {
      const old = level.getBlockState(pos)
      level.removeBlock(pos, false)
      level.setBlockAndUpdate(pos, old.getBlock().defaultBlockState())
    } else if (tags.contains("chp_stale_stack")) {
      player.getMainHandItem().setCount(1)
    } else if (tags.contains("chp_stale_move")) {
      player.setPosition(0.5, 64, 0.5)
    } else if (tags.contains("chp_stale_selection")) {
      const Selection = Java.loadClass("net.steampn.createhorsepower.content.attachment.AttachmentSelection")
      const Registry = Java.loadClass("net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry")
      const held = player.getMainHandItem()
      Selection.finish(player, held, Registry.resolve(held).get())
    }
    worker.addTag("chp_stale_mutated")
    return
  }
  if (chpCrossExcluded != null && event.getWorker() != null
      && event.getWorker().getTags().contains("chp_cross_excluded")) {
    const worker = event.getWorker()
    chpCrossExcluded = null
    chpCrossWorker.dropLeash(false, false)
    chpCrossWorker = null
    worker.removeTag("chp_cross_excluded")
    worker.addTag("chp_cross_excluded_detached")
    return
  }
  if (chpDetach == null || !event.getCrankPos().equals(chpDetach.pos)) return
  const worker = chpDetach.worker
  if (worker.getTags().contains("chp_detach_notified")) {
    worker.addTag("chp_detach_duplicate")
    return
  }
  worker.addTag("chp_detach_notified")
  const level = event.getLevel()
  const pos = event.getCrankPos()
  const Interactions = Java.loadClass("net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions")
  if (worker.getTags().contains("chp_detach_rebind")) {
    const player = chpDetach.player
    chpDetach = null
    worker.removeTag("chp_detach_rebind")
    const held = player.getMainHandItem()
    const Selection = Java.loadClass("net.steampn.createhorsepower.content.attachment.AttachmentSelection")
    if (Selection.select(player, worker, held)) Interactions.attachAt(level, pos, level.getBlockState(pos), player, held)
    worker.addTag("chp_detach_rebound")
    return
  }
  Interactions.detachAt(level, pos, level.getBlockState(pos))
  level.removeBlock(pos, false)
  worker.addTag("chp_detach_outer_returned")
  chpDetach = null
})