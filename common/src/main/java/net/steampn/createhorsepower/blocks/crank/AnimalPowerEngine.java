package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.machine.AnimalPowerMachinePolicy;
import net.steampn.createhorsepower.content.machine.WorkerAssignments;
import net.steampn.createhorsepower.platform.DeferredDetachStore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.steampn.createhorsepower.content.crank.RedstoneMode;
import net.steampn.createhorsepower.content.path.PathEvaluator;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.content.stats.WorkerStats;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.utils.CHPUtils;
import net.steampn.createhorsepower.utils.CHPDiagnostics;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Loader-neutral durable single-drive lifecycle. Each gin sweep composes one
 * instance; machine policy owns geometry, output placement and recovery choices,
 * while the host coordinates multiple drives and Create kinetic wiring.
 */
public class AnimalPowerEngine {
    /** Bridges the engine to the hosting block entity / world. */
    double orbitAngle() { return workerOrbitAngle; }

    public interface Host {
        default double align(AnimalPowerEngine arm, double angle, double delta) { return delta; }
        @Nullable Level level();

        BlockPos pos();

        default boolean hasRedstoneSignal() {
            var level = level();
            return level != null && level.hasNeighborSignal(pos());
        }

        BlockState blockState();

        boolean hasWorkerProperty();

        void setWorkerPresent(boolean present);

        void setBlockState(BlockState state);

        float theoreticalSpeed();

        void refreshKinetic();

        void syncToClient();

        void markDirty();

        void clearKineticInfo();

        void requestSpeedUpdate();

        void setLastCapacityProvided(float capacity);
    }

    public static final float DEFAULT_RADIUS = 2.5f;
    public static final int MISSING_ATTACHMENT_GRACE_TICKS = 10;
    public static final int MISSING_WORKER_GRACE_TICKS = 80;
    /** Delay retry of blocked movement to avoid kinetic/AI hook churn. */
    public static final int MOVEMENT_BLOCKED_RETRY_TICKS = 20;

    private final Host host;
    private final AnimalPowerMachinePolicy machinePolicy;
    private final WorkerAssignments assignments;
    // In-memory epoch distinguishes a reentrant detach/re-attach of the same persistent worker.
    private long attachmentRevision;

    public boolean hasValidWorkingBlocks = false;
    private float rpmModifier = 1.0f;
    // The physical path result, before scripts may override RPM or multipliers.
    private boolean zeroOutputFromTerrain = false;
    private float pathStressModifier = 1.0f;
    private float generationDirection = 1.0f;
    private boolean needsLegacyDirectionResolution = false;
    private boolean suppressGeneration = false;
    private boolean resolvingLegacyDirection = false;
    private boolean workerResolved = false;
    private boolean workerEligible = false;
    private float traitRpm = 1;
    private float traitStress = 1;
    private float traitEfficiency = 1;
    private float traitWorkload = 1;
    private MachineRules.WelfareReason welfareReason = MachineRules.WelfareReason.NONE;
    private float fatigueStress = 1;
    private MachineRules appliedRules;

    /** A single typed, server-authoritative observation, independent of client locale. */
    CompoundTag ginTooltipWorker() {
        var tag = new CompoundTag();
        tag.putString("Name", cachedWorkerName);
        String state = !workerResolved ? "unloaded"
                : welfareReason != MachineRules.WelfareReason.NONE ? "unsafe_" + welfareReason.name().toLowerCase(java.util.Locale.ROOT)
                : !machinePolicy.supportsAttachmentRadius(attachmentRadiusLimit) ? "radius_limit"
                : !workerEligible ? "ineligible"
                : resting() ? "rest"
                : isStoppedByRedstone() ? "redstone"
                : !hasValidWorkingBlocks ? "invalid_path"
                : scriptVetoed ? "vetoed"
                : hasZeroPathOutput() ? "zero_path"
                : hasNonPathZeroOutput() ? "zero_override"
                : isWorking ? "working" : "idle";
        tag.putString("Status", state);
        tag.putString("Attachment", attachmentMode.serializedName());
        tag.putInt("RestTicks", restTicks);
        if (state.equals("radius_limit")) {
            tag.putFloat("AttachmentRadius", attachmentRadiusLimit);
            tag.putFloat("RequiredRadius", rules().radius());
        }
        tag.putFloat("Rpm", traitRpm);
        tag.putFloat("Stress", traitStress);
        tag.putFloat("Efficiency", traitEfficiency);
        tag.putFloat("Workload", traitWorkload);
        tag.putFloat("Fatigue", fatigueStress);
        return tag;
    }

    public String details() {
        String state = resting() ? "rest " + restTicks : !workerResolved ? "unloaded"
                : welfareReason != MachineRules.WelfareReason.NONE ? "unsafe: " + welfareReason.description
                : scriptVetoed ? "vetoed" : !workerEligible ? "ineligible" : !hasValidWorkingBlocks ? "invalid path"
                : isWorking ? "working" : "idle";
        return String.format(java.util.Locale.ROOT, "%s [%s] RPM ×%.2f SU ×%.2f efficiency ×%.2f workload ×%.2f fatigue SU ×%.2f",
                cachedWorkerName, state, traitRpm, traitStress, traitEfficiency, traitWorkload, fatigueStress);
    }
    private int workTicks;
    private int restTicks;

    private MachineRules rules() { return machinePolicy.rules(); }
    public boolean resting() { return rules().shift() > 0 && restTicks > 0; }
    public boolean canFeed() {
        if (!workerResolved || !resting() || rules().feed() <= 0) return false;
        Level level = level();
        if (level == null || level.isClientSide()) return true;
        return level instanceof ServerLevel server && workerUuid != null
                && server.getEntity(workerUuid) instanceof Mob worker
                && worker.isAlive() && !worker.isRemoved() && isWorkerAttachedToThisCrank(worker);
    }
    public boolean feed() {
        if (!canFeed()) return false;
        restTicks = new WorkerFatigue(workTicks, restTicks).feed(rules().feed()).rest();
        host.markDirty();
        host.syncToClient();
        return true;
    }

    public float outputStress() {
        return generatedSpeed() == 0 ? 0 : prospectivePower().stress();
    }
    private boolean isWorking = false;
    private boolean scriptVetoed = false;

    private float effectiveBaseRpm = 4.0f;
    private float effectiveBaseStress = 256.0f;
    private float workerRadius = DEFAULT_RADIUS;
    private AttachmentMode attachmentMode = AttachmentMode.VANILLA_LEASH;
    private String attachmentProfileId = "createhorsepower:legacy_vanilla_leash";
    private float attachmentRadiusLimit = WorkerStats.MAX_MOVEMENT_RADIUS;
    private float attachmentOutputMultiplier = 1.0f; // legacy shared fallback
    private float attachmentRpmMultiplier = 1.0f;
    private float attachmentStressMultiplier = 1.0f;
    private BlockPos[] cachedOffsets;
    private float cachedOffsetsRadius = Float.NaN;
    private float speedBonusPercent = 0.0f;
    private float healthBonusPercent = 0.0f;
    private int efficiencyPercent = 100;
    private int coveragePercent = 0;
    private int invalidBlockCount = 0;
    private String cachedWorkerName = "";
    private String workerEntityId = "";
    private boolean workerRequiresIcyPermission;

    private RedstoneMode redstoneMode;
    private boolean lastRedstoneState = false;

    @Nullable
    private Mob cachedWorkerMob;
    @Nullable private Mob lastInspectedMissingWorker;
    private int lastInspectedMissingWorkerTick;
    @Nullable
    private UUID workerUuid;
    @Nullable
    private BlockPos lastKnownWorkerPos;
    private int missingWorkerTicks = 0;
    private long lastPathCheckTick = -1;
    private int statRefreshTimer = 0;
    private long nextWorkStartRetryTick = 0;
    private long nextMovementRetryTick = 0;
    private long nextFallbackWorkerSearchTick = 0;
    private double workerOrbitAngle = Double.NaN;
    private double visualGroundSpeed = 0.0D;
    /** This crank owns the persistent CHP activity marker on the worker. */
    private boolean ownsWorkerActivityMarker = false;
    /** This crank changed NoAI from false to true and must restore that transition. */
    private boolean ownsWorkerAiSuppression = false;
    @Nullable
    private UUID aiSuppressedWorkerUuid;
    private final Map<UUID, Boolean> deferredDetachPolicies = new HashMap<>();

    /**
     * Random, persistent UUID component of this crank's identity. Saving and
     * reloading preserves it, while replacement at the same coordinates gets a
     * new value. Ownership always combines it with {@link Host#pos()} because
     * vanilla /clone and NBT tooling can duplicate persisted block-entity UUIDs.
     */
    private UUID crankInstanceUuid = UUID.randomUUID();

    public AnimalPowerEngine(Host host, RedstoneMode defaultMode, AnimalPowerMachinePolicy machinePolicy) {
        if (machinePolicy.maxWorkers() != 1) {
            throw new IllegalArgumentException(
                    "AnimalPowerEngine currently supports exactly one active worker; "
                            + "compose separate drives for multi-worker machines");
        }
        this.host = host;
        this.redstoneMode = defaultMode;
        this.machinePolicy = machinePolicy;
        this.assignments = new WorkerAssignments(machinePolicy.maxWorkers());
    }

    public static BlockPos[] generateOffsetsForRadius(float radius) {
        return net.steampn.createhorsepower.content.path.MachineWorkArea.ringOffsets(radius);
    }

    @Nullable
    private Level level() {
        return host.level();
    }

    public boolean isStoppedByRedstone() {
        Level level = level();
        if (level == null) return false;
        boolean signal = host.hasRedstoneSignal();
        return switch (redstoneMode) {
            case HIGH_STOPS -> signal;
            case HIGH_RUNS -> !signal;
            case IGNORE -> false;
        };
    }

    public RedstoneMode getRedstoneMode() {
        return redstoneMode;
    }

    /** Load or stage the controller mode without regenerating or sending partial state. */
    void restoreRedstoneMode(RedstoneMode mode) {
        redstoneMode = java.util.Objects.requireNonNull(mode);
    }

    public void setRedstoneMode(RedstoneMode mode) {
        restoreRedstoneMode(mode);
        Level level = level();
        if (level != null && !level.isClientSide()) {
            host.refreshKinetic();
            host.syncToClient();
        }
    }

    public RedstoneMode cycleRedstoneMode() {
        RedstoneMode next = redstoneMode.next();
        setRedstoneMode(next);
        return next;
    }

    public boolean isWorkerResolved() {
        return workerResolved;
    }

    public boolean isWorkerEligible() {
        return workerEligible;
    }

