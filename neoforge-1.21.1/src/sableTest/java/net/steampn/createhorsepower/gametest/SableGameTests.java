package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.List;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinReach;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.content.attachment.AttachmentSelection;

@GameTestHolder("createhorsepower_sable")
@PrefixGameTestTemplate(false)
public final class SableGameTests {
    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void projectedRay(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var hub = h.absolutePos(new BlockPos(12, 3, 12));
        var block = hub.offset(3, 3, -2);
        level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        var sub = assemble(level, block, List.of(block), block, block);
        h.assertTrue(sub != null && level.isEmptyBlock(block), "Stone was not assembled");
        h.runAfterDelay(2, () -> {
            var probe = EntityType.ARMOR_STAND.create(level);
            var start = project(level, sub, new Vec3(0, -.2, -2));
            var end = start.add(0, 0, 6);
            var ray = new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, probe);
            var stone = level.clip(ray);
            h.assertTrue(stone.getType() == HitResult.Type.BLOCK && level.getBlockState(stone.getBlockPos()).is(Blocks.STONE)
                    && !stone.getBlockPos().equals(block), "Missing Sable hit " + stone.getType() + " " + stone.getBlockPos() + " from " + block);
            level.setBlockAndUpdate(hub, BlockRegister.HORSE_GIN.get().defaultBlockState());
            var near = level.clip(ray);
            h.assertTrue(near.getBlockPos().equals(stone.getBlockPos()), "Gin behind sub-level stole hit " + near);
            var reverse = level.clip(new ClipContext(end, start, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, probe));
            h.assertTrue(reverse.getBlockPos().equals(hub), "Closer Gin did not win " + reverse);
            com.mojang.logging.LogUtils.getLogger().info("CHP_SABLE_RAY_PASS stone={} hub={}", stone.getBlockPos(), hub);
            h.succeed();
        });
    }

    // GameTest origins can be millions of blocks away. Sample the actual physics
    // pose after assembly instead of assuming that a falling deck stayed put.
    private static Vec3 project(ServerLevel level, Object sub, Vec3 offset) {
        try {
            var plot = sub.getClass().getMethod("getPlot").invoke(sub);
            var center = (BlockPos) plot.getClass().getMethod("getCenterBlock").invoke(plot);
            var api = Class.forName("dev.ryanhcode.sable.Sable").getField("HELPER").get(null);
            return (Vec3) api.getClass().getMethod("projectOutOfSubLevel", net.minecraft.world.level.Level.class, Vec3.class)
                    .invoke(api, level, Vec3.atCenterOf(center).add(offset));
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static Object assemble(ServerLevel level, BlockPos center, Iterable<BlockPos> cells,
                                   BlockPos min, BlockPos max) throws ReflectiveOperationException {
        // Sable bundles its companion API inside the mod jar. Resolve it only in this fixture.
        var bounds = Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3i")
                .getConstructor(BlockPos.class, BlockPos.class).newInstance(min, max);
        return Class.forName("dev.ryanhcode.sable.api.SubLevelAssemblyHelper")
                .getMethod("assembleBlocks", ServerLevel.class, BlockPos.class, Iterable.class,
                        Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3ic"))
                .invoke(null, level, center, cells, bounds);
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void mountedGin(GameTestHelper h) throws ReflectiveOperationException {
        mounted(h, true);
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void mountedCrank(GameTestHelper h) throws ReflectiveOperationException {
        mounted(h, false);
    }

    private static void mounted(GameTestHelper h, boolean isGin) throws ReflectiveOperationException {
        var level = h.getLevel();
        var deck = h.absolutePos(new BlockPos(12, 2, 12));
        var min = deck.offset(-5, 0, -5);
        var max = deck.offset(5, 0, 5);
        var cells = BlockPos.betweenClosedStream(min, max).map(BlockPos::immutable).toList();
        for (var cell : cells) level.setBlockAndUpdate(cell, Blocks.POLISHED_ANDESITE.defaultBlockState());
        var sub = assemble(level, deck, cells, min, max);
        h.assertTrue(sub != null && level.isEmptyBlock(deck), "Deck was not assembled");
        h.runAfterDelay(2, () -> {
            var probe = EntityType.ARMOR_STAND.create(level);
            var center = project(level, sub, Vec3.ZERO);
            var down = level.clip(new ClipContext(center.add(0, 2, 0), center.add(0, -1, 0),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, probe));
            h.assertTrue(down.getType() == HitResult.Type.BLOCK && level.getBlockState(down.getBlockPos()).is(Blocks.POLISHED_ANDESITE),
                    "Did not find the assembled deck");
            var hub = down.getBlockPos().above();
            level.setBlockAndUpdate(hub, isGin ? BlockRegister.HORSE_GIN.get().defaultBlockState()
                    : BlockRegister.HORSE_CRANK.get().defaultBlockState());
            h.runAfterDelay(2, () -> {
                var actor = FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(
                        java.util.UUID.randomUUID(), isGin ? "GinTester" : "CrankTester"));
                var harness = new ItemStack(BlockRegister.HARNESS.get());
                actor.setItemInHand(InteractionHand.MAIN_HAND, harness);
                if (isGin) {
                    var start = project(level, sub, new Vec3(3.5, 4.75, 0));
                    actor.setPos(start.add(0, -actor.getEyeHeight(), 0));
                    var hit = level.clip(new ClipContext(start, project(level, sub, new Vec3(3.5, -1, 0)),
                            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, actor));
                    h.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(hub),
                            "Projected beam missed " + hub + " hit " + hit.getBlockPos());
                    h.assertTrue(GinReach.canonicalRemoteHit(actor, InteractionHand.MAIN_HAND, hit, 4.5) != null,
                            "Rejected visible beam " + hit.getLocation());
                    h.assertTrue(GinReach.canonicalRemoteHit(actor, InteractionHand.MAIN_HAND, hit, .25) == null,
                            "Accepted unreachable beam");
                }
                var cow = EntityType.COW.create(level);
                var feet = project(level, sub, new Vec3(isGin ? 4.5 : 2.5, .5, 0));
                cow.setPos(feet);
                h.assertTrue(level.addFreshEntity(cow), "Worker spawn rejected");
                var gin = (AbstractHorseCrankBlockEntity) level.getBlockEntity(hub);
                var arm = gin.engine();
                actor.setPos(feet.add(-1, 0, 0));
                h.assertTrue(AttachmentSelection.select(actor, cow, harness), "Selection failed");
                var result = HorseCrankInteractions.attachAt(level, hub, level.getBlockState(hub), actor, harness);
                h.assertTrue(result == HorseCrankInteractions.Outcome.SUCCESS && harness.isEmpty(), "Attach failed " + result);
                gin.tick();
                h.assertTrue(arm.isWorking() && gin.getGeneratedSpeed() != 0, "No mounted power " + arm.details());
                h.runAfterDelay(3, () -> {
                    var origin = project(level, sub, new Vec3(0, .5, 0));
                    var offset = cow.position().subtract(origin);
                    h.assertTrue(arm.isWorking() && gin.getGeneratedSpeed() != 0 && Math.abs(offset.z) > .01
                            && Math.abs(offset.length() - arm.getWorkerRadius()) < .25,
                            "Worker left orbit " + offset + " " + arm.details());
                    com.mojang.logging.LogUtils.getLogger().info("CHP_SABLE_MOUNT_PASS gin={} hub={} offset={}", isGin, hub, offset);
                    h.succeed();
                });
            });
        });
    }
}
