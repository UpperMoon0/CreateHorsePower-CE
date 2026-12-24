package net.steampn.createhorsepower.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.content.crank.RedstoneMode;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

final class GinControlScenario {
    private GinControlScenario() {}

    static void controls(GameTestHelper h) {
        var center = new BlockPos(12, 3, 12);
        var level = h.getLevel();
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            h.setBlock(center.offset(x, -1, z), Blocks.STONE_BRICKS);
            for (int y = 0; y <= 4; y++) h.setBlock(center.offset(x, y, z), Blocks.AIR);
        }
        h.setBlock(center.below(), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        h.setBlock(center, BlockRegister.HORSE_GIN.get());
        var pos = h.absolutePos(center);
        var gin = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(gin.getRedstoneMode() == CHPApi.config().defaultRedstoneMode(), "New Gin ignored configured default redstone mode");
        gin.setRedstoneMode(RedstoneMode.HIGH_STOPS);
        assertMode(h, gin, RedstoneMode.HIGH_STOPS);
        h.setBlock(center.south(), AllBlocks.DISPLAY_LINK.getDefaultState().setValue(DisplayLinkBlock.FACING, Direction.SOUTH));
        h.setBlock(center.east(), Blocks.COMPARATOR.defaultBlockState().setValue(DiodeBlock.FACING, Direction.WEST));
        var comparator = (ComparatorBlockEntity)level.getBlockEntity(pos.east());
        var receiver = (KineticBlockEntity)level.getBlockEntity(pos.below());
        var link = (DisplayLinkBlockEntity)level.getBlockEntity(pos.south());
        var context = new DisplayLinkContext(level, link);
        var source = DisplaySource.get(CHPApi.modId("animal_power"));
        var display = new DisplayTargetStats(10, 100, null);
        h.assertTrue(source != null && DisplaySource.getAll(level, pos).contains(source)
                && context.getSourceBlockEntity() == gin, "Actual Create Display Link cannot read adjacent Gin");
        h.assertTrue(source.provideText(context, display).get(0).getString().contains("0/4"), "Display omitted empty Gin");
        var knot = LeashFenceKnotEntity.getOrCreateKnot(level, pos);
        var horse = h.spawn(EntityType.HORSE, center.east(4));
        horse.setTamed(true);
        horse.setPos(pos.getX() + 5, pos.getY(), pos.getZ() + .5);
        horse.setLeashedTo(knot, false);
        var arm = gin.nearestVacantArm(horse);
        arm.attachWorker(horse, WorkerResolver.resolve(horse, arm.machinePolicy().id().toString()));
        var cow = h.spawn(EntityType.COW, center.south(4));
        cow.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 5);
        cow.setLeashedTo(knot, false);
        var other = gin.nearestVacantArm(cow);
        other.attachWorker(cow, WorkerResolver.resolve(cow, other.machinePolicy().id().toString()));
        h.startSequence().thenWaitUntil(() -> {
            working(h, gin, receiver, comparator, arm, other);
            h.assertTrue(!level.hasNeighborSignal(pos), "Fixture unexpectedly powered");
            h.assertTrue(source.provideText(context, display).get(0).getString().contains("2/4"), "Display omitted active team");
        }).thenExecute(() -> h.setBlock(center.north(), Blocks.REDSTONE_TORCH)).thenWaitUntil(() -> {
            h.assertTrue(level.hasNeighborSignal(pos), "Actual torch did not power Gin");
            stopped(h, gin, receiver, comparator, arm, other);
        }).thenExecute(() -> {
            h.assertTrue(gin.cycleRedstoneMode() == RedstoneMode.HIGH_RUNS, "Incorrect wrench cycle");
            assertMode(h, gin, RedstoneMode.HIGH_RUNS);
        }).thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> h.setBlock(center.north(), Blocks.AIR))
        .thenWaitUntil(() -> stopped(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> {
            h.assertTrue(gin.cycleRedstoneMode() == RedstoneMode.IGNORE, "Incorrect wrench cycle");
            assertMode(h, gin, RedstoneMode.IGNORE);
        }).thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> h.setBlock(center.north(), Blocks.REDSTONE_TORCH))
        .thenWaitUntil(() -> {
            h.assertTrue(level.hasNeighborSignal(pos), "Actual torch did not power Gin");
            working(h, gin, receiver, comparator, arm, other);
        }).thenExecute(() -> {
            // Real solids still obstruct the crown even in IGNORE mode.
            h.setBlock(center.west(), Blocks.STONE);
        }).thenWaitUntil(() -> {
            h.assertTrue(gin.getGeneratedSpeed() == 0 && receiver.getSpeed() == 0 && comparator.getOutputSignal() == 0,
                    "Side controls exception accidentally permits real crown obstruction");
        }).thenExecute(() -> h.setBlock(center.west(), Blocks.AIR))
        .thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> {
            h.setBlock(center.south(), AllBlocks.DISPLAY_LINK.getDefaultState().setValue(DisplayLinkBlock.FACING, Direction.NORTH));
        }).thenWaitUntil(() -> h.assertTrue(gin.getGeneratedSpeed() == 0 && receiver.getSpeed() == 0,
                "Display Link not facing Gin must remain a crown obstruction"))
        .thenExecute(() -> h.setBlock(center.south(), AllBlocks.DISPLAY_LINK.getDefaultState().setValue(DisplayLinkBlock.FACING, Direction.SOUTH)))
        .thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> {
            h.assertTrue(gin.cycleRedstoneMode() == RedstoneMode.HIGH_STOPS, "Incorrect wraparound");
            assertMode(h, gin, RedstoneMode.HIGH_STOPS);
            // A persisted/controller mode must prevail over any stale child mode.
            CompoundTag saved = new CompoundTag();
            gin.writeArms(saved, false);
            saved.getCompound("Sweep2").putString("RedstoneMode", "ignore");
            var restored = (AbstractHorseCrankBlockEntity)gin.getType().create(pos, level.getBlockState(pos));
            restored.readArms(saved, false);
            assertMode(h, restored, RedstoneMode.HIGH_STOPS);
        }).thenWaitUntil(() -> stopped(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> {
            // Immediately repair a positively re-leashed stale sweep without
            // detaching a second live sweep or erasing an unavailable reservation.
            var absent = gin.vacantArm();
            var absentId = java.util.UUID.randomUUID();
            absent.setWorkerUuidForTesting(absentId);
            var foreign = LeashFenceKnotEntity.getOrCreateKnot(level, pos.offset(0, 0, 6));
            horse.setLeashedTo(foreign, true);
            h.assertTrue(HorseCrankInteractions.repairStaleAssignmentBeforeAttach(level, pos, level.getBlockState(pos)),
                    "Loaded stale Gin sweep did not repair immediately");
            h.assertTrue(arm.getWorkerUuid() == null && other.getWorkerUuid().equals(cow.getUUID())
                    && absent.getWorkerUuid().equals(absentId) && gin.occupied() == 2,
                    "Stale repair erased a different live or unavailable sweep");
            h.assertTrue(horse.getLeashHolder() == foreign && cow.getLeashHolder() == knot && knot.isAlive(),
                    "Stale Gin repair disturbed a foreign or shared live leash");
            absent.setWorkerUuidForTesting(null);
        }).thenSucceed();
    }

    private static void assertMode(GameTestHelper h, AbstractHorseCrankBlockEntity gin, RedstoneMode mode) {
        h.assertTrue(gin.getRedstoneMode() == mode, "Controller mode mismatch");
        h.assertTrue(gin.diagnosticArms().stream().allMatch(arm -> arm.getRedstoneMode() == mode), "Sweep modes diverged");
        CompoundTag saved = new CompoundTag();
        gin.writeArms(saved, false);
        h.assertTrue(saved.getString("RedstoneMode").equals(mode.getSerializedName()), "Controller mode missing from save");
        for (int i=1; i<4; i++) h.assertTrue(saved.getCompound("Sweep"+i).getString("RedstoneMode").equals(mode.getSerializedName()), "Sweep mode missing from save");
    }

    private static void working(GameTestHelper h, AbstractHorseCrankBlockEntity gin, KineticBlockEntity receiver,
                                ComparatorBlockEntity comparator, net.steampn.createhorsepower.blocks.crank.HorseCrankEngine first,
                                net.steampn.createhorsepower.blocks.crank.HorseCrankEngine second) {
        h.assertTrue(gin.occupied() == 2 && !gin.isStoppedByRedstone() && first.isWorking() && second.isWorking()
                && gin.getGeneratedSpeed() != 0 && receiver.getSpeed() != 0 && gin.getMachineStress() > 0,
                "Both sweep workers must drive the real Create shaft after controller enable: " + gin.statusLine());
        h.assertTrue(Math.abs(gin.getEfficiencyPercent() - (first.getEfficiencyPercent() + second.getEfficiencyPercent())/2) < .01f,
                "Gin efficiency must aggregate participating arms");
        int expected = HorseCrankInteractions.comparatorOutput(gin, "efficiency");
        h.assertTrue(expected > 0 && comparator.getOutputSignal() == expected, "Physical comparator did not reflect live aggregate efficiency");
        h.assertTrue(HorseCrankInteractions.comparatorOutput(gin, "workers") == 2
                && HorseCrankInteractions.comparatorOutput(gin, "working") == 15
                && HorseCrankInteractions.comparatorOutput(gin, "rpm") == Math.min(15, Math.round(Math.abs(gin.getGeneratedSpeed())))
                && HorseCrankInteractions.comparatorOutput(gin, "rest") == 0, "Aggregate comparator mode mismatch");
    }

    private static void stopped(GameTestHelper h, AbstractHorseCrankBlockEntity gin, KineticBlockEntity receiver,
                                ComparatorBlockEntity comparator, net.steampn.createhorsepower.blocks.crank.HorseCrankEngine first,
                                net.steampn.createhorsepower.blocks.crank.HorseCrankEngine second) {
        h.assertTrue(gin.occupied() == 2 && gin.isStoppedByRedstone() && !first.isWorking() && !second.isWorking()
                && gin.getGeneratedSpeed() == 0 && receiver.getSpeed() == 0 && gin.getMachineStress() == 0,
                "Redstone failed to stop both arms and the real Create shaft");
        h.assertTrue(comparator.getOutputSignal() == 0 && HorseCrankInteractions.comparatorOutput(gin, "working") == 0
                && HorseCrankInteractions.comparatorOutput(gin, "rpm") == 0
                && HorseCrankInteractions.comparatorOutput(gin, "workers") == 2,
                "Stopped Gin comparator modes lost reserved workers or retained generation");
    }
}
