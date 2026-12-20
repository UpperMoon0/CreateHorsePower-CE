package net.steampn.createhorsepower.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import static net.steampn.createhorsepower.gametest.HorsePowerLifecycleGameScenarios.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.CrankProperties;
import net.steampn.createhorsepower.blocks.crank.HorseCrankEngine;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.blocks.crank.WorkerActivityControl;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.blocks.crank.WorkerRecoveryQueue;
import net.steampn.createhorsepower.content.path.PathEvaluator;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.platform.DeferredDetachStore;
import net.steampn.createhorsepower.registry.BlockRegister;
import net.steampn.createhorsepower.utils.CHPUtils;

import java.util.UUID;

@GameTestHolder("minecraft")
@PrefixGameTestTemplate(false)
public final class HorsePowerLifecycleGameTests {
    private HorsePowerLifecycleGameTests() {}

    /** Saved root generators must withdraw stale rotation before Create validates them. */
    @GameTest(template = "kinetic_network", timeoutTicks = 160, batch = "chp_saved_kinetics_forward")
    public static void savedGeneratorReloadPreservesKineticsForward(GameTestHelper helper) { exerciseSavedGeneratorNetworkReload(helper, false, false); }

    @GameTest(template = "kinetic_network", timeoutTicks = 160, batch = "chp_saved_kinetics_reverse")
    public static void savedGeneratorReloadPreservesKineticsReverse(GameTestHelper helper) { exerciseSavedGeneratorNetworkReload(helper, true, false); }

    @GameTest(template = "kinetic_network", timeoutTicks = 160, batch = "chp_saved_kinetics_other_sources")
    public static void savedRootPendingPreservesOtherLiveSources(GameTestHelper helper) { exerciseSavedGeneratorNetworkReload(helper, false, true); }

