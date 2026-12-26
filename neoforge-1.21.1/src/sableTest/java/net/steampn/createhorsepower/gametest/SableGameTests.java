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
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Item;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.blocks.crank.MachineSpace;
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

    record Deck(ServerLevel level, BlockPos center, List<BlockPos> floor) {
        static Deck build(GameTestHelper h) {
            var center = h.absolutePos(new BlockPos(12, 3, 12));
            var cells = BlockPos.betweenClosedStream(center.offset(-5, 0, -5), center.offset(5, 0, 5))
                    .map(BlockPos::immutable).toList();
            for (var cell : cells) {
                h.getLevel().setBlockAndUpdate(cell.below(2), Blocks.STONE.defaultBlockState());
                h.getLevel().setBlockAndUpdate(cell, Blocks.POLISHED_ANDESITE.defaultBlockState());
            }
            return new Deck(h.getLevel(), center, cells);
        }

        Object launch(boolean occupied) throws ReflectiveOperationException {
            var cells = new java.util.ArrayList<>(floor);
            if (occupied) BlockPos.betweenClosedStream(center.offset(-1, 1, -1), center.offset(1, 1, 1))
                    .map(BlockPos::immutable).forEach(cells::add);
            return assemble(level, center, cells, center.offset(-5, 0, -5), center.offset(5, occupied ? 1 : 0, 5));
        }
    }

    static BlockPos hub(Object sub) throws ReflectiveOperationException {
        var plot = sub.getClass().getMethod("getPlot").invoke(sub);
        return ((BlockPos) plot.getClass().getMethod("getCenterBlock").invoke(plot)).above();
    }

    static AbstractHorseCrankBlockEntity place(ServerLevel level, BlockPos hub) {
        level.setBlockAndUpdate(hub, BlockRegister.HORSE_GIN.get().defaultBlockState());
        return (AbstractHorseCrankBlockEntity) level.getBlockEntity(hub);
    }

    static Cow attach(GameTestHelper h, BlockPos hub, Item item, int slot) {
        var level = h.getLevel();
        var actor = FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(
                java.util.UUID.randomUUID(), "Driver" + slot));
        var cow = EntityType.COW.create(level);
        var local = Vec3.atBottomCenterOf(hub).add(new Vec3(4.5, 0, 0).yRot((float) (slot * Math.PI / 2)));
        cow.setPos(MachineSpace.at(level, hub).world(local));
        h.assertTrue(level.addFreshEntity(cow), "Spawn denied");
        actor.setPos(cow.position().add(0, 0, 1));
        var stack = new ItemStack(item);
        actor.setItemInHand(InteractionHand.MAIN_HAND, stack);
        if (item == Items.LEAD) cow.setLeashedTo(actor, true);
        else h.assertTrue(AttachmentSelection.select(actor, cow, stack), "Equipment selection failed");
        var result = HorseCrankInteractions.attachAt(level, hub, level.getBlockState(hub), actor, stack);
        h.assertTrue(result == HorseCrankInteractions.Outcome.SUCCESS, "Could not attach " + item + " " + result);
        h.assertTrue(item == Items.LEAD || stack.isEmpty(), "Unpaid attachment");
        return cow;
    }

    static Vec3 verify(GameTestHelper h, AbstractHorseCrankBlockEntity gin, Cow cow) {
        var hub = gin.getBlockPos();
        var relative = MachineSpace.at(h.getLevel(), hub).local(cow.position()).subtract(Vec3.atBottomCenterOf(hub));
        var arm = gin.engineFor(cow.getUUID());
        h.assertTrue(arm.isAssignedWorker(cow.getUUID()) && arm.isWorking() && gin.getGeneratedSpeed() != 0
                        && cow.isAlive() && Math.abs(relative.y) < .4 && Math.abs(relative.horizontalDistance() - 4.5) < .3,
                "Lost worker or power, local=" + relative + " rpm=" + gin.getGeneratedSpeed() + " slots=" + gin.occupied() + " " + arm.details());
        return relative;
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void mountedLead(GameTestHelper h) throws ReflectiveOperationException {
        var pos = hub(Deck.build(h).launch(false));
        var gin = place(h.getLevel(), pos);
        var cow = attach(h, pos, Items.LEAD, 0);
        var partner = attach(h, pos, Items.LEAD, 2);
        var knot = cow.getLeashHolder();
        h.assertTrue(knot instanceof net.minecraft.world.entity.decoration.LeashFenceKnotEntity
                && knot.blockPosition().equals(pos), "Lead did not bind to deck");
        // A deck can bounce when it lands. Allow a blocked-step retry, then
        // require real power and movement after landing.
        h.runAfterDelay(55, () -> {
            h.assertTrue(knot.isAlive() && cow.getLeashHolder() == knot, "Mounted lead broke");
            h.assertTrue(Math.abs(verify(h, gin, cow).z) > .2, "Leashed cow did not walk");
            verify(h, gin, partner);
            h.assertTrue(partner.getLeashHolder() == knot, "Workers did not share the deck knot");
            gin.engineFor(cow.getUUID()).detachWorker(false);
            h.runAfterDelay(5, () -> {
                h.assertTrue(!cow.isLeashed() && gin.occupied() == 1 && knot.isAlive()
                                && partner.getLeashHolder() == knot,
                        "Releasing one mounted worker broke the other worker's knot");
                verify(h, gin, partner);
                h.succeed();
            });
        });
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void blockedDeckResumes(GameTestHelper h) throws ReflectiveOperationException {
        var pos = hub(Deck.build(h).launch(false));
        var level = h.getLevel();
        var gin = place(level, pos);
        // The default positive shaft speed moves the east worker toward -Z.
        var wall = BlockPos.betweenClosedStream(pos.offset(4, 0, -2), pos.offset(5, 1, -1))
                .map(BlockPos::immutable).toList();
        for (var cell : wall) level.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
        var cow = attach(h, pos, BlockRegister.HARNESS.get(), 0);
        // A blocked arm releases the AI lease. Keep random vanilla strolls
        // from walking around the wall while the arm waits for its retry.
        cow.removeAllGoals(goal -> true);
        h.runAfterDelay(35, () -> {
            var blocked = MachineSpace.at(level, pos).local(cow.position()).subtract(Vec3.atBottomCenterOf(pos));
            h.assertTrue(gin.occupied() == 1 && gin.getGeneratedSpeed() == 0 && blocked.x > 4 && blocked.z > -.5,
                    "Worker crossed a solid deck wall or kept generating while blocked " + blocked + " rpm=" + gin.getGeneratedSpeed());
            for (var cell : wall) level.removeBlock(cell, false);
            h.runAfterDelay(35, () -> {
                h.assertTrue(verify(h, gin, cow).z < -1, "Worker failed to resume after wall removal");
                h.succeed();
            });
        });
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void mountedTeam(GameTestHelper h) throws ReflectiveOperationException {
        var pos = hub(Deck.build(h).launch(false));
        var gin = place(h.getLevel(), pos);
        var team = new Cow[4];
        for (int i = 0; i < 4; i++)
            team[i] = attach(h, pos, i % 2 == 0 ? BlockRegister.HARNESS.get() : BlockRegister.YOKE.get(), i);
        // A deck can bounce when it lands. Allow a blocked-step retry, then
        // require real power and movement after landing.
        h.runAfterDelay(55, () -> {
            h.assertTrue(gin.occupied() == 4, "Team size changed");
            // Opposing pairs can sum to zero even if two workers occupy the same slot.
            var first = verify(h, gin, team[0]);
            h.assertTrue(Math.abs(first.z) > .2, "Team did not advance");
            for (int i = 1; i < team.length; i++) {
                var expected = first.yRot((float) (i * Math.PI / 2));
                var actual = verify(h, gin, team[i]);
                h.assertTrue(expected.subtract(actual).horizontalDistance() < .5,
                        "Team lost quarter-turn spacing at " + i + " expected " + expected + " actual " + actual);
            }
            h.succeed();
        });
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void assembleWorkingGin(GameTestHelper h) throws ReflectiveOperationException {
        assembleAttached(h, BlockRegister.HARNESS.get());
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void assembleLeashedGin(GameTestHelper h) throws ReflectiveOperationException {
        assembleAttached(h, Items.LEAD);
    }

    private static void assembleAttached(GameTestHelper h, Item item) throws ReflectiveOperationException {
        var deck = Deck.build(h);
        var original = place(h.getLevel(), deck.center.above());
        var cow = attach(h, deck.center.above(), item, 0);
        original.tick();
        verify(h, original, cow);
        var pos = hub(deck.launch(true));
        h.runAfterDelay(10, () -> {
            h.assertTrue(h.getLevel().isEmptyBlock(deck.center.above()), "Original machine still present");
            var gin = (AbstractHorseCrankBlockEntity) h.getLevel().getBlockEntity(pos);
            h.assertTrue(gin != null && pos.equals(WorkerAttachmentControl.markerCrankPos(cow)),
                    "Assembly lost the worker assignment " + WorkerAttachmentControl.markerCrankPos(cow) + " expected " + pos);
            verify(h, gin, cow);
            if (item == Items.LEAD) h.assertTrue(cow.getLeashHolder() != null
                    && cow.getLeashHolder().blockPosition().equals(pos), "Old knot retained");
            var area = new net.minecraft.world.phys.AABB(deck.center).inflate(7);
            h.assertTrue(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    area, drop -> drop.getItem().is(item)).isEmpty(), "Assembly duplicated equipment");
            h.succeed();
        });
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void bankedDeck(GameTestHelper h) throws ReflectiveOperationException {
        var deck = Deck.build(h);
        var sub = deck.launch(false);
        var pos = hub(sub);
        var handle = Class.forName("dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle");
        var body = handle.getMethod("of", sub.getClass()).invoke(null, sub);
        var center = Vec3.atCenterOf(deck.center);
        handle.getMethod("teleport", org.joml.Vector3dc.class, org.joml.Quaterniondc.class)
                .invoke(body, new org.joml.Vector3d(center.x, center.y + 14, center.z),
                        new org.joml.Quaterniond().rotateZ(Math.PI / 4));
        handle.getMethod("addLinearAndAngularVelocity", org.joml.Vector3dc.class, org.joml.Vector3dc.class)
                .invoke(body, new org.joml.Vector3d(), new org.joml.Vector3d(0, .5, 0));
        h.runAfterDelay(2, () -> {
            var initial = project(h.getLevel(), sub, new Vec3(4, 0, 0)).subtract(project(h.getLevel(), sub, Vec3.ZERO));
            var gin = place(h.getLevel(), pos);
            var cow = attach(h, pos, BlockRegister.HARNESS.get(), 0);
            h.runAfterDelay(6, () -> {
                var origin = project(h.getLevel(), sub, new Vec3(0, .5, 0));
                var axis = project(h.getLevel(), sub, new Vec3(4, 0, 0)).subtract(project(h.getLevel(), sub, Vec3.ZERO));
                h.assertTrue(axis.distanceTo(initial) > .1, "Deck did not rotate");
                h.assertTrue(Math.abs(cow.getY() - origin.y) > 2.5, "Deck was not steeply banked");
                h.assertTrue(Math.abs(verify(h, gin, cow).z) > .1, "Banked worker did not advance");
                h.succeed();
            });
        });
    }
}
