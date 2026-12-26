package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.content.machine.AnimalPowerMachinePolicy;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shared Horse Crank block entity. All gameplay state/logic lives in the
 * shared {@link HorseCrankEngine}; platform subclasses only bridge Create's
 * BE lifecycle (their NBT write/read signatures differ between 1.20.1 and
 * 1.21.1 and are therefore kept in the version layer).
 */
public abstract class AbstractHorseCrankBlockEntity extends GeneratingKineticBlockEntity implements HorseCrankEngine.Host, HorseCrankAccess {

    // Each sweep has an independent persistent owner, backend, AI and recovery lifecycle.
    private final HorseCrankEngine[] arms;
    private final HorseCrankEngine engine;
    private final AnimalPowerMachinePolicy policy;
    private final MachineTeamPolicy team;
    private boolean updatingArms;
    private boolean kineticDirty;
    private boolean syncDirty;
    private String clientStatus;
    private String clientWorkers;
    private net.minecraft.nbt.CompoundTag clientGinTooltip;
    private int lastSignal = -1;
    private int lastPerimeterOutputs = -1;
    private long perimeterSignalTick = Long.MIN_VALUE;
    private boolean perimeterSignal;

    void invalidatePerimeterSignal() {
        perimeterSignalTick = Long.MIN_VALUE;
    }

    @Override
    public boolean hasRedstoneSignal() {
        if (!isGin()) return level != null && level.hasNeighborSignal(worldPosition);
        if (level == null) return false;
        long tick = level.getGameTime();
        if (perimeterSignalTick != tick) {
            perimeterSignal = GinPerimeter.hasSignal(level, worldPosition);
            perimeterSignalTick = tick;
        }
        return perimeterSignal;
    }
    private float syncedRadius = 4.5f;
    private float syncedOutput;
    private float syncedCapacity;
    private MachineRules lastRules;

    public float sweepRadius() {
        return level != null && level.isClientSide() ? syncedRadius : policy.rules().radius();
    }

    private final int[] clientIds = new int[4];

    public boolean sweepMoving(int slot) { return arms[slot].isWorking(); }
    public net.steampn.createhorsepower.content.attachment.AttachmentMode sweepAttachmentMode(int slot) { return arms[slot].attachmentMode(); }

    public net.minecraft.world.entity.Mob sweepWorker(int slot) {
        if (level == null || arms[slot].getWorkerUuid() == null) return null;
        var entity = level.getEntity(clientIds[slot]);
        return entity instanceof net.minecraft.world.entity.Mob mob && mob.isAlive()
                && !mob.isRemoved() && mob.getUUID().equals(arms[slot].getWorkerUuid()) ? mob : null;
    }

    private net.minecraft.world.entity.Mob physicalSweepWorker(int slot) {
        if (level == null || arms[slot].getWorkerUuid() == null) return null;
        if (level.isClientSide()) return sweepWorker(slot);
        var mob = arms[slot].getLoadedWorkerForDiagnostics();
        return mob != null && mob.isAlive() && !mob.isRemoved()
                && mob.getUUID().equals(arms[slot].getWorkerUuid()) ? mob : null;
    }

    private boolean ginIndexed;
    private GinHitboxes.Geometry cachedGinGeometry;
    private int cachedGinRadius, cachedGinYokes;
    private double cachedGinAngle = Double.NaN;

    /** Renderer and physical query use the same current worker-anchored orientation. */
    public double sweepAngle(float partialTick) {
        var origin = net.minecraft.world.phys.Vec3.atBottomCenterOf(getBlockPos());
        double angle = 0;
        boolean anchored = false;
        for (int i = 0; i < 4; i++) {
            var worker = physicalSweepWorker(i);
            if (worker == null || (anchored && !sweepMoving(i))) continue;
            var relative = MachineSpace.at(worker.level(), getBlockPos()).local(worker.getPosition(partialTick)).subtract(origin);
            angle = Math.atan2(relative.z, relative.x) - i * Math.PI / 2;
            anchored = true;
            if (sweepMoving(i)) break;
        }
        return angle;
    }

