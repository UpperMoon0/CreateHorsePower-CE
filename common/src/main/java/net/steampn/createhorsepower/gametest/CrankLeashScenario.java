package net.steampn.createhorsepower.gametest;

import com.mojang.datafixers.util.Pair;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler.GroupedItems;
import net.createmod.catnip.math.Pointing;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankEngine;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class CrankLeashScenario {
    private CrankLeashScenario() {}

    static void dirtTrack(GameTestHelper helper, Player player) {
        var center = new BlockPos(12, 3, 12);
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            var floor = center.offset(x, -1, z);
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
            helper.setBlock(floor, x > 0 ? Blocks.DIRT_PATH : Blocks.POLISHED_ANDESITE);
        }
        helper.setBlock(center, BlockRegister.HORSE_CRANK.get());
        var level = helper.getLevel();
        var pos = helper.absolutePos(center);
        var crank = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
        var cow = helper.spawn(EntityType.COW, center.offset(2, 0, 0));
        cow.setPos(pos.getX() + 3.0, pos.getY() - 0.0625, pos.getZ() + 0.5);
        cow.setLeashedTo(player, true);
        HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, new ItemStack(Items.LEAD));
        var other = helper.spawn(EntityType.COW, center.offset(-2, 0, 0));
        other.setLeashedTo(player, true);
        HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, new ItemStack(Items.LEAD));
        helper.assertTrue(crank.occupied() == 1 && other.getLeashHolder() == player, "Crank accepted a second worker");
        other.discard();
        helper.succeedWhen(() -> {
            helper.assertTrue(cow.getX() < pos.getX() - 0.5 && crank.getGeneratedSpeed() != 0,
                    "Cow must climb from dirt path onto full-height paving under power");
        });
    }

    // Use Create's own row merging, matrix orientation and recipe manager on each loader.
    private static ItemStack craftGin(ServerLevel level, boolean bearing) {
        GroupedItems matrix = new GroupedItems();
        for (String row : new String[]{" BWB ", " GSG ", "WWCWW", " GMG ", " AAA "}) {
            GroupedItems line = new GroupedItems();
            for (char cell : row.toCharArray()) {
                var next = new GroupedItems(switch (cell) {
                    case 'B' -> AllItems.BRASS_SHEET.asStack();
                    case 'W' -> new ItemStack(Items.SPRUCE_LOG);
                    case 'G' -> AllBlocks.LARGE_COGWHEEL.asStack();
                    case 'S' -> AllBlocks.SHAFT.asStack();
                    case 'C' -> BlockRegister.HORSE_CRANK.asStack();
                    case 'M' -> bearing ? AllBlocks.MECHANICAL_BEARING.asStack() : ItemStack.EMPTY;
                    case 'A' -> AllBlocks.ANDESITE_CASING.asStack();
                    default -> ItemStack.EMPTY;
                });
                line.mergeOnto(next, Pointing.RIGHT);
                line = next;
            }
            matrix.mergeOnto(line, Pointing.DOWN);
            matrix = line;
        }
        return RecipeGridHandler.tryToApplyRecipe(level, matrix);
    }

    static void team(GameTestHelper helper, Player player) {
        var output = craftGin(helper.getLevel(), true);
        helper.assertTrue(output != null && output.is(BlockRegister.HORSE_GIN.get().asItem())
                && output.getCount() == 1, "Mechanical Crafter matrix must assemble one gin");
        var incomplete = craftGin(helper.getLevel(), false);
        helper.assertTrue(incomplete == null || incomplete.isEmpty(), "Missing bearing must not craft");
        BlockPos center = new BlockPos(12, 3, 12);
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            BlockPos floor = center.offset(x, -1, z);
            helper.setBlock(floor, Math.abs(x) <= 1 && Math.abs(z) <= 1 ? Blocks.POLISHED_ANDESITE : Blocks.ICE);
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
        }
        helper.setBlock(center.below(), AllBlocks.SHAFT.getDefaultState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(center, BlockRegister.HORSE_GIN.get());
        var pos = helper.absolutePos(center);
        var level = helper.getLevel();
        var gin = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
        Cow[] cows = new Cow[5];
        int i = 0;
        for (var dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.NORTH}) {
            Cow cow = helper.spawn(EntityType.COW, center.relative(dir, i == 4 ? 2 : 4));
            cow.setLeashedTo(player, true);
            ItemStack held = i == 1 ? new ItemStack(BlockRegister.YOKE.get()) : new ItemStack(Items.LEAD);
            HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, held);
            if (i == 1) {
                helper.assertTrue(!cow.isLeashed(), "Yoke must replace the vanilla leash");
                helper.assertTrue(held.isEmpty() || player.getAbilities().instabuild, "Yoke was not consumed");
            }
            cows[i++] = cow;
            helper.assertTrue(gin.occupied() == Math.min(i, 4), "Incorrect team size after attach " + i);
        }
        helper.assertTrue(cows[4].getLeashHolder() == player, "Fifth lead was stolen");
        cows[4].discard();
        helper.runAfterDelay(20, () -> {
            var saved = new net.minecraft.nbt.CompoundTag();
            gin.writeArms(saved, false);
            var copy = new net.steampn.createhorsepower.blocks.horse_crank.HorseCrankTileEntity(
                    gin.getType(), pos, level.getBlockState(pos));
            copy.readArms(saved, false);
            helper.assertTrue(copy.occupied() == 4, "Disk round trip lost a sweep");
            for (int j = 0; j < 4; j++) {
                var id = cows[j].getUUID();
                helper.assertTrue(copy.engineFor(id).isAssignedWorker(id)
                        && copy.engineFor(id).crankInstanceUuid().equals(gin.engineFor(id).crankInstanceUuid()),
                        "Worker identity changed across save");
            }
            helper.assertTrue(copy.engineFor(cows[1].getUUID()).attachmentMode()
                    == net.steampn.createhorsepower.content.attachment.AttachmentMode.YOKE, "Lost yoke mode");
            var packet = new net.minecraft.nbt.CompoundTag();
            gin.writeArms(packet, true);
            var observation = packet.getCompound(net.steampn.createhorsepower.blocks.crank.GinTooltip.DATA_KEY);
            var observedWorkers = observation.getList("Workers", 10);
            int yokes = 0;
            for (int arm = 0; arm < observedWorkers.size(); arm++)
                if (observedWorkers.getCompound(arm).getString("Attachment").equals("yoke")) yokes++;
            helper.assertTrue(!saved.contains(net.steampn.createhorsepower.blocks.crank.GinTooltip.DATA_KEY)
                    && !packet.contains("PowerWorkers") && observation.getInt("Occupied") == 4
                    && observation.getString("Status").equals("working") && observedWorkers.size() == 4
                    && yokes == 1
                    && observation.getFloat("Rpm") == gin.getGeneratedSpeed()
                    && Math.abs(observation.getFloat("Stress") - Math.abs(gin.getGeneratedSpeed())
                    * gin.calculateAddedStressCapacity()) < 0.01f
                    && packet.getFloat("PowerOutput") == gin.getGeneratedSpeed()
                    && packet.getFloat("PowerCapacity") == gin.calculateAddedStressCapacity(),
                    "Typed worker presentation and server-side power must survive synchronization");
            // Simulate all four workers adopting an already reversing shaft.
            packet.putFloat("GenerationDirection", -1);
            for (int iArm = 1; iArm < 4; iArm++) packet.getCompound("Sweep" + iArm).putFloat("GenerationDirection", -1);
            copy.setLevel(level);
            copy.readArms(packet, true);
            helper.assertTrue(copy.getGeneratedSpeed() < 0 && copy.calculateAddedStressCapacity() > 0,
                    "Reverse drive must preserve the RPM sign and positive capacity");
            for (int arm = 0; arm < 4; arm++) {
                helper.assertTrue(copy.sweepWorker(arm) != null && copy.sweepMoving(arm),
                        "Render packet failed to identify working sweep " + arm);
            }
        });
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(gin.getGeneratedSpeed() > 0, "Gin stalled");
            assertPowered(helper, gin, center.below(), "with four sweeps");
            float capacity = gin.calculateAddedStressCapacity();
            float sum = 0, slowest = Float.POSITIVE_INFINITY;
            for (int j = 0; j < 4; j++) {
                var arm = gin.engineFor(cows[j].getUUID());
                helper.assertTrue(arm.getWorkerRadius() == 4.5f, "Unexpected sweep radius");
                sum += arm.outputStress();
                slowest = Math.min(slowest, Math.abs(arm.generatedSpeed()));
            }
            helper.assertTrue(capacity > 0 && Math.abs(capacity * gin.getGeneratedSpeed() - sum) < .1f
                    && gin.getGeneratedSpeed() == slowest, "Gearing or total capacity mismatch");
            gin.engineFor(cows[1].getUUID()).detachWorker(true);
            helper.assertTrue(gin.occupied() == 3 && gin.calculateAddedStressCapacity() < capacity, "Capacity did not fall");
        });
        helper.runAfterDelay(50, () -> helper.setBlock(center.offset(4, 3, 0), Blocks.STONE));
        helper.runAfterDelay(65, () -> {
            helper.assertTrue(gin.getGeneratedSpeed() == 0 && gin.statusLine().contains("Sweep obstructed"),
                    "Overhead obstruction must stop the gin");
            helper.assertTrue(gin.ginTooltipSnapshot().getString("Status").equals("sweep_obstructed")
                    && gin.ginTooltipSnapshot().getFloat("Rpm") == 0,
                    "Obstruction must be reflected in authoritative tooltip data");
            // Recreate a saved owner whose live entity returns after shutdown.
            var idle = gin.engineFor(cows[0].getUUID());
            cows[0].setNoAi(false);
            idle.controlWorkerAiForTesting(cows[0]);
            var tag = new net.minecraft.nbt.CompoundTag();
            idle.write(tag, false);
            idle.read(tag, false);
            helper.assertTrue(cows[0].isNoAi() && !idle.isWorking(), "Expected saved idle AI ownership");
            // Simulate a veto reaching its retry deadline on another sweep.
            var veto = gin.engineFor(cows[2].getUUID());
            var retry = new net.minecraft.nbt.CompoundTag();
            veto.write(retry, true);
            retry.putBoolean("ScriptVetoed", true);
            veto.read(retry, true);
        });
        helper.runAfterDelay(66, () -> {
            helper.assertTrue(!cows[0].isNoAi(), "Idle reload must release owned AI suppression");
            helper.assertTrue(!gin.engineFor(cows[2].getUUID()).isWorking() && gin.getGeneratedSpeed() == 0,
                    "A script retry must not bypass an obstructed sweep");
            helper.setBlock(center.offset(4, 3, 0), Blocks.AIR);
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(gin.getGeneratedSpeed() > 0, "Clearing the sweep must restore power");
            helper.setBlock(center.offset(1, -1, 1), Blocks.AIR);
        });
        helper.runAfterDelay(95, () -> {
            helper.assertTrue(gin.getGeneratedSpeed() == 0 && gin.statusLine().contains("foundation"),
                    "A missing support must stop the gin");
            helper.setBlock(center.offset(1, -1, 1), Blocks.POLISHED_ANDESITE);
        });
        helper.runAfterDelay(125, () -> {
            helper.assertTrue(gin.occupied() == 3 && gin.getGeneratedSpeed() > 0, "Independent worker loss");
            for (int j : new int[]{0, 2, 3})
                helper.assertTrue(gin.engineFor(cows[j].getUUID()).isWorking() && cows[j].isLeashed(), "Lost sweep " + j);
            helper.setBlock(center, Blocks.AIR);
            for (int j = 0; j < 4; j++) helper.assertFalse(cows[j].isLeashed(), "Orphaned leash");
            helper.succeed();
        });
    }

    static void run(GameTestHelper helper, Player player) {
        BlockPos center = new BlockPos(12, 3, 12);
        for (BlockPos offset : HorseCrankEngine.generateOffsetsForRadius(2.5f)) {
            BlockPos floor = center.offset(offset);
            helper.setBlock(floor, Blocks.ICE);
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
        }
        helper.setBlock(center, BlockRegister.HORSE_CRANK.get());
        BlockPos shaftPos = center.below();
        helper.setBlock(shaftPos, AllBlocks.SHAFT.getDefaultState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));

        ServerLevel level = helper.getLevel();
        BlockPos crankPos = helper.absolutePos(center);
        AbstractHorseCrankBlockEntity crank = (AbstractHorseCrankBlockEntity) level.getBlockEntity(crankPos);
        helper.assertTrue(crank != null, "The crank block entity must be present");
        HorseCrankEngine engine = crank.engine();
        Cow cow = helper.spawn(EntityType.COW, center.offset(3, 0, 0));
        cow.setLeashedTo(player, false);
        helper.assertTrue(HorseCrankInteractions.attachAt(level, crankPos, level.getBlockState(crankPos),
                player, new ItemStack(Items.LEAD)) == HorseCrankInteractions.Outcome.SUCCESS,
                "Player must be able to attach the cow to the crank");
        helper.assertTrue(cow.getLeashHolder() instanceof LeashFenceKnotEntity,
                "The cow must start with a vanilla knot as its leash holder");
        LeashFenceKnotEntity knot = (LeashFenceKnotEntity) cow.getLeashHolder();

        // Keep the control knot in the same ticking chunk without obstructing the orbit.
        BlockPos stonePos = center.below(2);
        helper.setBlock(stonePos, Blocks.STONE);
        LeashFenceKnotEntity unsupportedKnot = LeashFenceKnotEntity.getOrCreateKnot(level, helper.absolutePos(stonePos));
        helper.runAfterDelay(20, () -> {
            assertPowered(helper, crank, shaftPos, "before survival check");
            verifySurvivalWithoutFenceTag(helper, knot, unsupportedKnot, cow, crank, shaftPos);
        });
        helper.runAfterDelay(130, () -> {
            helper.assertTrue(knot.tickCount > 100, "The knot must have ticked through its survival check");
            helper.assertTrue(knot.isAlive() && cow.getLeashHolder() == knot,
                    "The crank knot must survive and keep the cow's leash");
            helper.assertFalse(unsupportedKnot.isAlive(), "Vanilla knots on unsupported blocks must still break");
            helper.assertTrue(cow.getUUID().equals(engine.getWorkerUuid()) && engine.isWorking()
                            && engine.generatedSpeed() != 0.0f && engine.addedStressCapacity() > 0.0f,
                    "The cow must still be assigned and generating power");
            assertPowered(helper, crank, shaftPos, "after normal world ticks");
            engine.detachWorker(true);
            helper.assertTrue(cow.getLeashHolder() == null && !knot.isAlive(),
                    "Explicit detach must still release the cow and remove the knot");
            cow.discard();
        });
        helper.runAfterDelay(150, () -> {
            KineticBlockEntity probe = requireProbe(helper, shaftPos);
            helper.assertTrue(crank.getSpeed() == 0.0f && crank.getTheoreticalSpeed() == 0.0f
                            && probe.getSpeed() == 0.0f && probe.getTheoreticalSpeed() == 0.0f,
                    "Detach must stop both the crank and downstream shaft");
            helper.assertTrue(!probe.hasNetwork() || probe.getOrCreateNetwork().calculateCapacity() == 0.0f,
                    "Detach must remove downstream network capacity");
            helper.assertTrue(!crank.hasNetwork() || crank.getOrCreateNetwork().calculateCapacity() == 0.0f,
                    "Detach must remove crank network capacity");
            helper.succeed();
        });
    }

    private static KineticBlockEntity requireProbe(GameTestHelper helper, BlockPos shaftPos) {
        var entity = helper.getLevel().getBlockEntity(helper.absolutePos(shaftPos));
        helper.assertTrue(entity instanceof KineticBlockEntity, "The downstream shaft must exist");
        return (KineticBlockEntity) entity;
    }

    private static void assertPowered(GameTestHelper helper, AbstractHorseCrankBlockEntity crank,
                                      BlockPos shaftPos, String stage) {
        KineticBlockEntity probe = requireProbe(helper, shaftPos);
        helper.assertTrue(crank.engine().isWorking() && Math.abs(crank.getGeneratedSpeed()) > 0.0f,
                "Crank must request power " + stage);
        helper.assertTrue(Math.abs(crank.getSpeed()) > 0.0f && Math.abs(probe.getSpeed()) > 0.0f
                        && Math.abs(probe.getTheoreticalSpeed() - crank.getTheoreticalSpeed()) < 0.001f,
                "Crank must transmit actual rotation to the downstream shaft " + stage);
        helper.assertTrue(crank.hasNetwork() && probe.hasNetwork()
                        && crank.getOrCreateNetwork() == probe.getOrCreateNetwork(),
                "Crank and shaft must belong to the same kinetic network " + stage);
        var network = probe.getOrCreateNetwork();
        helper.assertTrue(network.sources.containsKey(crank) && network.calculateCapacity() > 0.0f,
                "Crank must supply real Create network capacity " + stage);
    }

    private static void verifySurvivalWithoutFenceTag(
            GameTestHelper helper, LeashFenceKnotEntity crankKnot, LeashFenceKnotEntity unsupportedKnot,
            Cow cow, AbstractHorseCrankBlockEntity crankEntity, BlockPos shaftPos
    ) {
        Registry<Block> blocks = BuiltInRegistries.BLOCK;
        Map<TagKey<Block>, List<Holder<Block>>> original = blocks.getTags()
                .collect(Collectors.toMap(Pair::getFirst, pair -> pair.getSecond().stream().toList()));
        Block crank = BlockRegister.HORSE_CRANK.get();
        Map<TagKey<Block>, List<Holder<Block>>> withoutCrank = new HashMap<>(original);
        withoutCrank.computeIfPresent(BlockTags.FENCES,
                (tag, fences) -> fences.stream().filter(holder -> holder.value() != crank).toList());
        try {
            // Keep the temporary tag change within this server-thread call.
            blocks.bindTags(withoutCrank);
            helper.assertFalse(crank.defaultBlockState().is(BlockTags.FENCES),
                    "The fixture must remove the crank from the fence tag");
            helper.assertTrue(crankKnot.isAlive() && unsupportedKnot.isAlive(),
                    "Both knots must be alive before the periodic check");
            // Vanilla checks survival every 101 ticks on both supported Minecraft versions.
            // Drive the actual entity tick method, not survives(), without yielding the
            // server thread while the global registry tags are temporarily changed.
            for (int i = 0; i < 101; i++) {
                crankKnot.tick();
                if (unsupportedKnot.isAlive()) unsupportedKnot.tick();
            }
            helper.assertTrue(crankKnot.isAlive() && cow.getLeashHolder() == crankKnot
                            && cow.getUUID().equals(crankEntity.engine().getWorkerUuid()),
                    "Periodic survival check must retain the crank knot and assigned worker without the fence tag");
            helper.assertFalse(unsupportedKnot.isAlive(),
                    "Periodic survival check must discard the unsupported vanilla knot");
            assertPowered(helper, crankEntity, shaftPos, "after survival check without fence tag");
        } finally {
            blocks.bindTags(original);
        }
    }
}
