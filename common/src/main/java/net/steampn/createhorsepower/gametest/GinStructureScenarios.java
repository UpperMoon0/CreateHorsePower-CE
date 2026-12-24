package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.blocks.crank.GinStructuralBlock;
import net.steampn.createhorsepower.registry.BlockRegister;

final class GinStructureScenarios {
    private static final BlockPos CENTER = new BlockPos(12, 3, 12);
    private GinStructureScenarios() {}

    static void formationAndCleanup(GameTestHelper h, Player survival, Player creative) {
        var level = h.getLevel();
        BlockPos hub = h.absolutePos(CENTER);
        for (int x=-6; x<=6; x++) for (int z=-6; z<=6; z++)
            h.setBlock(CENTER.offset(x,0,z), Blocks.AIR);
        // A powered wire existed before the structural cells. Connect to its
        // north source but initially not toward the empty Gin position.
        BlockPos dust = CENTER.west(2);
        h.setBlock(dust.below(), Blocks.STONE);
        h.setBlock(dust.north(), Blocks.REDSTONE_BLOCK);
        h.setBlock(dust, Blocks.REDSTONE_WIRE);
        h.assertTrue(!level.getBlockState(h.absolutePos(dust))
                .getValue(net.minecraft.world.level.block.RedStoneWireBlock.EAST).isConnected(),
                "Preexisting wire already connected toward the absent Gin");

        h.setBlock(CENTER.offset(1,0,1), Blocks.STONE);
        var item = new ItemStack(BlockRegister.HORSE_GIN.get(), 2);
        var place = new BlockPlaceContext(survival, InteractionHand.MAIN_HAND, item,
                new BlockHitResult(Vec3.atCenterOf(hub), Direction.UP, hub, false));
        var result = ((BlockItem) item.getItem()).place(place);
        h.assertTrue(!result.consumesAction() && item.getCount() == 2 && level.getBlockState(hub).isAir()
                && level.getBlockState(hub.offset(1,0,1)).is(Blocks.STONE),
                "Occupied-cell placement must be rejected without consumption or mutation");
        h.setBlock(CENTER.offset(1,0,1), Blocks.AIR);
        result = ((BlockItem) item.getItem()).place(place);
        h.assertTrue(result.consumesAction() && level.getBlockState(hub).is(BlockRegister.HORSE_GIN.get()),
                "Vacant item placement must create controller");
        assertFormed(h, hub);
        h.assertTrue(level.getBlockState(h.absolutePos(dust)).getValue(net.minecraft.world.level.block.RedStoneWireBlock.EAST).isConnected()
                        && level.getBlockState(h.absolutePos(dust)).getValue(net.minecraft.world.level.block.RedStoneWireBlock.POWER) > 0,
                "Preexisting powered wire did not update its connection when the Gin formed");
        h.assertTrue(!GinStructure.canPlace(level, hub.offset(2,0,0)), "Overlapping perimeter cannot form");
        BlockPos neighbor = hub.offset(3,0,0);
        h.setBlock(CENTER.offset(3,0,0), BlockRegister.HORSE_GIN.get());
        assertFormed(h, neighbor);

        // Each of eight native structural cells must be independently breakable
        // without stealing another controller or yielding duplicate loot.
        for (BlockPos part : GinStructure.parts(hub)) {
            if (!level.getBlockState(hub).is(BlockRegister.HORSE_GIN.get()))
                h.setBlock(CENTER, BlockRegister.HORSE_GIN.get());
            clearDrops(h, hub);
            h.assertTrue(level.destroyBlock(part, true), "Could not destroy structural part " + part);
            assertRemoved(h, hub);
            assertFormed(h, neighbor);
            h.assertTrue(!level.getBlockState(h.absolutePos(dust)).getValue(net.minecraft.world.level.block.RedStoneWireBlock.EAST).isConnected(),
                    "Preexisting powered wire retained a connection to a removed structural cell");
            h.assertTrue(drops(h, hub) == 1, "Breaking structural cell must yield exactly one Gin");
        }
        h.setBlock(CENTER, BlockRegister.HORSE_GIN.get());
        clearDrops(h, hub);
        var part = hub.offset(-1,0,1);
        var state = level.getBlockState(part);
        state.getBlock().playerWillDestroy(level, part, state, creative);
        level.destroyBlock(part, false);
        assertRemoved(h, hub);
        assertFormed(h, neighbor);
        h.assertTrue(drops(h, hub) == 0, "Creative removal duplicated a machine drop");

        // Breaking the normal hub is still one item and clears all proxies.
        h.setBlock(CENTER, BlockRegister.HORSE_GIN.get());
        level.destroyBlock(hub, true);
        assertRemoved(h, hub);
        h.assertTrue(drops(h, hub) == 1, "Controller break must yield one item");
        assertFormed(h, neighbor);
        clearDrops(h, hub);
        h.setBlock(CENTER.offset(3,0,0), Blocks.AIR);
        h.succeed();
    }

