package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.ItemStack;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.machine.AnimalPowerAccess;
import net.steampn.createhorsepower.CHPConstants;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.platform.DeferredDetachStore;
import net.steampn.createhorsepower.utils.CHPDiagnostics;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Persistent crank attachment ownership, independent from temporary AI suppression. */
public final class WorkerAttachmentControl {
    public static final String MARKER_KEY = CHPConstants.MODID + ":crank_attachment";
    private static final String CRANK_POS_KEY = "CrankPos";
    private static final String CRANK_UUID_KEY = "CrankUuid";
    private static final String MODE_KEY = "Mode";
    private static final String PROFILE_KEY = "Profile";
    private static final String ATTACHMENT_ITEM_KEY = "AttachmentItem"; // legacy registry-id fallback
    private static final String ATTACHMENT_STACK_KEY = "AttachmentStack";
    private static final String CONSUMED_KEY = "Consumed";
    private static final String DROP_ON_DETACH_KEY = "DropOnDetach";

    private static final String DURABILITY_KEY = "DurabilityWorkTicks";
    private static final String EQUIPMENT_WEAR_KEY = "EquipmentWearTicks";

    public enum RecoveryResult {
        NONE,
        VALID,
        RECOVERED,
        DEFERRED
    }

    private WorkerAttachmentControl() {}

    public static boolean hasMarker(Mob mob) {
        CompoundTag tag = mob.getPersistentData();
        return tag != null && tag.contains(MARKER_KEY);
    }

    public static void markAttached(Mob mob, BlockPos crankPos, UUID crankUuid) {
        markAttached(mob, crankPos, crankUuid, null, ItemStack.EMPTY, false);
    }

    public static void markAttached(Mob mob, BlockPos crankPos, UUID crankUuid,
                                    @Nullable AttachmentProfile profile, ItemStack attachmentStack,
                                    boolean attachmentItemConsumed) {
        // A successful new attachment supersedes every older detach/recovery
        // intent for this worker. Clear both the durable level record and the
        // legacy BE-local migration record before writing new ownership.
        if (mob.level() instanceof ServerLevel serverLevel) {
            DeferredDetachStore.Entry stale = CHPApi.deferredDetaches().remove(serverLevel, mob.getUUID());
            // A marker can be restored from stale worker data before its old
            // crank chunk is available. Never load that chunk merely to clean
            // up the legacy BE-local detach policy.
            if (serverLevel.hasChunkAt(crankPos)
                    && serverLevel.getBlockEntity(crankPos) instanceof AnimalPowerAccess machine
                    && crankUuid.equals(machine.engineFor(mob.getUUID()).crankInstanceUuid())) {
                machine.engineFor(mob.getUUID()).consumeDeferredDetachPolicy(mob.getUUID());
            }
            WorkerRecoveryQueue.cancelRecovery(mob);
            if (stale != null) {
                CHPDiagnostics.event("deferred_detach_superseded", serverLevel, crankPos, crankUuid, mob,
                        "old_crank=" + stale.crankUuid() + " old_dropLead=" + stale.dropLead());
            }
        }

        CompoundTag marker = new CompoundTag();
        marker.putString("CrankDimension", mob.level().dimension().location().toString());
        marker.putLong(CRANK_POS_KEY, crankPos.asLong());
        marker.putUUID(CRANK_UUID_KEY, crankUuid);
        AttachmentMode mode = profile == null ? AttachmentMode.VANILLA_LEASH : profile.mode();
        marker.putString(MODE_KEY, mode.serializedName());
        if (profile != null) {
            marker.putString(PROFILE_KEY, profile.id().toString());
            // Persist what this interaction actually consumed, not merely the
            // profile policy. Creative players keep their stack and therefore
            // must never receive a second attachment item during detach/recovery.
            marker.putBoolean(CONSUMED_KEY, attachmentItemConsumed);
            marker.putBoolean(DROP_ON_DETACH_KEY, profile.dropOnDetach());
            if (attachmentItemConsumed && !attachmentStack.isEmpty()
                    && mob.level() instanceof ServerLevel serverLevel) {
                marker.put(ATTACHMENT_STACK_KEY, CHPApi.itemStacks().saveOne(attachmentStack, serverLevel));
                if (profile.durabilityWorkTicks() > 0) {
                    marker.putInt(DURABILITY_KEY, profile.durabilityWorkTicks());
                    marker.putInt(EQUIPMENT_WEAR_KEY, CHPApi.itemStacks().attachmentWear(attachmentStack));
                }
            }
        }
        mob.getPersistentData().put(MARKER_KEY, marker);
        CHPDiagnostics.event("attachment_marker_written", mob.level(), crankPos, crankUuid, mob, "");
    }

