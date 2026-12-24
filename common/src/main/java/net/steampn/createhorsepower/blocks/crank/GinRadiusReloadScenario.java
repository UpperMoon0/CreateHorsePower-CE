package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.Map;
import java.util.Set;

/** Exercises the real machine rules reload application on a native Gin. */
public final class GinRadiusReloadScenario {
    private GinRadiusReloadScenario() {}

    private static void reload(GameTestHelper h, float radius) {
        var json = new JsonObject();
        json.addProperty("radius", radius);
        new MachineRules.Loader().apply(Map.of(CHPApi.modId("horse_gin"), json),
                h.getLevel().getServer().getResourceManager(), InactiveProfiler.INSTANCE);
    }

    public static void run(GameTestHelper h) {
        var center = new BlockPos(12, 3, 12);
        var pos = h.absolutePos(center);
        var level = h.getLevel();
        // Both the initial and expanded sweep have real clear, paved routes.
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            h.setBlock(center.offset(x, -1, z), Blocks.POLISHED_ANDESITE);
            for (int y = 0; y <= 5; y++) h.setBlock(center.offset(x, y, z), Blocks.AIR);
        }
        h.setBlock(center, BlockRegister.HORSE_GIN.get());
        var gin = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(gin != null, "Gin controller missing");
        Vec3 start = Vec3.atBottomCenterOf(pos).add(3, 0, 0);
        var cow = java.util.Objects.requireNonNull(EntityType.COW.create(level));
        cow.setPersistenceRequired();
        cow.moveTo(start.x, start.y, start.z, 0, 0);
        cow.setNoAi(true);
        h.assertTrue(level.addFreshEntity(cow), "Worker spawn rejected");
        h.startSequence().thenWaitUntil(() ->
                h.assertTrue(level.getEntity(cow.getUUID()) == cow, "Worker must be natively loaded"))
                .thenExecute(() -> {
                    // Snapshot and restore the immutable rules pair even on assertion failure.
                    // All reload phases execute synchronously on the server thread, so other
                    // GameTests never observe the temporary global rules.
                    try {
                        var current = MachineRules.class.getDeclaredField("current");
                        current.setAccessible(true);
                        var original = current.get(null);
                        try {
                            reload(h, 3);
                            cow.setNoAi(false);
                            var profile = WorkerResolver.resolve(cow, "createhorsepower:horse_gin");
                            h.assertTrue(profile.isValid(), "Cow has no usable worker profile");
                            var attachment = new AttachmentProfile(CHPApi.modId("test_radius_cap"), 0,
                                    Set.of(CHPApi.modId("work_harness")), Set.of(), AttachmentMode.HARNESS, 3,
                                    Set.of(), Set.of(), Set.of(), true, true, 1);
                            var arm = gin.engine();
                            arm.attachWorker(cow, profile, attachment, new ItemStack(BlockRegister.HARNESS.get()), true);
                            gin.tick();
                            h.assertTrue(arm.isWorking() && arm.isWorkerEligible() && gin.getGeneratedSpeed() != 0
                                            && arm.outputStress() > 0 && cow.position().distanceToSqr(start) > 1e-8,
                                    "Initial radius 3 must generate and move the assigned worker: " + arm.details());

                            var beforeReload = new CompoundTag();
                            arm.write(beforeReload, false);
                            Vec3 stopped = cow.position();
                            var workerId = cow.getUUID();
                            var ownerId = arm.crankInstanceUuid();
                            reload(h, 6);
                            h.assertTrue(arm.generatedSpeed() == 0 && arm.outputStress() == 0,
                                    "Expanded radius must withdraw output even before its next machine tick");
                            gin.tick();
                            gin.tick();
                            var saved = new CompoundTag();
                            arm.write(saved, false);
                            h.assertTrue(!arm.isWorkerEligible() && arm.isWorkerResolved() && !arm.isWorking()
                                            && gin.getGeneratedSpeed() == 0 && arm.outputStress() == 0,
                                    "Incompatible radius 6 must stop this loaded worker");
                            h.assertTrue(arm.workerRadius() == 6 && saved.getFloat("AttachmentRadiusLimit") == 3,
                                    "Do not shorten a Gin sweep or enlarge the saved equipment limit");
                            h.assertTrue(cow.position().distanceToSqr(stopped) < 1e-8
                                            && arm.isAssignedWorker(workerId) && gin.occupied() == 1
                                            && ownerId.equals(arm.crankInstanceUuid())
                                            && ownerId.equals(WorkerAttachmentControl.markerCrankUuid(cow)),
                                    "Incompatible attachment must remain reserved, without moving or detaching");

                            // Simulate a machine unloaded at the old radius and then
                            // read from its actual saved engine data under expanded rules.
                            // Disk read is unresolved; the first loaded machine tick
                            // must resolve ownership without ever moving or generating.
                            arm.read(beforeReload, false);
                            h.assertTrue(!arm.isWorkerResolved() && arm.generatedSpeed() == 0,
                                    "Disk read must not advertise saved power");
                            gin.tick();
                            h.assertTrue(arm.isWorkerResolved() && !arm.isWorkerEligible() && !arm.isWorking()
                                            && arm.isAssignedWorker(workerId) && arm.generatedSpeed() == 0
                                            && cow.position().distanceToSqr(stopped) < 1e-8,
                                    "First tick from saved attachment must honor the new radius limit");
                            reload(h, 3);
                            gin.tick();
                            h.assertTrue(arm.isWorkerEligible() && arm.isWorking() && arm.isAssignedWorker(workerId)
                                            && gin.getGeneratedSpeed() != 0 && arm.outputStress() > 0
                                            && cow.position().distanceToSqr(stopped) > 1e-8,
                                    "Returning to compatible radius 3 must resume the original worker and power");
                        } finally {
                            current.set(null, original);
                            h.setBlock(center, Blocks.AIR);
                            cow.discard();
                        }
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException("Cannot isolate temporary machine rules", e);
                    }
                    h.succeed();
                });
    }

    /** An idle base inspection must never authorize a newly occupied sweep. */
    public static void firstWorkerClearance(GameTestHelper h) {
        var center = new BlockPos(12, 3, 12);
        var pos = h.absolutePos(center);
        var level = h.getLevel();
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            h.setBlock(center.offset(x, -1, z), Blocks.POLISHED_ANDESITE);
            for (int y = 0; y <= 4; y++) h.setBlock(center.offset(x, y, z), Blocks.AIR);
        }
        h.setBlock(center, BlockRegister.HORSE_GIN.get());
        var gin = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
        var origin = Vec3.atBottomCenterOf(pos);
        var start = origin.add(gin.sweepRadius(), 0, 0);
        var cow = java.util.Objects.requireNonNull(EntityType.COW.create(level));
        cow.setPersistenceRequired();
        cow.moveTo(start.x, start.y, start.z, 0, 0);
        cow.setNoAi(true);
        h.assertTrue(level.addFreshEntity(cow), "Worker spawn rejected");
        h.startSequence().thenWaitUntil(() ->
                h.assertTrue(level.getEntity(cow.getUUID()) == cow, "Worker must be natively loaded"))
                .thenExecute(() -> {
                    try {
                        cow.setNoAi(false);
                        var wall = center.offset(3, 3, 0);
                        var worker = WorkerResolver.resolve(cow, "createhorsepower:horse_gin");
                        h.assertTrue(worker.isValid(), "Cow must be a valid real worker");
                        for (var mode : new AttachmentMode[]{AttachmentMode.VANILLA_LEASH, AttachmentMode.HARNESS}) {
                            h.setBlock(wall, Blocks.STONE);
                            cow.setPos(start.x, start.y, start.z);
                            // This is a real previously idle tick, with only
                            // the base inspected and no rigid yoke transition.
                            h.assertTrue(gin.occupied() == 0, "Expected an empty Gin");
                            gin.tick();
                            h.assertTrue(gin.ginGeometry().rigidYokeMask() == 0
                                            && !gin.statusLine().contains("Sweep obstructed"),
                                    "Idle base-only inspection must not already witness the overhead obstruction");
                            var arm = gin.engine();
                            if (mode == AttachmentMode.VANILLA_LEASH) {
                                cow.setLeashedTo(net.minecraft.world.entity.decoration.LeashFenceKnotEntity.getOrCreateKnot(level,pos),false);
                                arm.attachWorker(cow, worker);
                            } else {
                                var stack = new ItemStack(BlockRegister.HARNESS.get());
                                var profile = net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.resolve(stack).orElseThrow();
                                arm.attachWorker(cow, worker, profile, stack, false);
                            }
                            h.assertTrue(arm.isAssignedWorker(cow.getUUID()) && gin.occupied() == 1
                                            && gin.ginGeometry().rigidYokeMask() == 0
                                            && !cow.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(h.absolutePos(wall))),
                                    "First worker must attach with nonrigid equipment and a clear body route");
                            var before = cow.position();
                            var beforeTag = new CompoundTag();
                            arm.write(beforeTag,false);
                            gin.tick();
                            var afterTag = new CompoundTag();
                            arm.write(afterTag,false);
                            h.assertTrue(!arm.isWorking() && arm.isWorkerResolved() && arm.isAssignedWorker(cow.getUUID())
                                            && gin.statusLine().contains("Sweep obstructed")
                                            && gin.getGeneratedSpeed() == 0 && gin.calculateAddedStressCapacity() == 0
                                            && cow.position().distanceToSqr(before) < 1e-8
                                            && afterTag.getInt("WorkTicks") == beforeTag.getInt("WorkTicks"),
                                    "First occupied tick must not move, spend work, or generate through blocked sweep: " + mode);
                            h.setBlock(wall, Blocks.AIR);
                            for (int n=0; n<12; n++) gin.tick();
                            h.assertTrue(arm.isWorking() && arm.isAssignedWorker(cow.getUUID())
                                            && gin.getGeneratedSpeed() != 0 && gin.calculateAddedStressCapacity() > 0
                                            && cow.position().distanceToSqr(before) > 1e-8,
                                    "Clearing overhead obstruction must restore the same worker: " + mode);
                            arm.detachWorker(true);
                        }
                        // A clear first attachment after another empty tick may
                        // start on that first occupied tick (no artificial delay).
                        cow.setPos(start.x, start.y, start.z);
                        gin.tick();
                        var arm = gin.engine();
                        cow.setLeashedTo(net.minecraft.world.entity.decoration.LeashFenceKnotEntity.getOrCreateKnot(level,pos),false);
                        arm.attachWorker(cow, worker);
                        var before = cow.position();
                        gin.tick();
                        h.assertTrue(arm.isWorking() && gin.getGeneratedSpeed() != 0
                                        && gin.calculateAddedStressCapacity() > 0
                                        && cow.position().distanceToSqr(before) > 1e-8,
                                "First clear attachment must still start immediately");
                        com.mojang.logging.LogUtils.getLogger().info("CHP_FIRST_WORKER_CLEARANCE lead=blocked harness=blocked restored=true clear_first_tick=true");
                    } finally {
                        h.setBlock(center, Blocks.AIR);
                        cow.discard();
                    }
                    h.succeed();
                });
    }

    /** Actual short-worker power, changing rigid geometry and a non-integral rules radius. */
    public static void lowerSweepClearance(GameTestHelper h) {
        var center = new BlockPos(12, 3, 12);
        var pos = h.absolutePos(center);
        var level = h.getLevel();
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            h.setBlock(center.offset(x, -1, z), Blocks.POLISHED_ANDESITE);
            for (int y = 0; y <= 4; y++) h.setBlock(center.offset(x, y, z), Blocks.AIR);
        }
        h.setBlock(center, BlockRegister.HORSE_GIN.get());
        var gin = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(gin != null, "Gin controller missing");
        var cow = java.util.Objects.requireNonNull(EntityType.COW.create(level));
        var origin = Vec3.atBottomCenterOf(pos);
        cow.setPersistenceRequired();
        cow.moveTo(origin.x + 4.625, origin.y, origin.z, 0, 0);
        cow.setNoAi(true);
        h.assertTrue(level.addFreshEntity(cow), "Worker spawn rejected");
        h.startSequence().thenWaitUntil(() ->
                h.assertTrue(level.getEntity(cow.getUUID()) == cow, "Worker must be natively loaded"))
                .thenExecute(() -> {
                    try {
                        var current = MachineRules.class.getDeclaredField("current");
                        current.setAccessible(true);
                        var original = current.get(null);
                        try {
                            reload(h, 4.625f);
                            cow.setNoAi(false);
                            var arm = gin.engine();
                            var worker = WorkerResolver.resolve(cow, "createhorsepower:horse_gin");
                            h.assertTrue(worker.isValid() && cow.getBbHeight() < 2, "Expected a valid short worker");
                            var harness = new ItemStack(BlockRegister.HARNESS.get());
                            var harnessProfile = net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.resolve(harness).orElseThrow();
                            arm.attachWorker(cow, worker, harnessProfile, harness, false);
                            gin.tick();
                            h.assertTrue(arm.isWorking() && gin.getGeneratedSpeed() != 0, "Harness should generate: " + arm.details());

                            // At the east orientation, this cell intersects the
                            // bottom of the beam's metal tip, not the short cow.
                            cow.setPos(origin.x + 4.625, origin.y, origin.z);
                            var tipCell = center.offset(5, 2, 0);
                            var tipBox = new net.minecraft.world.phys.AABB(h.absolutePos(tipCell));
                            h.assertTrue(!gin.ginGeometry().collisions(tipBox, pos).isEmpty()
                                            && !cow.getBoundingBox().intersects(tipBox),
                                    "Native tip fixture must intersect only rigid geometry");
                            h.setBlock(tipCell, Blocks.STONE);
                            for (int n = 0; n < 12; n++) gin.tick();
                            h.assertTrue(!arm.isWorking() && gin.getGeneratedSpeed() == 0
                                            && gin.statusLine().contains("Sweep obstructed"),
                                    "Tip obstruction must stop harness power, even below the beam deck");
                            h.setBlock(tipCell, Blocks.AIR);
                            for (int n = 0; n < 12; n++) gin.tick();
                            h.assertTrue(arm.isWorking() && gin.getGeneratedSpeed() != 0,
                                    "Removing tip obstruction must restore the same worker");

                            // A cell slightly closer to the hub is hit by the
                            // fitted yoke only, not the metal tip.
                            cow.setPos(origin.x + 4.625, origin.y, origin.z);
                            var yokeCell = center.offset(4, 2, 0);
                            var yokeBox = new net.minecraft.world.phys.AABB(h.absolutePos(yokeCell));
                            h.assertTrue(gin.ginGeometry().collisions(yokeBox, pos).isEmpty(),
                                    "Yoke-only cell must not intersect unyoked native geometry");
                            h.setBlock(yokeCell, Blocks.STONE);
                            for (int n = 0; n < 12; n++) gin.tick();
                            h.assertTrue(arm.isWorking() && gin.getGeneratedSpeed() != 0,
                                    "Harness needs no extra rigid yoke clearance");

                            arm.detachWorker(true);
                            cow.setPos(origin.x + 4.625, origin.y, origin.z);
                            var yoke = new ItemStack(BlockRegister.YOKE.get());
                            var yokeProfile = net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.resolve(yoke).orElseThrow();
                            arm.attachWorker(cow, worker, yokeProfile, yoke, false);
                            h.assertTrue(arm.isAssignedWorker(cow.getUUID())
                                            && gin.ginGeometry().rigidYokeMask() == 1
                                            && !gin.ginGeometry().collisions(yokeBox, pos).isEmpty()
                                            && !cow.getBoundingBox().intersects(yokeBox),
                                    "Equipped yoke must physically overlap the obstructed lower cell");
                            var before = cow.position();
                            gin.tick();
                            h.assertTrue(!arm.isWorking() && gin.getGeneratedSpeed() == 0
                                            && gin.statusLine().contains("Sweep obstructed")
                                            && arm.isAssignedWorker(cow.getUUID())
                                            && cow.position().distanceToSqr(before) < 1e-8,
                                    "New rigid yoke must immediately stop before movement, without detaching");

                            h.setBlock(yokeCell, Blocks.AIR);
                            for (int n = 0; n < 12; n++) gin.tick();
                            h.assertTrue(arm.isWorking() && gin.getGeneratedSpeed() != 0,
                                    "Removing yoke obstruction must restore original attached worker");
                            var rotatedCell = center.offset(5, 2, 2);
                            h.setBlock(rotatedCell, Blocks.STONE);
                            for (int n = 0; n < 12; n++) gin.tick();
                            h.assertTrue(!arm.isWorking() && gin.getGeneratedSpeed() == 0
                                            && gin.statusLine().contains("Sweep obstructed"),
                                    "Full rotation must inspect off-axis yoke-only cells");
                            h.setBlock(rotatedCell, Blocks.AIR);
                            for (int n = 0; n < 12; n++) gin.tick();
                            h.assertTrue(arm.isWorking() && gin.getGeneratedSpeed() != 0
                                            && gin.occupied() == 1,
                                    "Rotated obstruction recovery must preserve reservation and output");
                        } finally {
                            current.set(null, original);
                            h.setBlock(center, Blocks.AIR);
                            cow.discard();
                        }
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException("Cannot isolate temporary machine rules", e);
                    }
                    h.succeed();
                });
    }

}
