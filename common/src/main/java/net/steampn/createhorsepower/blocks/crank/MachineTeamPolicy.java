package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.world.entity.Mob;
import net.steampn.createhorsepower.content.machine.AnimalPowerMachinePolicy;

/**
 * Coordinates the existing single-drive crank and four-drive gin.
 * This owns machine-level motion and generation only; each drive still owns
 * its UUID, attachment, AI state, persistence, and local work transitions.
 */
abstract class MachineTeamPolicy {
    final AnimalPowerMachinePolicy policy;
    final HorseCrankEngine[] arms;

    private MachineTeamPolicy(AnimalPowerMachinePolicy policy, HorseCrankEngine[] arms) {
        this.policy = policy;
        this.arms = arms;
    }

    static MachineTeamPolicy create(AnimalPowerMachinePolicy policy, HorseCrankEngine[] arms) {
        return policy.teamMotion() ? new Gin(policy, arms) : new Crank(policy, arms);
    }

    String structureProblem() { return ""; }
    void rulesChanged() {}

    double align(AnimalPowerEngine arm, double current, double delta) { return delta; }

    HorseCrankEngine nearestVacant(AbstractHorseCrankBlockEntity host, Mob mob) {
        return host.vacantArm();
    }

    abstract void tick(AbstractHorseCrankBlockEntity host);
    abstract float generatedSpeed();
    abstract float capacityCoefficient(AbstractHorseCrankBlockEntity host);

    static float teamRpm(float[] speeds, int minimum, float multiplier) {
        int running = 0;
        float slowest = Float.POSITIVE_INFINITY;
        float direction = 1;
        for (float rpm : speeds) {
            if (!Float.isFinite(rpm)) return 0;
            if (rpm == 0) continue;
            if (running++ == 0) direction = Math.signum(rpm);
            slowest = Math.min(slowest, Math.abs(rpm));
        }
        double speed = (double) direction * slowest * multiplier;
        return running >= minimum && PowerOutput.finiteFloat(speed) ? (float) speed : 0;
    }

    static float aggregateCapacity(float speed, float[] stress, MachineRules rules) {
        return aggregateOutput(speed, stress, rules).capacity();
    }

    static PowerOutput aggregateOutput(float speed, float[] stress, MachineRules rules) {
        if (speed == 0) return PowerOutput.ZERO;
        double total = 0;
        int rank = 0;
        for (int i = 0; i < stress.length; i++) {
            if (!PowerOutput.nonnegativeFloat(stress[i])) return PowerOutput.ZERO;
            if (stress[i] > 0) total += (double) stress[i] * rules.weight(i, rank++);
        }
        return PowerOutput.checked(speed, total);
    }

    float totalCapacity(float speed) {
        if (!policy.teamMotion()) return speed == 0 ? 0 : arms[0].prospectivePower().capacity();
        return teamOutput(false, 0).capacity();
    }

    PowerOutput teamOutput(boolean prospective, int mask) {
        float[] rpm = new float[arms.length], stress = new float[arms.length];
        for (int i = 0; i < arms.length; i++) {
            if (prospective) {
                if ((mask & (1 << i)) == 0) continue;
                PowerOutput output = arms[i].prospectivePower();
                rpm[i] = output.rpm();
                stress[i] = output.stress();
            } else {
                rpm[i] = arms[i].generatedSpeed();
                stress[i] = arms[i].outputStress();
            }
        }
        return aggregateOutput(teamRpm(rpm, policy.rules().minimum(), policy.rules().speed()), stress, policy.rules());
    }

    private static final class Crank extends MachineTeamPolicy {
        Crank(AnimalPowerMachinePolicy policy, HorseCrankEngine[] arms) { super(policy, arms); }
        @Override void tick(AbstractHorseCrankBlockEntity host) { arms[0].afterHostTick(); }
        @Override float generatedSpeed() { return arms[0].generatedSpeed(); }
        @Override float capacityCoefficient(AbstractHorseCrankBlockEntity host) {
            return arms[0].addedStressCapacity();
        }
    }

    private static final class Gin extends MachineTeamPolicy {
        private String structureProblem = "";
        private int nextInspection;
        private boolean inspectedYoke;
        private double teamStep;
        private double phase = Double.NaN;

        Gin(AnimalPowerMachinePolicy policy, HorseCrankEngine[] arms) { super(policy, arms); }

        @Override String structureProblem() { return structureProblem; }
        @Override void rulesChanged() { nextInspection = 0; }

