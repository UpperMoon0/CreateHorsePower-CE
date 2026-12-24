package net.steampn.createhorsepower.compat;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.steampn.createhorsepower.blocks.crank.GinSpatialIndex;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.WorkerActivityControl;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.crank.RedstoneMode;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

/** Opt-in integrated-server acceptance. A real connected client is the only
 * source of tickets around this far-from-spawn four-arm fixture. */
public final class NaturalPlayerChunkProbe {
    private static final String DIRECTORY = System.getenv("CHP_NATURAL_PLAYER_CHUNKS_DIR");
    private static final BlockPos GIN = new BlockPos(4096 + 15, 70, 4096 + 8);
    private static final BlockPos NEAR = GIN.west(7).above(3);
    private static final BlockPos FAR = NEAR.east(1024);
    private static final UUID[] WORKERS = new UUID[4];
    private static final UUID[] ARMS = new UUID[4];
    private static final String[] ATTACHMENTS = new String[4];
    private static final Mob[] BODIES = new Mob[4];
    private static final double[] X = new double[4], Z = new double[4];
    private static final int[] BODY_TICKS = new int[4];
    private static final Properties EVIDENCE = new Properties();
    private static AbstractHorseCrankBlockEntity originalGin;
    private static KineticBlockEntity originalReceiver;
    private static UUID clientIdentity;
    private static int state, ticks, stageTick, absentSince = -1, nextDetach;
    private static float initialRpm, initialCapacity;
    private static boolean done;
    private static int rejectedAt = -1;
    private static final Vec3 PACKET_TARGET = Vec3.atBottomCenterOf(GIN).add(4.5,3.3,0);
    private static final Vec3 PACKET_FEET = Vec3.atBottomCenterOf(GIN).add(7,1.7,-1);

    private NaturalPlayerChunkProbe() {}

    public static boolean enabled() { return DIRECTORY != null && !DIRECTORY.isBlank(); }

    private static Path directory() { return Path.of(DIRECTORY).toAbsolutePath().normalize(); }

