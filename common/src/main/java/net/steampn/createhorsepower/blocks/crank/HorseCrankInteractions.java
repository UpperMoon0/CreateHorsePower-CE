package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.ItemStack;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.attachment.AttachmentSelection;
import net.steampn.createhorsepower.content.machine.AnimalPowerMachinePolicy;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.steampn.createhorsepower.content.crank.RedstoneMode;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.utils.CHPUtils;
import net.steampn.createhorsepower.utils.CHPDiagnostics;

import java.util.List;
import java.util.UUID;

/**
 * Shared attach/detach/wrench semantics. Minecraft decides how an interaction
 * is invoked (1.20.1 single {@code use} vs 1.21.1 {@code useItemOn}/
 * {@code useWithoutItem}); this class decides what the interaction means.
 * Platform blocks map the returned {@link Outcome} onto their interaction types.
 */
public final class HorseCrankInteractions {

    public enum Outcome {
        PASS,
        SUCCESS,
        FAIL,
        SKIP_DEFAULT
    }

    private HorseCrankInteractions() {}

    public static boolean hasWorker(Level level, BlockPos pos, BlockState state) {
        return state.hasProperty(CrankProperties.HAS_WORKER)
                && (state.getValue(CrankProperties.HAS_WORKER) || CHPUtils.getKnot(level, pos).isPresent());
    }

