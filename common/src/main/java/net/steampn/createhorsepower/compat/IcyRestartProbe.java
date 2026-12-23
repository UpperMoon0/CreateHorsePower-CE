package net.steampn.createhorsepower.compat;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlock;
import com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlockEntity;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.item.Items;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.steampn.createhorsepower.blocks.crank.HorseCrankEngine;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.WorkerActivityControl;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.content.crank.RedstoneMode;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

/**
 * Test-only, opt-in dedicated-server probe. Two JVM launches use the same isolated
 * world; the read phase never creates a worker or reconstructs one from NBT.
 */
public final class IcyRestartProbe {
    private static final boolean DRAGN = Boolean.getBoolean("createhorsepower.dragnExpected");
    private static final boolean TIERS = Boolean.getBoolean("createhorsepower.tiersExpected");
    private static final String PHASE = System.getProperty("createhorsepower.restart.phase", "");
    private static final BlockPos GIN = new BlockPos(2048 + 143, 70, 2048 + 8);
    private static final BlockPos C1 = new BlockPos(2048 + 8, 70, 2048 + 8);
    private static final BlockPos C2 = new BlockPos(2048 + 40, 70, 2048 + 8);
    // Vanilla and DragN exercise the shared four-worker Gin and two independent
    // cranks. Icy and Tiers retain their separate single-worker acceptance.
    private static final BlockPos[] CRANKS = (Boolean.getBoolean("createhorsepower.icyExpected") || TIERS)
            ? new BlockPos[]{C1, C2} : new BlockPos[]{C1, C2, GIN, GIN, GIN, GIN};
    private static final UUID[] WORKERS = new UUID[CRANKS.length];
    private static final UUID[] IDENTITIES = new UUID[CRANKS.length];
    private static final double[] SAMPLE_X = new double[CRANKS.length];
    private static final double[] SAMPLE_Z = new double[CRANKS.length];
    private static final int[] SAMPLE_TICK = new int[CRANKS.length];
    private static final Properties EVIDENCE = new Properties();
    private static final Mob[] BEFORE_UNLOAD = new Mob[CRANKS.length];
    private static final AbstractHorseCrankBlockEntity[] CRANKS_BEFORE_UNLOAD = new AbstractHorseCrankBlockEntity[CRANKS.length];
    private static int ticks;
    private static int chunkStage;
    private static int stageStartedTick;
    private static int sampleServerTick;
    private static int fullyUnloadedSince = -1;
    private static boolean initialized;
    private static boolean sampled;
    private static boolean done;
    private static int detachedAt = -1;
    private static int nextGinDetach = 2;
    private static boolean partialDone;
    private static int partialSince = -1;
    private static int partialWorker = -1;
    private static final BlockPos CRAFTER_CENTER = C1.above(20);
    private static final String[] GIN_RECIPE = {" BWB ", " GSG ", "WWCWW", " GMG ", " AAA "};
    private static boolean physicalCraftFilled;
    private static boolean physicalCraftDone;
    // Full accessibility and entity ticking end at levels 33/31, but
    // ChunkMap retains holders up to ChunkLevel.MAX_LEVEL (generation
    // dependency radius). To require an actual BE unload rather than a
    // mere demotion, move the receiver beyond that wider radius.
    private static final int TIER_RECEIVER_DISTANCE = 16 * (net.minecraft.server.level.ChunkLevel.MAX_LEVEL
            - net.minecraft.server.level.ChunkLevel.byStatus(net.minecraft.server.level.FullChunkStatus.ENTITY_TICKING) + 2);
    private static final BlockPos TIER_REMOTE = C1.west(TIER_RECEIVER_DISTANCE).below(2);
    private static KineticBlockEntity tierReceiverBefore;
    private static AbstractHorseCrankBlockEntity tierSourceBefore;
    private static Mob tierWorkerBefore;
    private static int tierAbsentSince = -1;
    private static boolean tierPartialDone;

    private IcyRestartProbe() {}

    public static boolean enabled() {
        return !PHASE.isEmpty();
    }