    int physicalYokeMask() {
        int yokes = 0;
        for (int i = 0; i < 4; i++) if (physicalSweepWorker(i) != null
                && GinAttachmentAppearance.of(sweepAttachmentMode(i)).rigidYoke()) yokes |= 1 << i;
        return yokes;
    }

    public GinHitboxes.Geometry ginGeometry() {
        int radius = Math.round(16 * sweepRadius()), yokes = physicalYokeMask();
        double angle = sweepAngle(1);
        if (cachedGinGeometry == null || radius != cachedGinRadius || yokes != cachedGinYokes
                || Double.compare(angle, cachedGinAngle) != 0) {
            cachedGinGeometry = GinHitboxes.build(radius, angle, yokes);
            cachedGinRadius = radius;
            cachedGinYokes = yokes;
            cachedGinAngle = angle;
        }
        return cachedGinGeometry;
    }

    @Override
    public void setLevel(Level level) {
        GinSpatialIndex.unregister(this);
        ginIndexed = false;
        super.setLevel(level);
        invalidatePerimeterSignal();
        lastPerimeterOutputs = -1;
        ginIndexed = GinSpatialIndex.register(this);
    }

    @Override
    public void invalidate() {
        GinSpatialIndex.unregister(this);
        ginIndexed = false;
        super.invalidate();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        ginIndexed = GinSpatialIndex.register(this);
    }

    public HorseCrankEngine nearestVacantArm(net.minecraft.world.entity.Mob mob) {
        return team.nearestVacant(this, mob);
    }

    @Override public double align(AnimalPowerEngine arm, double current, double delta) {
        return team.align(arm, current, delta);
    }

    public HorseCrankEngine closest(net.minecraft.world.entity.player.Player player) {
        double distance = Double.POSITIVE_INFINITY;
        HorseCrankEngine result = engine();
        for (var arm : arms) {
            var mob = arm.getLoadedWorkerForDiagnostics();
            if (mob != null && arm.getWorkerUuid() != null && mob.distanceToSqr(player) < distance) {
                result = arm;
                distance = mob.distanceToSqr(player);
            }
        }
        return result;
    }

    public boolean anyoneResting() {
        for (var arm : arms) if (arm.resting()) return true;
        return false;
    }
    private boolean needsLoadedGeneratorReconciliation;