        @Override HorseCrankEngine nearestVacant(AbstractHorseCrankBlockEntity host, Mob mob) {
            HorseCrankEngine best = host.vacantArm();
            if (best == null) return null;
            var pos = host.pos();
            var space = MachineSpace.at(mob.level(), pos);
            var local = space.local(mob.position());
            double angle = Math.atan2(local.z - pos.getZ() - .5, local.x - pos.getX() - .5);
            for (int i = 0; i < arms.length; i++) {
                var anchor = arms[i].getLoadedWorkerForDiagnostics();
                if (anchor == null) continue;
                var other = space.local(anchor.position());
                double base = Math.atan2(other.z - pos.getZ() - .5,
                        other.x - pos.getX() - .5) - i * Math.PI / 2;
                double min = Double.MAX_VALUE;
                for (int j = 0; j < arms.length; j++) if (arms[j].getWorkerUuid() == null) {
                    double error = Math.abs(WorkerOrbitMovement.normalizeAngle(angle - base - j * Math.PI / 2));
                    if (error < min) { min = error; best = arms[j]; }
                }
                break;
            }
            return best;
        }

        @Override double align(AnimalPowerEngine arm, double current, double delta) {
            if (!Double.isFinite(phase)) return delta;
            for (int i = 0; i < arms.length; i++) if (arms[i] == arm) {
                double error = WorkerOrbitMovement.normalizeAngle(phase + i * Math.PI / 2 - current);
                // Approach a sweep gradually, without skipping physical clearance checks.
                double correction = Math.max(-0.5, Math.min(0.5, error * 2));
                double step = Double.isFinite(teamStep) ? teamStep : Math.abs(delta);
                return Math.copySign(step, delta) + step * correction;
            }
            return delta;
        }

        /**
         * A callback can invalidate any original reservation, including an
         * already-running arm and an arm excluded from this tick's work.
         * The candidate set only shrinks; no arm restarts during stabilization.
         */
        private int stabilize(int mask, long[] revisions, int transitioned) {
            int previous;
            do {
                previous = mask;
                boolean invalidated = false;
                for (int i = 0; i < arms.length; i++) {
                    if (!arms[i].sameLiveRevision(revisions[i]) || arms[i].getWorkerUuid() == null) {
                        mask &= ~(1 << i);
                        continue;
                    }
                    boolean wasWorking = arms[i].isWorking();
                    boolean live = arms[i].validatePreparedAttachment(revisions[i]);
                    // A validation-triggered stop/detach may notify scripts even
                    // for an arm already absent from the candidate mask.
                    if (!live && (wasWorking || !arms[i].sameLiveRevision(revisions[i])))
                        invalidated = true;
                    int bit = 1 << i;
                    if (!live || !arms[i].canPhysicallyWork() || ((transitioned & bit) != 0 && !arms[i].isWorking()))
                        mask &= ~bit;
                }
                if (Integer.bitCount(mask) < policy.rules().minimum() || teamOutput(true, mask).rpm() == 0) mask = 0;
                boolean stopped = false;
                for (int i = 0; i < arms.length; i++) {
                    if ((mask & (1 << i)) == 0 && arms[i].sameLiveRevision(revisions[i]) && arms[i].isWorking()) {
                        arms[i].transitionWork(false);
                        stopped = true;
                    }
                }
                // Stop notifications can mutate another arm even if the mask
                // was already zero; recheck the entire original snapshot.
                if (!stopped && !invalidated && previous == mask) break;
            } while (true);
            return mask;
        }

        private void inspect(AbstractHorseCrankBlockEntity host, String baseProblem, boolean due) {
            boolean yoke = host.physicalYokeMask() != 0;
            if (!baseProblem.isEmpty() || due || yoke != inspectedYoke || host.occupied() == 0) {
                // Empty hubs only checked their physical base, not the
                // sweep. Never let that cheaper inspection authorize a first
                // occupied tick before the full loaded sweep is inspected.
                nextInspection = host.occupied() == 0 ? 0 : 10;
                inspectedYoke = yoke;
                String problem = !baseProblem.isEmpty() ? baseProblem
                        : host.occupied() == 0 ? "" : policy.workArea().inspectStructure(
                                host.level(), host.pos(), host.sweepRadius(), yoke);
                if (!structureProblem.equals(problem)) {
                    structureProblem = problem;
                    host.syncToClient();
                }
            }
        }

