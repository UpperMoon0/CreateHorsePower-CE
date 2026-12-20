package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.steampn.createhorsepower.platform.CHPApi;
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
    private boolean updatingArms;
    private boolean kineticDirty;
    private boolean syncDirty;
    private String clientStatus;
    private String clientWorkers;
    private int lastSignal = -1;
    private String structureProblem = "";
    private float syncedRadius = 4.5f;
    private float syncedOutput;
    private float syncedCapacity;
    private MachineRules lastRules;

    public float sweepRadius() {
        return level != null && level.isClientSide() ? syncedRadius : MachineRules.gin().radius();
    }

    private final int[] clientIds = new int[4];

    public boolean sweepMoving(int slot) { return arms[slot].isWorking(); }

    public net.minecraft.world.entity.Mob sweepWorker(int slot) {
        if (arms[slot].getWorkerUuid() == null) return null;
        var entity = level.getEntity(clientIds[slot]);
        return entity instanceof net.minecraft.world.entity.Mob mob && mob.isAlive()
                && mob.getUUID().equals(arms[slot].getWorkerUuid()) ? mob : null;
    }

    // The eight supports belong to the player. Never replace them or occupy the output socket.
    private String checkGin() {
        double clearance = sweepRadius() + .5;
        int extent = (int) Math.ceil(clearance);
        var cursor = new BlockPos.MutableBlockPos();
        for (int x = -extent; x <= extent; x++) for (int z = -extent; z <= extent; z++) {
            double dx = Math.max(0, Math.abs(x) - .5), dz = Math.max(0, Math.abs(z) - .5);
            if (dx * dx + dz * dz >= clearance * clearance) continue;
            cursor.setWithOffset(worldPosition, x, 3, z);
            if (!level.hasChunkAt(cursor)) return "Waiting for sweep area";
            if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) return "Sweep obstructed";
            if (Math.abs(x) <= 1 && Math.abs(z) <= 1 && (x != 0 || z != 0)) {
                cursor.setWithOffset(worldPosition, x, -1, z);
                if (!level.getBlockState(cursor).isFaceSturdy(level, cursor, net.minecraft.core.Direction.UP))
                    return "Missing 3x3 foundation";
            }
            if (dx * dx + dz * dz < 2.56) for (int y = 0; y <= 2; y++) {
                if (x == 0 && z == 0 && y == 0) continue;
                cursor.setWithOffset(worldPosition, x, y, z);
                if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) return "Crown obstructed";
            }
        }
        return "";
    }

    public HorseCrankEngine nearestVacantArm(net.minecraft.world.entity.Mob mob) {
        var best = vacantArm();
        if (!isGin() || best == null) return best;
        double angle = Math.atan2(mob.getZ() - worldPosition.getZ() - .5, mob.getX() - worldPosition.getX() - .5);
        for (int i = 0; i < arms.length; i++) {
            var anchor = arms[i].getLoadedWorkerForDiagnostics();
            if (anchor == null) continue;
            double base = Math.atan2(anchor.getZ() - worldPosition.getZ() - .5,
                    anchor.getX() - worldPosition.getX() - .5) - i * Math.PI / 2;
            double min = Double.MAX_VALUE;
            for (int j = 0; j < arms.length; j++) if (arms[j].getWorkerUuid() == null) {
                double error = Math.abs(WorkerOrbitMovement.normalizeAngle(angle - base - j * Math.PI / 2));
                if (error < min) { min = error; best = arms[j]; }
            }
            break;
        }
        return best;
    }
    private double teamStep;
    private double phase = Double.NaN;


    @Override public double align(AnimalPowerEngine arm, double current, double delta) {
        if (!isGin() || !Double.isFinite(phase)) return delta;
        for (int i = 0; i < arms.length; i++) if (arms[i] == arm) {
            double error = WorkerOrbitMovement.normalizeAngle(phase + i * Math.PI / 2 - current);
            // Approach the sweep gradually. Never snap a mob through a wall or skip a floor check.
            double correction = Math.max(-0.5, Math.min(0.5, error * 2));
            double step = Double.isFinite(teamStep) ? teamStep : Math.abs(delta);
            return Math.copySign(step, delta) + step * correction;
        }
        return delta;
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

    private int nextInspection;

    private int prepareTeam() {
        if (occupied() == 0) {
            nextInspection = 0;
            structureProblem = "";
        }
        else if (--nextInspection <= 0) {
            nextInspection = 10;
            String problem = checkGin();
            if (!structureProblem.equals(problem)) {
                structureProblem = problem;
                syncToClient();
            }
        }
        int willing = 0;
        for (int i = 0; i < arms.length; i++) {
            if (arms[i].getWorkerUuid() != null && arms[i].prepareWork()) willing |= 1 << i;
        }
        int minimum = MachineRules.gin().minimum();
        if (!structureProblem.isEmpty() || Integer.bitCount(willing) < minimum) return 0;

        // Fire veto hooks before moving any worker or consuming fuel. A retry cannot
        // bypass missing supports, clearance, or a minimum team requirement.
        for (int i = 0; i < arms.length; i++) {
            if ((willing & (1 << i)) != 0 && !arms[i].allowStart()) willing &= ~(1 << i);
        }
        if (Integer.bitCount(willing) < minimum) return 0;

        float direction = theoreticalSpeed();
        if (direction == 0) direction = arms[Integer.numberOfTrailingZeros(willing)].direction();
        teamStep = Double.POSITIVE_INFINITY;
        phase = Double.NaN;
        for (int i = 0; i < arms.length; i++) {
            if ((willing & (1 << i)) == 0) continue;
            var arm = arms[i];
            arm.adoptDirection(direction);
            teamStep = Math.min(teamStep, arm.walkingStep());
            if (!Double.isFinite(phase) && arm.isWorking()) phase = arm.orbitAngle() - i * Math.PI / 2;
        }
        return willing;
    }

    public boolean anyoneResting() {
        for (var arm : arms) if (arm.resting()) return true;
        return false;
    }
    private boolean needsLoadedGeneratorReconciliation;

    public AbstractHorseCrankBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        boolean gin = state.is(net.steampn.createhorsepower.registry.BlockRegister.HORSE_GIN.get());
        arms = new HorseCrankEngine[gin ? 4 : 1];
        for (int i = 0; i < arms.length; i++) {
            arms[i] = gin ? new HorseCrankEngine(this, CHPApi.config().defaultRedstoneMode(),
                    net.steampn.createhorsepower.content.machine.AnimalPowerMachinePolicy.ginArm())
                    : new HorseCrankEngine(this, CHPApi.config().defaultRedstoneMode());
        }
        engine = arms[0];
    }

    public boolean isGin() { return arms.length > 1; }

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
            if (isGin()) {
                tag.putFloat("SweepRadius", sweepRadius());
                for (int i = 0; i < arms.length; i++) {
                    var mob = arms[i].getLoadedWorkerForDiagnostics();
                    if (mob != null) tag.putInt("SweepEntity" + i, mob.getId());
                }
            }
            tag.putFloat("PowerOutput", getGeneratedSpeed());
            tag.putFloat("PowerCapacity", totalCapacity());
            tag.putString("PowerStatus", statusLine());
            tag.putString("PowerWorkers", workerDetails(false));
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
            if (isGin()) {
                if (tag.contains("SweepRadius")) syncedRadius = tag.getFloat("SweepRadius");
                for (int i = 0; i < arms.length; i++) clientIds[i] = tag.getInt("SweepEntity" + i);
            }
            syncedOutput = tag.getFloat("PowerOutput");
            syncedCapacity = tag.getFloat("PowerCapacity");
            clientStatus = tag.getString("PowerStatus");
            clientWorkers = tag.getString("PowerWorkers");
        }
        arms[0].read(tag, packet);
        for (int i = 1; i < arms.length; i++) arms[i].read(tag.getCompound("Sweep" + i), packet);
    }

    @Override
    public void onCrankRemoved() {
        for (var arm : arms) if (!isGin() || arm.getWorkerUuid() != null) arm.onCrankRemoved();
    }

    @Override
    public net.steampn.createhorsepower.content.crank.RedstoneMode cycleRedstoneMode() {
        var mode = arms[0].cycleRedstoneMode();
        for (int i = 1; i < arms.length; i++) arms[i].setRedstoneMode(mode);
        return mode;
    }

    @Override
    public void setRedstoneMode(net.steampn.createhorsepower.content.crank.RedstoneMode mode) {
        for (var arm : arms) arm.setRedstoneMode(mode);
    }

    public boolean tryFeed(net.minecraft.world.item.ItemStack stack, net.minecraft.world.entity.player.Player player) {
        var rules = MachineRules.forMachine(isGin());
        if (rules.feed() == 0 || !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(rules.food())) return false;
        for (var arm : arms) {
            if (!arm.resting()) continue;
            if (!player.level().isClientSide() && arm.feed() && !player.getAbilities().instabuild) stack.shrink(1);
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

    public String statusLine() {
        return String.format(java.util.Locale.ROOT, "%s %d/%d | %.1f RPM | %.0f SU | %.0f%% | %s",
                isGin() ? (structureProblem.isEmpty() ? "Gin" : "Gin - " + structureProblem) : "Crank", occupied(), MachineRules.forMachine(isGin()).slots(), getGeneratedSpeed(),
                Math.abs(getGeneratedSpeed()) * totalCapacity(), engine().getEfficiencyPercent(), getRedstoneMode().getSerializedName());
    }

    private float totalCapacity() {
        float speed = Math.abs(getGeneratedSpeed());
        if (speed == 0) return 0;
        float total = 0;
        int rank = 0;
        for (int i = 0; i < arms.length; i++) {
            float stress = arms[i].outputStress();
            if (stress > 0) total += stress * MachineRules.forMachine(isGin()).weight(i, rank++);
        }
        return total / speed;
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
        if (!isGin()) return engine.generatedSpeed();
        int running = 0;
        float slowest = Float.POSITIVE_INFINITY;
        float direction = 1;
        for (var arm : arms) {
            float rpm = arm.generatedSpeed();
            if (rpm == 0) continue;
            if (running++ == 0) direction = Math.signum(rpm);
            slowest = Math.min(slowest, Math.abs(rpm));
        }
        return running >= MachineRules.gin().minimum() ? direction * slowest * MachineRules.gin().speed() : 0;
    }

    @Override
    public float calculateAddedStressCapacity() {
        if (arms == null) return 0;
        if (level != null && level.isClientSide() && clientStatus != null) return syncedCapacity;
        if (!isGin()) return engine.addedStressCapacity();
        return lastCapacityProvided = totalCapacity();
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        if (isGin()) tooltip.add(Component.literal(clientStatus == null ? statusLine() : clientStatus));
        String details = clientWorkers == null ? workerDetails(false) : clientWorkers;
        details.lines().forEach(line -> tooltip.add(Component.literal(line)));
        if (!isGin()) engine().buildGoggleTooltip(tooltip);
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        return true;
    }

    @Override
    protected AABB createRenderBoundingBox() {
        return new AABB(this.getBlockPos()).inflate(isGin() ? 7 : engine.renderBoundingBoxInflate());
    }

    @Override
    public void tick() {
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
            var currentRules = MachineRules.forMachine(isGin());
            if (lastRules != currentRules) {
                lastRules = currentRules;
                nextInspection = 0;
                syncDirty = true;
            }
            updatingArms = isGin();
            try {
                if (isGin()) {
                    int mask = prepareTeam();
                    for (int i = 0; i < arms.length; i++) {
                        if (arms[i].getWorkerUuid() != null) arms[i].finishWork((mask & (1 << i)) != 0);
                    }
                } else engine.afterHostTick();
            } finally {
                updatingArms = false;
            }
            if (kineticDirty) { kineticDirty = false; refreshKinetic(); }
            if (syncDirty) { syncDirty = false; syncToClient(); }
            int signal = HorseCrankInteractions.comparatorOutput(level, worldPosition);
            if (lastSignal != signal) {
                lastSignal = signal;
                level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            }
        }
    }
}