    public static void tick(MinecraftServer server) {
        if (!enabled() || done) return;
        try {
            require(!server.isDedicatedServer(), "Natural chunk probe requires an integrated server");
            require(Files.isRegularFile(directory().resolve(".chp-isolated-natural-player-probe"))
                    && directory().equals(Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize()),
                    "Natural chunk test must run in its isolated fixture copy");
            ServerLevel level = server.overworld();
            if (level == null) return;
            var players = server.getPlayerList().getPlayers();
            if (players.isEmpty() && state == 0) return;
            require(players.size() == 1, "Expected exactly one genuine connected integrated player");
            ServerPlayer player = players.get(0);
            require(player.level() == level && player.connection != null, "Expected an Overworld player connection");
            require(level.getForcedChunks().isEmpty(), "Natural chunk test unexpectedly has forced chunks");
            if (state != 0) require(player.getUUID().equals(clientIdentity), "Player connection changed during probe");
            require(++ticks <= 1800, "Natural chunk probe deadline, state=" + state);
            switch (state) {
                case 0 -> {
                    require(!Files.exists(directory().resolve("natural-player-chunks.properties")), "Refusing to overwrite evidence");
                    clientIdentity = player.getUUID();
                    EVIDENCE.setProperty("playerUuid", clientIdentity.toString());
                    EVIDENCE.setProperty("viewDistance", Integer.toString(server.getPlayerList().getViewDistance()));
                    EVIDENCE.setProperty("simulationDistance", Integer.toString(server.getPlayerList().getSimulationDistance()));
                    int retentionRadius = Math.max(server.getPlayerList().getViewDistance(), server.getPlayerList().getSimulationDistance())
                            + net.minecraft.server.level.ChunkLevel.MAX_LEVEL
                            - net.minecraft.server.level.ChunkLevel.byStatus(net.minecraft.server.level.FullChunkStatus.ENTITY_TICKING) + 2;
                    require((FAR.getX() - GIN.getX()) / 16 > retentionRadius, "Far player must leave generation retention radius");
                    EVIDENCE.setProperty("forcedChunkCount", "0");
                    require(!level.hasChunkAt(GIN), "Fixture unexpectedly already loaded");
                    player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    move(player, NEAR);
                    advance(1);
                }
                case 1 -> {
                    if (!near(player, NEAR) || !neighborhoodLoaded(level)) return;
                    createFixture(level);
                    advance(2);
                }
                case 2 -> {
                    if (!workersTicking(level)) return;
                    var gin = gin(level);
                    initialRpm = receiver(level).getSpeed();
                    initialCapacity = assertNetwork(level, 4);
                    originalGin = gin;
                    originalReceiver = receiver(level);
                    capture(level);
                    advance(3);
                }
                case 3 -> {
                    if (ticks - stageTick < 30) return;
                    verifyMotion(level, "before");
                    livePartRay(level, player, "before");
                    EVIDENCE.setProperty("beforeRpm", Float.toString(initialRpm));
                    EVIDENCE.setProperty("beforeCapacity", Float.toString(initialCapacity));
                    move(player, FAR);
                    advance(4);
                }
                case 4 -> {
                    require(player.blockPosition().getX() > GIN.getX() + 900, "Player failed to move outside fixture tracking distance");
                    if (!level.hasChunkAt(FAR) || level.hasChunkAt(GIN) || !originalGin.isRemoved() || !originalReceiver.isRemoved()) {
                        absentSince = -1; return;
                    }
                    for (int i = 0; i < WORKERS.length; i++) {
                        if (level.getEntity(WORKERS[i]) != null || level.hasChunkAt(BODIES[i].blockPosition())) {
                            absentSince = -1; return;
                        }
                        require(BODIES[i].getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK,
                                "Worker disappeared without a real unload: " + i);
                    }
                    if (absentSince < 0) absentSince = ticks;
                    if (ticks - absentSince < 40) return;
                    EVIDENCE.setProperty("absentTicks", Integer.toString(ticks - absentSince));
                    require(GinSpatialIndex.collisions(level,new AABB(GIN).inflate(6)).isEmpty(),
                            "Unloaded Gin left indexed rigid collision");
                    EVIDENCE.setProperty("unloadedHitboxAbsent", "true");
                    EVIDENCE.setProperty("ginRemoved", "true");
                    EVIDENCE.setProperty("receiverRemoved", "true");
                    EVIDENCE.setProperty("farPlayerX", Integer.toString(player.blockPosition().getX()));
                    move(player, NEAR);
                    advance(5);
                }
                case 5 -> {
                    if (!near(player, NEAR) || !neighborhoodLoaded(level) || !workersTicking(level)) return;
                    require(gin(level) != originalGin && receiver(level) != originalReceiver,
                            "Gin/receiver object was not reconstructed");
                    for (int i = 0; i < WORKERS.length; i++) require(worker(level, i) != BODIES[i], "Reused unloaded worker: " + i);
                    capture(level);
                    advance(6);
                }
                case 6 -> {
                    if (ticks - stageTick < 30) return;
                    verifyMotion(level, "after");
                    livePartRay(level, player, "after");
                    float capacity = assertNetwork(level, 4), rpm = receiver(level).getSpeed();
                    require(Math.abs(rpm - initialRpm) < .001f && Math.abs(capacity - initialCapacity) < .1f,
                            "Recovered shaft output/capacity differs from baseline");
                    EVIDENCE.setProperty("afterRpm", Float.toString(rpm));
                    EVIDENCE.setProperty("afterCapacity", Float.toString(capacity));
                    EVIDENCE.setProperty("reconstructed", "true");
                    advance(7);
                }
                case 7 -> {
                    if (ticks - stageTick < 20) return;
                    assertNetwork(level, 4 - nextDetach);
                    if (nextDetach == WORKERS.length) {
                        EVIDENCE.setProperty("noResidualPower", "true");
                        gin(level).setRedstoneMode(RedstoneMode.IGNORE);
                        player.getInventory().selected=0;
                        player.getInventory().setItem(0,new ItemStack(AllItems.WRENCH.get()));
                        Vec3 eye=PACKET_FEET.add(0,player.getEyeHeight(),0), delta=PACKET_TARGET.subtract(eye);
                        float yaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
                        float pitch=(float)-Math.toDegrees(Math.atan2(delta.y,Math.hypot(delta.x,delta.z)));
                        player.connection.teleport(PACKET_FEET.x,PACKET_FEET.y,PACKET_FEET.z,yaw,pitch);
                        // Write an isolated client request only after the server has
                        // moved the actual player outside ordinary controller range.
                        request("reject",Vec3.atBottomCenterOf(GIN).add(5.5,3.3,-1.5));
                        advance(8);
                        return;
                    }
                    int i = nextDetach++;
                    Mob mob = worker(level, i);
                    gin(level).engineFor(WORKERS[i]).detachWorker(true);
                    require(!mob.isLeashed() && !WorkerAttachmentControl.hasMarker(mob)
                                    && !WorkerActivityControl.hasMarker(mob) && mob.isNoAi() == (i % 2 == 1),
                            "Detach did not restore worker attachment and AI baseline: " + i);
                    EVIDENCE.setProperty("worker." + i + ".detached", "true");
                    stageTick = ticks;
                }
                case 8 -> {
                    if(!Files.isRegularFile(directory().resolve("gin-client-reject.sent")))return;
                    if(rejectedAt<0)rejectedAt=ticks;
                    if(ticks-rejectedAt<20)return;
                    require(gin(level).getRedstoneMode()==RedstoneMode.IGNORE,"Forged gap click changed Gin ownership");
                    EVIDENCE.setProperty("invalidRemoteHitRejected","true");
                    request("use",PACKET_TARGET);
                    advance(9);
                }
                case 9 -> {
                    if(gin(level).getRedstoneMode()!=RedstoneMode.HIGH_STOPS)return;
                    require(Files.isRegularFile(directory().resolve("gin-client-use.sent")),"No genuine client use packet witness");
                    EVIDENCE.setProperty("validRemoteUseAccepted","true");
                    player.getInventory().setItem(0,ItemStack.EMPTY);
                    request("break",PACKET_TARGET);
                    advance(10);
                }
                case 10 -> {
                    if(!level.getBlockState(GIN).isAir())return;
                    require(Files.isRegularFile(directory().resolve("gin-client-break.sent")),"No genuine client break packet witness");
                    require(GinSpatialIndex.collisions(level,new AABB(GIN).inflate(6)).isEmpty(),"Broken Gin retained collision");
                    EVIDENCE.setProperty("validRemoteBreakAccepted","true");
                    finish("PASS", "Genuine player Gin recovery, rotating hitboxes, secure remote use and break");
                }
                default -> throw new IllegalStateException("Unknown natural chunk state: " + state);
            }
        } catch (Throwable failure) {
            finish("FAIL", failure.toString());
        }
    }

