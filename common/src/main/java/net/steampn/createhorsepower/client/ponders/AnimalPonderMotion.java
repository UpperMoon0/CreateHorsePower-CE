package net.steampn.createhorsepower.client.ponders;

import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.EntityElement;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.WorkerOrbitMovement;

import java.util.List;

/** Replayable scene-only orbit animation. Ponder runs instructions after ticking its entities. */
final class AnimalPonderMotion {
    private AnimalPonderMotion() {}
    static final double QUARTER_TURN = Math.PI / 2;

    record Sweep(ElementLink<EntityElement> animal, int slot) {}

    static Vec3 position(BlockPos hub, double radius, double phase) {
        return Vec3.atBottomCenterOf(hub).add(radius * Math.cos(phase), 0, radius * Math.sin(phase));
    }

    static void initialize(Mob animal, BlockPos hub, double radius, double phase) {
        animal.setNoAi(true);
        animal.setNoGravity(true);
        var p = position(hub, radius, phase);
        animal.setPos(p);
        animal.xo = animal.xOld = p.x;
        animal.yo = animal.yOld = p.y;
        animal.zo = animal.zOld = p.z;
        float yaw = WorkerOrbitMovement.yawFromMovement(Math.sin(phase), -Math.cos(phase));
        animal.yRotO = animal.yBodyRotO = animal.yHeadRotO = yaw;
        animal.setYRot(yaw);
        animal.setYBodyRot(yaw);
        animal.setYHeadRot(yaw);
        animal.walkAnimation.setSpeed(0);
        animal.setDeltaMovement(Vec3.ZERO);
    }

    static void frame(Mob animal, BlockPos hub, double radius, double phase) {
        var old = animal.position();
        var target = position(hub, radius, phase);
        animal.xo = animal.xOld = old.x;
        animal.yo = animal.yOld = old.y;
        animal.zo = animal.zOld = old.z;
        animal.setPos(target);
        animal.setDeltaMovement(Vec3.ZERO);
        double dx = target.x - old.x, dz = target.z - old.z;
        double distance = Math.hypot(dx, dz);
        float previousYaw = animal.getYRot();
        animal.yRotO = previousYaw;
        animal.yBodyRotO = animal.yBodyRot;
        animal.yHeadRotO = animal.getYHeadRot();
        if (distance > 1e-6) {
            float yaw = previousYaw + Mth.wrapDegrees(WorkerOrbitMovement.yawFromMovement(dx, dz) - previousYaw);
            animal.setYRot(yaw);
            animal.setYBodyRot(yaw);
            animal.setYHeadRot(yaw);
        }
        // Same distance-to-limb-amplitude conversion as vanilla LivingEntity.
        // A one-shot setSpeed does not advance the phase and gets overwritten by Ponder's entity tick.
        animal.walkAnimation.update((float)Math.min(distance * 4, 1), .4f);
    }

    /** Pace is an illustrative walking ground speed, independent of the spindle's mechanical RPM. */
    static double walk(com.simibubi.create.foundation.ponder.CreateSceneBuilder scene, List<Sweep> workers,
                       BlockPos hub, double radius, double phase, double groundSpeed, int ticks) {
        final double step = WorkerOrbitMovement.angularDeltaPerTick(groundSpeed, radius, 1);
        final var active = List.copyOf(workers);
        // Blocking TickingInstruction's duration contributes directly to Ponder's timeline and resets on replay.
        scene.addInstruction(new TickingInstruction(true, ticks) {
            @Override public void tick(PonderScene current) {
                double angle = phase + step * (totalTicks - remainingTicks + 1);
                for (var sweep : active) {
                    current.runWith(sweep.animal(), element -> element.ifPresent(entity ->
                            frame((Mob)entity, hub, radius, angle + sweep.slot() * QUARTER_TURN)));
                }
                super.tick(current);
            }
        });
        return phase + step * ticks;
    }
}
