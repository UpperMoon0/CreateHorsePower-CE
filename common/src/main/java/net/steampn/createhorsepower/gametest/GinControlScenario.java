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
import net.steampn.createhorsepower.blocks.crank.GinPerimeter;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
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
        h.assertTrue(GinStructure.ensure(level, pos).isEmpty(), "Gin structure not ready");
        // Read every physical outer input independently, including corner faces.
        // The hub's old six-adjacent positions are now internal and never sampled.
        for (var port : GinPerimeter.ports()) {
            BlockPos external = port.external(center);
            BlockPos part = port.part(pos);
            h.assertTrue(pos.equals(GinStructure.owner(level, part)), "Outer face is not a structural proxy");
            h.setBlock(external, Blocks.REDSTONE_BLOCK);
            h.assertTrue(GinPerimeter.hasSignal(level, pos), "Missing outer redstone input: " + external);
            h.setBlock(external, Blocks.AIR);
            h.assertTrue(!GinPerimeter.hasSignal(level, pos), "Outer input remained powered: " + external);
        }
        // A real powered conductor is a valid input even when the external
        // solid would independently obstruct operation. The probe must read
        // the lever's strong signal through the conductor, then clear it.
        h.setBlock(center.north(2), Blocks.STONE);
        h.setBlock(center.north(3), Blocks.LEVER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.WALL)
                .setValue(net.minecraft.world.level.block.LeverBlock.FACING, Direction.NORTH)
                .setValue(net.minecraft.world.level.block.LeverBlock.POWERED, true));
        h.assertTrue(level.getSignal(pos.north(2), Direction.NORTH) > 0 && GinPerimeter.hasSignal(level, pos),
                "Vanilla strong-powered outer conductor was not sampled");
        h.setBlock(center.north(3), Blocks.AIR);
        h.assertTrue(!GinPerimeter.hasSignal(level, pos), "Conductor retained a removed strong signal");
        h.setBlock(center.north(2), Blocks.AIR);
        h.setBlock(center.above(), Blocks.REDSTONE_BLOCK);
        h.assertTrue(level.hasNeighborSignal(pos) && !GinPerimeter.hasSignal(level, pos),
                "Hub-only vertical signal leaked into the horizontal perimeter");
        h.setBlock(center.above(), Blocks.AIR);

        var comparators = new java.util.EnumMap<Direction, BlockPos>(Direction.class);
        var displays = new java.util.EnumMap<Direction, BlockPos>(Direction.class);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var cmp = center.relative(side, 2);
            var readout = cmp.relative(side.getClockWise());
            h.setBlock(cmp, Blocks.COMPARATOR.defaultBlockState().setValue(DiodeBlock.FACING, side.getOpposite()));
            h.setBlock(readout, AllBlocks.DISPLAY_LINK.getDefaultState().setValue(DisplayLinkBlock.FACING, side));
            comparators.put(side, cmp);
            displays.put(side, readout);
        }
        var primaryDisplay = displays.get(Direction.SOUTH);
        var comparator = (ComparatorBlockEntity)level.getBlockEntity(pos.east(2));
        var receiver = (KineticBlockEntity)level.getBlockEntity(pos.below());
        var link = (DisplayLinkBlockEntity)level.getBlockEntity(h.absolutePos(primaryDisplay));
        var context = new DisplayLinkContext(level, link);
        var source = DisplaySource.get(CHPApi.modId("animal_power"));
        var display = new DisplayTargetStats(10, 100, null);
        h.assertTrue(source != null && DisplaySource.getAll(level, context.getSourcePos()).contains(source)
                && pos.equals(GinStructure.owner(level, context.getSourcePos())),
                "Actual Create Display Link cannot discover the Gin source through its perimeter proxy");
        h.assertTrue(context.getSourceBlockEntity() == null,
                "Perimeter proxy unexpectedly owns a duplicate block entity");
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
        java.util.function.IntSupplier nearbyGins = () -> level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(pos).inflate(2),
                    item -> item.getItem().is(BlockRegister.HORSE_GIN.get().asItem())).stream()
                    .mapToInt(item -> item.getItem().getCount()).sum();
        var beforeBreak = new java.util.concurrent.atomic.AtomicInteger();
        var sequence = h.startSequence().thenWaitUntil(() -> {
            working(h, gin, receiver, comparator, arm, other);
            h.assertTrue(!GinPerimeter.hasSignal(level, pos), "Gin comparator output feeds its own controller");
            h.assertTrue(source.provideText(context, display).get(0).getString().contains("2/4"), "Display omitted active team");
            int expected = HorseCrankInteractions.comparatorOutput(gin, "efficiency");
            for (var port : GinPerimeter.ports()) {
                var part = port.part(pos);
                var proxy = level.getBlockState(part);
                h.assertTrue(proxy.hasAnalogOutputSignal() && proxy.getAnalogOutputSignal(level, part) == expected,
                        "Proxy comparator value diverged");
                for (Direction dir : Direction.values()) {
                    h.assertTrue(proxy.getSignal(level, part, dir) == 0 && proxy.getDirectSignal(level, part, dir) == 0,
                            "Gin proxy unexpectedly emits weak or strong power");
                }
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                var readout = (ComparatorBlockEntity)level.getBlockEntity(h.absolutePos(comparators.get(side)));
                h.assertTrue(readout.getOutputSignal() == expected, "Comparator not reading " + side + " perimeter");
                var activeLink = (DisplayLinkBlockEntity)level.getBlockEntity(h.absolutePos(displays.get(side)));
                var activeContext = new DisplayLinkContext(level, activeLink);
                h.assertTrue(DisplaySource.getAll(level, activeContext.getSourcePos()).contains(source)
                        && activeContext.getSourceBlockEntity() == null
                        && source.provideText(activeContext, display).get(0).getString().contains("2/4"),
                        "Display not reading " + side + " perimeter");
            }
        }).thenExecute(() -> {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (side != Direction.EAST) h.setBlock(comparators.get(side), Blocks.AIR);
                if (side != Direction.SOUTH) h.setBlock(displays.get(side), Blocks.AIR);
            }
        });
        // Verify each cardinal side stops and restarts real kinetic output, not just a raw query.
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var control = center.relative(side, 2).relative(side.getCounterClockWise());
            sequence.thenExecute(() -> h.setBlock(control, Blocks.REDSTONE_BLOCK))
                    .thenWaitUntil(() -> stopped(h, gin, receiver, comparator, arm, other))
                    .thenExecute(() -> h.setBlock(control, Blocks.AIR))
                    .thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other));
        }
        sequence.thenExecute(() -> {
            h.setBlock(center.north(2), Blocks.REDSTONE_WIRE);
            h.setBlock(center.north(3), Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> {
            var wire = level.getBlockState(pos.north(2));
            h.assertTrue(wire.is(Blocks.REDSTONE_WIRE)
                    && wire.getValue(net.minecraft.world.level.block.RedStoneWireBlock.POWER) > 0
                    && GinPerimeter.hasSignal(level, pos),
                    "Live powered dust did not connect to a structural Gin input");
            stopped(h, gin, receiver, comparator, arm, other);
        }).thenExecute(() -> {
            h.setBlock(center.north(3), Blocks.AIR);
            h.setBlock(center.north(2), Blocks.AIR);
        }).thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other));
        sequence.thenExecute(() -> h.setBlock(center.north(2), Blocks.REDSTONE_TORCH)).thenWaitUntil(() -> {
            h.assertTrue(GinPerimeter.hasSignal(level, pos), "Actual outer torch did not power Gin");
            stopped(h, gin, receiver, comparator, arm, other);
        }).thenExecute(() -> {
            h.assertTrue(gin.cycleRedstoneMode() == RedstoneMode.HIGH_RUNS, "Incorrect wrench cycle");
            assertMode(h, gin, RedstoneMode.HIGH_RUNS);
        }).thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> h.setBlock(center.north(2), Blocks.AIR))
        .thenWaitUntil(() -> stopped(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> {
            h.assertTrue(gin.cycleRedstoneMode() == RedstoneMode.IGNORE, "Incorrect wrench cycle");
            assertMode(h, gin, RedstoneMode.IGNORE);
        }).thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> h.setBlock(center.north(2), Blocks.REDSTONE_TORCH))
        .thenWaitUntil(() -> {
            h.assertTrue(GinPerimeter.hasSignal(level, pos), "Actual outer torch did not power Gin");
            working(h, gin, receiver, comparator, arm, other);
        }).thenExecute(() -> {
            // Real solids still obstruct the crown even in IGNORE mode.
            h.setBlock(center.west(2), Blocks.STONE);
        }).thenWaitUntil(() -> {
            h.assertTrue(gin.getGeneratedSpeed() == 0 && receiver.getSpeed() == 0 && comparator.getOutputSignal() == 0,
                    "Side controls exception accidentally permits real crown obstruction");
        }).thenExecute(() -> h.setBlock(center.west(2), Blocks.AIR))
        .thenWaitUntil(() -> working(h, gin, receiver, comparator, arm, other))
        .thenExecute(() -> {
            h.setBlock(primaryDisplay, AllBlocks.DISPLAY_LINK.getDefaultState().setValue(DisplayLinkBlock.FACING, Direction.NORTH));
        }).thenWaitUntil(() -> {
            h.assertTrue(gin.getGeneratedSpeed() == 0 && receiver.getSpeed() == 0,
                    "Display Link not facing Gin must remain a crown obstruction");
            var wrongLink = (DisplayLinkBlockEntity)level.getBlockEntity(h.absolutePos(primaryDisplay));
            var wrong = new DisplayLinkContext(level, wrongLink);
            h.assertTrue(source.provideText(wrong, display).get(0).getString().isEmpty(),
                    "Wrong-facing Display Link retained the previous Gin's text");
        })
        .thenExecute(() -> h.setBlock(primaryDisplay, AllBlocks.DISPLAY_LINK.getDefaultState().setValue(DisplayLinkBlock.FACING, Direction.SOUTH)))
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
            gin.setRedstoneMode(RedstoneMode.IGNORE);
            h.setBlock(center.east(3), Blocks.REDSTONE_WIRE);
        }).thenWaitUntil(() -> {
            h.assertTrue(other.isWorking() && gin.getGeneratedSpeed() != 0
                    && comparator.getOutputSignal() > 0
                    && level.getBlockState(pos.east(3)).getValue(net.minecraft.world.level.block.RedStoneWireBlock.POWER) > 0,
                    "Powered comparator/dust witness was not established before Gin teardown");
        }).thenExecute(() -> {
            beforeBreak.set(nearbyGins.getAsInt());
            h.assertTrue(level.destroyBlock(pos, true), "Gin teardown failed");
        }).thenWaitUntil(() -> {
            h.assertTrue(level.getBlockState(pos).isAir() && receiver.getSpeed() == 0,
                    "Removed Gin retained kinetic output");
            for (BlockPos part : GinStructure.parts(pos))
                h.assertTrue(level.getBlockState(part).isAir(), "Removed Gin left a structural proxy");
            h.assertTrue(comparator.getOutputSignal() == 0
                            && level.getBlockState(pos.east(3)).getValue(net.minecraft.world.level.block.RedStoneWireBlock.POWER) == 0,
                    "Removing Gin must clear the already-powered comparator and downstream dust");
            h.assertTrue(nearbyGins.getAsInt() == beforeBreak.get() + 1,
                    "Powered Gin teardown must produce exactly one additional item");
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