    /** Player handling honors Icy ownership; system removal/recovery uses the overload below. */
    public static Outcome detachAt(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity machine
                && machine.isGin() && machine.occupied() > 0) {
            var selected = machine.closest(player);
            if (!mayPlayerDetach(level, pos, player, selected)) return Outcome.FAIL;
            selected.detachWorker(true);
            return Outcome.SUCCESS;
        }
        if (!level.isClientSide() && !mayPlayerDetach(level, pos, player, null)) {
            return Outcome.FAIL;
        }
        return detachAt(level, pos, state);
    }

    private static boolean mayPlayerDetach(Level level, BlockPos pos, Player player, HorseCrankEngine selected) {
        if (level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity crank) {
            if (selected == null) selected = crank.engine();
            UUID assigned = selected.getWorkerUuid();
            if (assigned != null && level instanceof ServerLevel server) {
                Entity current = server.getEntity(assigned);
                if (current instanceof Mob mob && !mob.isRemoved()) {
                    // UUID-aware cleanup touches only this assigned worker, so
                    // another mob sharing its knot must not veto vanilla detach.
                    return net.steampn.createhorsepower.compat.IcyBetterHorses.mayAttach(mob, player.getUUID());
                }
                // Ownership/trust cannot be read from an unloaded Icy body's
                // hint. Vanilla's UUID-aware deferred detach remains available.
                return !selected.requiresIcyWorkerPermission();
            }
        }
        // Covers legacy orphan-knot cleanup without a BE worker UUID as well.
        return level.getEntitiesOfClass(Mob.class, MachineSpace.nearby(level, pos,
                net.steampn.createhorsepower.content.stats.WorkerStats.MAX_MOVEMENT_RADIUS + 4.0D),
                mob -> CHPUtils.isLeashedToKnotAt(mob, pos)).stream().allMatch(
                mob -> net.steampn.createhorsepower.compat.IcyBetterHorses.mayAttach(mob, player.getUUID()));
    }

    /** Detaches the current worker (server side) and cleans up leash/knot state. */
    public static Outcome detachAt(Level level, BlockPos pos, BlockState state) {
        if (!level.isClientSide()) {
            if (!GinStructure.loaded(level, pos) || !level.getBlockState(pos).is(state.getBlock())) return Outcome.FAIL;
            var original = level.getBlockEntity(pos);
            UUID generation = original instanceof AbstractHorseCrankBlockEntity machine
                    ? hubGeneration(machine) : null;
            if (original instanceof AbstractHorseCrankBlockEntity be) {
                be.detachWorker(true);
            } else {
                CHPUtils.cleanUpLeash(level, pos, true);
            }
            // WorkerDetached is synchronous and may replace/remove the host.
            // Never clear the replacement's state or query an unloaded chunk.
            if (!GinStructure.loaded(level, pos) || level.getBlockEntity(pos) != original
                    || !level.getBlockState(pos).is(state.getBlock())
                    || (original instanceof AbstractHorseCrankBlockEntity be
                        && !liveTarget(level, pos, state, be, generation))) return Outcome.SUCCESS;

            // Treat the block state as a cache of lifecycle state, not an
            // independent source of ownership. In particular, 1.21.1 can
            // otherwise leave a ghost HAS_WORKER bit after the real leash and
            // engine assignment are gone, causing every lead-click to reject
            // with "already has a worker".
            if (!(level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity machine) || machine.occupied() == 0)
                clearWorkerState(level, pos);
        }
        return Outcome.SUCCESS;
    }

    /**
     * Repairs a stale loaded assignment before an attach interaction. A worker
     * that is genuinely unloaded remains reserved; a loaded assigned worker
     * that is no longer attached to this crank is stale and can be replaced
     * immediately on the same click.
     */
    public static boolean repairStaleAssignmentBeforeAttach(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide() || !GinStructure.loaded(level, pos)
                || !level.getBlockState(pos).is(state.getBlock()) || !hasWorker(level, pos, state)) {
            return false;
        }
        if (level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity gin && gin.isGin()) {
            return repairStaleGinSweeps(level, pos, gin);
        }
        if (hasAuthoritativeWorkerReservation(level, pos)) {
            return false;
        }

        UUID crankUuid = null;
        UUID assignedWorker = null;
        if (level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be) {
            crankUuid = be.engine().crankInstanceUuid();
            assignedWorker = be.engine().getWorkerUuid();
        }
        CHPDiagnostics.event("stale_assignment_repaired", level, pos, crankUuid, null,
                "assigned_worker=" + assignedWorker);
        detachAt(level, pos, state);
        return true;
    }

    /** A shared knot is not a reservation for every sweep. Repair only a
     * known loaded stale drive, retaining unloaded/pending claims and foreign leashes. */
    private static boolean repairStaleGinSweeps(Level level, BlockPos pos, AbstractHorseCrankBlockEntity gin) {
        if (!(level instanceof ServerLevel server)) return false;
        boolean repaired = false;
        BlockState originalState = gin.getBlockState();
        UUID generation = hubGeneration(gin);
        var arms = gin.diagnosticArms();
        long[] revisions = new long[arms.size()];
        for (int i = 0; i < arms.size(); i++) revisions[i] = arms.get(i).lifecycleRevision();
        for (int i = 0; i < arms.size(); i++) {
            // A previous stale detach can replace the hub or bind a new worker
            // to another sweep. Do not clean up anything outside this snapshot.
            if (!liveTarget(level, pos, originalState, gin, generation)) break;
            var arm = arms.get(i);
            if (!arm.sameLiveRevision(revisions[i])) continue;
            UUID assigned = arm.getWorkerUuid();
            if (assigned == null) continue;
            Entity entity = server.getEntity(assigned);
            if (!(entity instanceof Mob mob) || mob.isRemoved() || arm.isWorkerAttachmentValid(mob)) continue;
            // A recently loaded unresolved body can still be restoring its saved leash.
            // Do not infer stale ownership from no holder alone during recovery.
            if (mob.isAlive() && !arm.isWorkerResolved() && mob.getLeashHolder() == null) continue;
            CHPDiagnostics.event("stale_assignment_repaired", level, pos, arm.crankInstanceUuid(), mob,
                    "assigned_worker=" + assigned);
            arm.detachWorker(true);
            repaired = true;
        }
        return repaired;
    }

    private static boolean hasAuthoritativeWorkerReservation(Level level, BlockPos pos) {
        // A real loaded leash wins regardless of BE cache state.
        if (CHPUtils.hasAttachedWorker(level, pos)) {
            return true;
        }

        if (!(level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be)) {
            return false;
        }

        UUID assigned = be.engine().getWorkerUuid();
        if (assigned == null) {
            return false;
        }

        if (!(level instanceof ServerLevel serverLevel)) {
            return true;
        }

        Entity loaded = serverLevel.getEntity(assigned);
        if (loaded == null) {
            // Do not steal a crank from a worker whose entity chunk is merely
            // unloaded. The engine UUID is the durable reservation in that case.
            return true;
        }

        return loaded instanceof Mob mob && be.engine().isWorkerAttachmentValid(mob);
    }

    private static void clearWorkerState(Level level, BlockPos pos) {
        BlockState current = level.getBlockState(pos);
        if (!current.hasProperty(CrankProperties.HAS_WORKER)) {
            return;
        }

        BlockState cleared = current
                .setValue(CrankProperties.HAS_WORKER, false)
                .setValue(CrankProperties.SMALL_WORKER_STATE, false)
                .setValue(CrankProperties.MEDIUM_WORKER_STATE, false)
                .setValue(CrankProperties.LARGE_WORKER_STATE, false);
        if (!cleared.equals(current)) {
            level.setBlock(pos, cleared, 3);
        }
    }

    /** First occupied engine is dynamic on a Gin. Physical arm zero is
     * stable across legitimate detach/reattach of any occupied sweep. */
    private static UUID hubGeneration(AbstractHorseCrankBlockEntity target) {
        return target.diagnosticArms().get(0).crankInstanceUuid();
    }

    private static boolean liveTarget(Level level, BlockPos pos, BlockState original,
                                      AbstractHorseCrankBlockEntity target, UUID generation) {
        return !target.isRemoved() && GinStructure.loaded(level, pos)
                && level.getBlockEntity(pos) == target && level.getBlockState(pos).is(original.getBlock())
                && target.getBlockState().is(original.getBlock())
                && generation.equals(hubGeneration(target));
    }

    private static boolean sameActorAndEquipment(Level level, BlockPos pos, Player player,
            net.minecraft.world.phys.Vec3 position, boolean creative, ItemStack stack, ItemStack original,
            @org.jetbrains.annotations.Nullable InteractionHand hand, AttachmentProfile attachment) {
        return player.isAlive() && !player.isSpectator() && player.level() == level
                && player.position().equals(position) && player.getAbilities().instabuild == creative
                && level.mayInteract(player, pos) && !stack.isEmpty() && ItemStack.matches(original, stack)
                && (hand == null || player.getItemInHand(hand) == stack)
                && attachment.equals(AttachmentProfileRegistry.resolve(stack).orElse(null));
    }

    private static List<Mob> playerLeashedWorkers(Level level, BlockPos pos, Player player) {
        return level.getEntitiesOfClass(Mob.class, MachineSpace.nearby(level, pos, 7.0D),
                mob -> mob.isLeashed() && mob.getLeashHolder() == player);
    }

    /** Runs the full attach flow for a leashed worker near the player. */
    public static Outcome attachAt(Level level, BlockPos pos, BlockState state, Player player, ItemStack attachmentStack) {
        // Keep the original public descriptor for integrations supplying a stack
        // directly; native block interaction supplies the precise hand below.
        InteractionHand hand = player.getItemInHand(InteractionHand.MAIN_HAND) == attachmentStack
                ? InteractionHand.MAIN_HAND : player.getItemInHand(InteractionHand.OFF_HAND) == attachmentStack
                ? InteractionHand.OFF_HAND : null;
        return attachAt(level, pos, state, player, attachmentStack, hand);
    }

    public static Outcome attachAt(Level level, BlockPos pos, BlockState state, Player player, ItemStack attachmentStack,
                                   @org.jetbrains.annotations.Nullable InteractionHand hand) {
        if (level.isClientSide()) {
            return Outcome.SUCCESS;
        }

        AttachmentProfile attachment = AttachmentProfileRegistry.resolve(attachmentStack).orElse(null);
        if (attachment == null) return AttachmentSelection.rejectUnavailableProfile(player,attachmentStack)
                ? Outcome.FAIL : Outcome.PASS;
        if (!GinStructure.loaded(level, pos) || !(level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity target)
                || target.isRemoved() || !state.hasProperty(CrankProperties.HAS_WORKER)) return Outcome.FAIL;
        UUID targetGeneration = hubGeneration(target);
        if (!liveTarget(level, pos, state, target, targetGeneration)) return Outcome.FAIL;
        ItemStack attachmentBefore = attachmentStack.copy();
        var playerPositionBefore = player.position();
        boolean creativeBefore = player.getAbilities().instabuild;
        if (!sameActorAndEquipment(level, pos, player, playerPositionBefore, creativeBefore,
                attachmentStack, attachmentBefore, hand, attachment)) return Outcome.FAIL;
        var machine = target.engine().machinePolicy();
        if (!machine.supportsAttachmentRadius(attachment.maxWorkingRadius())) {
            player.displayClientMessage(Component.translatable("tooltip.createhorsepower.gin.radius_limit",
                    attachment.maxWorkingRadius(), machine.rules().radius()), true);
            return Outcome.FAIL;
        }
        if (!attachment.supportsMachine(machine.id())) {
            CHPDiagnostics.event("attach_rejected", level, pos, null, null,
                    "reason=attachment_machine_incompatible profile=" + attachment.id() + " machine=" + machine.id());
            if (AttachmentSelection.isEquipment(attachmentStack)) AttachmentSelection.message(player, "wrong_machine");
            return Outcome.FAIL;
        }

        // Repair stale cache state before occupancy rejection. This is stricter
        // than merely checking for a knot: an unloaded assigned worker remains
        // reserved, while a loaded worker that has been detached/re-leashed is
        // immediately recognized as stale.
        if (hasWorker(level, pos, state)) {
            boolean originalDirect = AttachmentSelection.hasSelection(player, attachmentStack, attachment);
            UUID originalSelection = AttachmentSelection.selectionWorkerUuid(player, attachmentStack, attachment);
            boolean originalRejected = AttachmentSelection.selectionRejected(player, attachmentStack, attachment);
            var originalLeashes = originalDirect ? java.util.Set.<Mob>of()
                    : new java.util.HashSet<>(playerLeashedWorkers(level, pos, player));
            boolean repaired = repairStaleAssignmentBeforeAttach(level, pos, state);
            // Stale repair fires WorkerDetached before the ordinary
            // beforeAttach hook. Revalidate the same target and original
            // input before reading state properties, selecting or paying.
            if (!liveTarget(level, pos, state, target, targetGeneration)
                    || !sameActorAndEquipment(level, pos, player, playerPositionBefore, creativeBefore,
                            attachmentStack, attachmentBefore, hand, attachment)
                    || !machine.supportsAttachmentRadius(attachment.maxWorkingRadius())
                    || !attachment.supportsMachine(machine.id())
                    || (repaired && (originalDirect != AttachmentSelection.hasSelection(player, attachmentStack, attachment)
                            || originalRejected != AttachmentSelection.selectionRejected(player, attachmentStack, attachment)
                            || !java.util.Objects.equals(originalSelection,
                                    AttachmentSelection.selectionWorkerUuid(player, attachmentStack, attachment))
                            || (!originalDirect && !originalLeashes.equals(new java.util.HashSet<>(playerLeashedWorkers(level,pos,player)))))))
                return Outcome.FAIL;
            state = level.getBlockState(pos);
        }

        var slot = target.vacantArm();
        if (slot == null || (target.isGin() ? target.occupied() >= MachineRules.gin().slots() : hasWorker(level, pos, state))) {
            player.displayClientMessage(target.isGin()
                    ? Component.translatable("tooltip.createhorsepower.gin.full", target.occupied(), MachineRules.gin().slots())
                    : Component.translatable("tooltip.createhorsepower.horse_crank.alreadyHasWorker"), true);
            return Outcome.SUCCESS;
        }

        boolean direct = AttachmentSelection.hasSelection(player, attachmentStack, attachment);
        Mob selected = direct && level instanceof ServerLevel server
                ? AttachmentSelection.selectedWorker(server, pos, player, attachmentStack, attachment) : null;
        if (direct && selected == null) return Outcome.SUCCESS;
        List<Mob> mobsNearPlayer = direct ? List.of(selected)
                : playerLeashedWorkers(level, pos, player);

        if (mobsNearPlayer.isEmpty()) {
            CHPDiagnostics.event("attach_rejected", level, pos,
                    level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be ? be.engine().crankInstanceUuid() : null,
                    null, "reason=no_player_leashed_worker");
            if (AttachmentSelection.isEquipment(attachmentStack)) {
                AttachmentSelection.message(player, "select_first");
                return Outcome.SUCCESS;
            }
            return Outcome.PASS;
        }

        if (mobsNearPlayer.size() > 1) {
            CHPDiagnostics.event("attach_rejected", level, pos,
                    level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be ? be.engine().crankInstanceUuid() : null,
                    null, "reason=multiple_workers count=" + mobsNearPlayer.size());
            player.displayClientMessage(Component.translatable("tooltip.createhorsepower.horse_crank.maximumMobs"), true);
            return Outcome.SUCCESS;
        }

        Mob mob = mobsNearPlayer.get(0);
        if (!attachment.supportsWorker(mob)
                || !net.steampn.createhorsepower.compat.IcyBetterHorses.mayAttach(mob, player.getUUID())) {
            CHPDiagnostics.event("attach_rejected", level, pos, null, mob,
                    "reason=attachment_worker_incompatible profile=" + attachment.id());
            player.displayClientMessage(Component.translatable(target.isGin() ? "tooltip.createhorsepower.gin.invalid_worker"
                    : "tooltip.createhorsepower.horse_crank.notValidWorker"), true);
            return Outcome.SUCCESS;
        }

        WorkerResolver.ResolvedWorker profile = WorkerResolver.resolve(mob, machine.id().toString());
        if (!profile.isValid()) {
            CHPDiagnostics.event("attach_rejected", level, pos,
                    level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be ? be.engine().crankInstanceUuid() : null,
                    mob, "reason=invalid_worker");
            player.displayClientMessage(Component.translatable(target.isGin() ? "tooltip.createhorsepower.gin.invalid_worker"
                    : "tooltip.createhorsepower.horse_crank.notValidWorker"), true);
            return Outcome.SUCCESS;
        }

        if (target.engineFor(mob.getUUID()).isAssignedWorker(mob.getUUID())) return Outcome.FAIL;
        if (target.isGin()) slot = target.nearestVacantArm(mob);
        if (slot == null) return Outcome.FAIL;
        UUID targetCrankUuid = slot.crankInstanceUuid();
        if (WorkerAttachmentControl.hasForeignMarker(mob, pos, targetCrankUuid)) {
            CHPDiagnostics.event("attach_rejected", level, pos, targetCrankUuid, mob,
                    "reason=worker_owned_by_other_machine old_crank="
                            + WorkerAttachmentControl.markerCrankPos(mob));
            player.displayClientMessage(
                    Component.translatable("tooltip.createhorsepower.horse_crank.workerAlreadyAttached"), true);
            return Outcome.SUCCESS;
        }

        // A synchronous script can replace the machine, move the player or
        // worker, change the held item/profile, or perform another attachment.
        // Capture the exact intent while no native leash/equipment mutation has
        // occurred, then validate the same transaction after the callback.
        if (!CHPApi.scripts().fireBeforeAttach(player, mob, pos, level, profile)) {
            CHPDiagnostics.event("attach_rejected", level, pos,
                    targetCrankUuid, mob, "reason=script_veto");
            return Outcome.FAIL;
        }

        if (!(level instanceof ServerLevel server) || !liveTarget(level,pos,state,target,targetGeneration)
                || !target.diagnosticArms().contains(slot) || !targetCrankUuid.equals(slot.crankInstanceUuid())
                || slot.getWorkerUuid() != null
                || (target.isGin() ? target.occupied() >= machine.rules().slots()
                        : hasWorker(level, pos, level.getBlockState(pos)))
                || !sameActorAndEquipment(level, pos, player, playerPositionBefore, creativeBefore,
                        attachmentStack, attachmentBefore, hand, attachment)
                || !machine.supportsAttachmentRadius(attachment.maxWorkingRadius())
                || !attachment.supportsMachine(machine.id())
                || mob.level() != level || !mob.isAlive() || mob.isRemoved() || server.getEntity(mob.getUUID()) != mob
                || !MachineSpace.nearby(level, pos, 7.0D).intersects(mob.getBoundingBox())
                || !attachment.supportsWorker(mob)
                || !net.steampn.createhorsepower.compat.IcyBetterHorses.mayAttach(mob, player.getUUID())
                || target.engineFor(mob.getUUID()).isAssignedWorker(mob.getUUID())
                || WorkerAttachmentControl.hasForeignMarker(mob, pos, targetCrankUuid)) {
            CHPDiagnostics.event("attach_rejected", level, pos, targetCrankUuid, mob,
                    "reason=attachment_intent_changed_during_script");
            return Outcome.FAIL;
        }

        // Verify the selected identity, not merely whether the former mob is
        // still selectable. A script may change/cancel that explicit selection.
        if (direct) {
            if (AttachmentSelection.selectedWorker(server, pos, player, attachmentStack, attachment) != mob)
                return Outcome.FAIL;
        } else {
            if (AttachmentSelection.hasSelection(player, attachmentStack, attachment)) return Outcome.FAIL;
            var currentWorkers = level.getEntitiesOfClass(Mob.class, MachineSpace.nearby(level, pos, 7.0D),
                    candidate -> candidate.isLeashed() && candidate.getLeashHolder() == player);
            if (currentWorkers.size() != 1 || currentWorkers.get(0) != mob) return Outcome.FAIL;
        }
        profile = WorkerResolver.resolve(mob, machine.id().toString());
        if (!profile.isValid()) return Outcome.FAIL;
        boolean attachmentItemConsumed = attachment.consumeOnAttach() && !player.getAbilities().instabuild;

        if (attachment.mode() == AttachmentMode.VANILLA_LEASH) {
            // Bind only the worker selected above. Vanilla's batch helper has
            // broader semantics on 1.21.1 (all Leashable entities, including
            // boats) and a slightly different search box on both supported
            // versions, so delegating to it can mutate unrelated leashes or
            // report success without attaching this worker.
            boolean knotAlreadyExisted = CHPUtils.getKnot(level, pos).isPresent();
            LeashFenceKnotEntity knot = LeashFenceKnotEntity.getOrCreateKnot(level, pos);
            knot.playPlacementSound();
            mob.setLeashedTo(knot, true);
            if (mob.getLeashHolder() != knot || !knot.blockPosition().equals(pos)) {
                if (!knotAlreadyExisted) {
                    knot.discard();
                }
                CHPDiagnostics.event("attach_rejected", level, pos, targetCrankUuid, mob,
                        "reason=vanilla_leash_backend_not_established");
                return Outcome.FAIL;
            }

        } else {
            // A direct selection needs no lead. The optional existing player-held lead
            // is returned only when it actually exists; never synthesize a lead.
            if (mob.getLeashHolder() == player) mob.dropLeash(true, true);
        }
        if (direct) AttachmentSelection.finish(player, attachmentStack, attachment);
        if (!slot.attachWorkerFromHeldStack(mob, profile, attachment, attachmentStack, attachmentItemConsumed))
            return Outcome.FAIL;
        // Emit the native knot-bind event only after the paid worker survived
        // the synchronous attachment callbacks, not during its precommit window.
        if (attachment.mode() == AttachmentMode.VANILLA_LEASH)
            level.gameEvent(player, GameEvent.BLOCK_ATTACH, pos);
        player.displayClientMessage(Component.translatable("tooltip.createhorsepower.horse_crank.attached"), true);

        return Outcome.SUCCESS;
    }

    /** Cycles the redstone mode with the wrench. */
    public static Outcome wrench(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();

        if (level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be) {
            // Predict a handled click, but only the protected server interaction may
            // change the mode or report success to the player.
            if (level.isClientSide()) return Outcome.SUCCESS;
            RedstoneMode newMode = be.cycleRedstoneMode();
            if (player != null) {
                player.displayClientMessage(Component.translatable("tooltip.createhorsepower.redstone_mode.changed", newMode.getDisplayName()), true);
            }
            IWrenchable.playRotateSound(level, pos);
            return Outcome.SUCCESS;
        }

        return Outcome.PASS;
    }

    /** Redstone comparator output derived from path efficiency. */
    public static int comparatorOutput(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be) {
            return comparatorOutput(be, MachineRules.forMachine(be.isGin()).comparator());
        }
        return 0;
    }

    /** Evaluate the selected datapack mode against the complete machine. */
    public static int comparatorOutput(AbstractHorseCrankBlockEntity be, String mode) {
        switch (mode) {
            case "workers": return be.occupied();
            case "rpm": return Math.min(15, Math.round(Math.abs(be.getGeneratedSpeed())));
            case "working": return be.getGeneratedSpeed() == 0 ? 0 : 15;
            case "rest": return be.anyoneResting() ? 15 : 0;
        }
        if (be.isStoppedByRedstone() || (!be.isGin() && !be.hasValidWorkingBlocks()) || be.getGeneratedSpeed() == 0) {
            return 0;
        }
        float efficiency = be.getEfficiencyPercent();
        return Math.min(15, Math.max(1, Math.round((efficiency / 100.0f) * 10.0f)));
    }
}
