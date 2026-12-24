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
}