    private static void exerciseSavedGeneratorNetworkReload(GameTestHelper helper, boolean reverse, boolean keepOtherWorkers) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        BlockPos[] positions = {origin.offset(5, 5, 5), origin.offset(9, 5, 5),
                origin.offset(9, 5, 9), origin.offset(5, 5, 9)};
        AbstractHorseCrankBlockEntity[] cranks = new AbstractHorseCrankBlockEntity[4];
        Horse[] workers = new Horse[4];
        CompoundTag[] savedWorkers = new CompoundTag[4];
        CompoundTag[] savedEngines = new CompoundTag[4];
        java.util.List<BlockPos> gears = new java.util.ArrayList<>();
        java.util.List<BlockPos> adjacentCogs = new java.util.ArrayList<>();
        java.util.LinkedHashMap<BlockPos, CompoundTag> fullSaved = new java.util.LinkedHashMap<>();
        java.util.List<KineticBlockEntity> reloadedNodes = new java.util.ArrayList<>();
        var cog = AllBlocks.COGWHEEL.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y);
        var shaft = AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y);
        for (BlockPos pos : positions) {
            level.setBlock(pos, BlockRegister.HORSE_CRANK.get().defaultBlockState(), 3);
            for (BlockPos offset : HorseCrankEngine.generateOffsetsForRadius(HorseCrankEngine.DEFAULT_RADIUS)) {
                level.setBlock(pos.offset(offset).below(), Blocks.BEDROCK.defaultBlockState(), 3);
                level.setBlock(pos.offset(offset), Blocks.COBBLESTONE.defaultBlockState(), 3);
            }
            BlockPos output = pos.offset(0, 0, pos.getZ() == positions[0].getZ() ? -1 : 1);
            level.setBlock(output, cog, 3);
            level.setBlock(output.above(), shaft, 3);
            adjacentCogs.add(output);
            gears.add(output);
        }
        // Synthetic upper U-shaped equal-ratio connection, with output cogs directly
        // adjacent to each crank as in the observed live output arrangement.
        for (int x = 5; x <= 9; x++) for (int z = 4; z <= 10; z++) {
            if (x != 5 && x != 9 && z != 10) continue;
            BlockPos pos = origin.offset(x, 7, z);
            level.setBlock(pos, cog, 3);
            gears.add(pos);
        }
        var sequence = helper.startSequence();
        sequence.thenIdle(8);
        for (int i = 0; i < 4; i++) {
            final int index = i;
            sequence.thenExecute(() -> {
                cranks[index] = (AbstractHorseCrankBlockEntity) level.getBlockEntity(positions[index]);
                helper.assertTrue(cranks[index] != null, "fixture crank must exist");
                workers[index] = attachFixtureHorse(helper, level, cranks[index], 0.225D).horse();
            }).thenIdle(8);
        }
        sequence.thenExecute(() -> {
            java.util.List<BlockPos> allNodes = new java.util.ArrayList<>(gears);
            allNodes.removeAll(adjacentCogs);
            for (int i = 0; i < 4; i++) {
                allNodes.add(positions[i]); allNodes.add(adjacentCogs.get(i)); allNodes.add(adjacentCogs.get(i).above());
            }
            for (BlockPos pos : allNodes) {
                BlockEntity be = level.getBlockEntity(pos);
                helper.assertTrue(be instanceof KineticBlockEntity, "every kinetic node must be present before save");
                fullSaved.put(pos, be.saveWithFullMetadata(level.registryAccess()));
            }
            for (int i = 0; i < 4; i++) {
                helper.assertTrue(cranks[i].engine().isWorking(), "all four sources must initially work");
                helper.assertTrue(cranks[i].network != null && cranks[i].network.equals(cranks[0].network),
                        "four cranks must share the same actual kinetic network");
                savedWorkers[i] = new CompoundTag(); workers[i].saveWithoutId(savedWorkers[i]);
                savedEngines[i] = new CompoundTag(); cranks[i].engine().write(savedEngines[i], false);
                if (!keepOtherWorkers || i == 0) workers[i].discard();
                cranks[i].engine().setCachedWorkerMobForTesting(null);
            }

        }).thenWaitUntil(() -> {
            for (int i = 0; i < 4; i++) if (!keepOtherWorkers || i == 0)
                helper.assertTrue(level.getEntity(workers[i].getUUID()) == null, "old worker UUID index must be empty");
        }).thenExecute(() -> {
            // Remove old in-memory membership, then construct fresh BEs from the complete
            // saved Create + CHP NBT. No hand-written network IDs or speeds in this fixture.
            for (BlockPos pos : fullSaved.keySet()) {
                KineticBlockEntity old = (KineticBlockEntity) level.getBlockEntity(pos);
                helper.assertTrue(old != null, "old node must survive up to reconstruction");
                old.setNetwork(null); old.clearKineticInformation();
            }
            java.util.List<BlockPos> order = new java.util.ArrayList<>(fullSaved.keySet());
            if (reverse) java.util.Collections.reverse(order);
            for (BlockPos pos : order) {
                BlockEntity fresh = BlockEntity.loadStatic(pos, level.getBlockState(pos), fullSaved.get(pos), level.registryAccess());
                helper.assertTrue(fresh instanceof KineticBlockEntity, "full saved BE must recreate kinetic node");
                if (fresh instanceof AbstractHorseCrankBlockEntity && fullSaved.get(pos).contains("Source")) {
                    KineticBlockEntity sourced = (KineticBlockEntity) fresh;
                    helper.assertTrue(sourced.hasSource() && sourced.getTheoreticalSpeed() == fullSaved.get(pos).getFloat("Speed"),
                            "sourced crank must preserve saved external rotation during read");
                }
                fresh.setLevel(level); level.setBlockEntity(fresh);
                reloadedNodes.add((KineticBlockEntity) fresh);
            }
            for (int i = 0; i < 4; i++) cranks[i] = (AbstractHorseCrankBlockEntity) level.getBlockEntity(positions[i]);
            for (int step = 0; step < 4; step++) {
                int i = reverse ? 3 - step : step;
                if (keepOtherWorkers && i != 0) continue;
                Horse reloaded = EntityType.HORSE.create(level);
                helper.assertTrue(reloaded != null, "reload horse must be creatable");
                reloaded.load(savedWorkers[i]);
                helper.assertTrue(level.addFreshEntity(reloaded), "reload horse must register");
                helper.assertTrue(level.getEntity(reloaded.getUUID()) == reloaded, "reload must be indexed");
                helper.assertTrue(reloaded.getLeashHolder() == null, "reload must retain a pending leash");
                workers[i] = reloaded;
            }
            // Reconstruct a loaded block network before its workers are entity-ticking.
            // These are real block-entity ticks, including Create propagation/validation,
            // not a full server restart or a simulation of the original live belt layout.
            int pendingPasses = Math.max(250, 3 * com.simibubi.create.infrastructure.config.AllConfigs.server().kinetics.kineticValidationFrequency.get());
            for (int pass = 0; pass < pendingPasses; pass++) for (KineticBlockEntity node : reloadedNodes) {
                if (!node.isRemoved()) node.tick(); // includes Create supertick/validation
            }

            for (int i = 0; i < 4; i++) {
                helper.assertTrue(cranks[i].engine().isAssignedWorker(workers[i].getUUID()),
                        "pending restoration must preserve each original worker assignment");
                if (!keepOtherWorkers || i == 0) helper.assertTrue(cranks[i].getGeneratedSpeed() == 0,
                        "pending worker must not generate rotation");
            }
            assertOnlyRealCapacity(helper, reloadedNodes, "pending");
            if (!keepOtherWorkers) for (KineticBlockEntity node : reloadedNodes)
                helper.assertTrue(node.getTheoreticalSpeed() == 0,
                        "all-pending network must not keep ghost rotation at " + node.getBlockPos() + " speed=" + node.getTheoreticalSpeed());
            if (keepOtherWorkers) helper.assertTrue(cranks[0].getGeneratedSpeed() == 0 && Math.abs(cranks[0].getTheoreticalSpeed()) > 0,
                    "pending crank must remain passive while other real workers power its network");
            for (BlockPos pos : fullSaved.keySet()) helper.assertTrue(level.getBlockEntity(pos) instanceof KineticBlockEntity,
                    "pending reload must not destroy any kinetic node at " + pos);
        }).thenIdle(15).thenExecute(() -> {

            assertOnlyRealCapacity(helper, reloadedNodes, "restored");
            for (BlockPos pos : fullSaved.keySet()) helper.assertTrue(level.getBlockEntity(pos) instanceof KineticBlockEntity,
                    "recovery must not destroy any kinetic node at " + pos);
            for (int i = 0; i < 4; i++) {
                CompoundTag tag = new CompoundTag(); cranks[i].engine().write(tag, false);
                helper.assertTrue(cranks[i].engine().isWorking() && Math.abs(cranks[i].getGeneratedSpeed()) > 0,
                        "restored worker must resume actual generation");
                helper.assertTrue(tag.getFloat("GenerationDirection") == savedEngines[i].getFloat("GenerationDirection"),
                        "saved direction must survive controlled engine reload");
            }
        }).thenSucceed();
    }

    /** A loaded entity can precede its first vanilla leash-restoration tick. */
    @GameTest(template = "kinetic_network", timeoutTicks = 40, batch = "chp_restart_pending_leash")
    public static void pendingSavedLeashSurvivesCrankTicks(GameTestHelper helper) {
        BlockPos localCrankPos = new BlockPos(4, 4, 4);
        helper.setBlock(localCrankPos, BlockRegister.HORSE_CRANK.get());
        // A supported, valid path makes zero output while pending meaningful:
        // this same fixture must generate again as soon as vanilla restores its leash.
        for (BlockPos offset : HorseCrankEngine.generateOffsetsForRadius(HorseCrankEngine.DEFAULT_RADIUS)) {
            BlockPos localPathPos = localCrankPos.offset(offset);
            helper.setBlock(localPathPos.below(), Blocks.BEDROCK);
            helper.setBlock(localPathPos, Blocks.COBBLESTONE);
        }
        AbstractHorseCrankBlockEntity crank = requireCrank(helper, localCrankPos);
        HorseCrankEngine engine = crank.engine();
        ServerLevel level = helper.getLevel();
        Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(7, 4, 4));
        horse.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(level, crank.getBlockPos()), false);
        var profile = WorkerResolver.resolve(horse);
        helper.assertTrue(profile.isValid(), "restart fixture horse must be an eligible worker");
        engine.attachWorker(horse, profile);
        helper.assertTrue(engine.hasValidWorkingBlocks,
                "supported cobblestone orbit must be valid before the restart fixture is saved");
        CompoundTag savedWorker = new CompoundTag();
        horse.saveWithoutId(savedWorker);
        CompoundTag savedEngine = new CompoundTag();
        engine.write(savedEngine, false);
        savedEngine.putFloat("GenerationDirection", -1.0F);
        UUID workerUuid = horse.getUUID();
        UUID crankUuid = engine.crankInstanceUuid();
        horse.discard();
        engine.setCachedWorkerMobForTesting(null);
        Horse[] reloadedHolder = new Horse[1];
        int[] initialTick = new int[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(workerUuid) == null,
                        "saved worker must leave the UUID index before reload"))
                .thenExecute(() -> {
                    engine.read(savedEngine, false);
                    Horse reloaded = EntityType.HORSE.create(level);
                    helper.assertTrue(reloaded != null, "saved worker must be creatable");
                    reloaded.load(savedWorker);
                    helper.assertTrue(level.addFreshEntity(reloaded), "saved worker must register");
                    helper.assertTrue(level.getEntity(workerUuid) == reloaded,
                            "fixture must be indexed before testing delayed leash restoration");
                    helper.assertTrue(reloaded.getLeashHolder() == null,
                            "loaded NBT must not yet have a resolved vanilla leash holder");
                    CompoundTag pending = new CompoundTag();
                    reloaded.saveWithoutId(pending);
                    helper.assertTrue(pending.contains("leash", 11),
                            "pending vanilla leash must use the 1.21.1 BlockPos int-array schema");
                    int[] leashPos = pending.getIntArray("leash");
                    helper.assertTrue(leashPos.length == 3
                                    && leashPos[0] == crank.getBlockPos().getX()
                                    && leashPos[1] == crank.getBlockPos().getY()
                                    && leashPos[2] == crank.getBlockPos().getZ(),
                            "pending saved leash must target this crank's exact position");
                    reloadedHolder[0] = reloaded;
                    initialTick[0] = reloaded.tickCount;
                    AABB dropArea = new AABB(crank.getBlockPos()).inflate(8.0D);
                    int initialLeads = level.getEntitiesOfClass(ItemEntity.class, dropArea,
                                    item -> item.getItem().is(Items.LEAD)).stream()
                            .mapToInt(item -> item.getItem().getCount()).sum();
                    // Model a block-ticking crank beside a loaded but non-entity-ticking chunk.
                    // No synthetic entity tick may mask the pending vanilla leash in this phase.
                    for (int i = 0; i <= HorseCrankEngine.MISSING_WORKER_GRACE_TICKS; i++) {
                        engine.afterHostTick();
                    }
                    int finalLeads = level.getEntitiesOfClass(ItemEntity.class, dropArea,
                                    item -> item.getItem().is(Items.LEAD)).stream()
                            .mapToInt(item -> item.getItem().getCount()).sum();
                    helper.assertTrue(finalLeads == initialLeads,
                            "waiting for vanilla leash restoration must not drop a lead");
                    helper.assertTrue(reloaded.tickCount == initialTick[0],
                            "fixture must not tick the worker during crank-only passes");
                    helper.assertTrue(engine.hasValidWorkingBlocks,
                            "pending worker must have an otherwise valid path");
                    helper.assertTrue(engine.generatedSpeed() == 0.0F && !engine.isWorking(),
                            "pending saved leash must never produce kinetic output");
                    helper.assertTrue(engine.isAssignedWorker(workerUuid),
                            "crank-only passes must not discard the saved assignment");
                    helper.assertTrue(level.getBlockState(crank.getBlockPos()).getValue(CrankProperties.HAS_WORKER),
                            "pending saved leash must retain HAS_WORKER");
                    helper.assertTrue(WorkerAttachmentControl.isOwnedBy(reloaded, crank.getBlockPos(), crankUuid),
                            "pending saved leash must retain its exact ownership marker");
                    helper.assertTrue(CHPApi.deferredDetaches().get(level, workerUuid) == null,
                            "waiting for vanilla restoration must not manufacture a detach request");
                })
                .thenWaitUntil(() -> {
                    Horse reloaded = reloadedHolder[0];
                    helper.assertTrue(reloaded.tickCount > initialTick[0],
                            "vanilla must actually tick the reloaded worker");
                    helper.assertTrue(CHPUtils.isLeashedToKnotAt(reloaded, crank.getBlockPos()),
                            "vanilla must restore the saved crank leash");
                })
                .thenExecute(() -> {
                    WorkerRecoveryQueue.process(level);
                    engine.afterHostTick();
                    helper.assertTrue(engine.isWorkerResolved(), "restored worker must resolve normally");
                    helper.assertTrue(engine.isWorking() && engine.generatedSpeed() < 0.0F,
                            "restored worker must resume actual negative-direction kinetic generation");
                    CompoundTag restoredEngine = new CompoundTag();
                    engine.write(restoredEngine, false);
                    helper.assertTrue(restoredEngine.getFloat("GenerationDirection") == -1.0F,
                            "reload/restoration must preserve saved direction without a competing network");
                    helper.assertTrue(engine.isAssignedWorker(workerUuid), "original assignment must survive recovery");
                    helper.assertTrue(WorkerAttachmentControl.isOwnedBy(
                                    reloadedHolder[0], crank.getBlockPos(), crankUuid),
                            "recovery must preserve the original matching ownership marker");
                })
                .thenSucceed();
    }

    /** A saved reservation must not force-load or time out an unavailable worker chunk. */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "chp_restart_unloaded_worker")
    public static void missingWorkerInUnloadedChunkStaysReserved(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.missingWorkerInUnloadedChunkStaysReserved(helper);
    }

    /** A genuinely absent worker can be cleaned up after entity storage is authoritative. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "chp_restart_missing_worker_cleanup")
    public static void missingWorkerInReadyChunksEventuallyDetaches(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.missingWorkerInReadyChunksEventuallyDetaches(helper);
    }

    /** Waiting for entity ticks must not turn a genuinely broken leash into a permanent reservation. */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "chp_restart_detach_control")
    public static void tickingUnleashedWorkerStillDetaches(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.tickingUnleashedWorkerStillDetaches(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "chp_recovery_no_drop_reload")
    public static void durableNoDropDetachSurvivesCrankReplacement(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.durableNoDropDetachSurvivesCrankReplacement(helper);
    }

    /**
     * Regression for #4: the worker can rejoin the level before the chunk that
     * contains its still-live crank. Recovery must remain queued without
     * force-loading that chunk, then recognize the original crank once its
     * chunk becomes available instead of clearing valid attachment/activity
     * ownership or restoring AI.
     */
    @GameTest(template = "empty", timeoutTicks = 80, batch = "chp_worker_first_recovery")
    public static void workerFirstRecoveryRetriesWhenLiveCrankChunkLoads(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.workerFirstRecoveryRetriesWhenLiveCrankChunkLoads(helper);
    }

    /**
     * Regression for #4's complementary orphan path: the worker rejoins before
     * its recorded crank chunk, recovery defers without force-loading it, then
     * the chunk becomes inspectable with no matching owner. The very next normal
     * recovery pass must consume stale ownership immediately rather than waiting
     * for the bounded 1200-tick timeout.
     */
    @GameTest(template = "empty", timeoutTicks = 80, batch = "chp_worker_first_orphan_recovery")
    public static void workerFirstRecoveryConsumesOrphanWhenDelayedChunkLoads(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.workerFirstRecoveryConsumesOrphanWhenDelayedChunkLoads(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "chp_recovery_timeout_noai")
    public static void recoveryTimeoutRestoresOwnedNoAiWithoutLoadingOldCrank(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.recoveryTimeoutRestoresOwnedNoAiWithoutLoadingOldCrank(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "chp_recovery_timeout_reload_age")
    public static void recoveryTimeoutAgeSurvivesWorkerReload(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.recoveryTimeoutAgeSurvivesWorkerReload(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void staleLoadedAssignmentCanBeRepairedWithoutStealingForeignLeash(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.staleLoadedAssignmentCanBeRepairedWithoutStealingForeignLeash(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "chp_recovery_supersede")
    public static void newAttachmentSupersedesDurableDetachIntent(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.newAttachmentSupersedesDurableDetachIntent(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void recoveredWorkerKeepsKnotUsedByAnotherLoadedMob(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.recoveredWorkerKeepsKnotUsedByAnotherLoadedMob(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void foreignCrankCleanupDoesNotConsumeDurableDetachIntent(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.foreignCrankCleanupDoesNotConsumeDurableDetachIntent(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void staleCrankDetachPreservesNewCrankActivityOwnership(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.staleCrankDetachPreservesNewCrankActivityOwnership(helper);
    }

    /**
     * Regression for the field failure where attachWorker() updates HAS_WORKER
     * through Level#setBlock(), but BlockEntity#getBlockState() can still expose
     * the old false value during the next tick. Before the fix, reconcileWorker()
     * trusted that stale BE cache and immediately cleared workerUuid even though
     * the world state, leash, and persistent ownership marker were all valid.
     */
    @GameTest(template = "kinetic_network", timeoutTicks = 80, batch = "chp_stale_worker_state")
    public static void attachmentSurvivesStaleBlockEntityWorkerState(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.attachmentSurvivesStaleBlockEntityWorkerState(helper);
    }

    /**
     * End-to-end regression for the reported shared-network failure.
     *
     * Three normal horses first drive one real Create kinetic graph containing a
     * 36-press stress bank at a sustainable 5 RPM. A fourth horse is then attached
     * on its own vertical shaft branch with movement speed pinned to the configured
     * maximum scaling clamp; that faster source raises the shared graph to ~10.625
     * RPM and makes the same load genuinely overstressed. Severing only the fast
     * crank's shaft branch must let Create tear down/rebuild the graph around the
     * three surviving sources, return the stress/capacity relation to sustainable,
     * and resume actual network rotation without losing any surviving worker.
     */
    @GameTest(template = "kinetic_network", timeoutTicks = 240, batch = "chp_kinetic_branch_loss")
    public static void sharedOverstressedNetworkRecoversAfterFastCrankBranchLoss(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.sharedOverstressedNetworkRecoversAfterFastCrankBranchLoss(helper);
    }

    @GameTest(template = "empty")
    public static void tfcHorseAndTerrainHaveBuiltinCompatibility(GameTestHelper helper) {
        HorsePowerLifecycleGameScenarios.tfcHorseAndTerrainHaveBuiltinCompatibility(helper);
    }

}