    /**
     * Returns whether the persistent attachment marker belongs to this exact
     * crank identity. Position is part of the identity because vanilla /clone
     * and NBT tooling can duplicate a block entity's persisted instance UUID.
     */
    public static boolean isOwnedBy(Mob mob, @Nullable BlockPos crankPos, @Nullable UUID crankUuid) {
        if (!hasMarker(mob) || crankPos == null || crankUuid == null) {
            return false;
        }
        CompoundTag marker = mob.getPersistentData().getCompound(MARKER_KEY);
        return marker.contains(CRANK_POS_KEY)
                && crankPos.equals(BlockPos.of(marker.getLong(CRANK_POS_KEY)))
                && marker.hasUUID(CRANK_UUID_KEY)
                && crankUuid.equals(marker.getUUID(CRANK_UUID_KEY));
    }

    public static boolean hasForeignMarker(
            Mob mob,
            @Nullable BlockPos expectedCrankPos,
            @Nullable UUID expectedCrankUuid
    ) {
        if (!hasMarker(mob)) {
            return false;
        }
        if (expectedCrankPos == null || expectedCrankUuid == null) {
            return true;
        }
        return !isOwnedBy(mob, expectedCrankPos, expectedCrankUuid);
    }

    /**
     * Charge one successfully completed server work tick to the consumed equipment.
     * Returns true on break; the engine must then use its normal no-drop detach.
     * The drop entitlement is revoked before reporting break, so recovery cannot
     * resurrect exhausted equipment even if the engine is interrupted.
     */
    public static boolean wearAfterSuccessfulWork(Mob mob, BlockPos crankPos, UUID crankUuid) {
        if (!(mob.level() instanceof ServerLevel) || !isOwnedBy(mob, crankPos, crankUuid)) return false;
        CompoundTag marker = mob.getPersistentData().getCompound(MARKER_KEY);
        if (!mob.level().dimension().location().toString().equals(marker.getString("CrankDimension"))) return false;
        AttachmentMode mode = markerMode(mob);
        if (mode != AttachmentMode.HARNESS && mode != AttachmentMode.YOKE) return false;
        int durability = marker.getInt(DURABILITY_KEY);
        if (durability <= 0 || !marker.getBoolean(CONSUMED_KEY)
                || !marker.contains(ATTACHMENT_STACK_KEY, CompoundTag.TAG_COMPOUND)) return false;
        int wear = Math.max(0, marker.getInt(EQUIPMENT_WEAR_KEY));
        if (wear >= durability - 1) {
            marker.putBoolean(CONSUMED_KEY, false);
            marker.remove(ATTACHMENT_STACK_KEY);
            marker.remove(ATTACHMENT_ITEM_KEY);
            CHPDiagnostics.event("attachment_broken", mob.level(), crankPos, crankUuid, mob,
                    "work_ticks=" + durability);
            return true;
        }
        marker.putInt(EQUIPMENT_WEAR_KEY, wear + 1);
        return false;
    }

    /** Clear an attachment marker only when both crank position and UUID match. */
    public static void clearIfOwnedBy(Mob mob, BlockPos crankPos, UUID crankUuid) {
        if (!isOwnedBy(mob, crankPos, crankUuid)) {
            return;
        }
        mob.getPersistentData().remove(MARKER_KEY);
        CHPDiagnostics.event("attachment_marker_cleared", mob.level(), crankPos, crankUuid, mob, "");
    }