    public static void tick(MinecraftServer server) {
        if (!enabled() || done) return;
        try {
            if (!PHASE.equals("write") && !PHASE.equals("read")) throw new IllegalStateException("Unknown restart phase " + PHASE);
            ServerLevel level = server.overworld();
            if (level == null) return;
            if (++ticks > 1200) throw new IllegalStateException("Restart probe exceeded 1200 actual server ticks (chunkStage=" + chunkStage + ")");
            if (!initialized) initialize(level);
            if (PHASE.equals("write") && CRANKS.length > 2 && !physicalCraftDone) {
                tickPhysicalCraft(level);
                if (!physicalCraftDone) return;
            }
            if (chunkStage == 6) {
                require(level.hasChunkAt(TIER_REMOTE) && !tierReceiverBefore.isRemoved()
                                && level.getBlockEntity(TIER_REMOTE) == tierReceiverBefore,
                        "Independent tier receiver unloaded with source");
                boolean sourceLoaded = level.hasChunkAt(C1);
                boolean sourceRemoved = tierSourceBefore.isRemoved();
                boolean workerLoaded = level.getEntity(WORKERS[0]) != null;
                if ((ticks - stageStartedTick) % 40 == 0) {
                    EVIDENCE.setProperty("tier.sourceLoaded", Boolean.toString(sourceLoaded));
                    EVIDENCE.setProperty("tier.sourceRemoved", Boolean.toString(sourceRemoved));
                    EVIDENCE.setProperty("tier.workerLoaded", Boolean.toString(workerLoaded));
                    EVIDENCE.setProperty("tier.workerRemovalReason", String.valueOf(tierWorkerBefore.getRemovalReason()));
                    EVIDENCE.setProperty("tier.forcedChunkCount", Integer.toString(level.getForcedChunks().size()));
                    System.out.println("CHP_TIER_ISOLATION " + ticks + " loaded=" + sourceLoaded
                            + " removed=" + sourceRemoved + " worker=" + workerLoaded
                            + " forced=" + level.getForcedChunks().size());
                }
                if (sourceLoaded || !sourceRemoved || workerLoaded) {
                    tierAbsentSince = -1;
                    return;
                }
                require(tierWorkerBefore.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK,
                        "Tier source worker disappeared without chunk unload");
                if (tierAbsentSince < 0) tierAbsentSince = ticks;
                if (ticks - tierAbsentSince < 40) return;
                EVIDENCE.setProperty("tier.sourceAbsentTicks", Integer.toString(ticks - tierAbsentSince));
                EVIDENCE.setProperty("tier.receiverRetained", "true");
                // Create can retain unloaded-network capacity and speed. Record
                // the observed speed; do not assume an unloaded source was destroyed.
                EVIDENCE.setProperty("tier.receiverRpmWhileSourceUnloaded", Float.toString(tierReceiverBefore.getSpeed()));
                forceTestChunks(level, true);
                chunkStage = 7;
                stageStartedTick = ticks;
                return;
            }
            if (chunkStage == 7) {
                if (ticks - stageStartedTick < 60 || !workersTicking(level)) return;
                require(requireCrank(level, 0) != tierSourceBefore && requireWorker(level, 0) != tierWorkerBefore,
                        "Tier source/worker did not reconstruct after independent unload");
                require(level.getBlockEntity(TIER_REMOTE) == tierReceiverBefore,
                        "Independent receiver was replaced during source reload");
                assertTierRemote(level);
                EVIDENCE.setProperty("tier.independentRecovered", "true");
                tierPartialDone = true;
                captureSamples(level);
                chunkStage = 0;
                return;
            }
            if (chunkStage == 4) {
                // The isolated western ticket leaves the Gin's own chunk FULL,
                // but the adjacent eastern chunk is outside its FULL radius.
                // This is a real border demotion, not a synthetic removed flag.
                var gin = CRANKS_BEFORE_UNLOAD[2];
                require(level.hasChunkAt(GIN) && !gin.isRemoved(),
                        "Partial unload unexpectedly discarded the Gin hub");
                for (int i = 2; i < WORKERS.length; i++) {
                    require(engine(gin, i).isAssignedWorker(WORKERS[i]),
                            "Hub discarded an assignment during partial unload " + i);
                    require(IDENTITIES[i].equals(engine(gin, i).crankInstanceUuid()),
                            "Hub changed an arm identity during partial unload " + i);
                    if (partialWorker < 0 && level.getEntity(WORKERS[i]) == null
                            && BEFORE_UNLOAD[i].getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK
                            && !level.hasChunkAt(BEFORE_UNLOAD[i].blockPosition())) {
                        partialWorker = i;
                    }
                }
                if (partialWorker < 0) return;
                if (level.getEntity(WORKERS[partialWorker]) != null
                        || level.hasChunkAt(BEFORE_UNLOAD[partialWorker].blockPosition())) {
                    partialWorker = -1;
                    partialSince = -1;
                    return;
                }
                if (partialSince < 0) partialSince = ticks;
                if (ticks - partialSince < 40) return;
                EVIDENCE.setProperty("gin.partialWorker", Integer.toString(partialWorker));
                EVIDENCE.setProperty("gin.partialWorkerUuid", WORKERS[partialWorker].toString());
                EVIDENCE.setProperty("gin.partialAbsentTicks", Integer.toString(ticks - partialSince));
                EVIDENCE.setProperty("gin.partialHubRetained", "true");
                forceFixture(level, GIN, true);
                level.setChunkForced((GIN.getX() >> 4) - 2, GIN.getZ() >> 4, false);
                chunkStage = 5;
                stageStartedTick = ticks;
                return;
            }
            if (chunkStage == 5) {
                if (ticks - stageStartedTick < 60 || !workersTicking(level)) return;
                require(requireCrank(level, 2) == CRANKS_BEFORE_UNLOAD[2],
                        "Partial unload did not preserve the same hub object");
                require(requireWorker(level, partialWorker) != BEFORE_UNLOAD[partialWorker],
                        "Partial reload did not reconstruct the unloaded worker");
                EVIDENCE.setProperty("gin.partialRecovered", "true");
                partialDone = true;
                captureSamples(level);
                chunkStage = 0;
                return;
            }
            if (chunkStage == 1) {
                // Do not ask for block entities/chunks while awaiting unload:
                // every lookup here is an index or already-loaded-state query.
                for (int i = 0; i < CRANKS.length; i++) {
                    // FULL accessibility and entity sections can disappear before
                    // ChunkMap finishes its pending-unload/save callback. Only
                    // actual Level.unload invalidates the old block entity.
                    if (level.getEntity(WORKERS[i]) != null || level.hasChunkAt(CRANKS[i])
                            || !CRANKS_BEFORE_UNLOAD[i].isRemoved()) {
                        fullyUnloadedSince = -1;
                        return;
                    }
                    require(BEFORE_UNLOAD[i].getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK,
                            "Worker vanished for a reason other than real chunk unloading " + i);
                }
                if (fullyUnloadedSince < 0) fullyUnloadedSince = ticks;
                // Let the chunk source's recent-lookup caches drain while every
                // observed fixture remains absent and invalidated. Re-forcing
                // immediately can legitimately cancel an asynchronous unload.
                if (ticks - fullyUnloadedSince < 20) return;
                server.saveEverything(true, true, true);
                for (int i = 0; i < CRANKS.length; i++) {
                    EVIDENCE.setProperty("worker." + i + ".chunkUnloaded", "true");
                    EVIDENCE.setProperty("worker." + i + ".blockEntityUnloaded", "true");
                    EVIDENCE.setProperty("worker." + i + ".unloadedQuiescenceTicks", Integer.toString(ticks - fullyUnloadedSince));
                }
                forceTestChunks(level, true);
                chunkStage = 2;
                stageStartedTick = ticks;
                return;
            }
            if (chunkStage == 2) {
                if (ticks - stageStartedTick < 60 || !workersTicking(level)) return;
                for (int i = 0; i < CRANKS.length; i++) {
                    require(requireWorker(level, i) != BEFORE_UNLOAD[i], "Chunk reload reused an unloaded object " + i);
                    require(requireCrank(level, i) != CRANKS_BEFORE_UNLOAD[i], "Chunk reload reused a block entity " + i);
                    EVIDENCE.setProperty("worker." + i + ".chunkReloaded", "true");
                }
                captureSamples(level);
                chunkStage = 3;
                return;
            }
            if (detachedAt >= 0) {
                if (ticks - detachedAt < 20) return;
                if (TIERS) {
                    require(level.getBlockEntity(TIER_REMOTE) instanceof KineticBlockEntity, "Remote tier receiver missing after detach");
                    var remote = (KineticBlockEntity) level.getBlockEntity(TIER_REMOTE);
                    require(remote.getSpeed() == 0 && remote.getTheoreticalSpeed() == 0,
                            "Remote tier receiver retained output from removed worker");
                    require(!remote.hasNetwork() || remote.getOrCreateNetwork().calculateCapacity() == 0,
                            "Remote tier receiver retained source capacity after detach");
                    EVIDENCE.setProperty("tier.noResidualPower", "true");
                    server.saveEverything(true, true, true);
                    finish(server, "PASS", "tiered receiver recovered from source unload and cold restart; no residual power after detach");
                    return;
                }
                assertGinNetwork(level, CRANKS.length - nextGinDetach);
                if (nextGinDetach < CRANKS.length) {
                    int i = nextGinDetach++;
                    var gin = requireCrank(level, i);
                    detachAndVerify(level, gin, i);
                    EVIDENCE.setProperty("gin.remainingAfter." + i, Integer.toString(CRANKS.length - nextGinDetach));
                    detachedAt = ticks;
                    return;
                }
                EVIDENCE.setProperty("gin.noResidualPower", "true");
                server.saveEverything(true, true, true);
                finish(server, "PASS", "persisted workers resumed in a fresh JVM; original AI and attachments restored");
                return;
            }
            if (ticks < 60) return;
            if (!sampled) {
                if (!workersTicking(level)) return;
                captureSamples(level);
                return;
            }
            if (ticks - sampleServerTick < 30) return;
            verifySamples(level);
            if (PHASE.equals("write") && chunkStage == 0) {
                for (int i = 0; i < CRANKS.length; i++) {
                    BEFORE_UNLOAD[i] = requireWorker(level, i);
                    CRANKS_BEFORE_UNLOAD[i] = requireCrank(level, i);
                    EVIDENCE.setProperty("worker." + i + ".preUnloadDisplacement", EVIDENCE.getProperty("worker." + i + ".displacement"));
                }
                server.saveEverything(true, true, true);
                if (TIERS && !tierPartialDone) {
                    assertTierRemote(level);
                    tierReceiverBefore = (KineticBlockEntity) level.getBlockEntity(TIER_REMOTE);
                    tierSourceBefore = requireCrank(level, 0);
                    tierWorkerBefore = requireWorker(level, 0);
                    forceTestChunks(level, false);
                    level.setChunkForced(TIER_REMOTE.getX() >> 4, TIER_REMOTE.getZ() >> 4, true);
                    chunkStage = 6;
                    stageStartedTick = ticks;
                    return;
                }
                if (CRANKS.length > 2 && !partialDone) {
                    // Keep a western ticket two chunks from the hub. The
                    // eastern orbit crosses a real chunk boundary (Gin x=2191).
                    level.setChunkForced((GIN.getX() >> 4) - 2, GIN.getZ() >> 4, true);
                    forceFixture(level, GIN, false);
                    chunkStage = 4;
                    stageStartedTick = ticks;
                    return;
                }
                forceTestChunks(level, false);
                chunkStage = 1;
                stageStartedTick = ticks;
                return;
            }
            if (PHASE.equals("read") && (CRANKS.length > 2 || TIERS)) {
                detachedAt = ticks;
                return;
            }
            server.saveEverything(true, true, true);
            finish(server, "PASS", PHASE.equals("write")
                    ? "actual indexed ticks, orbit and chunk reload verified; world saved for a fresh JVM"
                    : "persisted workers resumed in a fresh JVM; original AI and attachments restored");
        } catch (Throwable failure) {
            finish(server, "FAIL", failure.toString());
        }
    }

