package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import static net.steampn.createhorsepower.gametest.HorsePowerGameScenarios.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankEngine;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.blocks.crank.WorkerActivityControl;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.blocks.crank.WorkerOrbitMovement;
import net.steampn.createhorsepower.blocks.crank.WorkerRecoveryQueue;
import net.steampn.createhorsepower.config.Config;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.content.stats.WorkerStats;
import net.steampn.createhorsepower.registry.BlockRegister;
import net.steampn.createhorsepower.registry.TileEntityRegister;
import net.steampn.createhorsepower.utils.CHPUtils;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Loader-level smoke test proving the crank registrations survive full server bootstrap. */
@GameTestHolder("minecraft")
@PrefixGameTestTemplate(false)
public final class HorsePowerGameTests {
    private HorsePowerGameTests() {}

    @GameTest(template = "kinetic_network", batch = "chp_gin_radius_reload", timeoutTicks = 100)
    public static void ginAttachmentRadiusReload(GameTestHelper helper) {
        net.steampn.createhorsepower.blocks.crank.GinRadiusReloadScenario.run(helper);
    }

    @GameTest(template = "kinetic_network", batch = "chp_harness_bonus_crank", timeoutTicks = 120)
    public static void harnessBoostsCrankStressOnly(GameTestHelper helper) {
        HarnessBonusScenario.run(helper, helper.makeMockPlayer(GameType.SURVIVAL), false);
    }

    @GameTest(template = "kinetic_network", batch = "chp_harness_bonus_gin", timeoutTicks = 120)
    public static void harnessBoostsGinStressOnly(GameTestHelper helper) {
        HarnessBonusScenario.run(helper, helper.makeMockPlayer(GameType.SURVIVAL), true);
    }

    @GameTest(template = "kinetic_network", batch = "chp_direct_equipment", timeoutTicks = 100)
    public static void directEquipmentSelection(GameTestHelper helper) {
        AttachmentSelectionScenario.run(helper, helper.makeMockPlayer(GameType.SURVIVAL), helper.makeMockPlayer(GameType.SURVIVAL));
    }

    @GameTest(template = "kinetic_network", batch = "chp_rejected_equipment_selection", timeoutTicks = 100)
    public static void repeatedRejectedEquipmentSelection(GameTestHelper helper) {
        AttachmentSelectionScenario.repeatedRejected(helper, helper.makeMockPlayer(GameType.SURVIVAL), helper.makeMockPlayer(GameType.SURVIVAL));
    }

    @GameTest(template = "kinetic_network", batch = "chp_direct_equipment_protection", timeoutTicks = 100)
    public static void directEquipmentHonorsNativeProtection(GameTestHelper helper) {
        var player=helper.makeMockPlayer(GameType.SURVIVAL);
        var guard=new EquipmentSelectionGuard(player);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(guard);
        try {
            AttachmentSelectionScenario.protectedSelection(helper,player,mode->guard.phase=mode,
                    (actor,cow)->net.neoforged.neoforge.common.CommonHooks.onInteractEntityAt(actor,cow,
                            net.minecraft.world.phys.Vec3.ZERO,net.minecraft.world.InteractionHand.MAIN_HAND));
            helper.assertTrue(guard.generalLow==2 && guard.specificLow==2
                            && guard.generalFinal==3 && guard.specificFinal==3,
                    "Each native hook must post only one event, LOW denial must see uncancelled event, final listeners must see canceled events");
            helper.succeed();
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(guard);
        }
    }

    public static final class EquipmentSelectionGuard {
        final net.minecraft.world.entity.player.Player player;
        int phase, generalLow, specificLow, generalFinal, specificFinal;
        EquipmentSelectionGuard(net.minecraft.world.entity.player.Player player) { this.player=player; }

