package net.steampn.createhorsepower.gametest;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.MachineSpace;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Opt-in two-process test. Only the server sets up the fixture. The observer
 * reads worker identity, phase, speed and detach state from its client level. */
@EventBusSubscriber(modid = "createhorsepower", value = Dist.CLIENT)
public final class SableNetworkProbe {
    private static final Path FIXTURE = Path.of("../fixture");
    private static final Path MOVING = Path.of("../moving");
    private static final Path DONE = Path.of("../done");
    private static final BlockPos CENTER = new BlockPos(8, 90, 8);
    private static volatile net.minecraft.server.MinecraftServer activeServer;
    private static volatile AbstractHorseCrankBlockEntity serverGin;
    private static boolean started, released;
    private static int ticks;
    private static double firstAngle = Double.NaN;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        var mc = Minecraft.getInstance();
        if (++ticks > 3600) throw new AssertionError("Sable network test timed out");
        if (mc.level == null || mc.player == null) return;
        if ("host".equals(System.getProperty("chp.sable.network"))) {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            if (!started) {
                started = true;
                server.execute(() -> {
                    try {
                        var world = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
                        if (!Files.isSameFile(world, Path.of("saves/probe-world")))
                            throw new IllegalStateException("Expected disposable probe-world");
                        Files.deleteIfExists(FIXTURE);
                        Files.deleteIfExists(MOVING);
                        Files.deleteIfExists(DONE);
                        // Disposable integrated test world. No LAN broadcast or public bind.
                        server.setUsesAuthentication(false);
                        server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"), 35492);
                        activeServer = server;
                        LogUtils.getLogger().info("CHP_NETWORK_READY");
                    } catch (Exception ex) {
                        throw new IllegalStateException(ex);
                    }
                });
            }
            if (activeServer != server) return;
            if (serverGin == null) {
                server.execute(() -> {
                    if (serverGin != null || server.getPlayerCount() != 2) return;
                    try {
                        setup(server.overworld());
                    } catch (Exception ex) {
                        throw new IllegalStateException(ex);
                    }
                });
            } else if (!released && Files.exists(MOVING)) {
                released = true;
                server.execute(() -> serverGin.engine().detachWorker(false));
            } else if (released && Files.exists(DONE)) {
                LogUtils.getLogger().info("CHP_NETWORK_HOST_PASS");
                mc.stop();
            }
        } else if (Files.exists(FIXTURE)) {
            String[] values = Files.readString(FIXTURE).split(" ");
            if (values.length != 2) return;
            var pos = BlockPos.of(Long.parseLong(values[0]));
            if (!(mc.level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity gin)) return;
            var worker = gin.sweepWorker(0);
            if (Files.exists(MOVING)) {
                if (worker == null && gin.occupied() == 0 && gin.getSpeed() == 0) {
                    Files.writeString(DONE, "ok");
                    LogUtils.getLogger().info("CHP_NETWORK_PASS detached");
                    mc.stop();
                }
            } else if (worker != null && worker.getUUID().equals(UUID.fromString(values[1])) && gin.getSpeed() != 0) {
                var local = MachineSpace.at(mc.level, pos).local(worker.position()).subtract(Vec3.atBottomCenterOf(pos));
                if (Math.abs(local.horizontalDistance() - 4.5) > .35) return;
                double phase = gin.sweepAngle(1);
                if (Double.isNaN(firstAngle)) firstAngle = phase;
                if (Math.abs(Math.sin(phase - firstAngle)) > .35) {
                    LogUtils.getLogger().info("CHP_NETWORK_MOVING id={} rpm={} phase={} to {}", worker.getUUID(),
                            gin.getSpeed(), firstAngle, phase);
                    Files.writeString(MOVING, "ok");
                }
            }
        }
    }

    private static void setup(ServerLevel level) throws Exception {
        var cells = BlockPos.betweenClosedStream(CENTER.offset(-5, 0, -5), CENTER.offset(5, 0, 5))
                .map(BlockPos::immutable).toList();
        for (var cell : cells) {
            level.setBlockAndUpdate(cell.below(2), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(cell, Blocks.POLISHED_ANDESITE.defaultBlockState());
        }
        for (var player : level.players()) {
            level.setBlockAndUpdate(new BlockPos(8, 90, 15), Blocks.STONE.defaultBlockState());
            player.connection.teleport(8, 91, 15, 180, 20);
        }
        var sub = new SableGameTests.Deck(level, CENTER, cells).launch(false);
        var pos = SableGameTests.hub(sub);
        var gin = SableGameTests.place(level, pos);
        var cow = EntityType.COW.create(level);
        cow.setPos(MachineSpace.at(level, pos).world(Vec3.atBottomCenterOf(pos).add(4.5, 0, 0)));
        if (!level.addFreshEntity(cow)) throw new AssertionError("Spawn failed");
        var stack = new ItemStack(BlockRegister.HARNESS.get());
        gin.engine().attachWorker(cow, WorkerResolver.resolve(cow, "createhorsepower:horse_gin"),
                AttachmentProfileRegistry.resolve(stack).orElseThrow(), stack, false);
        Files.writeString(FIXTURE, pos.asLong() + " " + cow.getUUID());
        serverGin = gin;
    }
}