    public boolean isScriptVetoed() {
        return scriptVetoed;
    }

    public boolean isWorking() {
        return isWorking;
    }

    /** Report terrain as the cause only if the raw evaluator and final modifier both give zero. */
    public boolean hasZeroPathOutput() {
        return hasValidWorkingBlocks && zeroOutputFromTerrain && rpmModifier <= 0.0f;
    }

    /** A valid usable track can still have zero output due to a worker profile or script. */
    public boolean hasNonPathZeroOutput() {
        return hasValidWorkingBlocks && !hasZeroPathOutput()
                && prospectivePower().rpm() == 0;
    }

    public boolean canPhysicallyWork() {
        return host.hasWorkerProperty()
                && workerResolved
                && workerEligible && machinePolicy.supportsAttachmentRadius(attachmentRadiusLimit) && !resting()
                && welfareReason == MachineRules.WelfareReason.NONE
                && (cachedWorkerMob == null || rules().safe(cachedWorkerMob))
                && (cachedWorkerMob == null || (
                        net.steampn.createhorsepower.compat.IcyBetterHorses.canWork(cachedWorkerMob)
                        && net.steampn.createhorsepower.compat.CreateBionicsCompat.canWork(cachedWorkerMob)))
                && hasValidWorkingBlocks
                && !isStoppedByRedstone()
                && !suppressGeneration
                && prospectivePower().rpm() != 0;
    }

    PowerOutput prospectivePower() {
        if (!PowerOutput.nonnegativeFloat(effectiveBaseRpm) || !PowerOutput.nonnegativeFloat(rpmModifier)
                || !PowerOutput.nonnegativeFloat(effectiveBaseStress) || !PowerOutput.nonnegativeFloat(pathStressModifier)
                || !PowerOutput.nonnegativeFloat(fatigueStress)) return PowerOutput.ZERO;
        return PowerOutput.checked((double) effectiveBaseRpm * rpmModifier * generationDirection
                        * machinePolicy.individualSpeedMultiplier(),
                (double) effectiveBaseStress * pathStressModifier * rules().torque() * fatigueStress);
    }

    public float generatedSpeed() {
        return isWorking && canPhysicallyWork() ? prospectivePower().rpm() : 0;
    }

    public float addedStressCapacity() {
        float capacity = isWorking && canPhysicallyWork() ? prospectivePower().capacity() : 0;
        host.setLastCapacityProvided(capacity);
        return capacity;
    }

    /** Appends CE status lines to the goggle tooltip. */
    public boolean buildGoggleTooltip(List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.header").withStyle(ChatFormatting.GOLD));

        if (!host.hasWorkerProperty()) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.no_worker").withStyle(ChatFormatting.GRAY));
            return true;
        }

