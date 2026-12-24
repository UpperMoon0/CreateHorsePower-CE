package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.crank.RedstoneMode;
import net.steampn.createhorsepower.content.machine.AnimalPowerMachinePolicy;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AnimalPowerEngineMigrationTest {

    @Test
    void legacySingleWorkerNbtMigratesIntoAssignmentListWithoutDataLoss() {
        UUID worker = UUID.randomUUID();
        BlockPos workerPos = new BlockPos(7, 65, -3);
        CompoundTag legacy = new CompoundTag();
        legacy.putUUID("WorkerUUID", worker);
        legacy.putLong("WorkerPos", workerPos.asLong());
        legacy.putFloat("WorkerRadius", 2.5f);
        legacy.putString("RedstoneMode", RedstoneMode.IGNORE.getSerializedName());

        ResourceLocation machineId = ResourceLocation.tryParse("createhorsepower:horse_crank");
        assertNotNull(machineId);
        AnimalPowerEngine engine = new AnimalPowerEngine(
                new FakeHost(),
                RedstoneMode.HIGH_STOPS,
                new AnimalPowerMachinePolicy(machineId, 1));

        engine.read(legacy, false);

        assertEquals(worker, engine.getWorkerUuid());
        assertTrue(engine.isAssignedWorker(worker));
        assertEquals(1, engine.assignments().entries().size());
        assertEquals(workerPos, engine.assignments().primary().lastKnownPos());
        assertEquals(AttachmentMode.VANILLA_LEASH, engine.attachmentMode());
        assertEquals("createhorsepower:legacy_vanilla_leash", engine.attachmentProfileId());
        assertEquals(RedstoneMode.IGNORE, engine.getRedstoneMode());

        CompoundTag migrated = new CompoundTag();
        engine.write(migrated, false);
        assertTrue(migrated.hasUUID("WorkerUUID"), "legacy single-worker key remains for backward compatibility");
        assertTrue(migrated.contains("AnimalPowerWorkers"), "migration must persist the bounded assignment container");
        assertEquals(worker, migrated.getUUID("WorkerUUID"));
    }

    @Test
    void reloadUsesCurrentScalarPositionInsteadOfStaleAttachmentPosition() {
        UUID worker = UUID.randomUUID();
        BlockPos original = new BlockPos(15, 65, 15);
        BlockPos current = new BlockPos(17, 65, 17);
        AnimalPowerEngine engine = new AnimalPowerEngine(new FakeHost(), RedstoneMode.IGNORE,
                new AnimalPowerMachinePolicy(ResourceLocation.tryParse("createhorsepower:horse_crank"), 1));
        CompoundTag saved = new CompoundTag();
        saved.putUUID("WorkerUUID", worker);
        saved.putLong("WorkerPos", current.asLong());
        engine.assignments().assign(worker, original);
        engine.assignments().write(saved);

        engine.read(saved, false);
        assertEquals(current, engine.assignments().primary().lastKnownPos(),
                "old assignment lists must not move the worker back across a chunk boundary");

        // Simulate a stale container to verify every write uses the engine's
        // authoritative location, not the original attachment-time position.
        engine.assignments().assign(worker, original);
        CompoundTag roundTrip = new CompoundTag();
        engine.write(roundTrip, false);
        assertEquals(current.asLong(), roundTrip.getLong("WorkerPos"));
        assertEquals(current.asLong(), roundTrip.getList("AnimalPowerWorkers", CompoundTag.TAG_COMPOUND)
                .getCompound(0).getLong("Pos"));
    }

    @Test
    void unrelatedScalarWorkerCannotOverrideAssignmentPosition() {
        UUID worker = UUID.randomUUID();
        BlockPos assigned = new BlockPos(17, 65, 17);
        AnimalPowerEngine engine = new AnimalPowerEngine(new FakeHost(), RedstoneMode.IGNORE,
                new AnimalPowerMachinePolicy(ResourceLocation.tryParse("createhorsepower:horse_crank"), 1));
        CompoundTag saved = new CompoundTag();
        saved.putUUID("WorkerUUID", UUID.randomUUID());
        saved.putLong("WorkerPos", BlockPos.ZERO.asLong());
        engine.assignments().assign(worker, assigned);
        engine.assignments().write(saved);

        engine.read(saved, false);
        assertEquals(worker, engine.getWorkerUuid());
        assertEquals(assigned, engine.assignments().primary().lastKnownPos());
    }

    @Test
    void attachmentFactorsRoundTripAndLegacySharedValuesFallbackWithoutMigrationDrift() {
        var engine = new AnimalPowerEngine(new FakeHost(), RedstoneMode.IGNORE,
                new AnimalPowerMachinePolicy(ResourceLocation.tryParse("createhorsepower:horse_crank"),1));
        var old = new CompoundTag();
        old.putFloat("AttachmentOutputMultiplier", 1.25f);
        engine.read(old,false);
        assertEquals(1.25f,engine.attachmentRpmMultiplier());
        assertEquals(1.25f,engine.attachmentStressMultiplier());
        var split = old.copy();
        split.putFloat("AttachmentRpmMultiplier",1f);
        split.putFloat("AttachmentStressMultiplier",1.1f);
        engine.read(split,false);
        assertEquals(1f,engine.attachmentRpmMultiplier());
        assertEquals(1.1f,engine.attachmentStressMultiplier());
        var saved=new CompoundTag();
        engine.write(saved,false);
        assertEquals(1.25f,saved.getFloat("AttachmentOutputMultiplier"));
        assertEquals(1f,saved.getFloat("AttachmentRpmMultiplier"));
        assertEquals(1.1f,saved.getFloat("AttachmentStressMultiplier"));
        engine.read(saved,true);
        assertEquals(1f,engine.attachmentRpmMultiplier());
        assertEquals(1.1f,engine.attachmentStressMultiplier());
        var invalid = old.copy();
        invalid.putFloat("AttachmentRpmMultiplier",Float.NaN);
        invalid.putFloat("AttachmentStressMultiplier",0f);
        engine.read(invalid,true);
        assertEquals(1.25f,engine.attachmentRpmMultiplier());
        assertEquals(1.25f,engine.attachmentStressMultiplier());
        engine.read(new CompoundTag(),true);
        assertEquals(1f,engine.attachmentRpmMultiplier());
        assertEquals(1f,engine.attachmentStressMultiplier());
    }

    @Test
    void multiWorkerPolicyFailsFastUntilLifecycleSemanticsExist() {
        ResourceLocation machineId = ResourceLocation.tryParse("createhorsepower:future_multi_worker_machine");
        assertNotNull(machineId);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                new AnimalPowerEngine(
                        new FakeHost(),
                        RedstoneMode.HIGH_STOPS,
                        new AnimalPowerMachinePolicy(machineId, 2)));

        assertTrue(error.getMessage().contains("exactly one active worker"));
    }

    private static final class FakeHost implements AnimalPowerEngine.Host {
        @Override public Level level() { return null; }
        @Override public BlockPos pos() { return BlockPos.ZERO; }
        @Override public BlockState blockState() { return null; }
        @Override public boolean hasWorkerProperty() { return false; }
        @Override public void setWorkerPresent(boolean present) {}
        @Override public void setBlockState(BlockState state) {}
        @Override public float theoreticalSpeed() { return 0.0f; }
        @Override public void refreshKinetic() {}
        @Override public void syncToClient() {}
        @Override public void markDirty() {}
        @Override public void clearKineticInfo() {}
        @Override public void requestSpeedUpdate() {}
        @Override public void setLastCapacityProvided(float capacity) {}
    }
}