    private static void livePartRay(ServerLevel level,ServerPlayer player,String phase){
        var gin=gin(level);
        double angle=gin.sweepAngle(1);
        Vec3 radial=new Vec3(Math.cos(angle),0,Math.sin(angle));
        Vec3 side=new Vec3(-radial.z,0,radial.x);
        Vec3 at=Vec3.atBottomCenterOf(GIN).add(radial.scale(3.5)).add(0,3.3,0);
        Vec3 a=at.add(side.scale(1.5)),b=at.subtract(side.scale(1.5));
        var hit=level.clip(new ClipContext(a,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        require(hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(GIN),
                "Live rotating remote beam failed native ray before/after reload: "+phase);
        EVIDENCE.setProperty(phase+"RotatingPartHit","true");
    }

    private static void request(String action,Vec3 target)throws Exception{
        Path file=directory().resolve("gin-client-"+action+".request");
        Files.writeString(file,GIN.getX()+" "+GIN.getY()+" "+GIN.getZ()+" "+target.x+" "+target.y+" "+target.z);
    }

    private static void advance(int next) {
        state = next;
        stageTick = ticks;
        System.out.println("CHP_NATURAL_PLAYER_CHUNKS stage=" + state + " tick=" + ticks);
    }

    // This is a genuine integrated client connection. The vanilla player
    // position and chunk tracking change as the client acknowledges teleport;
    // the probe itself never adds tickets, forces chunks or calls getChunk.
    private static void move(ServerPlayer player, BlockPos position) {
        player.connection.teleport(position.getX() + .5, position.getY(), position.getZ() + .5, 0, 0);
    }

    private static boolean near(ServerPlayer player, BlockPos pos) {
        return Math.abs(player.getX() - pos.getX()) < 2 && Math.abs(player.getZ() - pos.getZ()) < 2;
    }

    private static boolean neighborhoodLoaded(ServerLevel level) {
        for (int dx = -16; dx <= 16; dx += 16)
            for (int dz = -16; dz <= 16; dz += 16)
                if (!level.hasChunkAt(GIN.offset(dx, 0, dz))) return false;
        return true;
    }

    private static void createFixture(ServerLevel level) {
        require(neighborhoodLoaded(level), "Fixture must be loaded by the player before placement");
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            level.setBlock(GIN.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            for (int y = 0; y <= 4; y++) level.setBlock(GIN.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
        }
        level.setBlock(GIN.below(), AllBlocks.SHAFT.getDefaultState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(GIN, BlockRegister.HORSE_GIN.get().defaultBlockState(), 3);
        var gin = gin(level);
        gin.setRedstoneMode(RedstoneMode.IGNORE);
        for (int i = 0; i < WORKERS.length; i++) {
            Horse horse = EntityType.HORSE.create(level);
            require(horse != null, "Vanilla horse could not be created");
            double angle = i * Math.PI / 2;
            horse.moveTo(GIN.getX() + .5 + 4.5 * Math.cos(angle), GIN.getY(),
                    GIN.getZ() + .5 + 4.5 * Math.sin(angle), 0, 0);
            horse.setAge(0);
            horse.setTamed(true);
            horse.setNoAi(i % 2 == 1);
            require(level.addFreshEntity(horse), "Unable to index real worker");
            var arm = gin.nearestVacantArm(horse);
            require(arm != null, "Gin arm unavailable");
            if (i == 1 || i == 2) {
                ItemStack item = new ItemStack(i == 1 ? BlockRegister.HARNESS.get() : BlockRegister.YOKE.get());
                arm.attachWorker(horse, WorkerResolver.resolve(horse, arm.machinePolicy().id().toString()),
                        AttachmentProfileRegistry.resolve(item).orElseThrow(), item);
            } else {
                horse.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(level, GIN), false);
                arm.attachWorker(horse, WorkerResolver.resolve(horse, arm.machinePolicy().id().toString()));
            }
            WORKERS[i] = horse.getUUID();
            ARMS[i] = arm.crankInstanceUuid();
            ATTACHMENTS[i] = arm.attachmentMode().serializedName();
            BODIES[i] = horse;
            EVIDENCE.setProperty("worker." + i + ".uuid", WORKERS[i].toString());
            EVIDENCE.setProperty("worker." + i + ".arm", ARMS[i].toString());
            EVIDENCE.setProperty("worker." + i + ".attachment", ATTACHMENTS[i]);
        }
    }

    private static boolean workersTicking(ServerLevel level) {
        for (UUID uuid : WORKERS)
            if (!(level.getEntity(uuid) instanceof Mob mob) || mob.tickCount < 60) return false;
        return true;
    }

    private static AbstractHorseCrankBlockEntity gin(ServerLevel level) {
        require(level.hasChunkAt(GIN) && level.getBlockEntity(GIN) instanceof AbstractHorseCrankBlockEntity,
                "Loaded Gin block entity missing");
        var gin = (AbstractHorseCrankBlockEntity) level.getBlockEntity(GIN);
        require(gin.isGin(), "Fixture no longer a Gin");
        return gin;
    }

    private static KineticBlockEntity receiver(ServerLevel level) {
        require(level.hasChunkAt(GIN) && level.getBlockEntity(GIN.below()) instanceof KineticBlockEntity,
                "Loaded shaft block entity missing");
        return (KineticBlockEntity) level.getBlockEntity(GIN.below());
    }

    private static Mob worker(ServerLevel level, int i) {
        Entity e = level.getEntity(WORKERS[i]);
        require(e instanceof Mob && e.isAlive() && !e.isRemoved(), "Saved worker missing: " + i);
        return (Mob) e;
    }

    private static float assertNetwork(ServerLevel level, int expected) {
        var gin = gin(level);
        var receiver = receiver(level);
        require(gin.occupied() == expected, "Unexpected Gin occupancy: " + gin.occupied() + " expected=" + expected);
        if (expected == 0) {
            require(gin.getGeneratedSpeed() == 0 && gin.getSpeed() == 0 && receiver.getSpeed() == 0,
                    "Residual rotation after final detach");
            require(!receiver.hasNetwork() || receiver.getOrCreateNetwork().calculateCapacity() == 0, "Residual capacity");
            return 0;
        }
        require(gin.hasNetwork() && receiver.hasNetwork() && gin.getOrCreateNetwork() == receiver.getOrCreateNetwork()
                && gin.getOrCreateNetwork().sources.containsKey(gin) && receiver.getSpeed() != 0,
                "Gin and receiver are not powered by same live Create network");
        float expectedCapacity = 0;
        for (int i = nextDetach; i < WORKERS.length; i++) expectedCapacity += gin.engineFor(WORKERS[i]).outputStress();
        float capacity = gin.getOrCreateNetwork().calculateCapacity();
        require(expectedCapacity > 0 && Math.abs(capacity - expectedCapacity) < .1F, "Wrong live network capacity");
        return capacity;
    }

    private static void capture(ServerLevel level) {
        var gin = gin(level);
        for (int i = 0; i < WORKERS.length; i++) {
            Mob worker = worker(level, i);
            var arm = gin.engineFor(WORKERS[i]);
            require(arm != null && ARMS[i].equals(arm.crankInstanceUuid()) && WORKERS[i].equals(arm.getWorkerUuid())
                            && ATTACHMENTS[i].equals(arm.attachmentMode().serializedName()) && arm.isWorkerAttachmentValid(worker)
                            && WorkerActivityControl.isOwnedBy(worker, GIN, ARMS[i]) && worker.isNoAi(),
                    "Worker assignment/attachment or AI ownership changed: " + i);
            X[i] = worker.getX(); Z[i] = worker.getZ(); BODY_TICKS[i] = worker.tickCount;
        }
    }

    private static void verifyMotion(ServerLevel level, String phase) {
        assertNetwork(level, 4);
        for (int i = 0; i < WORKERS.length; i++) {
            Mob mob = worker(level, i);
            int delta = mob.tickCount - BODY_TICKS[i];
            double distance = Math.hypot(mob.getX() - X[i], mob.getZ() - Z[i]);
            require(delta >= 20 && distance > .02, "Worker is not actually orbiting: " + i);
            UUID uuid = WORKERS[i];
            require(level.getEntitiesOfClass(Mob.class, new AABB(GIN).inflate(12), candidate -> uuid.equals(candidate.getUUID())).size() == 1,
                    "Duplicate or missing worker: " + i);
            EVIDENCE.setProperty("worker." + i + "." + phase + "TickDelta", Integer.toString(delta));
            EVIDENCE.setProperty("worker." + i + "." + phase + "Displacement", Double.toString(distance));
        }
        capture(level); // Revalidate ownership and attachment after motion window.
    }

    private static void finish(String status, String message) {
        if (done) return;
        done = true;
        EVIDENCE.setProperty("status", status);
        EVIDENCE.setProperty("message", message);
        try {
            if (!Files.isRegularFile(directory().resolve(".chp-isolated-natural-player-probe"))) return;
            Path result = directory().resolve("natural-player-chunks.properties");
            if (Files.exists(result)) return;
            Path temporary = directory().resolve("natural-player-chunks.properties.tmp");
            try (OutputStream out = Files.newOutputStream(temporary)) {
                EVIDENCE.store(out, "CHP natural player-driven chunk lifecycle");
            }
            Files.move(temporary, result, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception error) {
            System.err.println("CHP_NATURAL_PLAYER_CHUNKS unable to write result: " + error);
        }
        System.out.println("CHP_NATURAL_PLAYER_CHUNKS " + status + " " + message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
