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
            level.setBlockAndUpdate(hub, BlockRegister.HORSE_GIN.get().defaultBlockState());
            h.runAfterDelay(2, () -> {
                var start = project(level, sub, new Vec3(3.5, 4.75, 0));
                var hit = level.clip(new ClipContext(start, project(level, sub, new Vec3(3.5, -1, 0)), ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE, probe));
                h.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(hub),
                        "Projected beam missed " + hub + " hit " + hit.getBlockPos() + " " + level.getBlockState(hit.getBlockPos()) + " start " + start + " hubstate " + level.getBlockState(hub));
                com.mojang.logging.LogUtils.getLogger().info("CHP_SABLE_MOUNT_PASS hub={}", hub);
                h.succeed();
            });
        });
    }
}