    public AbstractHorseCrankBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        policy = state.is(net.steampn.createhorsepower.registry.BlockRegister.HORSE_GIN.get())
                ? AnimalPowerMachinePolicy.ginArm() : AnimalPowerMachinePolicy.horseCrank();
        arms = new HorseCrankEngine[policy.physicalSlots()];
        for (int i = 0; i < arms.length; i++)
            arms[i] = new HorseCrankEngine(this, CHPApi.config().defaultRedstoneMode(), policy);
        engine = arms[0];
        team = MachineTeamPolicy.create(policy, arms);
    }

    public boolean isGin() { return arms.length > 1; }

    /** Read-only diagnostic view in physical sweep order, including empty slots. */
    public java.util.List<HorseCrankEngine> diagnosticArms() { return java.util.List.of(arms); }

    public int occupied() {
        int count = 0;
        for (var arm : arms) if (arm.getWorkerUuid() != null) count++;
        return count;
    }

    @Override
    public HorseCrankEngine engineFor(java.util.UUID worker) {
        for (var arm : arms) if (arm.isAssignedWorker(worker)) return arm;
        for (var arm : arms) if (worker != null && arm.hasDeferredDetachPolicy(worker)) return arm;
        return engine();
    }

    public HorseCrankEngine vacantArm() {
        for (var arm : arms) if (arm.getWorkerUuid() == null) return arm;
        return null;
    }

    public void writeArms(net.minecraft.nbt.CompoundTag tag, boolean packet) {
        if (packet) {
            if (isGin()) tag.putFloat("SweepRadius", sweepRadius());
            // Both machine types need the resolved worker ID for visible equipment.
            for (int i = 0; i < arms.length; i++) {
                var mob = arms[i].getLoadedWorkerForDiagnostics();
                if (mob != null) tag.putInt("SweepEntity" + i, mob.getId());
            }
            tag.putFloat("PowerOutput", getGeneratedSpeed());
            tag.putFloat("PowerCapacity", totalCapacity());
            if (isGin()) {
                tag.put(GinTooltip.DATA_KEY, ginTooltipSnapshot());
            } else {
                tag.putString("PowerStatus", statusLine());
                tag.putString("PowerWorkers", workerDetails(false));
            }
        }
        arms[0].write(tag, packet);
        for (int i = 1; i < arms.length; i++) {
            var child = new net.minecraft.nbt.CompoundTag();
            arms[i].write(child, packet);
            tag.put("Sweep" + i, child);
        }
    }

    public void readArms(net.minecraft.nbt.CompoundTag tag, boolean packet) {
        if (packet) {
            if (isGin() && tag.contains("SweepRadius")) syncedRadius = tag.getFloat("SweepRadius");
            for (int i = 0; i < arms.length; i++) clientIds[i] = tag.getInt("SweepEntity" + i);
            syncedOutput = PowerOutput.finiteOrZero(tag.getFloat("PowerOutput"));
            syncedCapacity = PowerOutput.finiteOrZero(tag.getFloat("PowerCapacity"));
            if (syncedCapacity < 0 || !Float.isFinite(Math.abs(syncedOutput) * syncedCapacity)) syncedOutput = syncedCapacity = 0;
            clientStatus = tag.getString("PowerStatus");
            clientWorkers = tag.getString("PowerWorkers");
            clientGinTooltip = tag.contains(GinTooltip.DATA_KEY) ? tag.getCompound(GinTooltip.DATA_KEY) : null;
        }
        arms[0].read(tag, packet);
        for (int i = 1; i < arms.length; i++) {
            arms[i].read(tag.getCompound("Sweep" + i), packet);
            arms[i].restoreRedstoneMode(arms[0].getRedstoneMode());
        }
    }

    @Override
    public void onCrankRemoved() {
        for (var arm : arms) if (!isGin() || arm.getWorkerUuid() != null) arm.onCrankRemoved();
    }

    @Override
    public net.steampn.createhorsepower.content.crank.RedstoneMode cycleRedstoneMode() {
        var mode = getRedstoneMode().next();
        setRedstoneMode(mode);
        return mode;
    }

    @Override
    public void setRedstoneMode(net.steampn.createhorsepower.content.crank.RedstoneMode mode) {
        // One controller, one mode: avoid publishing intermediate mixed-arm output/network state.
        for (var arm : arms) arm.restoreRedstoneMode(mode);
        if (level != null && !level.isClientSide()) {
            markDirty();
            refreshKinetic();
            syncToClient();
        }
    }

    @Override
    public net.steampn.createhorsepower.content.crank.RedstoneMode getRedstoneMode() {
        return arms[0].getRedstoneMode();
    }

    @Override
    public boolean isStoppedByRedstone() {
        return arms[0].isStoppedByRedstone();
    }

    /** Efficiency of participating drives, or reserved drives while not generating. */
    @Override
    public float getEfficiencyPercent() {
        if (!isGin()) return arms[0].getEfficiencyPercent();
        float activeSum = 0, assignedSum = 0;
        int active = 0, assigned = 0;
        for (var arm : arms) {
            if (arm.getWorkerUuid() == null) continue;
            float efficiency = arm.getEfficiencyPercent();
            assignedSum += efficiency;
            assigned++;
            if (arm.generatedSpeed() != 0) {
                activeSum += efficiency;
                active++;
            }
        }
        return active > 0 ? activeSum / active : assigned > 0 ? assignedSum / assigned : 0;
    }
    public boolean tryFeed(net.minecraft.world.item.ItemStack stack, net.minecraft.world.entity.player.Player player) {
        var rules = policy.rules();
        if (rules.feed() == 0 || !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(rules.food())) return false;
        for (var arm : arms) {
            if (!arm.canFeed()) continue;
            if (player.level().isClientSide()) return true;
            if (!arm.feed()) continue;
            if (!player.getAbilities().instabuild) stack.shrink(1);
            return true;
        }
        return false;
    }

    public String workerDetails(boolean withIds) {
        var lines = new java.util.StringJoiner("\n");
        for (int i = 0; i < arms.length; i++) {
            var arm = arms[i];
            if (arm.getWorkerUuid() != null)
                lines.add((i + 1) + ". " + arm.details() + (withIds ? " " + arm.getWorkerUuid() : ""));
        }
        return lines.toString();
    }

    public net.minecraft.nbt.CompoundTag ginTooltipSnapshot() {
        return GinTooltip.capture(this, arms, policy.rules(), team.structureProblem(), totalCapacity());
    }

    public String statusLine() {
        return String.format(java.util.Locale.ROOT, "%s %d/%d | %.1f RPM | %.0f SU | %.0f%% | %s",
                isGin() ? (team.structureProblem().isEmpty() ? "Gin" : "Gin - " + team.structureProblem()) : "Crank", occupied(), policy.rules().slots(), getGeneratedSpeed(),
                PowerOutput.stressFromCapacity(getGeneratedSpeed(), totalCapacity()), getEfficiencyPercent(), getRedstoneMode().getSerializedName());
    }

    /** Read current available output without mutating Create's capacity bookkeeping. */
    public float getMachineStress() { return PowerOutput.stressFromCapacity(getGeneratedSpeed(), totalCapacity()); }

    private float totalCapacity() {
        return team.totalCapacity(getGeneratedSpeed());
    }

    @Override
    public HorseCrankEngine engine() {
        for (var arm : arms) if (arm.getWorkerUuid() != null) return arm;
        return engine;
    }

    // ==========================================
    // Host bridge
    // ==========================================

    @Override
    @Nullable
    public Level level() {
        return this.level;
    }

    @Override
    public BlockPos pos() {
        return this.worldPosition;
    }

    @Override
    public BlockState blockState() {
        // BlockEntity#getBlockState() can lag behind a same-block property
        // update performed through Level#setBlock(). Worker attachment toggles
        // HAS_WORKER that way, and Create's kinetic rebuilds can widen the
        // window where the BE cache is stale. Gameplay reconciliation must use
        // the authoritative world state or it can erase a perfectly valid
        // worker assignment on the very next tick.
        return this.level != null ? this.level.getBlockState(this.worldPosition) : this.getBlockState();
    }

    @Override
    public boolean hasWorkerProperty() {
        BlockState state = blockState();
        return state.hasProperty(CrankProperties.HAS_WORKER) && state.getValue(CrankProperties.HAS_WORKER);
    }

    @Override
    public void setWorkerPresent(boolean present) {
        if (isGin() && !present && occupied() > 1) return;
        BlockState state = blockState();
        if (state.hasProperty(CrankProperties.HAS_WORKER) && state.getValue(CrankProperties.HAS_WORKER) != present) {
            setBlockState(state.setValue(CrankProperties.HAS_WORKER, present));
        }
    }
    @Override
    public void setBlockState(BlockState state) {
        this.level.setBlock(worldPosition, state, 3);
    }

    @Override
    public float theoreticalSpeed() {
        return this.getTheoreticalSpeed();
    }

    @Override
    public void refreshKinetic() {
        if (updatingArms) { kineticDirty = true; return; }
        this.updateGeneratedRotation();
    }

    @Override
    public void syncToClient() {
        if (updatingArms) { syncDirty = true; return; }
        this.notifyUpdate();
    }

    @Override
    public void markDirty() {
        this.setChanged();
    }

    @Override
    public void clearKineticInfo() {
        this.clearKineticInformation();
    }

    @Override
    public void requestSpeedUpdate() {
        this.updateSpeed = true;
    }

    @Override
    public void setLastCapacityProvided(float capacity) {
        this.lastCapacityProvided = capacity;
    }

    // ==========================================
    // Create lifecycle
    // ==========================================

    /**
     * Call after both Create and worker state have been read. Keep the saved
     * kinetic fields coherent until the first server tick: clearing only speed
     * or network here can create a transient speed-cycle conflict or a passive
     * source loop with dependent blocks that have not ticked yet.
     */
    protected final void markLoadedGeneratorForReconciliation(boolean clientPacket) {
        if (!clientPacket) {
            needsLoadedGeneratorReconciliation = occupied() > 0 && !hasSource();
        }
    }

    @Override
    public float getGeneratedSpeed() {
        if (arms == null) return 0;
        if (level != null && level.isClientSide() && clientStatus != null) return syncedOutput;
        return team.generatedSpeed();
    }

    @Override
    public float calculateAddedStressCapacity() {
        if (arms == null) return 0;
        if (level != null && level.isClientSide() && clientStatus != null) return syncedCapacity;
        return team.capacityCoefficient(this);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        if (isGin()) {
            var observation = level != null && level.isClientSide() ? clientGinTooltip : ginTooltipSnapshot();
            if (observation != null) tooltip.addAll(GinTooltip.lines(observation, isPlayerSneaking, false));
        } else {
            String details = clientWorkers == null ? workerDetails(false) : clientWorkers;
            details.lines().forEach(line -> tooltip.add(Component.literal(line)));
            engine().buildGoggleTooltip(tooltip);
        }
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        return true;
    }

    @Override
    protected AABB createRenderBoundingBox() {
        return new AABB(this.getBlockPos()).inflate(isGin() ? 7 : engine.renderBoundingBoxInflate());
    }

    @Override
    public void tick() {
        if (isGin() && !ginIndexed) ginIndexed = GinSpatialIndex.register(this);
        if (this.level != null && !this.level.isClientSide()) {
            if (needsLoadedGeneratorReconciliation) {
                needsLoadedGeneratorReconciliation = false;
                // Worker resolution is intentionally pending after disk read.
                // Let Create withdraw the saved source through its normal
                // dependency cleanup BEFORE its validation can silently zero
                // speed while leaving the old network identity behind. This
                // also precedes legacy direction handling, which clears speed.
                updateGeneratedRotation();
            }
            for (var arm : arms) arm.beforeHostTick();
        }
        super.tick();
        if (this.level != null && !this.level.isClientSide()) {
            // Empty gins have no worker ticks. Refresh even then so a reload changes
            // their sweep length and the displayed capacity uses server-side rules.
            var currentRules = policy.rules();
            if (lastRules != currentRules) {
                lastRules = currentRules;
                team.rulesChanged();
                syncDirty = true;
            }
            updatingArms = policy.teamMotion();
            try {
                team.tick(this);
            } finally {
                updatingArms = false;
            }
            // A synchronous script in a worker transition may have removed or
            // replaced this controller. Never flush the old BE into its replacement.
            if (isRemoved() || !level.hasChunkAt(worldPosition) || level.getBlockEntity(worldPosition) != this) return;
            if (kineticDirty) { kineticDirty = false; refreshKinetic(); }
            if (syncDirty) { syncDirty = false; syncToClient(); }
            int signal = HorseCrankInteractions.comparatorOutput(level, worldPosition);
            if (isGin()) {
                int mask = GinPerimeter.loadedOutputPorts(level, worldPosition);
                if (lastSignal != signal || lastPerimeterOutputs != mask) {
                    lastSignal = signal;
                    lastPerimeterOutputs = mask;
                    GinPerimeter.notifyComparatorOutputs(level, worldPosition, mask);
                }
            } else if (lastSignal != signal) {
                lastSignal = signal;
                level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            }
        }
    }
}