    // A forced chunk can become available well before its entities start ticking.
    // Measure warmup on the restored bodies, never on the AI or RPM under test.
    // The 1200-server-tick deadline still fails missing or frozen workers.
    private static boolean workersTicking(ServerLevel level) {
        for (int i = 0; i < WORKERS.length; i++) {
            Entity body = level.getEntity(WORKERS[i]);
            if (!(body instanceof Mob mob) || mob.tickCount < 60) return false;
        }
        return true;
    }

    private static BlockPos crafterPos(int col, int row) {
        return CRAFTER_CENTER.offset(col - 2, -row, 0);
    }

    private static BlockPos motorPos() { return crafterPos(5, 2).south(); }
    private static BlockPos outputPos() { return crafterPos(2, 4).below(); }

    private static void buildPhysicalCraft(ServerLevel level) {
        // Build only the 17 occupied cells of the released mechanical recipe, all
        // facing NORTH. Each row converges toward its center, then down the spine.
        for (int row = 0; row < GIN_RECIPE.length; row++) for (int col = 0; col < 5; col++) {
            if (GIN_RECIPE[row].charAt(col) == ' ') continue;
            Direction target = col < 2 ? Direction.EAST : col > 2 ? Direction.WEST : Direction.DOWN;
            var base = AllBlocks.MECHANICAL_CRAFTER.getDefaultState()
                    .setValue(HorizontalKineticBlock.HORIZONTAL_FACING, Direction.NORTH);
            // Placement's pointingFromFacing helper expects the clicked face,
            // not the desired output. Resolve the actual target direction.
            var state = MechanicalCrafterBlock.POINTING.getPossibleValues().stream()
                    .map(pointing -> base.setValue(MechanicalCrafterBlock.POINTING, pointing))
                    .filter(candidate -> MechanicalCrafterBlock.getTargetDirection(candidate) == target)
                    .findFirst().orElseThrow();
            require(MechanicalCrafterBlock.getTargetDirection(state) == target,
                    "Create crafter direction mapping mismatch");
            level.setBlock(crafterPos(col, row), state, 3);
        }
        level.setBlock(outputPos(), Blocks.CHEST.defaultBlockState(), 3);
        // The crafters are small cogs internally; feed an actual small cog next
        // to the center row via a creative motor on its Z-axis shaft.
        level.setBlock(crafterPos(5, 2), AllBlocks.COGWHEEL.getDefaultState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Z), 3);
        level.setBlock(motorPos(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(DirectionalKineticBlock.FACING, Direction.NORTH), 3);
    }

