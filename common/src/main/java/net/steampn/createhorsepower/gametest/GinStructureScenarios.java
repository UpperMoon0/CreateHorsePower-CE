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

    static void inspectOuterProxy(GameTestHelper h) {
        var level=h.getLevel();
        BlockPos hub=h.absolutePos(CENTER);
        for(int x=-5;x<=5;x++) for(int y=-1;y<=3;y++) for(int z=-5;z<=5;z++)
            h.setBlock(CENTER.offset(x,y,z),Blocks.AIR);
        h.setBlock(CENTER,BlockRegister.HORSE_GIN.get());
        h.assertTrue(GinStructure.ensure(level,hub).isEmpty(),"Gin inspection fixture did not form");
        var player=net.steampn.createhorsepower.compat.IcyTestActors.serverPlayer(h);
        // Derive an actual visible proxy ray from the native base-cell
        // VoxelShape, rather than guessing the model's eye-height slice.
        BlockPos selected=null;
        String lastRay="";
        search: for (var port:net.steampn.createhorsepower.blocks.crank.GinPerimeter.ports()) {
            BlockPos part=port.part(hub);
            var facing=port.outward();
            for(var box:level.getBlockState(part).getShape(level,part).toAabbs()) {
                double x=part.getX()+(box.minX+box.maxX)/2;
                double y=part.getY()+(box.minY+box.maxY)/2;
                double z=part.getZ()+(box.minZ+box.maxZ)/2;
                if(facing.getStepX()!=0) x=part.getX()+(facing.getStepX()>0?box.maxX:box.minX)+facing.getStepX()*1.5;
                if(facing.getStepZ()!=0) z=part.getZ()+(facing.getStepZ()>0?box.maxZ:box.minZ)+facing.getStepZ()*1.5;
                float yaw=switch(facing) {
                    case EAST -> 90;
                    case WEST -> -90;
                    case NORTH -> 0;
                    case SOUTH -> 180;
                    default -> throw new IllegalStateException("Not a horizontal port");
                };
                player.moveTo(x,y-player.getEyeHeight(),z,yaw,0);
                player.setYHeadRot(yaw);
                Vec3 start=player.getEyePosition(), end=start.add(player.getViewVector(1).scale(10));
                var hit=level.clip(new net.minecraft.world.level.ClipContext(start,end,
                        net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,player));
                lastRay="hub="+hub+" part="+part+" start="+start+" end="+end+" hit="+hit.getType()+" "+hit.getBlockPos();
                if(hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK
                        && hit.getBlockPos().equals(part) && level.getBlockEntity(part)==null) {
                    selected=part;
                    break search;
                }
            }
        }
        h.assertTrue(selected!=null,"No real exposed structural proxy ray: "+lastRay);
        com.mojang.logging.LogUtils.getLogger().info("CHP_INSPECT_PROXY_RAY {}",lastRay);
        h.assertTrue(net.steampn.createhorsepower.command.CHPCommandHandlers.inspectTargetCrank(
                player.createCommandSourceStack().withSuppressedOutput())==1,
                "Native command failed to resolve visible structural Gin");
        h.setBlock(CENTER,Blocks.AIR);
        h.assertTrue(net.steampn.createhorsepower.command.CHPCommandHandlers.inspectTargetCrank(
                player.createCommandSourceStack().withSuppressedOutput())==0,
                "Inspect should still reject a missing machine");
        h.succeed();
    }

    static void protectedUse(GameTestHelper h, net.minecraft.server.level.ServerPlayer player, Runnable allowSecondAttempt) {
        var level = h.getLevel();
        BlockPos hub = h.absolutePos(CENTER);
        for (int x=-3; x<=3; x++) for (int z=-3; z<=3; z++) h.setBlock(CENTER.offset(x,0,z), Blocks.AIR);
        h.setBlock(CENTER, BlockRegister.HORSE_GIN.get());
        var machine = HorsePowerGameScenarios.requireCrank(h, CENTER);
        var mode = machine.getRedstoneMode();
        var part = hub.east();
        var wrench = new ItemStack(com.simibubi.create.AllItems.WRENCH.get());
        player.setItemInHand(InteractionHand.MAIN_HAND,wrench);
        player.setPos(hub.getX()+3.5,hub.getY(),hub.getZ()+.5);
        var target = new Vec3(hub.getX()+1.5,hub.getY()+.1,hub.getZ()+.5);
        var physical = level.clip(new net.minecraft.world.level.ClipContext(player.getEyePosition(),target,
                net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,player));
        h.assertTrue(physical.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK,
                "Native ray must hit east physical base");
        var hit = physical.withPosition(part);
        h.assertTrue(net.steampn.createhorsepower.blocks.crank.GinReach.canonicalProxyHit(player, InteractionHand.MAIN_HAND, hit, 5) != null,
                "Visible physical proxy must authorize exact master hit");
        h.assertTrue(net.steampn.createhorsepower.blocks.crank.GinReach.canonicalProxyHit(player, InteractionHand.MAIN_HAND,
                physical.withPosition(hub.west()),5)==null, "Different proxy coordinate must not authorize the hit");
        var denied=player.gameMode.useItemOn(player,level,wrench,InteractionHand.MAIN_HAND,hit);
        h.assertTrue(!denied.consumesAction() && machine.getRedstoneMode()==mode,
                "Denied master right click modified the Gin through a proxy");
        allowSecondAttempt.run();
        var accepted=player.gameMode.useItemOn(player,level,wrench,InteractionHand.MAIN_HAND,hit);
        h.assertTrue(accepted.consumesAction() && machine.getRedstoneMode()==mode.next(),
                "Authorized proxy wrench must cycle actual master mode exactly once");
        h.setBlock(CENTER,Blocks.AIR);
    }

    static void normalizedItemFallback(GameTestHelper h, net.minecraft.server.level.ServerPlayer player, double nativeReach, java.util.function.Predicate<BlockPos> ordinaryReach) {
        var level = h.getLevel();
        var hub = h.absolutePos(CENTER);
        for (int x=-5; x<=5; x++) for (int z=-5; z<=5; z++)
            for (int y=0;y<=7;y++) h.setBlock(CENTER.offset(x,y,z), Blocks.AIR);
        h.setBlock(CENTER, BlockRegister.HORSE_GIN.get());
        // No block-entity tick or explicit index registration: a freshly
        // published native owner must already expose its distal geometry.
        HorsePowerGameScenarios.requireCrank(h, CENTER);
        var profiles = net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.all();
        var stone = new ItemStack(net.minecraft.world.item.Items.STONE, 4);
        var profile = new net.steampn.createhorsepower.content.attachment.AttachmentProfile(
                net.steampn.createhorsepower.platform.CHPApi.modId("test_placeable_attachment"), Integer.MAX_VALUE,
                java.util.Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stone.getItem())),
                java.util.Set.of(), net.steampn.createhorsepower.content.attachment.AttachmentMode.HARNESS, 6,
                java.util.Set.of(),java.util.Set.of(),java.util.Set.of(), true,true,1);
        try {
            net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.replace(java.util.List.of(profile));
            player.setItemInHand(InteractionHand.MAIN_HAND,stone);
            player.setPos(hub.getX()+3.5,hub.getY()+5.5,hub.getZ()+.5);
            var eye=player.getEyePosition();
            var ray=level.clip(new net.minecraft.world.level.ClipContext(eye,eye.add(0,-nativeReach,0),
                    net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,player));
            h.assertTrue(ray.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK && ray.getBlockPos().equals(hub)
                    && ray.getDirection()==Direction.UP && !ordinaryReach.test(hub),
                    "Fixture must target outer beam within reach and beyond ordinary controller range: hit="+ray.getType()+" pos="+ray.getBlockPos()+" direction="+ray.getDirection()+" ordinaryReach="+ordinaryReach.test(hub)+" eye="+eye+" range="+nativeReach);
            var canonical=net.steampn.createhorsepower.blocks.crank.GinReach.canonicalRemoteHit(player,InteractionHand.MAIN_HAND,ray,nativeReach);
            h.assertTrue(canonical!=null, "Valid remote attachment ray must normalize");
            net.steampn.createhorsepower.blocks.crank.GinReach.useNormalized(
                    player.gameMode,player,level,stone,InteractionHand.MAIN_HAND,canonical);
            h.assertTrue(level.getBlockState(hub.above()).isAir() && stone.getCount()==4,
                    "Remote no-worker attachment fell back to native block placement");

            // A vertical top-face hit makes the unguarded normalized item
            // fallback target the empty block above the hub, not an occupied
            // structural cell where placement would fail for unrelated reasons.
            player.setPos(hub.getX()+1.18,hub.getY()+.6,hub.getZ()+.70);
            var target=new Vec3(hub.getX()+1.18,hub.getY()-.1,hub.getZ()+.70);
            ray=level.clip(new net.minecraft.world.level.ClipContext(player.getEyePosition(),target,
                    net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,player));
            var proxy=ray.withPosition(hub.east());
            canonical=net.steampn.createhorsepower.blocks.crank.GinReach.canonicalProxyHit(player,InteractionHand.MAIN_HAND,proxy,nativeReach);
            h.assertTrue(canonical!=null && canonical.getDirection()==Direction.UP && level.getBlockState(hub.above()).isAir(), "Valid top-face proxy ray must normalize to an intentionally vacant fallback location: ray="+ray.getType()+" at="+ray.getLocation()+" dir="+ray.getDirection()+" block="+ray.getBlockPos()+" canonical="+canonical+" above="+level.getBlockState(hub.above()));
            var fallback=hub.relative(canonical.getDirection());
            var before=level.getBlockState(fallback);
            player.gameMode.useItemOn(player,level,stone,InteractionHand.MAIN_HAND,proxy);
            h.assertTrue(level.getBlockState(hub.above()).isAir() && level.getBlockState(fallback).equals(before)
                    && stone.getCount()==4,"Proxy no-worker attachment fell back to native item placement");

            // The same profile's ordinary local, non-normalized click still has
            // vanilla placement fallback. A normalized scope must not leak.
            var direct = new BlockHitResult(Vec3.atCenterOf(hub),Direction.UP,hub,false);
            player.gameMode.useItemOn(player,level,stone,InteractionHand.MAIN_HAND,direct);
            h.assertTrue(level.getBlockState(hub.above()).is(Blocks.STONE) && stone.getCount()==3,
                    "Normal nearby block use lost its original item fallback");
        } finally {
            net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.replace(profiles);
            h.setBlock(CENTER.above(),Blocks.AIR);
            h.setBlock(CENTER,Blocks.AIR);
        }
    }

    static void protectedBreak(GameTestHelper h, net.minecraft.server.level.ServerPlayer player, Runnable allowSecondAttempt) {
        var level = h.getLevel();
        BlockPos hub = h.absolutePos(CENTER);
        for (int x=-2; x<=2; x++) for (int z=-2; z<=2; z++) h.setBlock(CENTER.offset(x,0,z), Blocks.AIR);
        h.setBlock(CENTER, BlockRegister.HORSE_GIN.get());
        assertFormed(h,hub);
        var part = hub.offset(1,0,0);
        var pickaxe = new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
        player.setItemInHand(InteractionHand.MAIN_HAND,pickaxe);
        player.setPos(hub.getX()+2.5,hub.getY()+.5,hub.getZ()+.5);
        h.assertTrue(!player.gameMode.destroyBlock(part), "Denied master break succeeded through structural proxy");
        assertFormed(h, hub);
        h.assertTrue(drops(h, hub)==0 && pickaxe.getDamageValue()==0,
                "Cancelled master break emitted loot or damaged tool");
        allowSecondAttempt.run();
        h.assertTrue(player.gameMode.destroyBlock(part), "Authorized native proxy break failed");
        assertRemoved(h, hub);
        h.assertTrue(drops(h, hub)==1 && pickaxe.getDamageValue()==1,
                "Authorized structural break must yield one machine and debit one tool use");
        clearDrops(h, hub);
    }

    static void protectedPlacement(GameTestHelper h, Player player, Runnable allowSecondAttempt) {
        var level = h.getLevel();
        BlockPos hub = h.absolutePos(CENTER);
        for (int x=-2; x<=2; x++) for (int z=-2; z<=2; z++) {
            h.setBlock(CENTER.offset(x,-1,z), Blocks.STONE);
            h.setBlock(CENTER.offset(x,0,z), Blocks.AIR);
        }
        // Snow layers are a real replaceable root state, not just AIR.
        h.setBlock(CENTER, Blocks.SNOW);
        var item = new ItemStack(BlockRegister.HORSE_GIN.get(), 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        var hit = new BlockHitResult(Vec3.atCenterOf(hub), Direction.UP, hub, false);
        // Native center checks alone would accept this placement. A real mob
        // overlaps only an east base part's slab, with the hub itself clear.
        var blocker = h.spawn(net.minecraft.world.entity.EntityType.PIG, CENTER.east());
        var proxy = hub.east();
        var future = BlockRegister.GIN_STRUCTURE.get().defaultBlockState()
                .setValue(GinStructuralBlock.DX,2).setValue(GinStructuralBlock.DZ,1);
        var collision = net.minecraft.world.phys.shapes.CollisionContext.of(player);
        blocker.setPos(proxy.getX()+.5,proxy.getY(),proxy.getZ()+.5);
        h.assertTrue(level.isUnobstructed(BlockRegister.HORSE_GIN.get().defaultBlockState(),hub,collision)
                        && !level.isUnobstructed(future,proxy,collision),
                "Collision fixture must block the actual east proxy but not center hub");
        var result = item.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        h.assertTrue(!result.consumesAction() && item.getCount()==2 && level.getBlockState(hub).is(Blocks.SNOW)
                        && level.getBlockEntity(hub)==null && drops(h,hub)==0,
                "Obstructed proxy placement changed the hub, item count, or loot");
        for (BlockPos part : GinStructure.parts(hub))
            h.assertTrue(level.getBlockState(part).isAir(),"Obstructed proxy placement leaked structure");
        // Keep the mob inside the same block column, but above the model's
        // actual slab. The placement must not treat the proxy as a full cube.
        blocker.setPos(proxy.getX()+.5,proxy.getY()+.8,proxy.getZ()+.5);
        h.assertTrue(level.isUnobstructed(future,proxy,collision),
                "Fixture must clear the exact slab without leaving the proxy block");
        result = item.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        h.assertTrue(!result.consumesAction() && item.getCount() == 2, "Cancelled native placement consumed the machine");
        h.assertTrue(level.getBlockState(hub).is(Blocks.SNOW) && level.getBlockEntity(hub) == null,
                "Cancelled placement failed to restore the replaceable root");
        for (BlockPos part : GinStructure.parts(hub))
            h.assertTrue(level.getBlockState(part).isAir(), "Cancelled placement leaked a structural proxy");
        h.assertTrue(drops(h, hub) == 0, "Cancelled placement duplicated a Gin drop");
        allowSecondAttempt.run();
        result = item.useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        h.assertTrue(result.consumesAction() && item.getCount() == 1, "Authorized native placement failed or miscounted items");
        assertFormed(h, hub);
        blocker.discard();
        level.destroyBlock(hub, false);
        assertRemoved(h, hub);
    }

    private static void assertTransformOwnership(GameTestHelper h, BlockPos hub) {
        var level = h.getLevel();
        for (BlockPos part : GinStructure.parts(hub)) {
            var state = level.getBlockState(part);
            int x = part.getX() - hub.getX();
            int z = part.getZ() - hub.getZ();
            for (var rotation : net.minecraft.world.level.block.Rotation.values()) {
                var east = rotation.rotate(Direction.EAST);
                var south = rotation.rotate(Direction.SOUTH);
                var rotated = state.rotate(rotation);
                h.assertTrue(rotated.getValue(GinStructuralBlock.DX) == 1 + x * east.getStepX() + z * south.getStepX()
                                && rotated.getValue(GinStructuralBlock.DZ) == 1 + x * east.getStepZ() + z * south.getStepZ(),
                        "Rotated schematic proxy must own its transformed hub: " + part + " " + rotation);
            }
            for (var mirror : net.minecraft.world.level.block.Mirror.values()) {
                var east = mirror.mirror(Direction.EAST);
                var south = mirror.mirror(Direction.SOUTH);
                var mirrored = state.mirror(mirror);
                h.assertTrue(mirrored.getValue(GinStructuralBlock.DX) == 1 + x * east.getStepX() + z * south.getStepX()
                                && mirrored.getValue(GinStructuralBlock.DZ) == 1 + x * east.getStepZ() + z * south.getStepZ(),
                        "Mirrored schematic proxy must own its transformed hub: " + part + " " + mirror);
            }
        }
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
