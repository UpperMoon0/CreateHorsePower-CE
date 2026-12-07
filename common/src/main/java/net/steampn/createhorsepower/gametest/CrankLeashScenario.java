package net.steampn.createhorsepower.gametest;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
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

    static void run(GameTestHelper helper, Player player) {
        BlockPos center = new BlockPos(12, 3, 12);
        for (BlockPos offset : HorseCrankEngine.generateOffsetsForRadius(2.5f)) {
            BlockPos floor = center.offset(offset);
            helper.setBlock(floor, Blocks.ICE);
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
        }
        helper.setBlock(center, BlockRegister.HORSE_CRANK.get());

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
        verifySurvivalWithoutFenceTag(helper, knot, unsupportedKnot);

        helper.runAfterDelay(5, () -> helper.assertTrue(engine.isWorking() && engine.generatedSpeed() != 0.0f,
                "The cow must start powering the crank before the survival check"));
        helper.runAfterDelay(130, () -> {
            helper.assertTrue(knot.tickCount > 100, "The knot must have ticked through its survival check");
            helper.assertTrue(knot.isAlive() && cow.getLeashHolder() == knot,
                    "The crank knot must survive and keep the cow's leash");
            helper.assertFalse(unsupportedKnot.isAlive(), "Vanilla knots on unsupported blocks must still break");
            helper.assertTrue(cow.getUUID().equals(engine.getWorkerUuid()) && engine.isWorking()
                            && engine.generatedSpeed() != 0.0f && engine.addedStressCapacity() > 0.0f,
                    "The cow must still be assigned and generating power");
            engine.detachWorker(true);
            helper.assertTrue(cow.getLeashHolder() == null && !knot.isAlive(),
                    "Explicit detach must still release the cow and remove the knot");
            cow.discard();
            helper.succeed();
        });
    }

    private static void verifySurvivalWithoutFenceTag(
            GameTestHelper helper, LeashFenceKnotEntity crankKnot, LeashFenceKnotEntity unsupportedKnot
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
            helper.assertTrue(crankKnot.survives(), "Crank knot must survive without the fence tag");
            helper.assertFalse(unsupportedKnot.survives(), "An unsupported knot must fail the vanilla check");
        } finally {
            blocks.bindTags(original);
        }
    }
}