        if (isStoppedByRedstone()) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.stopped_redstone").withStyle(ChatFormatting.RED));
        } else if (!workerResolved) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.worker_unloaded").withStyle(ChatFormatting.YELLOW));
        } else if (welfareReason != MachineRules.WelfareReason.NONE) {
            tooltip.add(Component.literal("Worker unsafe: " + welfareReason.description).withStyle(ChatFormatting.RED));
        } else if (!workerEligible) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.worker_ineligible").withStyle(ChatFormatting.RED));
        } else if (!hasValidWorkingBlocks) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.invalid_path", invalidBlockCount).withStyle(ChatFormatting.RED));
        } else if (scriptVetoed) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.vetoed").withStyle(ChatFormatting.YELLOW));
        } else if (hasZeroPathOutput()) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.zero_output_path").withStyle(ChatFormatting.RED));
        } else if (hasNonPathZeroOutput()) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.zero_output_override").withStyle(ChatFormatting.YELLOW));
        } else if (isWorking) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.status.working").withStyle(ChatFormatting.GREEN));
        }

        if (!cachedWorkerName.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.worker", cachedWorkerName).withStyle(ChatFormatting.WHITE));
        }

        tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.path_efficiency", efficiencyPercent + "%").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.path_coverage", coveragePercent + "%").withStyle(ChatFormatting.GRAY));

        if (speedBonusPercent != 0) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.speed_bonus", String.format("%+.1f%%", speedBonusPercent)).withStyle(ChatFormatting.AQUA));
        }
        if (healthBonusPercent != 0) {
            tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.health_bonus", String.format("%+.1f%%", healthBonusPercent)).withStyle(ChatFormatting.LIGHT_PURPLE));
        }

        tooltip.add(Component.translatable("tooltip.createhorsepower.goggles.redstone_mode", redstoneMode.getDisplayName()).withStyle(ChatFormatting.DARK_GRAY));
        return true;
    }

    public double renderBoundingBoxInflate() {
        return Math.max(4.0D, workerRadius + 2.0D);
    }

    public float workerRadius() {
        return workerRadius;
    }

    /** Persistent UUID component of this crank's composite position + UUID identity. */
    public UUID crankInstanceUuid() {
        return crankInstanceUuid;
    }

    /**
     * Test-only override for {@link #crankInstanceUuid}. Replaces the random
     * initial UUID with the supplied one so GameTests can assert the
     * marker-orphan / marker-foreign behaviour deterministically.
     */
    public void setCrankInstanceUuidForTesting(UUID uuid) {
        this.crankInstanceUuid = uuid;
    }

    /** {@code true} when this crank currently considers the given mob UUID its worker. */
    public boolean isAssignedWorker(UUID uuid) {
        return assignments.contains(uuid);
    }

    public AnimalPowerMachinePolicy machinePolicy() {
        return machinePolicy;
    }

    public WorkerAssignments assignments() {
        return assignments;
    }

    public AttachmentMode attachmentMode() {
        return attachmentMode;
    }

    public float attachmentRpmMultiplier() { return attachmentRpmMultiplier; }
    public float attachmentStressMultiplier() { return attachmentStressMultiplier; }

    public String attachmentProfileId() {
        return attachmentProfileId;
    }

    /**
     * Test-only override for the worker's UUID, so GameTests can simulate
     * a live crank that still claims a specific mob.
     */
    public void setWorkerUuidForTesting(UUID uuid) {
        this.workerUuid = uuid;
        this.assignments.clear();
        if (uuid != null) this.assignments.assign(uuid, lastKnownWorkerPos);
    }

    /** Test-only introspection: whether this crank currently owns the worker activity marker. */
    public boolean ownsWorkerActivityMarkerForTesting() {
        return ownsWorkerActivityMarker;
    }

    /** Test-only introspection: whether this crank currently owns worker AI suppression. */
    public boolean ownsWorkerAiSuppressionForTesting() {
        return ownsWorkerAiSuppression;
    }

    /** Test-only introspection: the worker UUID whose activity marker this crank owns. */
    @Nullable
    public UUID aiSuppressedWorkerUuidForTesting() {
        return aiSuppressedWorkerUuid;
    }

    /**
     * Test-only override for the cached worker reference. Simulates the
     * state after a chunk unload/BE reload, where the engine still owns AI
     * suppression (restored from NBT) but holds no entity reference.
     */
    public void setCachedWorkerMobForTesting(@Nullable Mob mob) {
        this.cachedWorkerMob = mob;
    }

    /**
     * Test-only entry point that runs the same AI-control decision the
     * working tick performs ({@link #controlWorkerAi}), without requiring a
     * full kinetic network around the crank.
     */
    public void controlWorkerAiForTesting(Mob mob) {
        controlWorkerAi(mob);
    }

    // ==========================================
    // NBT (CompoundTag API is identical on 1.20.1 and 1.21.1)
    // ==========================================

    public void write(CompoundTag compound, boolean clientPacket) {
        compound.putFloat("RpmModifier", rpmModifier);
        compound.putFloat("PathStressModifier", pathStressModifier);
        compound.putBoolean("HasValidWorkingBlocks", hasValidWorkingBlocks);
        compound.putFloat("GenerationDirection", generationDirection);
        compound.putString("RedstoneMode", redstoneMode.getSerializedName());
        compound.putFloat("EffectiveBaseRpm", effectiveBaseRpm);
        compound.putFloat("EffectiveBaseStress", effectiveBaseStress);
        compound.putFloat("WorkerRadius", workerRadius);
        compound.putString("AnimalPowerMachine", machinePolicy.id().toString());
        compound.putString("AttachmentMode", attachmentMode.serializedName());
        compound.putString("AttachmentProfile", attachmentProfileId);
        compound.putFloat("AttachmentRadiusLimit", attachmentRadiusLimit);
        compound.putFloat("AttachmentOutputMultiplier", attachmentOutputMultiplier);
        compound.putFloat("AttachmentRpmMultiplier", attachmentRpmMultiplier);
        compound.putFloat("AttachmentStressMultiplier", attachmentStressMultiplier);
        compound.putFloat("TraitRPM", traitRpm);
        compound.putFloat("TraitStress", traitStress);
        compound.putFloat("TraitEfficiency", traitEfficiency);
        compound.putFloat("TraitWorkload", traitWorkload);
        compound.putFloat("FatigueStress", fatigueStress);
        compound.putString("WelfareReason", welfareReason.name());
        compound.putInt("WorkTicks", workTicks);
        compound.putInt("RestTicks", restTicks);
        compound.putUUID("CrankInstanceUUID", crankInstanceUuid);

        if (workerUuid != null) {
            compound.putUUID("WorkerUUID", workerUuid);
            compound.putString("WorkerEntityId", workerEntityId);
            compound.putBoolean("WorkerRequiresIcyPermission", workerRequiresIcyPermission);
        } else {
            compound.remove("WorkerEntityId");
            compound.remove("WorkerRequiresIcyPermission");
        }
        if (lastKnownWorkerPos != null) {
            compound.putLong("WorkerPos", lastKnownWorkerPos.asLong());
        }
        if (workerUuid != null) {
            if (!assignments.contains(workerUuid)) assignments.clear();
            assignments.assign(workerUuid, lastKnownWorkerPos);
        }
        assignments.write(compound);
        if (Double.isFinite(workerOrbitAngle)) {
            compound.putDouble("WorkerOrbitAngle", workerOrbitAngle);
        } else {
            compound.remove("WorkerOrbitAngle");
        }
        if (ownsWorkerActivityMarker && aiSuppressedWorkerUuid != null) {
            compound.putBoolean("OwnsWorkerActivityMarker", true);
            compound.putBoolean("OwnsWorkerAiSuppression", ownsWorkerAiSuppression);
            compound.putUUID("AiSuppressedWorkerUUID", aiSuppressedWorkerUuid);
        } else {
            compound.remove("OwnsWorkerActivityMarker");
            compound.remove("OwnsWorkerAiSuppression");
            compound.remove("AiSuppressedWorkerUUID");
        }
        if (!deferredDetachPolicies.isEmpty()) {
            CompoundTag policies = new CompoundTag();
            deferredDetachPolicies.forEach((uuid, dropLead) -> policies.putBoolean(uuid.toString(), dropLead));
            compound.put("DeferredDetachPolicies", policies);
        } else {
            compound.remove("DeferredDetachPolicies");
        }

        if (clientPacket) {
            compound.putBoolean("WorkerResolved", workerResolved);
            compound.putBoolean("WorkerEligible", workerEligible);
            compound.putBoolean("IsWorking", isWorking);
            compound.putBoolean("ScriptVetoed", scriptVetoed);
            compound.putBoolean("ZeroOutputFromTerrain", zeroOutputFromTerrain);
            compound.putFloat("SpeedBonusPercent", speedBonusPercent);
            compound.putFloat("HealthBonusPercent", healthBonusPercent);
            compound.putInt("EfficiencyPercent", efficiencyPercent);
            compound.putInt("CoveragePercent", coveragePercent);
            compound.putInt("InvalidBlockCount", invalidBlockCount);
            compound.putString("CachedWorkerName", cachedWorkerName);
        }
    }

    private static float savedAttachmentFactor(CompoundTag compound, String key, float fallback) {
        if (!compound.contains(key)) return fallback;
        float value = compound.getFloat(key);
        return Float.isFinite(value) && value > 0 ? value : fallback;
    }

    public void read(CompoundTag compound, boolean clientPacket) {
        attachmentRevision++;
        workerEntityId = compound.getString("WorkerEntityId");
        workerRequiresIcyPermission = compound.getBoolean("WorkerRequiresIcyPermission")
                || net.steampn.createhorsepower.compat.IcyBetterHorses.isBreed(workerEntityId);
        if (compound.contains("RpmModifier")) rpmModifier = PowerOutput.finiteOrZero(compound.getFloat("RpmModifier"));
        if (compound.contains("PathStressModifier")) pathStressModifier = PowerOutput.finiteOrZero(compound.getFloat("PathStressModifier"));
        if (compound.contains("HasValidWorkingBlocks")) hasValidWorkingBlocks = compound.getBoolean("HasValidWorkingBlocks");
        if (compound.contains("EffectiveBaseRpm")) effectiveBaseRpm = PowerOutput.finiteOrZero(compound.getFloat("EffectiveBaseRpm"));
        if (compound.contains("EffectiveBaseStress")) effectiveBaseStress = PowerOutput.finiteOrZero(compound.getFloat("EffectiveBaseStress"));
        if (compound.contains("WorkerRadius")) {
            float savedRadius = compound.getFloat("WorkerRadius");
            workerRadius = Float.isFinite(savedRadius)
                    ? Math.max(WorkerStats.MIN_MOVEMENT_RADIUS, Math.min(WorkerStats.MAX_MOVEMENT_RADIUS, savedRadius))
                    : WorkerStats.DEFAULT.movementRadius();
        }

        if (compound.contains("AttachmentMode")) {
            attachmentMode = AttachmentProfileRegistry.persistedModeOrDefault(compound.getString("AttachmentMode"));
        } else {
            attachmentMode = AttachmentMode.VANILLA_LEASH;
        }
        if (compound.contains("AttachmentProfile")) attachmentProfileId = compound.getString("AttachmentProfile");
        if (compound.contains("AttachmentRadiusLimit")) {
            float savedLimit = compound.getFloat("AttachmentRadiusLimit");
            if (Float.isFinite(savedLimit)) attachmentRadiusLimit = Math.max(WorkerStats.MIN_MOVEMENT_RADIUS,
                    Math.min(WorkerStats.MAX_MOVEMENT_RADIUS, savedLimit));
        }
        // Old saves captured one shared multiplier. Preserve that exact historical
        // contract; do not retroactively apply datapack or stock-profile changes.
        attachmentOutputMultiplier = savedAttachmentFactor(compound, "AttachmentOutputMultiplier", 1.0f);
        attachmentRpmMultiplier = savedAttachmentFactor(compound, "AttachmentRpmMultiplier", attachmentOutputMultiplier);
        attachmentStressMultiplier = savedAttachmentFactor(compound, "AttachmentStressMultiplier", attachmentOutputMultiplier);
        if (compound.contains("RedstoneMode")) {
            String modeStr = compound.getString("RedstoneMode");
            for (RedstoneMode mode : RedstoneMode.values()) {
                if (mode.getSerializedName().equalsIgnoreCase(modeStr)) {
                    redstoneMode = mode;
                    break;
                }
            }
        } else if (!clientPacket) {
            // Pre-1.2 crank from 1.1 save: redstone never affected it.
            redstoneMode = RedstoneMode.IGNORE;
        }

        if (compound.hasUUID("CrankInstanceUUID")) {
            crankInstanceUuid = compound.getUUID("CrankInstanceUUID");
        }

        if (compound.contains("GenerationDirection")) {
            generationDirection = PowerOutput.finiteOrZero(compound.getFloat("GenerationDirection"));
            if (generationDirection == 0) generationDirection = 1.0f;
        } else {
            needsLegacyDirectionResolution = true;
        }

        if (clientPacket && !compound.hasUUID("WorkerUUID")) {
            workerUuid = null;
            lastKnownWorkerPos = null;
            assignments.clear();
        }
        if (compound.hasUUID("WorkerUUID")) {
            workerUuid = compound.getUUID("WorkerUUID");
        }
        if (compound.contains("WorkerPos")) {
            lastKnownWorkerPos = BlockPos.of(compound.getLong("WorkerPos"));
        }
        traitRpm = compound.contains("TraitRPM") ? compound.getFloat("TraitRPM") : 1;
        traitStress = compound.contains("TraitStress") ? compound.getFloat("TraitStress") : 1;
        traitEfficiency = boundedFactor(compound, "TraitEfficiency", 8);
        traitWorkload = boundedFactor(compound, "TraitWorkload", 8);
        fatigueStress = boundedFactor(compound, "FatigueStress", 1);
        try {
            welfareReason = MachineRules.WelfareReason.valueOf(compound.getString("WelfareReason"));
        } catch (IllegalArgumentException ignored) {
            welfareReason = MachineRules.WelfareReason.NONE;
        }
        workTicks = Math.max(0, compound.getInt("WorkTicks"));
        restTicks = Math.max(0, compound.getInt("RestTicks"));
        boolean readAssignments = assignments.read(compound);
        if (readAssignments && assignments.primary() != null) {
            workerUuid = assignments.primary().workerUuid();
            // Older saves kept the assignment position at attach time while
            // WorkerPos followed the orbit. Prefer the matching scalar position
            // when migrating those saves, then keep both representations in sync.
            lastKnownWorkerPos = compound.hasUUID("WorkerUUID")
                    && workerUuid.equals(compound.getUUID("WorkerUUID"))
                    && compound.contains("WorkerPos")
                    ? BlockPos.of(compound.getLong("WorkerPos"))
                    : assignments.primary().lastKnownPos();
            assignments.assign(workerUuid, lastKnownWorkerPos);
        } else if (workerUuid != null) {
            assignments.clear();
            assignments.assign(workerUuid, lastKnownWorkerPos);
        }
        workerOrbitAngle = compound.contains("WorkerOrbitAngle")
                ? compound.getDouble("WorkerOrbitAngle")
                : Double.NaN;
        if (!Double.isFinite(workerOrbitAngle)) {
            workerOrbitAngle = Double.NaN;
        }
        boolean hasAiWorkerUuid = compound.hasUUID("AiSuppressedWorkerUUID");
        boolean legacyOwnedSuppression = hasAiWorkerUuid && compound.getBoolean("OwnsWorkerAiSuppression");
        ownsWorkerActivityMarker = hasAiWorkerUuid
                && (compound.getBoolean("OwnsWorkerActivityMarker") || legacyOwnedSuppression);
        ownsWorkerAiSuppression = ownsWorkerActivityMarker && compound.getBoolean("OwnsWorkerAiSuppression");
        aiSuppressedWorkerUuid = ownsWorkerActivityMarker
                ? compound.getUUID("AiSuppressedWorkerUUID")
                : null;
        deferredDetachPolicies.clear();
        if (compound.contains("DeferredDetachPolicies")) {
            CompoundTag policies = compound.getCompound("DeferredDetachPolicies");
            for (String key : policies.getAllKeys()) {
                try {
                    deferredDetachPolicies.put(UUID.fromString(key), policies.getBoolean(key));
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed legacy/manual data instead of breaking BE load.
                }
            }
        }

        if (clientPacket) {
            workerResolved = compound.getBoolean("WorkerResolved");
            workerEligible = compound.getBoolean("WorkerEligible");
            isWorking = compound.getBoolean("IsWorking");
            scriptVetoed = compound.getBoolean("ScriptVetoed");
            zeroOutputFromTerrain = compound.getBoolean("ZeroOutputFromTerrain");
            speedBonusPercent = PowerOutput.finiteOrZero(compound.getFloat("SpeedBonusPercent"));
            healthBonusPercent = PowerOutput.finiteOrZero(compound.getFloat("HealthBonusPercent"));
            efficiencyPercent = compound.getInt("EfficiencyPercent");
            coveragePercent = compound.getInt("CoveragePercent");
            invalidBlockCount = compound.getInt("InvalidBlockCount");
            cachedWorkerName = compound.getString("CachedWorkerName");
        } else {
            lastInspectedMissingWorker = null;
            missingWorkerTicks = 0;
            workerResolved = false;
            workerEligible = false;
            isWorking = false;
            scriptVetoed = false;
        }
    }

    // ==========================================
    // Worker lifecycle
    // ==========================================

    public void attachWorker(Mob worker, WorkerResolver.ResolvedWorker profile) {
        attachWorker(worker, profile, AttachmentProfileRegistry.legacyVanilla(), ItemStack.EMPTY, false);
    }

    public void attachWorker(Mob worker, WorkerResolver.ResolvedWorker profile,
                             AttachmentProfile attachment, ItemStack attachmentStack) {
        attachWorker(worker, profile, attachment, attachmentStack, false);
    }

    public void attachWorker(Mob worker, WorkerResolver.ResolvedWorker profile,
                             AttachmentProfile attachment, ItemStack attachmentStack,
                             boolean attachmentItemConsumed) {
        attachWorkerInternal(worker, profile, attachment, attachmentStack, attachmentItemConsumed, false);
    }

    /** Native interaction owns payment; the existing public API accepts an already-paid payload. */
    boolean attachWorkerFromHeldStack(Mob worker, WorkerResolver.ResolvedWorker profile,
                                      AttachmentProfile attachment, ItemStack attachmentStack, boolean consume) {
        return attachWorkerInternal(worker, profile, attachment, attachmentStack, consume, true);
    }

    private boolean attachWorkerInternal(Mob worker, WorkerResolver.ResolvedWorker profile,
                                          AttachmentProfile attachment, ItemStack attachmentStack,
                                          boolean attachmentItemConsumed, boolean debitSource) {
        if (debitSource && (!liveHost() || workerUuid != null || attachmentStack.isEmpty())) return false;
        if (WorkerAttachmentControl.hasForeignMarker(worker, host.pos(), crankInstanceUuid)) {
            throw new IllegalStateException("worker is already owned by another animal-power machine");
        }
        restoreWorkerAi();
        // Defensive cleanup: only a marker from a *different* crank should be
        // cleared on attach. Position + instance UUID form the identity, so a
        // copied crank UUID at another position is still foreign.
        if (WorkerActivityControl.hasForeignMarker(worker, host.pos(), crankInstanceUuid)) {
            WorkerActivityControl.releaseFromMarker(worker);
        }
        this.attachmentMode = attachment.mode();
        this.attachmentProfileId = attachment.id().toString();
        this.attachmentRadiusLimit = attachment.maxWorkingRadius();
        this.attachmentOutputMultiplier = attachment.outputMultiplier();
        this.attachmentRpmMultiplier = attachment.rpmMultiplier();
        this.attachmentStressMultiplier = attachment.stressMultiplier();
        long revision = ++attachmentRevision;
        ItemStack paid = attachmentStack.copy();
        if (!paid.isEmpty()) paid.setCount(1);
        // A refundable marker must never become observable before its debit.
        if (debitSource && attachmentItemConsumed) attachmentStack.shrink(1);
        try {
            WorkerAttachmentControl.markAttached(
                    worker, host.pos(), crankInstanceUuid, attachment, paid, attachmentItemConsumed);
        } catch (RuntimeException | Error failure) {
            // No script callbacks occur in marker construction. Roll back only
            // a debit for which no refundable reservation was actually committed.
            if (debitSource && attachmentItemConsumed
                    && !WorkerAttachmentControl.isOwnedBy(worker, host.pos(), crankInstanceUuid)) {
                attachmentStack.grow(1);
            }
            throw failure;
        }
        this.cachedWorkerMob = worker;
        cacheWorkerPermission(worker);
        this.workerUuid = worker.getUUID();
        this.lastKnownWorkerPos = worker.blockPosition();
        this.assignments.clear();
        this.assignments.assign(workerUuid, lastKnownWorkerPos);
        this.missingWorkerTicks = 0;
        this.statRefreshTimer = 0;
        this.nextWorkStartRetryTick = 0;
        this.nextMovementRetryTick = 0;
        this.nextFallbackWorkerSearchTick = 0;
        this.scriptVetoed = false;
        this.workerResolved = true;
        this.workerEligible = profile.isValid();
        this.workerOrbitAngle = Double.NaN;
        this.visualGroundSpeed = walkingSpeed(worker);

        Level level = level();
        if (level != null && !level.isClientSide()) host.setWorkerPresent(true);
        if (!callbackCurrent(revision, worker.getUUID(), worker) || !applyProfile(worker, profile)) return false;

        float existingSpeed = host.theoreticalSpeed();
        if (Float.isFinite(existingSpeed) && existingSpeed != 0) {
            this.generationDirection = Math.signum(existingSpeed);
        } else {
            this.generationDirection = 1.0f;
        }

        if (level != null && !level.isClientSide()) {
            if (!checkPathBlocks() || !callbackCurrent(revision, worker.getUUID(), worker)) return false;
            host.refreshKinetic();
            host.syncToClient();
            CHPApi.scripts().fireWorkerAttached(worker, host.pos(), level, profile);
            if (!callbackCurrent(revision, worker.getUUID(), worker)) return false;
            CHPDiagnostics.event("worker_attached", level, host.pos(), crankInstanceUuid, worker,
                    "rpm=" + effectiveBaseRpm + " stress=" + effectiveBaseStress + " radius=" + workerRadius
                            + " machine=" + machinePolicy.id() + " profile_source=" + profile.source()
                            + " machine_override=" + profile.machineOverrideApplied() + " attachment=" + attachmentProfileId);
        }
        return true;
    }

    private boolean liveHost() {
        Level level = level();
        if (!(host instanceof AbstractHorseCrankBlockEntity be)) return true;
        if (level == null) return false;
        if (level.isClientSide()) return true;
        return !be.isRemoved() && level.hasChunkAt(host.pos()) && level.getBlockEntity(host.pos()) == be
                && level.getBlockState(host.pos()).is(be.getBlockState().getBlock());
    }

    private boolean callbackCurrent(long revision, @Nullable UUID expectedWorker, @Nullable Mob expectedMob) {
        if (revision != attachmentRevision || !java.util.Objects.equals(workerUuid, expectedWorker) || !liveHost())
            return false;
        if (expectedMob == null) return true;
        Level level = level();
        if (!expectedMob.isAlive() || expectedMob.isRemoved()
                || !WorkerAttachmentControl.isOwnedBy(expectedMob, host.pos(), crankInstanceUuid)
                || (level instanceof ServerLevel server && server.getEntity(expectedMob.getUUID()) != expectedMob)) {
            // A script can invalidate the cached body without changing this
            // reservation's epoch. Withdraw live output now, but retain the
            // durable UUID for ordinary missing-worker reconciliation.
            workerResolved = false;
            workerEligible = false;
            stopWorking();
            if (sameLiveRevision(revision)) {
                if (cachedWorkerMob == expectedMob) cachedWorkerMob = null;
                host.refreshKinetic();
                host.syncToClient();
            }
            return false;
        }
        if (!isWorkerAttachedToThisCrank(expectedMob)) {
            // Live ownership is still ours, but the vanilla knot backend was
            // changed by the callback. Normal detach releases only our own
            // knot/equipment and preserves any new foreign leash.
            detachWorker(true);
            return false;
        }
        return true;
    }

    private static float boundedFactor(CompoundTag tag, String key, float maximum) {
        float value = tag.contains(key) ? tag.getFloat(key) : 1;
        return Float.isFinite(value) && value >= 0 && value <= maximum ? value : 1;
    }

    private boolean applyProfile(Mob worker, WorkerResolver.ResolvedWorker profile) {
        long revision = attachmentRevision;
        traitRpm = traitStress = traitEfficiency = traitWorkload = 1;
        // The supplied profile already describes this attachment. Re-resolve only on
        // an actual datapack change or the normal periodic refresh.
        appliedRules = rules();
        if (!profile.isValid()) {
            this.workerEligible = false;
            this.effectiveBaseRpm = 0.0f;
            this.effectiveBaseStress = 0.0f;
            this.workerRadius = DEFAULT_RADIUS;
            this.speedBonusPercent = 0.0f;
            this.healthBonusPercent = 0.0f;
            this.cachedWorkerName = worker.getName().getString();
            return true;
        }

        this.workerEligible = machinePolicy.supportsAttachmentRadius(attachmentRadiusLimit);
        double baseRpm = (double) profile.effectiveRpm() * attachmentRpmMultiplier;
        double baseStress = (double) profile.effectiveStressCapacity() * attachmentStressMultiplier;
        this.workerRadius = machinePolicy.workingRadius(profile.baseStats().movementRadius(), attachmentRadiusLimit);
        baseRpm *= Math.max(0, 1 + (double) profile.healthBonusPercent() * rules().healthToRpm() / 100);
        baseStress *= Math.max(0, 1 + (double) profile.speedBonusPercent() * rules().speedToStress() / 100);
        for (var trait : rules().traits()) {
            double value = CHPApi.config().attribute(worker, trait.id());
            traitRpm = Math.min(8, traitRpm * trait.factor(value, trait.rpm()));
            traitStress = Math.min(8, traitStress * trait.factor(value, trait.stress()));
            traitEfficiency = Math.min(8, traitEfficiency * trait.factor(value, trait.efficiency()));
            traitWorkload = Math.min(8, traitWorkload * trait.factor(value, trait.workload()));
        }
        baseRpm *= (double) traitRpm * traitEfficiency;
        baseStress *= (double) traitStress * traitEfficiency;
        if (!PowerOutput.nonnegativeFloat(traitRpm) || !PowerOutput.nonnegativeFloat(traitStress)
                || !PowerOutput.nonnegativeFloat(traitEfficiency) || !PowerOutput.nonnegativeFloat(traitWorkload)) {
            traitRpm = traitStress = traitEfficiency = traitWorkload = 1;
            baseRpm = baseStress = Double.NaN;
        }
        if (traitRpm == 0 || traitStress == 0 || traitEfficiency == 0 || traitWorkload == 0) workerEligible = false;
        this.speedBonusPercent = profile.speedBonusPercent();
        this.healthBonusPercent = profile.healthBonusPercent();
        this.cachedWorkerName = worker.getName().getString();

        Level level = level();
        // These bases are the public float-valued script event and saved state;
        // never publish a nonrepresentable intermediate to either boundary.
        if (!PowerOutput.nonnegativeFloat(baseRpm) || !PowerOutput.nonnegativeFloat(baseStress)) {
            rejectDerivedOutput(worker);
            return true;
        }
        effectiveBaseRpm = (float) baseRpm;
        effectiveBaseStress = (float) baseStress;
        if (level != null && !level.isClientSide()) {
            float[] scriptModifiers = CHPApi.scripts().fireOutputCalculated(worker, host.pos(), level, effectiveBaseRpm, effectiveBaseStress);
            if (!callbackCurrent(revision, worker.getUUID(), worker)) return false;
            baseRpm = (double) effectiveBaseRpm * scriptModifiers[0];
            baseStress = (double) effectiveBaseStress * scriptModifiers[1];
            if (!PowerOutput.nonnegativeFloat(baseRpm) || !PowerOutput.nonnegativeFloat(baseStress)) {
                rejectDerivedOutput(worker);
            } else {
                effectiveBaseRpm = (float) baseRpm;
                effectiveBaseStress = (float) baseStress;
            }
        }
        return true;
    }

    private void rejectDerivedOutput(Mob worker) {
        workerEligible = false;
        effectiveBaseRpm = effectiveBaseStress = 0;
        CHPDiagnostics.event("invalid_derived_output", level(), host.pos(), crankInstanceUuid, worker,
                "computed RPM or stress exceeds representable finite output; reservation retained");
    }

    public void detachWorker(boolean dropAttachment) {
        long revision = ++attachmentRevision;
        Mob worker = cachedWorkerMob;
        UUID detachedWorkerUuid = workerUuid != null ? workerUuid : worker != null ? worker.getUUID() : null;
        Level level = level();
        AttachmentMode detachedMode = attachmentMode;
        dropAttachment = effectiveDetachDrop(level, detachedWorkerUuid, dropAttachment);
        CHPDiagnostics.event("worker_detach", level, host.pos(), crankInstanceUuid, worker,
                "worker_uuid=" + detachedWorkerUuid + " drop_attachment=" + dropAttachment
                        + " backend=" + detachedMode.serializedName());
        rememberDeferredDetachPolicy(level, detachedWorkerUuid, dropAttachment);
        if (level instanceof ServerLevel serverLevel && detachedWorkerUuid != null) {
            persistDurableDetachPolicy(serverLevel, detachedWorkerUuid, dropAttachment);
        }
        stopWorking();
        if (revision != attachmentRevision) return;

        if (level != null && !level.isClientSide()) {
            if (liveHost()) host.setWorkerPresent(false);
            if (revision != attachmentRevision) return;
            releaseAttachmentBackend(level, detachedWorkerUuid, worker, dropAttachment, detachedMode);
            clearLoadedAttachmentMarker(level, detachedWorkerUuid, worker);
        }
        if (revision != attachmentRevision) return;
        // Commit empty state before the external notification. A listener may
        // remove the hub, invoke detach again, or attach a different worker.
        clearWorkerReferences();
        if (liveHost()) {
            host.markDirty();
            host.refreshKinetic();
            host.syncToClient();
        }
        if (level != null && !level.isClientSide() && detachedWorkerUuid != null)
            CHPApi.scripts().fireWorkerDetached(worker, host.pos(), level);
    }

    public void onCrankRemoved() {
        long revision = ++attachmentRevision;
        Mob worker = cachedWorkerMob;
        UUID detachedWorkerUuid = workerUuid != null ? workerUuid : worker != null ? worker.getUUID() : null;
        Level level = level();
        AttachmentMode detachedMode = attachmentMode;
        boolean dropAttachment = effectiveDetachDrop(level, detachedWorkerUuid, true);
        rememberDeferredDetachPolicy(level, detachedWorkerUuid, dropAttachment);
        if (level instanceof ServerLevel serverLevel && detachedWorkerUuid != null) {
            persistDurableDetachPolicy(serverLevel, detachedWorkerUuid, dropAttachment);
        }
        stopWorking();
        if (revision != attachmentRevision) return;
        if (level != null && !level.isClientSide()) {
            releaseAttachmentBackend(level, detachedWorkerUuid, worker, dropAttachment, detachedMode);
            clearLoadedAttachmentMarker(level, detachedWorkerUuid, worker);
        }
        if (revision != attachmentRevision) return;
        clearWorkerReferences();
        if (level != null && !level.isClientSide() && detachedWorkerUuid != null)
            CHPApi.scripts().fireWorkerDetached(worker, host.pos(), level);
    }

    private void releaseAttachmentBackend(Level level, @Nullable UUID workerUuid, @Nullable Mob cachedWorker,
                                          boolean dropRequested, AttachmentMode mode) {
        ServerLevel serverLevel = level instanceof ServerLevel server ? server : null;
        // The cached body may already have been serialized and unloaded. Never
        // return attachment items or clear a leash on an unindexed stale copy;
        // its durable detach policy will handle the real body when it loads.
        Mob loaded = null;
        if (serverLevel != null && workerUuid != null) {
            Entity indexed = serverLevel.getEntity(workerUuid);
            if (indexed instanceof Mob mob && !mob.isRemoved()) loaded = mob;
        }

        if (mode == AttachmentMode.VANILLA_LEASH) {
            // Keep the established exact-worker/knot cleanup, then handle the
            // profile item independently. Previously the early return here
            // permanently lost consumed custom vanilla-leash attachments.
            CHPUtils.cleanUpLeash(level, host.pos(), workerUuid, dropRequested);
            if (serverLevel != null && loaded != null
                    && WorkerAttachmentControl.isOwnedBy(loaded, host.pos(), crankInstanceUuid)) {
                // A just-restored body may still carry a delayed knot leash.
                // Clean that saved backend before clearing its ownership marker;
                // resolved live leashes were already dropped above, so neither
                // the lead nor the consumed profile item is returned twice.
                WorkerAttachmentControl.releasePersistedAttachment(loaded, serverLevel, host.pos(), dropRequested);
            }
            return;
        }

        if (serverLevel != null
                && loaded != null
                && WorkerAttachmentControl.isOwnedBy(loaded, host.pos(), crankInstanceUuid)) {
            WorkerAttachmentControl.releasePersistedAttachment(loaded, serverLevel, host.pos(), dropRequested);
        }
    }

    private boolean effectiveDetachDrop(@Nullable Level level, @Nullable UUID worker, boolean requested) {
        if (!(level instanceof ServerLevel server) || worker == null) return requested;
        return DeferredDetachStore.effectiveDropPolicy(CHPApi.deferredDetaches().get(server, worker),
                host.pos(), crankInstanceUuid, requested);
    }

    private void persistDurableDetachPolicy(ServerLevel level, UUID detachedWorkerUuid, boolean dropRequested) {
        DeferredDetachStore.Entry existing = CHPApi.deferredDetaches().get(level, detachedWorkerUuid);
        dropRequested = DeferredDetachStore.effectiveDropPolicy(existing, host.pos(), crankInstanceUuid, dropRequested);
        Entity loaded = level.getEntity(detachedWorkerUuid);
        if (loaded instanceof Mob mob && !mob.isRemoved()) {
            if (existing != null && existing.matches(host.pos(), crankInstanceUuid)) {
                CHPApi.deferredDetaches().remove(level, detachedWorkerUuid);
            }
            consumeDeferredDetachPolicy(detachedWorkerUuid);
            return;
        }
        if (existing != null && !existing.matches(host.pos(), crankInstanceUuid)) {
            CHPDiagnostics.event("deferred_detach_preserved", level, host.pos(), crankInstanceUuid, null,
                    "worker_uuid=" + detachedWorkerUuid + " existing_crank=" + existing.crankUuid());
            consumeDeferredDetachPolicy(detachedWorkerUuid);
            return;
        }
        CHPApi.deferredDetaches().put(level, detachedWorkerUuid,
                new DeferredDetachStore.Entry(host.pos(), crankInstanceUuid, dropRequested));
        consumeDeferredDetachPolicy(detachedWorkerUuid);
        CHPDiagnostics.event("deferred_detach_persisted", level, host.pos(), crankInstanceUuid, null,
                "worker_uuid=" + detachedWorkerUuid + " drop_attachment=" + dropRequested
                        + " backend=" + attachmentMode.serializedName());
    }

    private void rememberDeferredDetachPolicy(@Nullable Level level, @Nullable UUID detachedWorkerUuid, boolean dropLead) {
        if (detachedWorkerUuid == null || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        Entity loaded = serverLevel.getEntity(detachedWorkerUuid);
        if (loaded instanceof Mob) {
            if (deferredDetachPolicies.remove(detachedWorkerUuid) != null) {
                host.markDirty();
            }
            return;
        }
        deferredDetachPolicies.put(detachedWorkerUuid, dropLead);
        host.markDirty();
    }

    public boolean hasDeferredDetachPolicy(UUID workerUuid) {
        return workerUuid != null && deferredDetachPolicies.containsKey(workerUuid);
    }

    public boolean deferredDetachDropLead(UUID workerUuid) {
        return deferredDetachPolicies.getOrDefault(workerUuid, true);
    }

    public void consumeDeferredDetachPolicy(UUID workerUuid) {
        if (workerUuid == null || deferredDetachPolicies.remove(workerUuid) == null) {
            return;
        }
        host.markDirty();
        host.syncToClient();
    }

    private void clearLoadedAttachmentMarker(Level level, UUID workerUuid, @Nullable Mob cachedWorker) {
        Mob loadedWorker = null;
        if (workerUuid != null && level instanceof ServerLevel serverLevel) {
            // The server entity index is authoritative; a cached reference may
            // already represent an entity that was saved and unloaded.
            Entity entity = serverLevel.getEntity(workerUuid);
            if (entity instanceof Mob mob) {
                loadedWorker = mob;
            }
        } else if (cachedWorker != null) {
            loadedWorker = cachedWorker;
        }
        if (loadedWorker != null) {
            WorkerAttachmentControl.clearIfOwnedBy(loadedWorker, host.pos(), crankInstanceUuid);
        }
    }

    private void clearWorkerReferences() {
        attachmentRevision++;
        workTicks = restTicks = 0;
        traitRpm = traitStress = traitEfficiency = traitWorkload = fatigueStress = 1;
        welfareReason = MachineRules.WelfareReason.NONE;
        restoreWorkerAi();

        // Permanent detach/removal: if the old worker was unavailable, its
        // persistent marker remains on that worker for entity-load orphan
        // recovery, but this BE must no longer claim marker or NoAI-transition
        // ownership. Keeping a stale marker-ownership record here would make
        // the next worker skip its own acquire. Safe even when restoreWorkerAi
        // succeeded: these fields are already false/null.
        this.ownsWorkerActivityMarker = false;
        this.ownsWorkerAiSuppression = false;
        this.aiSuppressedWorkerUuid = null;

        // This BE is being detached/destroyed (break, invalid transition,
        // or `onCrankRemoved`), so it must drop its local ownership record
        // even if the worker is currently unloaded.
        this.cachedWorkerMob = null;
        this.lastInspectedMissingWorker = null;
        this.workerUuid = null;
        this.lastKnownWorkerPos = null;
        this.assignments.clear();
        this.attachmentMode = AttachmentMode.VANILLA_LEASH;
        this.attachmentProfileId = "createhorsepower:legacy_vanilla_leash";
        this.attachmentRadiusLimit = WorkerStats.MAX_MOVEMENT_RADIUS;
        this.attachmentOutputMultiplier = 1.0f;
        this.attachmentRpmMultiplier = 1.0f;
        this.attachmentStressMultiplier = 1.0f;
        this.missingWorkerTicks = 0;
        this.statRefreshTimer = 0;
        this.nextWorkStartRetryTick = 0;
        this.nextMovementRetryTick = 0;
        this.nextFallbackWorkerSearchTick = 0;
        this.workerResolved = false;
        this.workerEligible = false;
        this.workerRadius = DEFAULT_RADIUS;
        this.cachedWorkerName = "";
        this.workerEntityId = "";
        this.workerRequiresIcyPermission = false;
        this.speedBonusPercent = 0.0f;
        this.healthBonusPercent = 0.0f;
        this.workerOrbitAngle = Double.NaN;
        this.visualGroundSpeed = 0.0D;
    }

    // ==========================================
    // Tick
    // ==========================================

    /** Work that must happen before Create's own kinetic block-entity tick. */
    public void beforeHostTick() {
        Level level = level();
        if (level == null || level.isClientSide()) {
            return;
        }

        if (needsLegacyDirectionResolution) {
            needsLegacyDirectionResolution = false;
            resolvingLegacyDirection = true;
            suppressGeneration = true;
            host.clearKineticInfo();
            host.requestSpeedUpdate();
        }

        // Preserve the original lifecycle ordering: kinetic/redstone refreshes
        // happen before Create evaluates this generator in its host tick.
        boolean currentRedstone = host.hasRedstoneSignal();
        if (currentRedstone != lastRedstoneState) {
            lastRedstoneState = currentRedstone;
            host.refreshKinetic();
            host.syncToClient();
        }
    }

    /** Work that historically happened after Create's own kinetic tick. */
    long lifecycleRevision() { return attachmentRevision; }

    boolean sameLiveRevision(long revision) {
        return revision == attachmentRevision && liveHost();
    }

    /** Revalidate a prepared team candidate after all other sweeps' callbacks. */
    boolean validatePreparedAttachment(long revision) {
        return sameLiveRevision(revision) && workerUuid != null && cachedWorkerMob != null
                && callbackCurrent(revision, workerUuid, cachedWorkerMob);
    }

    boolean canCommitPreparedWork(long revision) {
        return validatePreparedAttachment(revision) && canPhysicallyWork();
    }

    public void afterHostTick() {
        if (level() == null || level().isClientSide()) return;
        long revision = attachmentRevision;
        boolean ready = prepareWork();
        if (!sameLiveRevision(revision)) return;
        boolean allowed = ready && allowStart();
        if (sameLiveRevision(revision)) finishWork(allowed);
    }

    // A gin must reconcile all reservations before deciding whether the team can work.
    boolean prepareWork() {
        Level level = level();
        if (resolvingLegacyDirection) {
            resolvingLegacyDirection = false;
            float networkSpeed = host.theoreticalSpeed();
            generationDirection = (!Float.isFinite(networkSpeed) || networkSpeed == 0) ? 1.0f : Math.signum(networkSpeed);
            suppressGeneration = false;
            host.refreshKinetic();
        }

        if (appliedRules != rules()) {
            appliedRules = rules();
            statRefreshTimer = 60;
            lastPathCheckTick = -1;
            host.refreshKinetic();
        }
        // Reconcile first: a loaded machine does not imply its worker is loaded.
        if (!reconcileWorker()) return false;
        var nextWelfare = cachedWorkerMob != null && workerResolved
                ? rules().welfare(cachedWorkerMob) : MachineRules.WelfareReason.NONE;
        if (nextWelfare != welfareReason) {
            welfareReason = nextWelfare;
            host.markDirty();
            host.syncToClient();
            CHPDiagnostics.event("worker_welfare_changed", level, host.pos(), crankInstanceUuid,
                    cachedWorkerMob, "reason=" + welfareReason.name());
        }

        // 2. Update path state on interval
        int interval = CHPApi.config().checkIntervalTicks();
        if (level.getGameTime() - lastPathCheckTick >= interval || lastPathCheckTick < 0) {
            lastPathCheckTick = level.getGameTime();
            if (!checkPathBlocks()) return false;
        }

        // 3. Centralized working state transition with non-permanent beforeWorkStart check & cooldown
        boolean canWork = canPhysicallyWork();
        // Recheck a blocked physical path at the same bounded retry cadence
        // as the next-step probe. Otherwise a removed wall can leave the crank
        // stopped until the much slower ordinary path evaluation interval.
        if (!isWorking && nextMovementRetryTick > 0) {
            if (level.getGameTime() < nextMovementRetryTick) return false;
            if (!hasValidWorkingBlocks) {
                if (!checkPathBlocks()) return false;
                if (!hasValidWorkingBlocks) {
                    nextMovementRetryTick = level.getGameTime() + MOVEMENT_BLOCKED_RETRY_TICKS;
                    return false;
                }
            }
            canWork = canPhysicallyWork();
            if (canWork && cachedWorkerMob != null && !nextWorkerStepUnobstructed(cachedWorkerMob)) {
                nextMovementRetryTick = level.getGameTime() + MOVEMENT_BLOCKED_RETRY_TICKS;
                return false;
            }
            nextMovementRetryTick = 0;
        }
        return canWork && (!scriptVetoed || level.getGameTime() >= nextWorkStartRetryTick);
    }

    boolean allowStart() {
        if (isWorking) return true;
        Level level = level();
        long revision = attachmentRevision;
        UUID expectedWorker = workerUuid;
        Mob expectedMob = cachedWorkerMob;
        boolean allowed = expectedMob == null
                || CHPApi.scripts().fireBeforeWorkStart(expectedMob, host.pos(), level);
        if (!callbackCurrent(revision, expectedWorker, expectedMob)) return false;
        boolean wasVetoed = scriptVetoed;
        scriptVetoed = !allowed;
        nextWorkStartRetryTick = allowed ? 0 : level.getGameTime() + 20;
        if (wasVetoed != scriptVetoed) host.syncToClient();
        if (!allowed) CHPDiagnostics.event("work_start_vetoed", level, host.pos(), crankInstanceUuid,
                cachedWorkerMob, "retry_tick=" + nextWorkStartRetryTick);
        return allowed;
    }

    float direction() { return generationDirection; }

    void adoptDirection(float speed) {
        if (Float.isFinite(speed) && speed != 0) generationDirection = Math.signum(speed);
    }

    void finishWork(boolean canWork) {
        long revision = attachmentRevision;
        transitionWork(canWork);
        if (sameLiveRevision(revision)) commitWorkTick(canWork);
    }

    /** Synchronous script phase: no fuel, movement, or wear. */
    void transitionWork(boolean canWork) {
        if (!liveHost()) return;
        long revision = attachmentRevision;
        UUID expectedWorker = workerUuid;
        Mob expectedMob = cachedWorkerMob;
        Level level = level();
        boolean wasWorking = this.isWorking;
        if (canWork && !canCommitPreparedWork(revision)) {
            if (!sameLiveRevision(revision)) return;
            canWork = false;
        }
        if (canWork && !wasWorking) {
            isWorking = true;
            CHPApi.scripts().fireWorkStarted(expectedMob, host.pos(), level);
            if (!callbackCurrent(revision, expectedWorker, expectedMob)) return;
            CHPDiagnostics.event("work_started", level, host.pos(), crankInstanceUuid, cachedWorkerMob,
                    "mechanical_rpm=" + generatedSpeed() + " path_efficiency=" + efficiencyPercent);
        } else if (!canWork) {
            if (wasWorking) {
                stopWorking();
                if (!sameLiveRevision(revision)) return;
                if (expectedMob != null && !callbackCurrent(revision, expectedWorker, expectedMob)) return;
            } else {
                // An idle reservation may still own a suppressed mob after a
                // world reload or a delayed entity load. Keep the veto deadline.
                workerOrbitAngle = Double.NaN;
                restoreWorkerAi();
            }
        }

        if (wasWorking != this.isWorking) {
            host.refreshKinetic();
            host.syncToClient();
        }

    }

    /** Actual work phase. Any callback caused by an actual completed or
     * failed step is reconciled by the team before another step or output. */
    void commitWorkTick(boolean canWork) {
        if (!liveHost()) return;
        long revision = attachmentRevision;
        UUID expectedWorker = workerUuid;
        Mob expectedMob = cachedWorkerMob;
        if (canWork && isWorking && !canCommitPreparedWork(revision)) {
            if (!sameLiveRevision(revision)) return;
            transitionWork(false);
            if (!sameLiveRevision(revision)) return;
        }

        // 4. Spend fuel before moving the worker. An ineffective Bionics fuel
        // write must stop generation immediately, not leave the crank running
        // with a readable but uncharged fuel value.
        if (canWork && isWorking && cachedWorkerMob != null) {
            if (net.steampn.createhorsepower.compat.CreateBionicsCompat.consumeWorkFuel(cachedWorkerMob)) {
                moveWorkerTo(cachedWorkerMob);
            } else {
                stopWorking();
                if (!sameLiveRevision(revision)
                        || !callbackCurrent(revision, expectedWorker, expectedMob)) return;
                host.refreshKinetic();
                host.syncToClient();
            }
        }
        if (sameLiveRevision(revision)) tickFatigue();
    }

    private void tickFatigue() {
        int shift = WorkerFatigue.shiftLimit(rules().shift(), traitWorkload);
        boolean loaded = workerResolved && cachedWorkerMob != null;
        WorkerFatigue prior = new WorkerFatigue(workTicks, restTicks);
        WorkerFatigue next = prior.tick(shift, rules().rest(), loaded, isWorking && canPhysicallyWork());
        workTicks = next.work();
        restTicks = next.rest();
        float nextStress = next.stressFactor(shift, rules().fatigueStart(), rules().fatigueMinStress());
        boolean changed = Float.compare(fatigueStress, nextStress) != 0;
        fatigueStress = nextStress;
        if (!prior.equals(next) || changed) host.markDirty();
        boolean startedRest = prior.rest() == 0 && restTicks > 0;
        if (startedRest && isWorking) {
            long revision = attachmentRevision;
            UUID expectedWorker = workerUuid;
            Mob expectedMob = cachedWorkerMob;
            stopWorking();
            if (!sameLiveRevision(revision) || !callbackCurrent(revision, expectedWorker, expectedMob)) return;
        }
        if (changed || startedRest || (prior.rest() > 0 && restTicks == 0)) {
            host.refreshKinetic();
            host.syncToClient();
        } else if (machinePolicy.teamMotion() && restTicks > 0 && restTicks % 20 == 0 && prior.rest() != restTicks) {
            // Goggles read the synced snapshot. Refresh the countdown without rebuilding kinetics.
            host.syncToClient();
        }
    }

    private void stopWorking() {
        boolean wasWorking = this.isWorking;
        this.isWorking = false;
        this.scriptVetoed = false;
        this.nextWorkStartRetryTick = 0;
        this.workerOrbitAngle = Double.NaN;
        restoreWorkerAi();

        Level level = level();
        if (wasWorking && level != null && !level.isClientSide()) {
            CHPDiagnostics.event("work_stopped", level, host.pos(), crankInstanceUuid, cachedWorkerMob,
                    "redstone=" + isStoppedByRedstone() + " path_valid=" + hasValidWorkingBlocks
                            + " worker_resolved=" + workerResolved + " worker_eligible=" + workerEligible);
            CHPApi.scripts().fireWorkStopped(host.pos(), level);
        }
    }

    private void controlWorkerAi(Mob mob) {
        UUID mobUuid = mob.getUUID();

        if (ownsWorkerActivityMarker
                && !mobUuid.equals(aiSuppressedWorkerUuid)) {
            restoreWorkerAi();
            // Do not transfer control while the previous marked worker is
            // still unloaded; its original NoAI baseline must remain intact.
            if (ownsWorkerActivityMarker) {
                return;
            }
        }

        UUID thisCrank = crankInstanceUuid;

        if (WorkerActivityControl.hasForeignMarker(mob, host.pos(), thisCrank)) {
            WorkerActivityControl.releaseFromMarker(mob);
        }

        boolean hasOwnedMarker = ownsWorkerActivityMarker
                && mobUuid.equals(aiSuppressedWorkerUuid)
                && WorkerActivityControl.isOwnedBy(mob, host.pos(), thisCrank);

        if (!hasOwnedMarker) {
            ownsWorkerAiSuppression = WorkerActivityControl.acquire(
                    mob,
                    host.pos(),
                    thisCrank
            );
            ownsWorkerActivityMarker = true;
            aiSuppressedWorkerUuid = mobUuid;
            host.markDirty();
        } else {
            WorkerActivityControl.maintain(mob);
        }
    }

    /**
     * Clear this crank's activity marker and, only when CHP actually changed
     * it, restore the worker's original {@code NoAI} state. Marker ownership
     * is intentionally separate from NoAI-transition ownership so workers
     * that already had {@code NoAI=true} are still cleaned up normally.
     *
     * <p>When the worker cannot be resolved (it is unloaded or in another
     * chunk), local ownership is preserved so the saved marker baseline is
     * not overwritten by a later same-crank reacquisition. If the loaded
     * worker's marker has already moved to another crank identity, this stale
     * crank relinquishes only its local bookkeeping and never mutates the new
     * owner's marker or NoAI transition.
     */
    private void restoreWorkerAi() {
        if (!ownsWorkerActivityMarker || aiSuppressedWorkerUuid == null) {
            return;
        }

        Mob controlledWorker = resolveSuppressedWorker();
        if (controlledWorker == null) {
            // Worker is temporarily unavailable. KEEP ownership information.
            // The worker marker also remains intact.
            return;
        }

        BlockPos markerPos = WorkerActivityControl.markerCrankPos(controlledWorker);
        UUID markerOwner = WorkerActivityControl.markerCrankUuid(controlledWorker);
        if (markerOwnedByDifferentCrank(markerPos, markerOwner, host.pos(), crankInstanceUuid)) {
            CHPDiagnostics.event("ai_suppression_ownership_relinquished", controlledWorker.level(), host.pos(),
                    crankInstanceUuid, controlledWorker,
                    "current_marker_pos=" + markerPos + " current_marker_owner=" + markerOwner);
            ownsWorkerActivityMarker = false;
            ownsWorkerAiSuppression = false;
            aiSuppressedWorkerUuid = null;
            host.markDirty();
            return;
        }

        WorkerActivityControl.release(controlledWorker, ownsWorkerAiSuppression);
        ownsWorkerActivityMarker = false;
        ownsWorkerAiSuppression = false;
        aiSuppressedWorkerUuid = null;
        host.markDirty();
    }

    static boolean markerOwnedByDifferentCrank(
            @Nullable BlockPos markerPos,
            @Nullable UUID markerOwner,
            BlockPos crankPos,
            UUID crankUuid
    ) {
        if (markerOwner == null) {
            return false;
        }
        if (!crankUuid.equals(markerOwner)) {
            return true;
        }
        return markerPos != null && !crankPos.equals(markerPos);
    }

    @Nullable
    private Mob resolveSuppressedWorker() {
        Level level = level();
        if (!(level instanceof ServerLevel serverLevel) || aiSuppressedWorkerUuid == null) {
            return null;
        }

        // The level's entity index is authoritative: a cached Mob reference
        // may point at an entity that has since been unloaded or discarded,
        // and releasing AI state against a stale object would silently do
        // nothing while the marker machinery believes restoration happened.
        Entity entity = serverLevel.getEntity(aiSuppressedWorkerUuid);
        if (entity instanceof Mob mob) {
            cachedWorkerMob = mob;
            return mob;
        }

        // A freshly-added worker can be valid and attached before the level's
        // UUID index exposes it (observed on NeoForge GameTest servers). The
        // cached reference is safe only while it is still the same live entity
        // in this level; unloaded/discarded cached entities remain rejected.
        Mob cached = cachedWorkerMob;
        if (cached != null
                && cached.level() == serverLevel
                && !cached.isRemoved()
                && aiSuppressedWorkerUuid.equals(cached.getUUID())) {
            return cached;
        }
        return null;
    }

    private boolean isWorkerAttachedToThisCrank(Mob mob) {
        return mob != null && mob.isAlive()
                && WorkerAttachmentControl.isBackendAttached(mob, host.pos(), crankInstanceUuid, attachmentMode);
    }

    public boolean isWorkerAttachmentValid(Mob mob) {
        return isWorkerAttachedToThisCrank(mob);
    }

    @Nullable
    private Mob resolveWorker() {
        Level level = level();
        if (level == null) return null;

        if (cachedWorkerMob != null && isWorkerAttachedToThisCrank(cachedWorkerMob)) {
            // A cached reference is only trustworthy while the entity is
            // still registered in the server level; an unloaded/discardable
            // entity can keep its leash data but no longer exist as far as
            // the world is concerned.
            if (level instanceof ServerLevel serverLevel) {
                if (serverLevel.getEntity(cachedWorkerMob.getUUID()) == cachedWorkerMob) {
                    return cachedWorkerMob;
                }
                cachedWorkerMob = null;
            } else {
                return cachedWorkerMob;
            }
        }

        if (workerUuid != null && level instanceof ServerLevel serverLevel) {
            Entity ent = serverLevel.getEntity(workerUuid);
            if (ent instanceof Mob mob && isWorkerAttachedToThisCrank(mob)) {
                cachedWorkerMob = mob;
                lastKnownWorkerPos = mob.blockPosition();
                return mob;
            }
        }

        // Never adopt a neighbouring sweep's worker when our own chunk unloads.
        if (!machinePolicy.allowsNearbyRecovery()) return null;
        long gameTime = level.getGameTime();
        if (gameTime < nextFallbackWorkerSearchTick) {
            return null;
        }
        nextFallbackWorkerSearchTick = gameTime + 20;

        double searchRadius = Math.max(8.0D, workerRadius + 4.0D);
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class, MachineSpace.nearby(level, host.pos(), searchRadius), this::isWorkerAttachedToThisCrank);
        if (!nearby.isEmpty()) {
            Mob mob = nearby.get(0);
            cachedWorkerMob = mob;
            workerUuid = mob.getUUID();
            lastKnownWorkerPos = mob.blockPosition();
            return mob;
        }

        return null;
    }

    private boolean reconcileWorker() {
        BlockState state = host.blockState();
        if (!host.hasWorkerProperty()) {
            clearWorkerReferences();
            return true;
        }

        Level level = level();
        if (level == null) return false;

        Mob worker = resolveWorker();
        boolean wasResolved = this.workerResolved;
        boolean wasEligible = this.workerEligible;
        boolean outputChanged = false;
        boolean radiusChanged = false;

        if (worker != null) {
            cacheWorkerPermission(worker);
            this.workerResolved = true;
            missingWorkerTicks = 0;
            lastInspectedMissingWorker = null;
            lastKnownWorkerPos = worker.blockPosition();
            if (!assignments.contains(worker.getUUID())) assignments.clear();
            assignments.assign(worker.getUUID(), lastKnownWorkerPos);

            statRefreshTimer++;
            boolean needStatRefresh = !wasResolved || (statRefreshTimer >= 60);

            if (needStatRefresh) {
                statRefreshTimer = 0;
                WorkerResolver.ResolvedWorker profile = WorkerResolver.resolve(worker, machinePolicy.id().toString());
                this.workerEligible = profile.isValid();

                float oldRpm = effectiveBaseRpm;
                float oldStress = effectiveBaseStress;
                float oldRadius = workerRadius;
                if (!applyProfile(worker, profile)) return false;

                outputChanged = Float.compare(oldRpm, effectiveBaseRpm) != 0
                        || Float.compare(oldStress, effectiveBaseStress) != 0;
                radiusChanged = Float.compare(oldRadius, workerRadius) != 0;
                if (radiusChanged && !checkPathBlocks()) return false;
            }

            if (!wasResolved) {
                CHPDiagnostics.event("worker_resolved", level, host.pos(), crankInstanceUuid, worker,
                        "eligible=" + workerEligible);
                float networkSpeed = host.theoreticalSpeed();
                if (Float.isFinite(networkSpeed) && networkSpeed != 0) {
                    generationDirection = Math.signum(networkSpeed);
                }
            }
        } else {
            if (wasResolved) {
                CHPDiagnostics.event("worker_unresolved", level, host.pos(), crankInstanceUuid, cachedWorkerMob,
                        "last_pos=" + lastKnownWorkerPos);
            }
            this.workerResolved = false;
            this.workerEligible = false;
            BlockPos checkPos = lastKnownWorkerPos != null ? lastKnownWorkerPos : host.pos();
            if (canInspectMissingWorker(level, checkPos)) {
                missingWorkerTicks++;
                boolean attachmentPresent = machinePolicy.allowsNearbyRecovery() && CHPUtils.hasAttachedWorker(level, host.pos());
                if (shouldDetachMissingWorker(true, attachmentPresent, missingWorkerTicks)) {
                    detachWorker(true);
                    return false;
                }
            }
        }

        if (wasResolved != this.workerResolved || wasEligible != this.workerEligible || outputChanged || radiusChanged) {
            host.refreshKinetic();
            host.syncToClient();
        }
        return true;
    }

    /** Block chunks can tick before their entities load or restore delayed leashes. */
    private boolean canInspectMissingWorker(Level level, BlockPos checkPos) {
        if (!(level instanceof ServerLevel serverLevel)) return false;
        Entity indexed = workerUuid == null ? null : serverLevel.getEntity(workerUuid);
        if (indexed instanceof Mob mob) {
            if (!mob.isAlive()) return true;
            // Count failed attachment checks in worker ticks, not crank ticks.
            // A loaded border-chunk mob may not tick at all, leaving its saved
            // vanilla leash pending even though getEntity already finds it.
            boolean advanced = lastInspectedMissingWorker == mob
                    && mob.tickCount > lastInspectedMissingWorkerTick;
            lastInspectedMissingWorker = mob;
            lastInspectedMissingWorkerTick = mob.tickCount;
            return advanced;
        }
        lastInspectedMissingWorker = null;
        if (!serverLevel.isPositionEntityTicking(checkPos)
                || !serverLevel.areEntitiesLoaded(ChunkPos.asLong(checkPos))) return false;

        // Old saves can have a stale attachment-time position. An orbit may
        // straddle chunk boundaries, so absence is not authoritative until the
        // complete bounded worker-search area has finished loading entities.
        int radius = (int) Math.ceil(Math.max(8.0D, workerRadius + 4.0D));
        for (int x = (host.pos().getX() - radius) >> 4; x <= (host.pos().getX() + radius) >> 4; x++) {
            for (int z = (host.pos().getZ() - radius) >> 4; z <= (host.pos().getZ() + radius) >> 4; z++) {
                if (!serverLevel.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
            }
        }
        return true;
    }

    public static boolean shouldDetachMissingWorker(boolean workerLocationLoaded, boolean attachmentPresent, int missingTicks) {
        if (!workerLocationLoaded) return false;
        return attachmentPresent
                ? missingTicks > MISSING_WORKER_GRACE_TICKS
                : missingTicks > MISSING_ATTACHMENT_GRACE_TICKS;
    }

    private BlockPos[] offsetsForRadius(float radius) {
        if (cachedOffsets == null || cachedOffsetsRadius != radius) {
            cachedOffsets = machinePolicy.workArea().offsets(radius);
            cachedOffsetsRadius = radius;
        }
        return cachedOffsets;
    }

    private boolean checkPathBlocks() {
        Level level = level();
        if (level == null) return false;
        long revision = attachmentRevision;
        UUID expectedWorker = workerUuid;
        Mob expectedMob = cachedWorkerMob;

        BlockPos[] offsets = offsetsForRadius(workerRadius);
        PathEvaluator.Result evalResult = PathEvaluator.evaluate(level, host.pos(), offsets);
        float speedMult = evalResult.speedMultiplier();
        float stressMult = evalResult.stressMultiplier();

        // pathEvaluated exposes the evaluated multipliers as mutable absolute
        // values. The hook returns their final values; multiplying them again
        // would square the path effect on NeoForge even when no script listens.
        float[] scriptValues = CHPApi.scripts().firePathEvaluated(host.pos(), level, evalResult);
        if (!callbackCurrent(revision, expectedWorker, expectedMob)) return false;
        speedMult = scriptValues[0];
        stressMult = scriptValues[1];
        if (!PowerOutput.nonnegativeFloat(speedMult) || !PowerOutput.nonnegativeFloat(stressMult)) {
            speedMult = stressMult = 0;
        }

        boolean valid = evalResult.isValid() && evalResult.validBlocks() >= rules().coverage() * evalResult.totalBlocks();
        int invalidCount = evalResult.invalidBlocks();
        // Efficiency describes the track itself, not script-mutated effective output.
        boolean rawZeroOutputFromTerrain = valid && evalResult.speedMultiplier() <= 0.0f;
        int eff = Math.round(evalResult.speedMultiplier() * 100.0f);
        int coverage = evalResult.totalBlocks() == 0 ? 0
                : Math.round(100.0f * evalResult.validBlocks() / evalResult.totalBlocks());

        boolean changed = (this.hasValidWorkingBlocks != valid)
                || (this.rpmModifier != speedMult)
                || (this.pathStressModifier != stressMult)
                || (this.zeroOutputFromTerrain != rawZeroOutputFromTerrain)
                || (this.efficiencyPercent != eff)
                || (this.invalidBlockCount != invalidCount)
                || (this.coveragePercent != coverage);

        if (changed) {
            boolean wasGenerating = hasValidWorkingBlocks && (rpmModifier > 0);
            this.hasValidWorkingBlocks = valid;
            this.rpmModifier = speedMult;
            this.pathStressModifier = stressMult;
            this.zeroOutputFromTerrain = rawZeroOutputFromTerrain;
            this.efficiencyPercent = eff;
            this.coveragePercent = coverage;
            this.invalidBlockCount = invalidCount;
            CHPDiagnostics.event("path_state_changed", level, host.pos(), crankInstanceUuid, cachedWorkerMob,
                    "valid=" + valid + " speed_multiplier=" + speedMult + " stress_multiplier=" + stressMult
                            + " efficiency=" + eff + " invalid_tiles=" + invalidCount);

            boolean willGenerate = hasValidWorkingBlocks && (rpmModifier > 0);
            if (!wasGenerating && willGenerate) {
                float networkSpeed = host.theoreticalSpeed();
                if (Float.isFinite(networkSpeed) && networkSpeed != 0) {
                    this.generationDirection = Math.signum(networkSpeed);
                }
            }

            host.refreshKinetic();
            host.syncToClient();
        }
        return true;
    }

    public float getEfficiencyPercent() {
        return efficiencyPercent;
    }

    public int getInvalidBlockCount() {
        return invalidBlockCount;
    }

    public int getCoveragePercent() {
        return coveragePercent;
    }

    public float getSpeedBonusPercent() {
        return speedBonusPercent;
    }

    public float getHealthBonusPercent() {
        return healthBonusPercent;
    }

    public String getCachedWorkerName() {
        return cachedWorkerName;
    }

    public float getEffectiveBaseRpm() {
        return effectiveBaseRpm;
    }

    public float getEffectiveBaseStress() {
        return effectiveBaseStress;
    }

    public double getVisualGroundSpeed() {
        return visualGroundSpeed;
    }

    public float getWorkerRadius() {
        return workerRadius;
    }

    @Nullable
    public UUID getWorkerUuid() {
        return workerUuid;
    }

    /** Saved authorization hint; an unavailable Icy body cannot prove a player's trust. */
    public boolean requiresIcyWorkerPermission() {
        return workerRequiresIcyPermission;
    }

    private void cacheWorkerPermission(Mob worker) {
        String typeId = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(worker.getType()).toString();
        boolean requires = net.steampn.createhorsepower.compat.IcyBetterHorses.isManaged(worker);
        if (!typeId.equals(workerEntityId) || requires != workerRequiresIcyPermission) {
            workerEntityId = typeId;
            workerRequiresIcyPermission = requires;
            host.markDirty();
        }
    }

    @Nullable
    public Mob getLoadedWorkerForDiagnostics() {
        return cachedWorkerMob;
    }

    /** Collision preflight while stopped; never consumes fuel, moves or fires hooks. */
    private boolean nextWorkerStepUnobstructed(Mob mob) {
        BlockPos pos = host.pos();
        double centerX = pos.getX() + 0.5D;
        double centerZ = pos.getZ() + 0.5D;
        double groundSpeed = walkingSpeed(mob);
        double angularDelta = WorkerOrbitMovement.angularDeltaPerTick(
                groundSpeed, workerRadius, generationDirection);
        var space = MachineSpace.at(mob.level(), pos);
        var local = space.local(mob.position());
        double currentAngle = WorkerOrbitMovement.angleFromPosition(local.x, local.z, centerX, centerZ);
        if (space.mounted()) return WorkerOrbitMovement.mountedStep(mob, space, pos, workerRadius,
                currentAngle + angularDelta, false);
        return WorkerOrbitMovement.canMoveToAngle(
                mob, centerX, centerZ, workerRadius, currentAngle + angularDelta);
    }

    double walkingStep() {
        if (cachedWorkerMob == null) return Double.POSITIVE_INFINITY;
        return Math.abs(WorkerOrbitMovement.angularDeltaPerTick(walkingSpeed(cachedWorkerMob), workerRadius, 1));
    }

    private static double walkingSpeed(Mob mob) {
        double speed = mob.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED)
                ? mob.getAttributeValue(Attributes.MOVEMENT_SPEED) : WorkerStats.DEFAULT_SPEED_REF;
        return WorkerOrbitMovement.groundSpeedBlocksPerSecond(speed, CHPApi.config().workerGroundSpeedScale(),
                CHPApi.config().minWorkerGroundSpeed(), CHPApi.config().maxWorkerGroundSpeed());
    }

    private void moveWorkerTo(Mob mob) {
        Level level = level();
        if (level == null || mob == null) return;

        float speed = generatedSpeed();
        if (speed == 0.0f) return;

        BlockPos pos = host.pos();
        double centerX = pos.getX() + 0.5;
        double centerZ = pos.getZ() + 0.5;

        double direction = Math.signum(speed);
        visualGroundSpeed = walkingSpeed(mob);
        double angularDelta = WorkerOrbitMovement.angularDeltaPerTick(
                visualGroundSpeed, workerRadius, direction);
        controlWorkerAi(mob);
        var space = MachineSpace.at(level, pos);
        if (!Double.isFinite(workerOrbitAngle)) {
            var local = space.local(mob.position());
            workerOrbitAngle = WorkerOrbitMovement.angleFromPosition(local.x, local.z, centerX, centerZ);
        }
        double currentAngle = workerOrbitAngle;
        double proposedAngle = WorkerOrbitMovement.normalizeAngle(workerOrbitAngle + host.align(this, currentAngle, angularDelta));
        boolean reached;
        if (space.mounted()) {
            reached = WorkerOrbitMovement.mountedStep(mob, space, pos, workerRadius, proposedAngle, true);
        } else {
            var movement = WorkerOrbitMovement.moveToAngle(
                    mob, centerX, centerZ, workerRadius, currentAngle, proposedAngle);
            reached = Math.hypot(movement.targetX() - movement.actualX(),
                    movement.targetZ() - movement.actualZ()) <= 1.0e-4D;
        }
        if (!reached) {
            // A newly opened gap must stop kinetic output immediately, not
            // wait for the next scheduled path reevaluation.
            if (!checkPathBlocks()) return;
            nextMovementRetryTick = level.getGameTime() + MOVEMENT_BLOCKED_RETRY_TICKS;
            long revision = attachmentRevision;
            UUID expectedWorker = workerUuid;
            stopWorking();
            if (!sameLiveRevision(revision) || !callbackCurrent(revision, expectedWorker, mob)) return;
            host.refreshKinetic();
            host.syncToClient();
        } else {
            workerOrbitAngle = proposedAngle;
            nextMovementRetryTick = 0;
        }
        WorkerActivityControl.clearHorizontalVelocity(mob);
        // A failed step, fuel debit, zero RPM, or idle reservation never wears equipment.
        if (isWorking && WorkerAttachmentControl.wearAfterSuccessfulWork(mob, pos, crankInstanceUuid)) {
            detachWorker(false);
        }
    }
}