    /** The destination cannot establish its own entitlement. Require the pre-move
     * reservation, the current mob marker and the copied arm to agree. */
    record Transfer(BlockPos from, BlockPos to, boolean gin, UUID workerId, UUID generation, AttachmentMode mode) {
        private boolean owns(ServerLevel level, BlockPos pos) {
            if (!GinStructure.loaded(level, pos)
                    || !(level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity machine)
                    || machine.isRemoved() || machine.isGin() != gin) return false;
            var arm = machine.engineFor(workerId);
            return arm.isAssignedWorker(workerId) && generation.equals(arm.crankInstanceUuid())
                    && mode == arm.attachmentMode();
        }

        void finish(ServerLevel level) {
            if (!(level.getEntity(workerId) instanceof Mob worker) || worker.isRemoved()
                    || !isOwnedBy(worker, from, generation) || owns(level, from)) return;
            if (owns(level, to) && mode == markerMode(worker)) {
                relocate(worker, from, to, generation, mode);
            } else {
                // A loaded worker will not fire another join event. Let the normal
                // recovery path recheck ownership and apply the saved refund policy.
                WorkerRecoveryQueue.enqueue(worker, level);
            }
        }
    }

    private static void relocate(Mob worker, BlockPos from, BlockPos to, UUID generation, AttachmentMode mode) {
        worker.getPersistentData().getCompound(MARKER_KEY).putLong(CRANK_POS_KEY, to.asLong());
        if (from.equals(WorkerActivityControl.markerCrankPos(worker))
                && generation.equals(WorkerActivityControl.markerCrankUuid(worker))) {
            worker.getPersistentData().getCompound(WorkerActivityControl.MARKER_KEY)
                    .putLong(WorkerActivityControl.CRANK_POS_KEY, to.asLong());
        }
        if (mode != AttachmentMode.VANILLA_LEASH) return;
        // The worker can already be indexed while vanilla still holds a saved
        // knot position. Only migrate the exact source knot in either form.
        Entity holder = worker.getLeashHolder();
        if ((holder instanceof LeashFenceKnotEntity knot && knot.blockPosition().equals(from))
                || (holder == null && hasPersistedCrankKnotLeash(worker, from))) {
            worker.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(worker.level(), to), true);
        }
    }

    @Nullable
    public static BlockPos markerCrankPos(Mob mob) {
        if (!hasMarker(mob)) return null;
        CompoundTag marker = mob.getPersistentData().getCompound(MARKER_KEY);
        return marker.contains(CRANK_POS_KEY) ? BlockPos.of(marker.getLong(CRANK_POS_KEY)) : null;
    }

    @Nullable
    public static UUID markerCrankUuid(Mob mob) {
        if (!hasMarker(mob)) return null;
        CompoundTag marker = mob.getPersistentData().getCompound(MARKER_KEY);
        return marker.hasUUID(CRANK_UUID_KEY) ? marker.getUUID(CRANK_UUID_KEY) : null;
    }

    /**
     * Recovers a persisted leash after vanilla has had at least one entity tick
     * to restore delayed leash data. Explicit unloaded-detach records are level
     * SavedData and can be resolved without the old crank chunk. Ambiguous
     * orphan state is deferred so a still-valid owner gets a chance to load.
     */
    public static RecoveryResult recoverIfOrphaned(Mob mob, ServerLevel level) {
        if (!hasMarker(mob)) return RecoveryResult.NONE;

        BlockPos crankPos = markerCrankPos(mob);
        UUID crankUuid = markerCrankUuid(mob);
        DeferredDetachStore.Entry durable = CHPApi.deferredDetaches().get(level, mob.getUUID());
        if (crankPos == null || crankUuid == null) {
            CHPDiagnostics.warnInvariant("malformed_attachment_marker", level, crankPos,
                    "worker=" + mob.getUUID());

            // A level-scoped durable detach has complete ownership/drop policy
            // even when an old/corrupt worker marker does not. Honor that
            // stronger record rather than silently losing detach(false).
            if (durable != null) {
                releasePersistedAttachment(mob, level, durable.crankPos(), durable.dropLead());
                releaseActivityIfOwnedBy(mob, durable.crankPos(), durable.crankUuid());
                CHPApi.deferredDetaches().remove(level, mob.getUUID());
            }
            mob.getPersistentData().remove(MARKER_KEY);
            return RecoveryResult.RECOVERED;
        }

        if (durable != null && durable.matches(crankPos, crankUuid)) {
            releasePersistedAttachment(mob, level, crankPos, durable.dropLead());
            releaseActivityIfOwnedBy(mob, crankPos, crankUuid);
            CHPApi.deferredDetaches().remove(level, mob.getUUID());
            mob.getPersistentData().remove(MARKER_KEY);
            CHPDiagnostics.event("attachment_recovered", level, crankPos, crankUuid, mob,
                    "dropLead=" + durable.dropLead() + " durable_policy=true");
            return RecoveryResult.RECOVERED;
        }

        // Never force-load the old crank solely to resolve ambiguous recovery state.
        if (!level.hasChunkAt(crankPos)) {
            return RecoveryResult.DEFERRED;
        }

        if (level.getBlockEntity(crankPos) instanceof AnimalPowerAccess machine
                && crankUuid.equals(machine.engineFor(mob.getUUID()).crankInstanceUuid())
                && machine.engineFor(mob.getUUID()).isAssignedWorker(mob.getUUID())) {
            CHPDiagnostics.event("attachment_recovery_valid", level, crankPos, crankUuid, mob, "owner_still_live=true");
            return RecoveryResult.VALID;
        }

        // Backward-compatible migration path for worlds written before the
        // level SavedData store existed. New detach requests are persisted at level scope.
        boolean dropLead = true;
        boolean hasLegacyDeferredPolicy = level.getBlockEntity(crankPos) instanceof AnimalPowerAccess machine
                && crankUuid.equals(machine.engineFor(mob.getUUID()).crankInstanceUuid())
                && machine.engineFor(mob.getUUID()).hasDeferredDetachPolicy(mob.getUUID());
        if (hasLegacyDeferredPolicy) {
            AnimalPowerAccess machine = (AnimalPowerAccess) level.getBlockEntity(crankPos);
            dropLead = machine.engineFor(mob.getUUID()).deferredDetachDropLead(mob.getUUID());
        }

        releasePersistedAttachment(mob, level, crankPos, dropLead);

        if (hasLegacyDeferredPolicy) {
            AnimalPowerAccess machine = (AnimalPowerAccess) level.getBlockEntity(crankPos);
            machine.engineFor(mob.getUUID()).consumeDeferredDetachPolicy(mob.getUUID());
        }
        removeDurableIfOwnedBy(level, mob.getUUID(), crankPos, crankUuid);
        CHPDiagnostics.event("attachment_recovered", level, crankPos, crankUuid, mob,
                "dropLead=" + dropLead + " legacy_deferred_policy=" + hasLegacyDeferredPolicy);
        mob.getPersistentData().remove(MARKER_KEY);
        return RecoveryResult.RECOVERED;
    }

    /**
     * Bounded orphan fallback. It deliberately performs no block-entity lookup
     * and therefore cannot force-load the old crank chunk. A foreign/current
     * leash is preserved; otherwise CHP's persisted crank leash is relinquished
     * with the documented orphan default of dropping the lead.
     */
    public static void recoverAfterTimeout(Mob mob, ServerLevel level) {
        recoverAfterTimeout(mob, level, true);
    }

    /** Explicit departure may also carry a settled no-drop policy from its source dimension. */
    public static void recoverAfterTimeout(Mob mob, ServerLevel level, boolean dropRequested) {
        if (!hasMarker(mob)) {
            // Activity-only recovery may coexist with a durable record from a
            // different crank. Consume it only when the remaining activity
            // marker proves ownership.
            removeDurableIfOwnedBy(
                    level,
                    mob.getUUID(),
                    WorkerActivityControl.markerCrankPos(mob),
                    WorkerActivityControl.markerCrankUuid(mob)
            );
            return;
        }

        BlockPos crankPos = markerCrankPos(mob);
        UUID crankUuid = markerCrankUuid(mob);
        // Explicit recall also uses this bounded cleanup before the ordinary
        // post-tick recovery queue. Honor an already-settled detach policy even
        // when the original crank is unavailable; a foreign record is unrelated.
        boolean dropLead = DeferredDetachStore.effectiveDropPolicy(
                CHPApi.deferredDetaches().get(level, mob.getUUID()), crankPos, crankUuid, dropRequested);
        if (crankPos != null) {
            releasePersistedAttachment(mob, level, crankPos, dropLead);
        }
        if (crankPos != null && crankUuid != null) {
            releaseActivityIfOwnedBy(mob, crankPos, crankUuid);
        }
        removeDurableIfOwnedBy(level, mob.getUUID(), crankPos, crankUuid);
        mob.getPersistentData().remove(MARKER_KEY);
        CHPDiagnostics.event("attachment_recovery_timeout", level, crankPos, crankUuid, mob,
                "dropLead=" + dropLead + " old_chunk_force_loaded=false");
    }

    private static void releaseActivityIfOwnedBy(Mob mob, BlockPos crankPos, UUID crankUuid) {
        if (WorkerActivityControl.isOwnedBy(mob, crankPos, crankUuid)) {
            WorkerActivityControl.releaseFromMarker(mob);
        }
    }

    private static void removeDurableIfOwnedBy(
            ServerLevel level,
            UUID workerUuid,
            @Nullable BlockPos crankPos,
            @Nullable UUID crankUuid
    ) {
        if (crankPos == null || crankUuid == null) {
            return;
        }
        DeferredDetachStore.Entry durable = CHPApi.deferredDetaches().get(level, workerUuid);
        if (durable != null && durable.matches(crankPos, crankUuid)) {
            CHPApi.deferredDetaches().remove(level, workerUuid);
        }
    }

    public static AttachmentMode markerMode(Mob mob) {
        if (!hasMarker(mob)) return AttachmentMode.VANILLA_LEASH;
        CompoundTag marker = mob.getPersistentData().getCompound(MARKER_KEY);
        if (!marker.contains(MODE_KEY)) return AttachmentMode.VANILLA_LEASH;
        try {
            return AttachmentMode.parse(marker.getString(MODE_KEY));
        } catch (IllegalArgumentException ignored) {
            return AttachmentMode.VANILLA_LEASH;
        }
    }

    @Nullable
    public static String markerProfileId(Mob mob) {
        if (!hasMarker(mob)) return null;
        CompoundTag marker = mob.getPersistentData().getCompound(MARKER_KEY);
        return marker.contains(PROFILE_KEY) ? marker.getString(PROFILE_KEY) : null;
    }

    public static boolean isBackendAttached(Mob mob, BlockPos crankPos, UUID crankUuid, AttachmentMode mode) {
        if (!isOwnedBy(mob, crankPos, crankUuid)) return false;
        if (mode == AttachmentMode.VANILLA_LEASH) {
            Entity holder = mob.getLeashHolder();
            return holder instanceof LeashFenceKnotEntity knot && knot.blockPosition().equals(crankPos);
        }
        return mob.isAlive();
    }

    /**
     * Releases only the backend recorded in CHP's attachment marker. The profile
     * item lifecycle is backend-independent: a consumed harness/yoke item must be
     * returned according to drop_on_detach even when the physical backend is the
     * vanilla leash/fence-knot implementation.
     */
    public static void releasePersistedAttachment(Mob mob, ServerLevel level, BlockPos crankPos, boolean dropRequested) {
        AttachmentMode mode = markerMode(mob);
        if (mode == AttachmentMode.VANILLA_LEASH) {
            releasePersistedCrankLeash(mob, level, crankPos, dropRequested);
        }
        releaseConsumedAttachmentItemIfRequested(mob, dropRequested);
    }

    /**
     * Applies only the profile-item lifecycle recorded in the marker.
     * Physical backend cleanup is intentionally separate so vanilla-leash and
     * custom backends return consumed items identically.
     */
    public static void releaseConsumedAttachmentItemIfRequested(Mob mob, boolean dropRequested) {
        if (!hasMarker(mob)) return;
        CompoundTag marker = mob.getPersistentData().getCompound(MARKER_KEY);
        if (!dropRequested || !marker.getBoolean(CONSUMED_KEY) || !marker.getBoolean(DROP_ON_DETACH_KEY)) {
            return;
        }
        if (marker.contains(ATTACHMENT_STACK_KEY, CompoundTag.TAG_COMPOUND)
                && mob.level() instanceof ServerLevel serverLevel) {
            ItemStack restored = CHPApi.itemStacks().load(marker.getCompound(ATTACHMENT_STACK_KEY), serverLevel);
            if (!restored.isEmpty()) {
                restored.setCount(1);
                if (marker.contains(EQUIPMENT_WEAR_KEY)) {
                    CHPApi.itemStacks().setAttachmentWear(restored,
                            Math.max(0, marker.getInt(EQUIPMENT_WEAR_KEY)));
                }
                mob.spawnAtLocation(restored);
            }
            return;
        }

        // Markers written by 1.2.7 pre-fix builds only contain the item id.
        // Keep that narrow fallback so existing worlds do not lose the item entirely.
        if (marker.contains(ATTACHMENT_ITEM_KEY)) {
            String value = marker.getString(ATTACHMENT_ITEM_KEY);
            int colon = value.indexOf(':');
            if (colon > 0 && colon < value.length() - 1) {
                try {
                    var itemId = CHPApi.id(value.substring(0, colon), value.substring(colon + 1));
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(itemId)
                            .ifPresent(item -> mob.spawnAtLocation(new ItemStack(item)));
                } catch (RuntimeException ignored) {
                    // Malformed legacy ids are ignored rather than breaking detach recovery.
                }
            }
        }
    }
    private static void releasePersistedCrankLeash(
            Mob mob,
            ServerLevel level,
            BlockPos crankPos,
            boolean dropLead
    ) {
        Entity holder = mob.getLeashHolder();
        if (holder instanceof LeashFenceKnotEntity knot && knot.blockPosition().equals(crankPos)) {
            mob.dropLeash(true, dropLead);

            // Vanilla may have recreated this exact knot from the worker's
            // persisted BlockPos leash immediately before recovery. The knot
            // object is already loaded, so checking its loaded leash users and
            // discarding it when unused does not inspect or force-load the old
            // crank block/chunk. This closes the final ghost-knot path without
            // stealing a live knot that another loaded mob still uses.
            if (knot.isAlive() && !net.steampn.createhorsepower.utils.CHPUtils.hasLoadedMobAttachedToKnot(level, knot)) {
                knot.discard();
            }
            return;
        }

        if (holder == null && hasPersistedCrankKnotLeash(mob, crankPos)) {
            // Vanilla can keep an unresolved entity-UUID leash pending for many
            // ticks. That leash is foreign to the crank and must survive CHP
            // recovery. Only synthesize a temporary holder when serialization
            // proves the pending leash itself is the old crank's exact knot
            // BlockPos. 1.20.1 stores that as Leash{X,Y,Z}; 1.21.1 stores it as
            // the lowercase leash int[3] BlockPos representation.
            mob.setLeashedTo(mob, false);
            mob.dropLeash(true, dropLead);
        }
        // A non-matching live holder or delayed foreign UUID holder belongs to
        // someone/something else; preserve it.
    }

    private static boolean hasPersistedCrankKnotLeash(Mob mob, BlockPos crankPos) {
        CompoundTag snapshot = new CompoundTag();
        mob.saveWithoutId(snapshot);

        // Minecraft 1.20.1: fence-knot leash is a compound with X/Y/Z, while
        // entity leashes use a UUID field. Never consume the UUID form here.
        if (snapshot.contains("Leash")) {
            CompoundTag leash = snapshot.getCompound("Leash");
            if (leash.contains("X") && leash.contains("Y") && leash.contains("Z")) {
                return crankPos.equals(new BlockPos(
                        leash.getInt("X"),
                        leash.getInt("Y"),
                        leash.getInt("Z")
                ));
            }
        }

        // Minecraft 1.21.1: BlockPos leash data is int[3]. Entity UUID leashes
        // are compounds, so the type check prevents treating them as crank data.
        if (snapshot.contains("leash", 11)) {
            int[] leashPos = snapshot.getIntArray("leash");
            return leashPos.length == 3
                    && crankPos.getX() == leashPos[0]
                    && crankPos.getY() == leashPos[1]
                    && crankPos.getZ() == leashPos[2];
        }

        return false;
    }
}