    static void legacyAndOrphan(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos hub = h.absolutePos(CENTER);
        for (int x=-6; x<=6; x++) for (int z=-6; z<=6; z++) h.setBlock(CENTER.offset(x,0,z), Blocks.AIR);
        // A legacy hub can coexist with an actual block in the new reserved
        // footprint. It must not erase that block, or partially claim free cells.
        h.setBlock(CENTER.offset(-1,0,1), Blocks.STONE);
        h.setBlock(CENTER, BlockRegister.HORSE_GIN.get());
        h.assertTrue(GinStructure.ensure(level, hub).equals(GinStructure.OBSTRUCTED), "Legacy obstruction not detected");
        for (BlockPos part : GinStructure.parts(hub))
            h.assertTrue(!level.getBlockState(part).is(BlockRegister.GIN_STRUCTURE.get()), "Partial legacy claim");
        h.assertTrue(level.getBlockState(hub.offset(-1,0,1)).is(Blocks.STONE), "Legacy migration overwrote real block");
        h.setBlock(CENTER.offset(-1,0,1), Blocks.AIR);
        h.assertTrue(GinStructure.ensure(level, hub).isEmpty(), "Legacy migration did not recover");
        assertFormed(h, hub);

        // Invalid direct-owner offset may never fall back to a nearby Gin.
        BlockPos orphan = hub.offset(2,0,0);
        level.setBlockAndUpdate(orphan, BlockRegister.GIN_STRUCTURE.get().defaultBlockState()
                .setValue(GinStructuralBlock.DX, 0).setValue(GinStructuralBlock.DZ, 1));
        h.assertTrue(GinStructure.owner(level, orphan) == null, "Orphan falsely acquired nearby controller");
        BlockPos far = new BlockPos(1_000_000, hub.getY(), 1_000_000);
        h.assertTrue(!GinStructure.loaded(level, far) && !GinStructure.canPlace(level, far)
                && GinStructure.owner(level, far) == null && !GinStructure.loaded(level, far),
                "Loaded-only ownership/placement promoted an unloaded chunk");
        h.runAfterDelay(5, () -> {
            h.assertTrue(level.getBlockState(orphan).isAir(), "Orphan scheduled validation failed");
            assertFormed(h, hub);
            h.setBlock(CENTER, Blocks.AIR);
            assertRemoved(h, hub);
            h.succeed();
        });
    }

    private static void assertFormed(GameTestHelper h, BlockPos hub) {
        var level = h.getLevel();
        h.assertTrue(level.getBlockState(hub).is(BlockRegister.HORSE_GIN.get())
                && level.getBlockEntity(hub) != null, "Single hub missing");
        for (BlockPos part : GinStructure.parts(hub)) {
            h.assertTrue(level.getBlockState(part).is(BlockRegister.GIN_STRUCTURE.get()) && hub.equals(GinStructure.owner(level, part))
                    && level.getBlockEntity(part) == null, "Missing or foreign structural part " + part);
        }
    }

    private static void assertRemoved(GameTestHelper h, BlockPos hub) {
        h.assertTrue(h.getLevel().getBlockState(hub).isAir(), "Hub survived teardown");
        for (BlockPos part : GinStructure.parts(hub))
            h.assertTrue(h.getLevel().getBlockState(part).isAir(), "Orphaned part " + part);
    }

    private static int drops(GameTestHelper h, BlockPos hub) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(hub).inflate(2),
                entity -> entity.getItem().is(BlockRegister.HORSE_GIN.get().asItem())).stream()
                .mapToInt(entity -> entity.getItem().getCount()).sum();
    }

    private static void clearDrops(GameTestHelper h, BlockPos hub) {
        h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(hub).inflate(2),
                entity -> entity.getItem().is(BlockRegister.HORSE_GIN.get().asItem())).forEach(ItemEntity::discard);
    }
}