    private static ItemStack ingredient(char c) {
        if (c == 'W') return new ItemStack(Items.OAK_LOG);
        if (c == 'C') return new ItemStack(BlockRegister.HORSE_CRANK.get());
        String path = switch (c) {
            case 'B' -> "brass_sheet";
            case 'G' -> "large_cogwheel";
            case 'S' -> "shaft";
            case 'M' -> "mechanical_bearing";
            case 'A' -> "andesite_casing";
            default -> throw new IllegalStateException("Unexpected ingredient " + c);
        };
        var id = CHPApi.id("create", path);
        require(BuiltInRegistries.ITEM.containsKey(id), "Create ingredient missing " + id);
        return new ItemStack(BuiltInRegistries.ITEM.get(id));
    }

    private static void tickPhysicalCraft(ServerLevel level) {
        var motor = (CreativeMotorBlockEntity) level.getBlockEntity(motorPos());
        var root = (MechanicalCrafterBlockEntity) level.getBlockEntity(crafterPos(2, 4));
        require(motor != null && root != null, "Physical assembly fixture missing");
        motor.generatedSpeed.setValue(128);
        if (!physicalCraftFilled) {
            var chain = RecipeGridHandler.getAllCraftersOfChain(root);
            require(chain != null && chain.size() == 17, "Create physical routing did not discover 17 crafters");
            if (!motor.hasNetwork() || chain.stream().anyMatch(crafter -> crafter.getSpeed() == 0
                    || !crafter.hasNetwork() || crafter.getOrCreateNetwork() != motor.getOrCreateNetwork())) return;
            for (int row = 0; row < GIN_RECIPE.length; row++) for (int col = 0; col < 5; col++) {
                char c = GIN_RECIPE[row].charAt(col);
                if (c == ' ') continue;
                var crafter = (MechanicalCrafterBlockEntity) level.getBlockEntity(crafterPos(col, row));
                require(crafter.getInventory().insertItem(0, ingredient(c), false).isEmpty(),
                        "Create crafter rejected recipe ingredient " + row + "/" + col);
            }
            EVIDENCE.setProperty("gin.physicalPoweredCrafters", Integer.toString(chain.size()));
            physicalCraftFilled = true;
            return;
        }
        var chest = (ChestBlockEntity) level.getBlockEntity(outputPos());
        require(chest != null, "Physical recipe output chest missing");
        int replacements = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            ItemStack stack = chest.getItem(i);
            if (stack.isEmpty()) continue;
            require(stack.is(BlockRegister.HORSE_GIN.get().asItem()), "Unexpected physical crafter output " + stack);
            replacements += stack.getCount();
        }
        if (replacements == 0) return;
        require(replacements == 1, "Physical Gin recipe produced an incorrect quantity");
        require(RecipeGridHandler.getAllCraftersOfChain(root).stream()
                        .noneMatch(MechanicalCrafterBlockEntity::craftingItemPresent),
                "Physical Gin assembly left input in its chain");
        EVIDENCE.setProperty("gin.physicalRecipeOutput", "createhorsepower:horse_gin");
        EVIDENCE.setProperty("gin.physicalRecipeCount", "1");
        physicalCraftDone = true;
    }

    private static HorseCrankEngine engine(AbstractHorseCrankBlockEntity machine, int index) {
        return index < 2 ? machine.engine() : machine.engineFor(WORKERS[index]);
    }

    private static void assertGinNetwork(ServerLevel level, int expectedWorkers) {
        if (CRANKS.length == 2) return;
        var gin = requireCrank(level, 2);
        require(gin.isGin() && gin.occupied() == expectedWorkers, "Gin occupancy mismatch");
        require(level.getBlockEntity(GIN.below()) instanceof KineticBlockEntity, "Gin receiver missing");
        var receiver = (KineticBlockEntity) level.getBlockEntity(GIN.below());
        if (expectedWorkers == 0) {
            require(gin.getGeneratedSpeed() == 0 && gin.getSpeed() == 0 && receiver.getSpeed() == 0,
                    "Gin/receiver retained rotation after last detach");
            require(!receiver.hasNetwork() || receiver.getOrCreateNetwork().calculateCapacity() == 0,
                    "Gin left residual receiver capacity");
            return;
        }
        require(gin.hasNetwork() && receiver.hasNetwork()
                        && gin.getOrCreateNetwork() == receiver.getOrCreateNetwork(),
                "Gin and shaft must share one real Create network");
        require(receiver.getSpeed() != 0 && Math.abs(receiver.getTheoreticalSpeed() - gin.getTheoreticalSpeed()) < .001F,
                "Gin failed to transmit live output");
        require(gin.getOrCreateNetwork().sources.containsKey(gin), "Gin not registered as network source");
        float expectedStress = 0;
        for (int i = 2; i < CRANKS.length; i++) {
            var arm = engine(gin, i);
            if (arm.isAssignedWorker(WORKERS[i])) expectedStress += arm.outputStress();
        }
        require(expectedStress > 0 && Math.abs(gin.calculateAddedStressCapacity() * Math.abs(gin.getGeneratedSpeed())
                - expectedStress) < .1F, "Gin aggregate stress differs from live independent arms");
        require(Math.abs(gin.getOrCreateNetwork().calculateCapacity() - expectedStress) < .1F,
                "Actual network capacity differs from independent sweep sum");
    }

    private static void assertTierRemote(ServerLevel level) {
        if (!TIERS) return;
        var source = requireCrank(level, 0);
        require(level.getBlockEntity(TIER_REMOTE) instanceof KineticBlockEntity, "Remote tier shaft missing");
        var receiver = (KineticBlockEntity) level.getBlockEntity(TIER_REMOTE);
        require(receiver.getSpeed() != 0 && Math.abs(Math.abs(receiver.getSpeed()) - Math.abs(source.getSpeed())) < .001f,
                "Remote tier shaft failed to recover source rotation");
        require(source.hasNetwork() && receiver.hasNetwork()
                        && source.getOrCreateNetwork() == receiver.getOrCreateNetwork()
                        && source.getOrCreateNetwork().sources.containsKey(source),
                "Remote tier shaft failed to join source network");
        float expectedCapacity = source.calculateAddedStressCapacity() * Math.abs(source.getGeneratedSpeed());
        require(expectedCapacity > 0 && Math.abs(receiver.getOrCreateNetwork().calculateCapacity() - expectedCapacity) < .1f,
                "Remote tier receiver capacity differs from actual source");
        EVIDENCE.setProperty("tier.remoteRpm", Float.toString(receiver.getSpeed()));
        EVIDENCE.setProperty("tier.remoteCapacity", Float.toString(receiver.getOrCreateNetwork().calculateCapacity()));
    }

    private static void captureSamples(ServerLevel level) {
        assertGinNetwork(level, 4);
        assertTierRemote(level);
        for (int i = 0; i < CRANKS.length; i++) {
            Mob worker = requireWorker(level, i);
            AbstractHorseCrankBlockEntity crank = requireCrank(level, i);
            EVIDENCE.setProperty("worker." + i + ".sampleTick", Integer.toString(worker.tickCount));
            EVIDENCE.setProperty("worker." + i + ".sampleServerTick", Integer.toString(ticks));
            require(worker.getUUID().equals(engine(crank, i).getWorkerUuid()), "Loaded crank lost saved worker UUID " + i);
            require(IDENTITIES[i].equals(engine(crank, i).crankInstanceUuid()), "Crank instance UUID changed across reload " + i);
            require(engine(crank, i).isWorkerAttachmentValid(worker), "Attachment did not recover " + i);
            require(worker.isNoAi() && WorkerActivityControl.isOwnedBy(worker, CRANKS[i], IDENTITIES[i]),
                    "Working worker must have crank-owned AI suppression " + i
                    + " state=" + engine(crank, i).details() + " ticks=" + worker.tickCount
                    + " rpm=" + engine(crank, i).generatedSpeed() + " physicallyReady=" + engine(crank, i).canPhysicallyWork()
                    + " invalidTiles=" + engine(crank, i).getInvalidBlockCount() + " pos=" + worker.position()
                    + " hp=" + worker.getHealth() + "/" + worker.getMaxHealth());
            SAMPLE_X[i] = worker.getX();
            SAMPLE_Z[i] = worker.getZ();
            SAMPLE_TICK[i] = worker.tickCount;
        }
        sampled = true;
        sampleServerTick = ticks;
    }

    private static void verifySamples(ServerLevel level) {
        assertGinNetwork(level, 4);
        assertTierRemote(level);
        for (int i = 0; i < CRANKS.length; i++) {
            Mob worker = requireWorker(level, i);
            AbstractHorseCrankBlockEntity crank = requireCrank(level, i);
            double dx = worker.getX() - SAMPLE_X[i];
            double dz = worker.getZ() - SAMPLE_Z[i];
            double displacement = Math.sqrt(dx * dx + dz * dz);
            require(worker.tickCount >= SAMPLE_TICK[i] + 20, "Indexed worker is not actually ticking " + i);
            require(worker.isNoAi() && WorkerActivityControl.isOwnedBy(worker, CRANKS[i], IDENTITIES[i]),
                    "Working worker lost AI control during orbit " + i);
            require(displacement > 0.02D, "Worker did not actually orbit after reload " + i);
            require(Math.abs(engine(crank, i).generatedSpeed()) > 0.01F, "Crank has no live generated output " + i);
            UUID expectedUuid = WORKERS[i];
            long count = level.getEntitiesOfClass(Mob.class, new AABB(CRANKS[i]).inflate(12),
                    candidate -> expectedUuid.equals(candidate.getUUID())).size();
            require(count == 1, "Expected exactly one indexed body for persisted worker " + i + ", found " + count);
            EVIDENCE.setProperty("worker." + i + ".uuid", worker.getUUID().toString());
            EVIDENCE.setProperty("worker." + i + ".type", BuiltInRegistries.ENTITY_TYPE.getKey(worker.getType()).toString());
            EVIDENCE.setProperty("worker." + i + ".crank", engine(crank, i).crankInstanceUuid().toString());
            EVIDENCE.setProperty("worker." + i + ".displacement", Double.toString(displacement));
            EVIDENCE.setProperty("worker." + i + ".tickDelta", Integer.toString(worker.tickCount - SAMPLE_TICK[i]));
            EVIDENCE.setProperty("worker." + i + ".rpm", Float.toString(engine(crank, i).generatedSpeed()));
            EVIDENCE.setProperty("worker." + i + ".attachmentMode", engine(crank, i).attachmentMode().serializedName());
            if (TIERS) {
                var receiver = level.getBlockEntity(CRANKS[i].below());
                require(receiver instanceof KineticBlockEntity, "Tiered receiver missing");
                var kinetic = (KineticBlockEntity) receiver;
                require(kinetic.getSpeed() != 0 && Math.abs(kinetic.getSpeed() - crank.getSpeed()) < 0.001f,
                        "Tiered receiver did not recover actual rotation");
                require(crank.hasNetwork() && kinetic.hasNetwork() && crank.getOrCreateNetwork() == kinetic.getOrCreateNetwork(),
                        "Tiered receiver recovered in a different kinetic network");
                require(kinetic.getOrCreateNetwork().sources.containsKey(crank)
                        && kinetic.getOrCreateNetwork().calculateCapacity() > 0, "Generator has no real network source capacity");
                EVIDENCE.setProperty("worker." + i + ".receiverRpm", Float.toString(kinetic.getSpeed()));
                EVIDENCE.setProperty("worker." + i + ".capacity", Float.toString(kinetic.getOrCreateNetwork().calculateCapacity()));
            }
            if (PHASE.equals("read") && i < 2) {
                detachAndVerify(level, crank, i);
                require(crank.getGeneratedSpeed() == 0 && crank.calculateAddedStressCapacity() == 0,
                        "Detached worker left residual source output");
            }
        }
    }

    private static void detachAndVerify(ServerLevel level, AbstractHorseCrankBlockEntity crank, int i) {
        Mob worker = requireWorker(level, i);
        engine(crank, i).detachWorker(true);
        require(!worker.isLeashed(), "Detach left a leash after restart " + i);
        require(!WorkerAttachmentControl.hasMarker(worker) && !WorkerActivityControl.hasMarker(worker),
                "Detach left ownership markers " + i);
        require(worker.isNoAi() == (i % 2 == 1), "Original NoAI baseline was not restored " + i);
        EVIDENCE.setProperty("worker." + i + ".restoredNoAi", Boolean.toString(worker.isNoAi()));
    }

    private static void forceTestChunks(ServerLevel level, boolean forced) {
        for (BlockPos pos : java.util.Arrays.stream(CRANKS).distinct().toList()) {
            forceFixture(level, pos, forced);
        }
        if (TIERS) {
            for (int x = TIER_REMOTE.getX() >> 4; x <= (C1.getX() >> 4); x++)
                level.setChunkForced(x, C1.getZ() >> 4, forced);
        }
    }

    private static void forceFixture(ServerLevel level, BlockPos pos, boolean forced) {
        // Probe-only tickets are distant from spawn and all players.
        for (int x = (pos.getX() >> 4) - 1; x <= (pos.getX() >> 4) + 1; x++) {
            for (int z = (pos.getZ() >> 4) - 1; z <= (pos.getZ() >> 4) + 1; z++) level.setChunkForced(x, z, forced);
        }
        if (forced) level.getChunkAt(pos);
    }

    private static void initialize(ServerLevel level) throws Exception {
        require(Files.isRegularFile(directory().resolve(".chp-isolated-restart-probe")), "Missing isolated restart directory sentinel");
        require(Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize().equals(directory().toAbsolutePath().normalize()),
                "Restart evidence directory must be the dedicated server working directory");
        boolean icy = BuiltInRegistries.ENTITY_TYPE.containsKey(CHPApi.id(IcyBetterHorses.NAMESPACE, "arabian_horse"));
        require(icy == Boolean.getBoolean("createhorsepower.icyExpected"), "Actual Icy dependency presence differs from requested mode");
        EVIDENCE.setProperty("icy", Boolean.toString(icy));
        require(BuiltInRegistries.ENTITY_TYPE.containsKey(CHPApi.id("dragnlivestock", "o_horse")) == DRAGN
                && BuiltInRegistries.ENTITY_TYPE.containsKey(CHPApi.id("dragnlivestock", "o_cow")) == DRAGN,
                "Actual DragN dependency presence differs from requested mode");
        var tierShaft = BuiltInRegistries.BLOCK.get(CHPApi.id("createtiers", "shaft_chp_acceptance"));
        require((tierShaft != Blocks.AIR) == TIERS, "Create Tiers restart fixture differs from requested mode");
        EVIDENCE.setProperty("dragn", Boolean.toString(DRAGN));
        EVIDENCE.setProperty("tiers", Boolean.toString(TIERS));
        EVIDENCE.setProperty("phase", PHASE);
        EVIDENCE.setProperty("workerCount", Integer.toString(CRANKS.length));
        EVIDENCE.setProperty("pid", Long.toString(ProcessHandle.current().pid()));
        forceTestChunks(level, true);
        if (PHASE.equals("read")) {
            Properties saved = new Properties();
            try (InputStream in = Files.newInputStream(directory().resolve("restart-write.properties"))) { saved.load(in); }
            require("PASS".equals(saved.getProperty("status")), "Write phase did not complete");
            require(Boolean.toString(icy).equals(saved.getProperty("icy"))
                    && Boolean.toString(DRAGN).equals(saved.getProperty("dragn"))
                    && Boolean.toString(TIERS).equals(saved.getProperty("tiers"))
                    && Integer.toString(CRANKS.length).equals(saved.getProperty("workerCount")),
                    "Restart mod mode or worker count differs from saved world");
            for (int i = 0; i < CRANKS.length; i++) {
                WORKERS[i] = UUID.fromString(saved.getProperty("worker." + i + ".uuid"));
                IDENTITIES[i] = UUID.fromString(saved.getProperty("worker." + i + ".crank"));
            }
        } else {
            require(!Files.exists(directory().resolve("restart-write.properties")), "Write probe refuses to overwrite previous evidence");
            for (int i = 0; i < CRANKS.length; i++) {
                BlockPos pos = CRANKS[i];
                if (i <= 2) {
                    for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
                        level.setBlock(pos.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
                        for (int y = 0; y <= 4; y++) level.setBlock(pos.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                    }
                    if (i == 2) {
                        level.setBlock(pos.below(), AllBlocks.SHAFT.getDefaultState()
                                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
                        level.setBlock(pos, BlockRegister.HORSE_GIN.get().defaultBlockState(), 3);
                    } else {
                        if (TIERS) level.setBlock(pos.below(), tierShaft.defaultBlockState()
                                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
                        level.setBlock(pos, BlockRegister.HORSE_CRANK.get().defaultBlockState(), 3);
                        if (TIERS && i == 0) {
                            // AXIS=Z gearbox exposes vertical input and X output.
                            level.setBlock(pos.below(2), AllBlocks.GEARBOX.getDefaultState()
                                    .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Z), 3);
                            for (int dx = 1; dx < TIER_RECEIVER_DISTANCE; dx++)
                                level.setBlock(pos.west(dx).below(2), AllBlocks.SHAFT.getDefaultState()
                                        .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X), 3);
                            level.setBlock(TIER_REMOTE, tierShaft.defaultBlockState()
                                    .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X), 3);
                        }
                    }
                }
                AbstractHorseCrankBlockEntity crank = requireCrank(level, i);
                EntityType<?> type = DRAGN
                        ? BuiltInRegistries.ENTITY_TYPE.get(CHPApi.id("dragnlivestock", i % 2 == 0 ? "o_horse" : "o_cow"))
                        : icy ? BuiltInRegistries.ENTITY_TYPE.get(CHPApi.id(IcyBetterHorses.NAMESPACE, "arabian_horse")) : EntityType.HORSE;
                Mob horse = (Mob) type.create(level);
                require(horse != null, "Released worker factory returned null");
                double angle = (i - 2) * Math.PI / 2;
                horse.moveTo(pos.getX() + 0.5 + (i < 2 ? 2.5 : 4.5 * Math.cos(angle)),
                        pos.getY(), pos.getZ() + 0.5 + (i < 2 ? 0 : 4.5 * Math.sin(angle)), 0, 0);
                if (horse instanceof AgeableMob adult) adult.setAge(0);
                if (horse instanceof Horse vanillaHorse) vanillaHorse.setTamed(true);
                horse.setNoAi(i % 2 == 1);
                require(level.addFreshEntity(horse), "Could not register real worker");
                crank.setRedstoneMode(RedstoneMode.IGNORE);
                var arm = i < 2 ? crank.engine() : crank.nearestVacantArm(horse);
                require(arm != null, "Gin sweep unavailable " + i);
                if (i == 3 || i == 4) {
                    ItemStack item = new ItemStack(i == 3 ? BlockRegister.HARNESS.get() : BlockRegister.YOKE.get());
                    var attachment = AttachmentProfileRegistry.resolve(item).orElseThrow();
                    arm.attachWorker(horse, WorkerResolver.resolve(horse, arm.machinePolicy().id().toString()), attachment, item);
                } else {
                    horse.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(level, pos), false);
                    arm.attachWorker(horse, WorkerResolver.resolve(horse, arm.machinePolicy().id().toString()));
                }
                WORKERS[i] = horse.getUUID();
                IDENTITIES[i] = arm.crankInstanceUuid();
            }
        }
        if (PHASE.equals("write") && CRANKS.length > 2) buildPhysicalCraft(level);
        initialized = true;
    }

    private static AbstractHorseCrankBlockEntity requireCrank(ServerLevel level, int i) {
        require(level.getBlockEntity(CRANKS[i]) instanceof AbstractHorseCrankBlockEntity, "Saved crank missing " + i);
        return (AbstractHorseCrankBlockEntity) level.getBlockEntity(CRANKS[i]);
    }

    private static Mob requireWorker(ServerLevel level, int i) {
        Entity entity = level.getEntity(WORKERS[i]);
        require(entity instanceof Mob && entity.isAlive() && !entity.isRemoved(), "Saved indexed worker missing " + i);
        return (Mob) entity;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static Path directory() {
        String path = System.getProperty("createhorsepower.restart.dir");
        if (path == null || path.isBlank()) throw new IllegalStateException("Restart probe requires explicit isolated directory");
        return Path.of(path);
    }

    private static void finish(MinecraftServer server, String status, String message) {
        if (done) return;
        done = true;
        EVIDENCE.setProperty("status", status);
        EVIDENCE.setProperty("message", message);
        try {
            Files.createDirectories(directory());
            try (OutputStream out = Files.newOutputStream(directory().resolve("restart-" + PHASE + ".properties"))) {
                EVIDENCE.store(out, "CHP isolated separate-process restart acceptance");
            }
        } catch (Exception e) {
            System.err.println("CHP_RESTART_PROBE could not write evidence: " + e);
        }
        System.out.println("CHP_RESTART_PROBE " + PHASE + " " + status + " " + message);
        server.halt(false);
    }
}