        private int prepare(AbstractHorseCrankBlockEntity host, long[] revisions) {
            String baseProblem = GinStructure.ensure(host.level(), host.pos());
            int willing = 0;
            for (int i = 0; i < arms.length; i++) {
                if (arms[i].getWorkerUuid() != null && arms[i].sameLiveRevision(revisions[i])
                        && arms[i].prepareWork() && arms[i].sameLiveRevision(revisions[i])) willing |= 1 << i;
            }
            if (!liveHost(host)) return 0;
            // Worker resolution in prepareWork can reveal a rigid yoke that
            // was absent at the start of this tick. Inspect before any work.
            inspect(host, baseProblem, --nextInspection <= 0);
            int minimum = policy.rules().minimum();
            if (!structureProblem.isEmpty() || Integer.bitCount(willing) < minimum) return 0;
            // Fire veto hooks before moving any worker or consuming fuel.
            for (int i = 0; i < arms.length; i++) {
                if ((willing & (1 << i)) != 0 && (!arms[i].sameLiveRevision(revisions[i])
                        || !arms[i].allowStart() || !arms[i].sameLiveRevision(revisions[i]))) willing &= ~(1 << i);
            }
            // An earlier worker may lose its live backend even without changing
            // its reservation epoch during a later sweep's start callback.
            return willing;
        }

        private boolean liveHost(AbstractHorseCrankBlockEntity host) {
            return !host.isRemoved() && GinStructure.loaded(host.level(), host.pos())
                    && host.level().getBlockEntity(host.pos()) == host;
        }

        private int reconcileRigidClearance(AbstractHorseCrankBlockEntity host, int mask,
                                            long[] revisions, int transitioned) {
            if ((host.physicalYokeMask() != 0) != inspectedYoke)
                inspect(host, GinStructure.ensure(host.level(), host.pos()), false);
            if (structureProblem.isEmpty()) return mask;
            // Do not restart a stopped original in this tick. Stabilize once
            // with an empty mask; stop callbacks may fit or remove more yokes,
            // but this tick cannot authorize new movement or output.
            int stopped = stabilize(0, revisions, transitioned);
            if (liveHost(host) && (host.physicalYokeMask() != 0) != inspectedYoke)
                nextInspection = 0;
            return stopped;
        }

        private void alignTeam(AbstractHorseCrankBlockEntity host, int willing) {
            if (willing == 0) return;
            float direction = host.theoreticalSpeed();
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
        }

        @Override void tick(AbstractHorseCrankBlockEntity host) {
            long[] revisions = new long[arms.length];
            for (int i = 0; i < arms.length; i++) revisions[i] = arms[i].lifecycleRevision();
            // All synchronous start/stop transitions settle before the team
            // performs any physical work. No script callback on the last arm
            // can authorize stale movement/fuel in an earlier arm.
            int transitioned = 0;
            int mask = stabilize(prepare(host, revisions), revisions, transitioned);
            for (int i = 0; i < arms.length; i++) {
                if (arms[i].getWorkerUuid() != null && arms[i].sameLiveRevision(revisions[i]))
                    arms[i].transitionWork((mask & (1 << i)) != 0);
                transitioned |= 1 << i;
                mask = stabilize(mask, revisions, transitioned);
            }
            if (!liveHost(host)) return;
            mask = reconcileRigidClearance(host, mask, revisions, transitioned);
            if (!liveHost(host)) return;
            alignTeam(host, mask);
            for (int i = 0; i < arms.length; i++) {
                if (arms[i].getWorkerUuid() != null && arms[i].sameLiveRevision(revisions[i]))
                    arms[i].commitWorkTick((mask & (1 << i)) != 0);
                // A real failed step, fuel failure, wear or completed shift may
                // trigger a callback. Previously committed work remains real,
                // but later work and the final output must use the live team.
                int prior = mask;
                mask = stabilize(mask, revisions, transitioned);
                if (!liveHost(host)) return;
                // Equipment wear or a stop notification can fit a new rigid
                // yoke to a live Gin. Earlier work is real; no later work or
                // final positive output may bypass the new swept obstruction.
                mask = reconcileRigidClearance(host, mask, revisions, transitioned);
                if (!liveHost(host)) return;
                if (prior != mask) alignTeam(host, mask);
            }
        }

        @Override float generatedSpeed() {
            return teamOutput(false, 0).rpm();
        }

        @Override float capacityCoefficient(AbstractHorseCrankBlockEntity host) {
            float capacity = totalCapacity(generatedSpeed());
            host.setLastCapacityProvided(capacity);
            return capacity;
        }
    }
}