        @net.neoforged.bus.api.SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.NORMAL)
        public void earlyGeneral(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) {
            if (e.getEntity()==player && phase==1) {
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
        }
        @net.neoforged.bus.api.SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOW)
        public void lowGeneral(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) {
            if (e.getEntity()!=player) return;
            generalLow++;
            if (phase==0) {
                e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
                e.setCanceled(true);
            }
        }
        @net.neoforged.bus.api.SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOWEST,receiveCanceled=true)
        public void finalGeneral(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) {
            if (e.getEntity()!=player) return;
            generalFinal++;
            if (phase==1 && e.isCanceled()) {
                e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            }
        }

        @net.neoforged.bus.api.SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.NORMAL)
        public void earlySpecific(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific e) {
            if (e.getEntity()==player && phase==1) {
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
        }
        @net.neoforged.bus.api.SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOW)
        public void lowSpecific(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific e) {
            if (e.getEntity()!=player) return;
            specificLow++;
            if (phase==0) {
                e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
                e.setCanceled(true);
            }
        }
        @net.neoforged.bus.api.SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOWEST,receiveCanceled=true)
        public void finalSpecific(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific e) {
            if (e.getEntity()!=player) return;
            specificFinal++;
            if (phase==1 && e.isCanceled()) {
                e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            }
        }

    }

    @GameTest(template = "kinetic_network", batch = "chp_dirt_track", timeoutTicks = 240)
    public static void crankCrossesPathEdgeWithOneCow(GameTestHelper helper) {
        CrankLeashScenario.dirtTrack(helper, helper.makeMockPlayer(GameType.SURVIVAL));
    }

    @GameTest(template = "kinetic_network", batch = "chp_gin", timeoutTicks = 180)
    public static void independentGinSweeps(GameTestHelper helper) {
        CrankLeashScenario.team(helper, helper.makeMockPlayer(GameType.SURVIVAL));
    }

    @GameTest(template = "kinetic_network", batch = "chp_crank_knot", timeoutTicks = 180)
    public static void cowKeepsWorkingPastKnotSurvivalCheck(GameTestHelper helper) {
        CrankLeashScenario.run(helper, helper.makeMockPlayer(GameType.SURVIVAL));
    }

    /**
     * A single recognized tile can power an otherwise solid, walkable orbit
     * with appropriately low efficiency. An air hole must stop the crank and
     * must never become a horizontal teleport destination.
     */
    @GameTest(template = "kinetic_network", batch = "chp_air_gap_safe", timeoutTicks = 100)
    public static void safeMixedOrbitStopsAtAirGap(GameTestHelper helper) {
        HorsePowerGameScenarios.safeMixedOrbitStopsAtAirGap(helper);
    }

    /** A paved ring must accept workers starting next to the crank, not just on the ring. */
    @GameTest(template = "empty")
    public static void initialWorkerSnapSkipsUnpavedInteriorButValidatesLanding(GameTestHelper helper) {
        BlockPos crankPos = new BlockPos(4, 2, 4);
        clearOrbitHeadroom(helper, crankPos);
        BlockPos[] offsets = HorseCrankEngine.generateOffsetsForRadius(2.5f);
        for (BlockPos offset : offsets) {
            BlockPos floor = crankPos.offset(offset);
            helper.setBlock(floor, Blocks.STONE);
            // NeoForge's "empty" template includes invisible boundary barriers.
            // A real walking orbit needs two clear blocks above every floor tile.
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
        }
        helper.setBlock(crankPos.offset(offsets[0]), Blocks.ICE);
        assertWalkableRing(helper, crankPos, offsets);
        helper.setBlock(crankPos, BlockRegister.HORSE_CRANK.get());
        HorseCrankEngine engine = requireCrank(helper, crankPos).engine();
        Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(5, 2, 4));
        // Reconciliation requires a physical leash, not only a marker.
        LeashFenceKnotEntity knot = LeashFenceKnotEntity.getOrCreateKnot(
                helper.getLevel(), helper.absolutePos(crankPos));
        horse.setLeashedTo(knot, false);
        WorkerStats stats = new WorkerStats(
                16.0f, 32.0f, 2.5f,
                0.0f, WorkerStats.DEFAULT_SPEED_REF,
                0.0f, WorkerStats.DEFAULT_HEALTH_REF,
                false, false);
        WorkerResolver.ResolvedWorker profile = new WorkerResolver.ResolvedWorker(
                stats, 16.0f, 32.0f, 0.0f, 0.0f, true);
        engine.attachWorker(horse, profile);
        helper.assertTrue(engine.hasValidWorkingBlocks,
                "The ring is safe even though its interior is unpaved");
        double centerX = helper.absolutePos(crankPos).getX() + 0.5D;
        double centerZ = helper.absolutePos(crankPos).getZ() + 0.5D;
        helper.assertFalse(net.steampn.createhorsepower.content.path.PathEvaluator.supportsWorkerFootprint(
                        helper.getLevel(), centerX + 1.0D, horse.getY(), centerZ, horse.getBbWidth()),
                "The interior really is unpaved; this test must exercise onboarding");
        engine.afterHostTick();
        helper.assertTrue(engine.isWorking(), "A valid ring must start generating when a worker joins from inside");
        helper.assertTrue(engine.generatedSpeed() > 0.0f, "Crank must generate from the safe ring");
        helper.assertTrue(Math.abs(Math.hypot(horse.getX() - centerX, horse.getZ() - centerZ) - 2.5D)
                        < 0.005D, "The first movement must safely place the worker on the ring");
        double oldX = horse.getX();
        double oldZ = horse.getZ();
        engine.afterHostTick();
        helper.assertTrue(Math.hypot(horse.getX() - oldX, horse.getZ() - oldZ) > 0.0001D,
                "The next tick must walk tangentially instead of repeatedly failing a radial snap");

        // Recovery from outside the ring has the same safe-landing policy.
        // Spawn beyond the 2.5-block orbit but within the cleared fixture;
        // the template boundary past z=8 is an invisible solid barrier.
        Horse outer = helper.spawn(EntityType.HORSE, new BlockPos(4, 2, 7));
        WorkerOrbitMovement.Snapshot snap = WorkerOrbitMovement.moveToAngle(
                outer, centerX, centerZ, 2.5f, Math.PI / 2.0D, Math.PI / 2.0D + 0.01D);
        helper.assertTrue(snap.moved(), "A worker outside the ring should land safely on the track");
        helper.assertTrue(Math.abs(Math.hypot(outer.getX() - centerX, outer.getZ() - centerZ) - 2.5D)
                        < 0.005D, "Outside worker must land on the configured radius");
        engine.detachWorker(false);
        horse.discard();
        outer.discard();
        knot.discard();
        helper.succeed();
    }

    /** Tall panes and damaging blocks must never count as a safe horse floor. */
    @GameTest(template = "empty")
    public static void orbitalFloorRequiresFullSupportAndNoHazards(GameTestHelper helper) {
        HorsePowerGameScenarios.orbitalFloorRequiresFullSupportAndNoHazards(helper);
    }


    /** Test the world-facing evaluator, not only its math-only implementation. */
    @GameTest(template = "empty")
    public static void worldMixedRingPenalizesLegacyAndWorstBlockModes(GameTestHelper helper) {
        var original = CHPApi.config();
        var scripts = CHPApi.scripts();
        var detaches = CHPApi.deferredDetaches();
        var stacks = CHPApi.itemStacks();
        BlockPos center = new BlockPos(4, 2, 4);
        // This local physical ring also protects the shared empty template reservation.
        HorsePowerGameScenarios.assertOrbitFixtureReserved(helper, center);
        BlockPos[] offsets = HorseCrankEngine.generateOffsetsForRadius(2.5f);
        for (BlockPos offset : offsets) {
            BlockPos floor = center.offset(offset);
            helper.setBlock(floor, Blocks.STONE);
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
        }
        helper.setBlock(center.offset(offsets[0]), Blocks.ICE);
        try {
            for (net.steampn.createhorsepower.content.path.PathEvaluationMode mode :
                    new net.steampn.createhorsepower.content.path.PathEvaluationMode[] {
                        net.steampn.createhorsepower.content.path.PathEvaluationMode.LEGACY,
                        net.steampn.createhorsepower.content.path.PathEvaluationMode.WORST_BLOCK }) {
                Config policy = new Config() {
                    @Override public net.steampn.createhorsepower.content.path.PathEvaluationMode pathEvaluationMode() { return mode; }
                    @Override public double minimumPathCoverage() { return 0.0D; }
                };
                CHPApi.init(policy, scripts, net.minecraft.resources.ResourceLocation::fromNamespaceAndPath, detaches, stacks);
                var evaluated = net.steampn.createhorsepower.content.path.PathEvaluator.evaluate(
                        helper.getLevel(), helper.absolutePos(center), offsets);
                helper.assertTrue(evaluated.isValid(), "Walkable mixed ring invalid in " + mode);
                helper.assertTrue(evaluated.validBlocks() == 1, "Expected one recognized floor tile");
                if (mode == net.steampn.createhorsepower.content.path.PathEvaluationMode.WORST_BLOCK) {
                    helper.assertTrue(evaluated.speedMultiplier() == 0.0f,
                            "WORST_BLOCK must zero an unrecognized solid tile");
                    // Exercise the actual engine and user-visible goggles, not only evaluator math.
                    helper.setBlock(center, BlockRegister.HORSE_CRANK.get());
                    HorseCrankEngine zeroEngine = requireCrank(helper, center).engine();
                    Horse zeroWorker = helper.spawn(EntityType.HORSE, new BlockPos(5, 2, 4));
                    LeashFenceKnotEntity zeroKnot = LeashFenceKnotEntity.getOrCreateKnot(
                            helper.getLevel(), helper.absolutePos(center));
                    zeroWorker.setLeashedTo(zeroKnot, false);
                    WorkerStats zeroStats = new WorkerStats(
                            16.0f, 32.0f, 2.5f, 0.0f, WorkerStats.DEFAULT_SPEED_REF,
                            0.0f, WorkerStats.DEFAULT_HEALTH_REF, false, false);
                    zeroEngine.attachWorker(zeroWorker,
                            new WorkerResolver.ResolvedWorker(zeroStats, 16.0f, 32.0f, 0.0f, 0.0f, true));
                    helper.assertTrue(zeroEngine.hasZeroPathOutput(),
                            "WORST_BLOCK mixed walkable ring must expose its zero-output state");
                    java.util.List<net.minecraft.network.chat.Component> tooltip = new java.util.ArrayList<>();
                    zeroEngine.buildGoggleTooltip(tooltip);
                    helper.assertTrue(tooltip.stream().anyMatch(line ->
                                    line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                                            && translated.getKey().equals(
                                                    "tooltip.createhorsepower.goggles.status.zero_output_path")),
                            "Goggles must explain why a physically valid mixed ring produces no RPM");
                    zeroEngine.detachWorker(false);
                    zeroWorker.discard();
                    zeroKnot.discard();
                    helper.setBlock(center, Blocks.AIR);
                } else {
                    helper.assertTrue(evaluated.speedMultiplier() > 0.0f && evaluated.speedMultiplier() < 0.2f,
                            "LEGACY must scale by recognized coverage");
                }
            }
            Config strict = new Config() {
                @Override public double minimumPathCoverage() { return 1.0D; }
            };
            CHPApi.init(strict, scripts, net.minecraft.resources.ResourceLocation::fromNamespaceAndPath, detaches, stacks);
            helper.assertFalse(net.steampn.createhorsepower.content.path.PathEvaluator.evaluate(
                    helper.getLevel(), helper.absolutePos(center), offsets).isValid(),
                    "Persisted strict coverage must reject incomplete paths");
            helper.assertTrue(Math.abs(Config.MINIMUM_PATH_COVERAGE.getDefault()) < 1.0e-9D,
                    "Fresh server configurations must default to forgiving coverage");
        } finally {
            CHPApi.init(original, scripts, net.minecraft.resources.ResourceLocation::fromNamespaceAndPath, detaches, stacks);
        }
        helper.succeed();
    }

    /** A script forcing zero output must not be diagnosed as unsupported terrain. */
    @GameTest(template = "empty")
    public static void scriptedZeroRpmDoesNotBlameTerrain(GameTestHelper helper) {
        var originalConfig = CHPApi.config();
        var originalHooks = CHPApi.scripts();
        var detaches = CHPApi.deferredDetaches();
        var stacks = CHPApi.itemStacks();
        BlockPos center = new BlockPos(4, 2, 4);
        for (BlockPos offset : HorseCrankEngine.generateOffsetsForRadius(2.5f)) {
            BlockPos floor = center.offset(offset);
            helper.setBlock(floor, Blocks.ICE);
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
        }
        try {
            CHPApi.init(originalConfig, new net.steampn.createhorsepower.platform.ScriptHooks() {
                @Override public float[] firePathEvaluated(
                        BlockPos pos, net.minecraft.world.level.Level level,
                        net.steampn.createhorsepower.content.path.PathEvaluator.Result result) {
                    // This is a script override, not a poor or missing physical floor.
                    return new float[] {0.0f, result.stressMultiplier()};
                }
            }, net.minecraft.resources.ResourceLocation::fromNamespaceAndPath, detaches, stacks);
            helper.setBlock(center, BlockRegister.HORSE_CRANK.get());
            HorseCrankEngine engine = requireCrank(helper, center).engine();
            Horse worker = helper.spawn(EntityType.HORSE, new BlockPos(5, 2, 4));
            LeashFenceKnotEntity knot = LeashFenceKnotEntity.getOrCreateKnot(
                    helper.getLevel(), helper.absolutePos(center));
            worker.setLeashedTo(knot, false);
            WorkerStats stats = new WorkerStats(16.0f, 32.0f, 2.5f, 0.0f,
                    WorkerStats.DEFAULT_SPEED_REF, 0.0f, WorkerStats.DEFAULT_HEALTH_REF,
                    false, false);
            engine.attachWorker(worker,
                    new WorkerResolver.ResolvedWorker(stats, 16.0f, 32.0f, 0.0f, 0.0f, true));
            helper.assertTrue(engine.hasValidWorkingBlocks, "Ice ring must be safe");
            helper.assertFalse(engine.hasZeroPathOutput(),
                    "Scripted zero RPM is not caused by terrain");
            helper.assertTrue(engine.hasNonPathZeroOutput(),
                    "Scripted RPM suppression must have a distinct diagnostic");
            helper.assertTrue(engine.getEfficiencyPercent() > 0.0f,
                    "Path efficiency must reflect physical floor, not a script override");
            java.util.List<net.minecraft.network.chat.Component> tooltip = new java.util.ArrayList<>();
            engine.buildGoggleTooltip(tooltip);
            helper.assertTrue(tooltip.stream().anyMatch(line ->
                    line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                            && translated.getKey().equals(
                                    "tooltip.createhorsepower.goggles.status.zero_output_override")),
                    "Goggles should explain non-path zero RPM");
            helper.assertFalse(tooltip.stream().anyMatch(line ->
                    line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                            && translated.getKey().equals(
                                    "tooltip.createhorsepower.goggles.status.zero_output_path")),
                    "Goggles must not accuse terrain of script-driven zero RPM");
            CompoundTag clientPacket = new CompoundTag();
            engine.write(clientPacket, true);
            helper.assertFalse(clientPacket.getBoolean("ZeroOutputFromTerrain"),
                    "Sync diagnostics must retain the raw physical path source");
            engine.detachWorker(false);
            worker.discard();
            knot.discard();
        } finally {
            CHPApi.init(originalConfig, originalHooks, net.minecraft.resources.ResourceLocation::fromNamespaceAndPath,
                    detaches, stacks);
        }
        helper.succeed();
    }

    /** Initial crank penetration must not authorize passage through a separate wall. */
    @GameTest(template = "empty")
    public static void crankOverlapDoesNotBypassAdjacentWall(GameTestHelper helper) {
        HorsePowerGameScenarios.crankOverlapDoesNotBypassAdjacentWall(helper);
    }

    /** The middle of a teleport must collide even when both endpoints are clear. */
    @GameTest(template = "empty")
    public static void orbitMotionCannotTunnelThroughIntermediateWall(GameTestHelper helper) {
        HorsePowerGameScenarios.orbitMotionCannotTunnelThroughIntermediateWall(helper);
    }

    @GameTest(template = "empty")
    public static void wideWorkerRequiresFullFootprintFloor(GameTestHelper helper) {
        HorsePowerGameScenarios.wideWorkerRequiresFullFootprintFloor(helper);
    }

    /** NeoForge's empty GameTest template contains invisible barrier boundaries.
     * Clear the movement envelope without paving the deliberately unpaved center.
     */
    private static void clearOrbitHeadroom(GameTestHelper helper, BlockPos center) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                helper.setBlock(center.offset(dx, -1, dz), Blocks.AIR);
                helper.setBlock(center.offset(dx, 0, dz), Blocks.AIR);
                helper.setBlock(center.offset(dx, 1, dz), Blocks.AIR);
            }
        }
    }

    /** The built-in 28-tile ring must support an ordinary horse for the whole orbit. */
    @GameTest(template = "kinetic_network", batch = "chp_standard_horse_orbit")
    public static void standardHorseOrbitKeepsSupportAcrossFullLap(GameTestHelper helper) {
        BlockPos center = new BlockPos(12, 3, 12);
        HorsePowerGameScenarios.prepareReservedOrbitFixture(helper, center);
        for (BlockPos offset : HorseCrankEngine.generateOffsetsForRadius(2.5f)) {
            BlockPos floor = center.offset(offset);
            helper.setBlock(floor, Blocks.STONE);
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
        }
        helper.setBlock(center, BlockRegister.HORSE_CRANK.get());
        Horse horse = helper.spawn(EntityType.HORSE, center.offset(3, 0, 0));
        BlockPos worldCenter = helper.absolutePos(center);
        double x = worldCenter.getX() + 0.5D;
        double z = worldCenter.getZ() + 0.5D;
        double y = worldCenter.getY();
        horse.teleportTo(x + 2.5D, y, z);
        for (int angleIndex = 1; angleIndex <= 72; angleIndex++) {
            double oldAngle = (angleIndex - 1) * Math.PI / 36.0D;
            double newAngle = angleIndex * Math.PI / 36.0D;
            var step = WorkerOrbitMovement.moveToAngle(horse, x, z, 2.5f, oldAngle, newAngle);
            helper.assertTrue(Math.hypot(step.targetX() - step.actualX(),
                    step.targetZ() - step.actualZ()) < 1.0e-3D,
                    "Standard paved horse ring must remain traversable through angle " + angleIndex
                            + "; center=" + worldCenter + "; step=" + step);
        }
        // A wide animal requires substantially more support than the normal horse.
        double diagonal = Math.PI / 4.0D;
        helper.assertFalse(net.steampn.createhorsepower.content.path.PathEvaluator.supportsWorkerFootprint(
                helper.getLevel(), x + 2.5D * Math.cos(diagonal), y,
                z + 2.5D * Math.sin(diagonal), 2.2f),
                "Wide worker must not overhang a thin path ring without enough support");
        helper.setBlock(center.offset(3, -1, 0), Blocks.AIR);
        helper.assertFalse(net.steampn.createhorsepower.content.path.PathEvaluator.supportsWorkerFootprint(
                helper.getLevel(), x + 2.5D, y, z, horse.getBbWidth()),
                "Removing the directly supporting floor must stop the worker");
        horse.discard();
        helper.succeed();
    }

    @GameTest(template = "kinetic_network", batch = "chp_obstruction")
    public static void obstructedWorkerDoesNotPulseGeneration(GameTestHelper helper) {
        HorsePowerGameScenarios.obstructedWorkerDoesNotPulseGeneration(helper);
    }

    @GameTest(template = "empty")
    public static void freshDefaultPathConfigFallsThroughToBundledProfiles(GameTestHelper helper) {
        HorsePowerGameScenarios.freshDefaultPathConfigFallsThroughToBundledProfiles(helper);
    }

    @GameTest(template = "empty")
    public static void attachmentJsonParserFeedsRealItemResolution(GameTestHelper helper) {
        HorsePowerGameScenarios.attachmentJsonParserFeedsRealItemResolution(helper);
    }

    @GameTest(template = "empty")
    public static void sharedWorkerJsonAppliesMachineOverrideOnBothLoaders(GameTestHelper helper) {
        HorsePowerGameScenarios.sharedWorkerJsonAppliesMachineOverrideOnBothLoaders(helper);
    }

    @GameTest(template = "empty")
    public static void crankRegistrations(GameTestHelper helper) {
        HorsePowerGameScenarios.crankRegistrations(helper);
    }

    @GameTest(template = "empty")
    public static void nonHorseWorkerUsesSameOrbitControl(GameTestHelper helper) {
        HorsePowerGameScenarios.nonHorseWorkerUsesSameOrbitControl(helper);
    }

    @GameTest(template = "empty")
    public static void workerOrbitFacesMovement(GameTestHelper helper) {
        HorsePowerGameScenarios.workerOrbitFacesMovement(helper);
    }

    /**
     * A worker is acquired by crank A, then crank A is removed (its local
     * ownership record is gone) and the marker is recovered purely from the
     * mob's persistent data. After recovery, an ordinary AI-enabled mob must
     * be back to NoAI=false.
     */
    @GameTest(template = "empty")
    public static void strandedWorkerAiIsRecoveredFromMarker(GameTestHelper helper) {
        HorsePowerGameScenarios.strandedWorkerAiIsRecoveredFromMarker(helper);
    }

    /**
     * A worker that was already NoAI=true before the crank touched it must
     * stay that way after both the fast-path release and the marker-only
     * recovery path.
     */
    @GameTest(template = "empty")
    public static void preexistingNoAiSurvivesMarkerRecovery(GameTestHelper helper) {
        HorsePowerGameScenarios.preexistingNoAiSurvivesMarkerRecovery(helper);
    }

    /**
     * If a worker was already under the control of a different crank that
     * later disappeared, the next attach to a fresh crank must clear the
     * stale marker before issuing its own acquisition, so the worker ends up
     * in the correct NoAI state (true) and the new crank ends up owning the
     * suppression.
     */
    @GameTest(template = "empty")
    public static void reassignmentClearsStaleMarker(GameTestHelper helper) {
        HorsePowerGameScenarios.reassignmentClearsStaleMarker(helper);
    }

    @GameTest(template = "empty")
    public static void noMarkerMeansNothingToRelease(GameTestHelper helper) {
        HorsePowerGameScenarios.noMarkerMeansNothingToRelease(helper);
    }

    /**
     * Two consecutive {@link WorkerActivityControl#acquire} calls from the
     * same crank must preserve the worker's original {@code NoAI} state.
     * The previous implementation overwrote {@code PreviousNoAi} with the
     * mob's current {@code NoAI} (which is {@code true} after the first
     * acquire), losing the original baseline.
     */
    @GameTest(template = "empty")
    public static void sameOwnerReacquirePreservesOriginalNoAi(GameTestHelper helper) {
        HorsePowerGameScenarios.sameOwnerReacquirePreservesOriginalNoAi(helper);
    }

    /**
     * A worker that started out with {@code NoAI=true} must stay that way
     * after a same-crank reacquire. The crank must not own a pre-existing
     * NoAI state.
     */
    @GameTest(template = "empty")
    public static void preexistingNoAiSurvivesSameOwnerReacquire(GameTestHelper helper) {
        HorsePowerGameScenarios.preexistingNoAiSurvivesSameOwnerReacquire(helper);
    }

    /**
     * Two different crank UUIDs at the same block position must NOT be
     * treated as the same owner. The previous position-derived UUID would
     * have failed this test, allowing a fresh crank to inherit a stale
     * marker from a predecessor.
     */
    @GameTest(template = "empty")
    public static void replacementCrankAtSamePositionIsForeign(GameTestHelper helper) {
        HorsePowerGameScenarios.replacementCrankAtSamePositionIsForeign(helper);
    }

    /**
     * When a marked mob loads into a server world and the original crank no
     * longer exists at the recorded position, the marker must be consumed
     * and the mob's original {@code NoAI} state restored.
     */
    @GameTest(template = "empty")
    public static void orphanMarkerIsRecoveredOnLoad(GameTestHelper helper) {
        HorsePowerGameScenarios.orphanMarkerIsRecoveredOnLoad(helper);
    }

    /**
     * When a marked mob loads and the live crank at the recorded position
     * still has a matching instance UUID and still claims this mob, the
     * marker must be left alone so the live crank can finish its work.
     */
    @GameTest(template = "empty")
    public static void liveCrankWithMatchingUuidKeepsMarker(GameTestHelper helper) {
        HorsePowerGameScenarios.liveCrankWithMatchingUuidKeepsMarker(helper);
    }

    /**
     * When crank A acquires a worker and then disappears, and a brand-new
     * crank B (different UUID) is placed at the same coordinates, the
     * worker's marker must be considered orphaned because crank B is not
     * the recorded owner even though it is at the same block.
     */
    @GameTest(template = "empty")
    public static void foreignReplacementCrankTriggersOrphan(GameTestHelper helper) {
        HorsePowerGameScenarios.foreignReplacementCrankTriggersOrphan(helper);
    }

    /**
     * Leash cleanup must resolve the crank's stored worker UUID instead of
     * relying only on the nearby-entity fallback. Workers can be pulled or
     * teleported outside that fallback radius while their leash still points
     * at the crank knot; detaching in that state used to leave a ghost leash.
     */
    @GameTest(template = "empty")
    public static void detachReleasesAssignedWorkerOutsideCleanupRadius(GameTestHelper helper) {
        HorsePowerGameScenarios.detachReleasesAssignedWorkerOutsideCleanupRadius(helper);
    }


    /**
     * Full persisted-leash regression: save a crank-controlled horse while its
     * chunk is conceptually unloaded, detach the crank while the entity is
     * absent, then reload the horse. Vanilla restores the saved BlockPos leash
     * by recreating a knot; CHP must recover after that restoration and remove
     * both the stale leash and now-unused knot.
     */
    @GameTest(template = "empty", timeoutTicks = 30, batch = "chp_recovery_ghost_leash")
    public static void reloadedWorkerDoesNotRecreateGhostCrankLeash(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos localCrankPos = new BlockPos(0, 1, 0);
        BlockPos worldCrankPos = helper.absolutePos(localCrankPos);
        helper.setBlock(localCrankPos, BlockRegister.HORSE_CRANK.get());
        AbstractHorseCrankBlockEntity crank = requireCrank(helper, localCrankPos);
        HorseCrankEngine engine = crank.engine();

        Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(2, 0, 2));
        LeashFenceKnotEntity knot = LeashFenceKnotEntity.getOrCreateKnot(level, worldCrankPos);
        horse.setLeashedTo(knot, false);
        engine.attachWorker(horse, WorkerResolver.resolve(horse));
        engine.controlWorkerAiForTesting(horse);
        helper.assertTrue(WorkerAttachmentControl.hasMarker(horse),
                "Pre-condition: attached worker must carry persistent attachment ownership");
        helper.assertTrue(WorkerActivityControl.hasMarker(horse),
                "Pre-condition: controlled worker must also carry the AI marker");

        CompoundTag saved = horse.saveWithoutId(new CompoundTag());
        UUID workerUuid = horse.getUUID();

        // Simulate the worker chunk being absent when the crank is detached.
        horse.discard();
        engine.setCachedWorkerMobForTesting(null);
        engine.detachWorker(false);
        helper.assertTrue(CHPUtils.getKnot(level, worldCrankPos).isEmpty(),
                "Detach clears the currently loaded knot even though the worker is absent");

        Horse[] reloadedHolder = new Horse[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(workerUuid) == null,
                        "discarded worker must leave the level UUID index before reload"))
                .thenExecute(() -> {
                    Horse reloaded = EntityType.HORSE.create(level);
                    helper.assertTrue(reloaded != null, "Failed to recreate saved horse");
                    reloaded.load(saved);
                    helper.assertTrue(reloaded.getUUID().equals(workerUuid),
                            "Reload must preserve the worker UUID");
                    helper.assertTrue(WorkerAttachmentControl.hasMarker(reloaded),
                            "Reloaded worker must retain attachment ownership before recovery");
                    helper.assertTrue(WorkerActivityControl.hasMarker(reloaded),
                            "Reloaded worker must retain AI ownership before recovery");
                    helper.assertTrue(level.addFreshEntity(reloaded),
                            "Reloaded worker must register for ghost-leash recovery");
                    reloadedHolder[0] = reloaded;
                    helper.assertTrue(WorkerRecoveryQueue.isPendingForTesting(workerUuid),
                            "EntityJoin must queue the reloaded worker for recovery");
                })
                .thenExecute(() -> {
                    Horse reloaded = reloadedHolder[0];
                    helper.assertTrue(reloaded != null, "reloaded worker fixture must be initialized");

                    long leadsBefore = level.getEntitiesOfClass(
                            ItemEntity.class, new AABB(reloaded.blockPosition()).inflate(8.0D),
                            item -> item.getItem().is(Items.LEAD)).size();

                    // Vanilla restores the persisted BlockPos leash during baseTick.
                    // Invoke that exact path explicitly because GameTest fixture mobs
                    // are not guaranteed to receive a scheduler-driven tick.
                    reloaded.baseTick();
                    helper.assertTrue(reloaded.isLeashed(),
                            "vanilla must recreate the saved crank leash before CHP recovery");
                    helper.assertTrue(CHPUtils.getKnot(level, worldCrankPos).isPresent(),
                            "vanilla must recreate the saved crank knot before CHP recovery");

                    // baseTick restores the leash but does not advance tickCount.
                    // Advance the queue eligibility sentinel to model completion of
                    // that entity tick before the post-level-tick recovery pass.
                    reloaded.tickCount++;
                    WorkerRecoveryQueue.process(level);
                    helper.assertFalse(reloaded.isLeashed(),
                            "Reloaded orphan worker must not remain leashed to the old crank position");
                    helper.assertTrue(reloaded.getLeashHolder() == null,
                            "Reloaded orphan worker must have no stale leash holder");
                    helper.assertFalse(WorkerAttachmentControl.hasMarker(reloaded),
                            "Recovery must consume stale attachment ownership");
                    helper.assertFalse(WorkerActivityControl.hasMarker(reloaded),
                            "Recovery must consume the stale AI marker");
                    helper.assertFalse(reloaded.isNoAi(),
                            "Recovery must restore the worker's original NoAI=false state");
                    helper.assertTrue(CHPUtils.getKnot(level, worldCrankPos).isEmpty(),
                            "Recovery must remove the unused knot recreated from saved leash data");
                    long leadsAfter = level.getEntitiesOfClass(
                            ItemEntity.class, new AABB(reloaded.blockPosition()).inflate(8.0D),
                            item -> item.getItem().is(Items.LEAD)).size();
                    helper.assertTrue(leadsAfter == leadsBefore,
                            "Deferred detachWorker(false) must not spawn a new lead when the worker reloads");
                })
                .thenSucceed();
    }


    /**
     * Engine-level regression for workers that already had NoAI=true before
     * the crank started controlling them. The crank must own/maintain the CHP
     * activity marker without claiming the NoAI transition, must not rewrite
     * that marker every working tick, and must clear it on detach while
     * preserving the worker's original NoAI=true state.
     */
    @GameTest(template = "empty")
    public static void preexistingNoAiEngineMarkerClearsOnDetach(GameTestHelper helper) {
        HorsePowerGameScenarios.preexistingNoAiEngineMarkerClearsOnDetach(helper);
    }

    /**
     * Permanent-detach regression: when the engine owns worker A and A
     * becomes unresolvable (discarded/unloaded), a permanent detach must
     * drop the engine-side AI-suppression ownership even though restoration
     * could not run. Otherwise the ownership record stays stuck on A and
     * the next worker B is merely maintained ({@code NoAI=true} without a
     * marker of its own) instead of acquiring its own recoverable marker --
     * a permanent frozen-animal bug.
     */
    @GameTest(template = "empty")
    public static void permanentClearDropsOwnershipForNextWorker(GameTestHelper helper) {
        HorsePowerGameScenarios.permanentClearDropsOwnershipForNextWorker(helper);
    }


    /**
     * Production-shape regression for TFG: a 16 RPM / 32 SU worker on the
     * default Great ice path keeps the 2x RPM path bonus while path stress
     * scaling is disabled, leaving final stress capacity at exactly 32 SU.
     *
     * The worker profile and one path-policy getter are scoped dependencies:
     * mutating a watched loader config would let asynchronous reload callbacks
     * race this fixture. Every other platform option and service remains real.
     * Block resolution, evaluator, crank update, and serialized output exercise
     * the actual runtime path with the disabled policy contract.
     */
    @GameTest(template = "empty")
    public static void disabledPathStressScalingKeeps32SuWhileGreatPathBoostsRpm(GameTestHelper helper) {
        var originalConfig = CHPApi.config();
        var originalScripts = CHPApi.scripts();
        var originalDetaches = CHPApi.deferredDetaches();
        var originalItemStacks = CHPApi.itemStacks();
        Config disabledPathPolicy = new Config() {
            @Override public boolean enablePathStressScaling() { return false; }
        };

        try {
            CHPApi.init(disabledPathPolicy, originalScripts, net.minecraft.resources.ResourceLocation::fromNamespaceAndPath,
                    originalDetaches, originalItemStacks);
            helper.assertFalse(CHPApi.config().enablePathStressScaling(),
                    "Fixture must provide the disabled path-stress policy to the engine");

            BlockPos localCrankPos = new BlockPos(4, 2, 4);
            BlockPos[] offsets = HorseCrankEngine.generateOffsetsForRadius(2.5f);
            for (BlockPos offset : offsets) {
                BlockPos floor = localCrankPos.offset(offset);
                helper.setBlock(floor, Blocks.ICE);
                helper.setBlock(floor.above(), Blocks.AIR);
                helper.setBlock(floor.above(2), Blocks.AIR);
            }
            assertWalkableRing(helper, localCrankPos, offsets);

            helper.setBlock(localCrankPos, BlockRegister.HORSE_CRANK.get());
            AbstractHorseCrankBlockEntity crank = requireCrank(helper, localCrankPos);
            HorseCrankEngine engine = crank.engine();
            Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(6, 2, 4));
            horse.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), crank.getBlockPos()), false);

            WorkerStats fixtureStats = new WorkerStats(
                    16.0f, 32.0f, 2.5f,
                    0.0f, WorkerStats.DEFAULT_SPEED_REF,
                    0.0f, WorkerStats.DEFAULT_HEALTH_REF,
                    false, false
            );
            WorkerResolver.ResolvedWorker fixture = new WorkerResolver.ResolvedWorker(
                    fixtureStats, 16.0f, 32.0f, 0.0f, 0.0f, true);
            engine.attachWorker(horse, fixture);

            CompoundTag state = new CompoundTag();
            engine.write(state, false);

            helper.assertTrue(state.getBoolean("HasValidWorkingBlocks"),
                    "Great path ring must be valid for the attached horse");
            assertNear(helper, 16.0f, state.getFloat("EffectiveBaseRpm"),
                    "fixture base RPM must reach the real crank engine");
            assertNear(helper, 32.0f, state.getFloat("EffectiveBaseStress"),
                    "fixture base stress must reach the real crank engine");
            assertNear(helper, 2.0f, state.getFloat("RpmModifier"),
                    "Great path must keep its 2x RPM multiplier");
            assertNear(helper, 1.0f, state.getFloat("PathStressModifier"),
                    "disabled path stress scaling must leave crank path stress neutral");

            float finalStress = state.getFloat("EffectiveBaseStress") * state.getFloat("PathStressModifier");
            assertNear(helper, 32.0f, finalStress,
                    "32 SU base must remain exactly 32 SU on a Great path");
        } finally {
            CHPApi.init(originalConfig, originalScripts, net.minecraft.resources.ResourceLocation::fromNamespaceAndPath,
                    originalDetaches, originalItemStacks);
        }

        helper.succeed();
    }


    @GameTest(template = "kinetic_network")
    public static void loadedVanillaLeashProfileReturnsActuallyConsumedAttachment(GameTestHelper helper) {
        List<AttachmentProfile> previousProfiles = AttachmentProfileRegistry.all();
        try {
            AttachmentProfile profile = new AttachmentProfile(
                    CHPApi.modId("gametest_consuming_vanilla"),
                    1000,
                    Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.SADDLE)),
                    Set.of(),
                    AttachmentMode.VANILLA_LEASH,
                    3.0f,
                    Set.of(),
                    Set.of(),
                    Set.of(CHPApi.modId("horse_crank")),
                    true,
                    true,
                    1.0f
            );
            AttachmentProfileRegistry.replace(List.of(profile));

            BlockPos localCrankPos = new BlockPos(4, 2, 4);
            helper.setBlock(localCrankPos, BlockRegister.HORSE_CRANK.get());
            AbstractHorseCrankBlockEntity crank = requireCrank(helper, localCrankPos);
            BlockPos worldCrankPos = helper.absolutePos(localCrankPos);
            ServerLevel level = helper.getLevel();
            Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(6, 2, 4));
            net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.getAbilities().instabuild = false;
            horse.setLeashedTo(player, false);
            ItemStack attachmentStack = new ItemStack(Items.SADDLE);

            int beforeSaddles = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(worldCrankPos).inflate(4.0D),
                    entity -> entity.getItem().is(Items.SADDLE)
            ).size();

            assertSelectableWorker(helper, worldCrankPos, horse, player);
            HorseCrankInteractions.Outcome outcome = HorseCrankInteractions.attachAt(
                    level, worldCrankPos, level.getBlockState(worldCrankPos), player, attachmentStack);
            helper.assertTrue(outcome == HorseCrankInteractions.Outcome.SUCCESS,
                    "Real interaction must attach the worker through profile resolution");
            helper.assertTrue(attachmentStack.isEmpty(),
                    "Survival consuming profile must remove exactly one attachment item");

            crank.engine().detachWorker(true);

            int afterSaddles = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(worldCrankPos).inflate(4.0D),
                    entity -> entity.getItem().is(Items.SADDLE)
            ).size();
            helper.assertTrue(afterSaddles == beforeSaddles + 1,
                    "Loaded vanilla-leash detach must return the consumed profile attachment item");
        } finally {
            AttachmentProfileRegistry.replace(previousProfiles);
        }
        helper.succeed();
    }


    @GameTest(template = "kinetic_network")
    public static void vanillaLeashBoundaryWorkerMustActuallyBindBeforeConsumption(GameTestHelper helper) {
        List<AttachmentProfile> previousProfiles = AttachmentProfileRegistry.all();
        try {
            AttachmentProfile profile = new AttachmentProfile(
                    CHPApi.modId("gametest_vanilla_boundary"),
                    1000,
                    Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.SADDLE)),
                    Set.of(),
                    AttachmentMode.VANILLA_LEASH,
                    3.0f,
                    Set.of(),
                    Set.of(),
                    Set.of(CHPApi.modId("horse_crank")),
                    true,
                    true,
                    1.0f
            );
            AttachmentProfileRegistry.replace(List.of(profile));

            BlockPos localCrankPos = new BlockPos(4, 2, 4);
            helper.setBlock(localCrankPos, BlockRegister.HORSE_CRANK.get());
            AbstractHorseCrankBlockEntity crank = requireCrank(helper, localCrankPos);
            BlockPos worldCrankPos = helper.absolutePos(localCrankPos);
            ServerLevel level = helper.getLevel();

            // CHP's selection AABB reaches one block farther on the positive
            // edge than vanilla LeadItem.bindPlayerMobs(). This position is in
            // that strip: it must either be bound specifically or rejected,
            // never consumed/recorded without a real backend.
            Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(12, 2, 4));
            net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.getAbilities().instabuild = false;
            horse.setLeashedTo(player, false);
            ItemStack attachmentStack = new ItemStack(Items.SADDLE);

            assertSelectableWorker(helper, worldCrankPos, horse, player);
            HorseCrankInteractions.Outcome outcome = HorseCrankInteractions.attachAt(
                    level, worldCrankPos, level.getBlockState(worldCrankPos), player, attachmentStack);

            helper.assertTrue(outcome == HorseCrankInteractions.Outcome.SUCCESS,
                    "Boundary worker attach must be handled successfully");
            helper.assertTrue(CHPUtils.isLeashedToKnotAt(horse, worldCrankPos),
                    "Selected boundary worker must actually be leashed to this crank before ownership is recorded");
            helper.assertTrue(attachmentStack.isEmpty(),
                    "Consumed vanilla-leash attachment is valid only after the exact worker backend exists");
            helper.assertTrue(WorkerAttachmentControl.isOwnedBy(
                            horse, worldCrankPos, crank.engine().crankInstanceUuid()),
                    "Exact worker ownership must be recorded only after successful binding");

            crank.engine().detachWorker(true);
        } finally {
            AttachmentProfileRegistry.replace(previousProfiles);
        }
        helper.succeed();
    }

    @GameTest(template = "kinetic_network")
    public static void creativeConsumingProfileNeverRecordsOrDropsConsumedItem(GameTestHelper helper) {
        List<AttachmentProfile> previousProfiles = AttachmentProfileRegistry.all();
        try {
            AttachmentProfile profile = new AttachmentProfile(
                    CHPApi.modId("gametest_creative_harness"),
                    1000,
                    Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.SADDLE)),
                    Set.of(),
                    AttachmentMode.HARNESS,
                    3.0f,
                    Set.of(),
                    Set.of(),
                    Set.of(CHPApi.modId("horse_crank")),
                    true,
                    true,
                    1.0f
            );
            AttachmentProfileRegistry.replace(List.of(profile));

            BlockPos localCrankPos = new BlockPos(4, 2, 4);
            helper.setBlock(localCrankPos, BlockRegister.HORSE_CRANK.get());
            AbstractHorseCrankBlockEntity crank = requireCrank(helper, localCrankPos);
            BlockPos worldCrankPos = helper.absolutePos(localCrankPos);
            ServerLevel level = helper.getLevel();
            Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(6, 2, 4));
            net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
            player.getAbilities().instabuild = true;
            horse.setLeashedTo(player, false);
            ItemStack attachmentStack = new ItemStack(Items.SADDLE);

            int beforeSaddles = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(worldCrankPos).inflate(4.0D),
                    entity -> entity.getItem().is(Items.SADDLE)
            ).size();

            assertSelectableWorker(helper, worldCrankPos, horse, player);
            HorseCrankInteractions.Outcome outcome = HorseCrankInteractions.attachAt(
                    level, worldCrankPos, level.getBlockState(worldCrankPos), player, attachmentStack);
            helper.assertTrue(outcome == HorseCrankInteractions.Outcome.SUCCESS,
                    "Creative interaction must still attach through the custom profile");
            helper.assertTrue(attachmentStack.getCount() == 1,
                    "Creative consuming profile must not shrink the attachment stack");

            crank.engine().detachWorker(true);

            int afterSaddles = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(worldCrankPos).inflate(4.0D),
                    entity -> entity.getItem().is(Items.SADDLE)
            ).size();
            helper.assertTrue(afterSaddles == beforeSaddles,
                    "Creative attach must not mint a duplicate attachment item on detach");
        } finally {
            AttachmentProfileRegistry.replace(previousProfiles);
        }
        helper.succeed();
    }


    @GameTest(template = "kinetic_network")
    public static void vanillaLeashAttachDoesNotStealPlayerLeashedBoat(GameTestHelper helper) {
        List<AttachmentProfile> previousProfiles = AttachmentProfileRegistry.all();
        try {
            AttachmentProfile profile = new AttachmentProfile(
                    CHPApi.modId("gametest_vanilla_specific_worker"),
                    1000,
                    Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.SADDLE)),
                    Set.of(),
                    AttachmentMode.VANILLA_LEASH,
                    3.0f,
                    Set.of(),
                    Set.of(),
                    Set.of(CHPApi.modId("horse_crank")),
                    false,
                    true,
                    1.0f
            );
            AttachmentProfileRegistry.replace(List.of(profile));

            BlockPos localCrankPos = new BlockPos(4, 2, 4);
            helper.setBlock(localCrankPos, BlockRegister.HORSE_CRANK.get());
            BlockPos worldCrankPos = helper.absolutePos(localCrankPos);
            ServerLevel level = helper.getLevel();
            Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(6, 2, 4));
            Boat boat = helper.spawn(EntityType.BOAT, new BlockPos(7, 2, 4));
            net.minecraft.world.entity.player.Player player =
                    helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            horse.setLeashedTo(player, false);
            boat.setLeashedTo(player, false);

            assertSelectableWorker(helper, worldCrankPos, horse, player);
            HorseCrankInteractions.Outcome outcome = HorseCrankInteractions.attachAt(
                    level, worldCrankPos, level.getBlockState(worldCrankPos), player, new ItemStack(Items.SADDLE));

            helper.assertTrue(outcome == HorseCrankInteractions.Outcome.SUCCESS,
                    "Valid worker attach must succeed with another player-leashed Leashable nearby");
            helper.assertTrue(CHPUtils.isLeashedToKnotAt(horse, worldCrankPos),
                    "Selected worker must move onto the crank knot");
            helper.assertTrue(boat.getLeashHolder() == player,
                    "Unrelated player-leashed boat must remain on the player, not be batch-bound to the crank");
        } finally {
            AttachmentProfileRegistry.replace(previousProfiles);
        }
        helper.succeed();
    }

    @GameTest(template = "kinetic_network")
    public static void foreignHarnessOwnerCannotBeStolenBySecondCrank(GameTestHelper helper) {
        List<AttachmentProfile> previousProfiles = AttachmentProfileRegistry.all();
        try {
            AttachmentProfile profile = new AttachmentProfile(
                    CHPApi.modId("gametest_owned_harness"),
                    1000,
                    Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.SADDLE)),
                    Set.of(),
                    AttachmentMode.HARNESS,
                    3.0f,
                    Set.of(),
                    Set.of(),
                    Set.of(CHPApi.modId("horse_crank")),
                    true,
                    true,
                    1.0f
            );
            AttachmentProfileRegistry.replace(List.of(profile));

            BlockPos localA = new BlockPos(3, 2, 4);
            BlockPos localB = new BlockPos(9, 2, 4);
            helper.setBlock(localA, BlockRegister.HORSE_CRANK.get());
            helper.setBlock(localB, BlockRegister.HORSE_CRANK.get());
            AbstractHorseCrankBlockEntity crankA = requireCrank(helper, localA);
            AbstractHorseCrankBlockEntity crankB = requireCrank(helper, localB);
            BlockPos worldA = helper.absolutePos(localA);
            BlockPos worldB = helper.absolutePos(localB);
            ServerLevel level = helper.getLevel();
            Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(6, 2, 4));
            net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.getAbilities().instabuild = false;

            horse.setLeashedTo(player, false);
            ItemStack firstHarness = new ItemStack(Items.SADDLE);
            assertSelectableWorker(helper, worldA, horse, player);
            HorseCrankInteractions.Outcome first = HorseCrankInteractions.attachAt(
                    level, worldA, level.getBlockState(worldA), player, firstHarness);
            helper.assertTrue(first == HorseCrankInteractions.Outcome.SUCCESS && firstHarness.isEmpty(),
                    "Crank A must consume and own the first harness");
            helper.assertTrue(WorkerAttachmentControl.isOwnedBy(
                            horse, worldA, crankA.engine().crankInstanceUuid()),
                    "Crank A attachment marker must own the worker");

            // Minecraft permits a non-vanilla-backend worker to be leashed to a player again.
            horse.setLeashedTo(player, false);
            ItemStack secondHarness = new ItemStack(Items.SADDLE);
            assertSelectableWorker(helper, worldB, horse, player);
            HorseCrankInteractions.Outcome second = HorseCrankInteractions.attachAt(
                    level, worldB, level.getBlockState(worldB), player, secondHarness);

            helper.assertTrue(second == HorseCrankInteractions.Outcome.SUCCESS,
                    "Foreign ownership rejection is a handled interaction");
            helper.assertTrue(secondHarness.getCount() == 1,
                    "Rejected crank B attach must not consume another harness");
            helper.assertTrue(WorkerAttachmentControl.isOwnedBy(
                            horse, worldA, crankA.engine().crankInstanceUuid()),
                    "Crank B must not overwrite crank A attachment ownership");
            helper.assertTrue(crankA.engine().isAssignedWorker(horse.getUUID()),
                    "Crank A must retain its worker assignment");
            helper.assertTrue(!crankB.engine().isAssignedWorker(horse.getUUID()),
                    "Crank B must not acquire the already-owned worker");

            int beforeReturned = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(worldA).inflate(5.0D),
                    entity -> entity.getItem().is(Items.SADDLE)
            ).size();
            crankA.engine().detachWorker(true);
            int afterReturned = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(worldA).inflate(5.0D),
                    entity -> entity.getItem().is(Items.SADDLE)
            ).size();
            helper.assertTrue(afterReturned == beforeReturned + 1,
                    "Crank A must still return its originally consumed harness");
        } finally {
            AttachmentProfileRegistry.replace(previousProfiles);
        }
        helper.succeed();
    }

    @GameTest(template = "kinetic_network")
    public static void consumedAttachmentPreservesFullStackState(GameTestHelper helper) {
        List<AttachmentProfile> previousProfiles = AttachmentProfileRegistry.all();
        try {
            AttachmentProfile profile = new AttachmentProfile(
                    CHPApi.modId("gametest_stateful_harness"),
                    1000,
                    Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.DIAMOND_SWORD)),
                    Set.of(),
                    AttachmentMode.HARNESS,
                    3.0f,
                    Set.of(),
                    Set.of(),
                    Set.of(CHPApi.modId("horse_crank")),
                    true,
                    true,
                    1.0f
            );
            AttachmentProfileRegistry.replace(List.of(profile));

            BlockPos localCrankPos = new BlockPos(4, 2, 4);
            helper.setBlock(localCrankPos, BlockRegister.HORSE_CRANK.get());
            AbstractHorseCrankBlockEntity crank = requireCrank(helper, localCrankPos);
            BlockPos worldCrankPos = helper.absolutePos(localCrankPos);
            ServerLevel level = helper.getLevel();
            Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(6, 2, 4));
            net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.getAbilities().instabuild = false;
            horse.setLeashedTo(player, false);

            ItemStack attachmentStack = new ItemStack(Items.DIAMOND_SWORD);
            attachmentStack.setDamageValue(37);

            assertSelectableWorker(helper, worldCrankPos, horse, player);
            HorseCrankInteractions.Outcome outcome = HorseCrankInteractions.attachAt(
                    level, worldCrankPos, level.getBlockState(worldCrankPos), player, attachmentStack);
            helper.assertTrue(outcome == HorseCrankInteractions.Outcome.SUCCESS && attachmentStack.isEmpty(),
                    "Stateful consuming attachment must be consumed by the real interaction");

            crank.engine().detachWorker(true);

            ItemEntity returned = level.getEntitiesOfClass(
                    ItemEntity.class,
                    new AABB(worldCrankPos).inflate(4.0D),
                    entity -> entity.getItem().is(Items.DIAMOND_SWORD)
            ).stream().findFirst().orElseThrow(() ->
                    new AssertionError("Detach must return the consumed stateful attachment"));
            ItemStack restored = returned.getItem();
            helper.assertTrue(restored.getCount() == 1,
                    "Returned attachment must remain exactly one item");
            helper.assertTrue(restored.getDamageValue() == 37,
                    "Returned attachment must preserve damage/component state");
        } finally {
            AttachmentProfileRegistry.replace(previousProfiles);
        }
        helper.succeed();
    }


    @GameTest(template = "empty")
    public static void customAttachmentProfilePersistsBackendRadiusAndOutput(GameTestHelper helper) {
        HorsePowerGameScenarios.customAttachmentProfilePersistsBackendRadiusAndOutput(helper);
    }





}
