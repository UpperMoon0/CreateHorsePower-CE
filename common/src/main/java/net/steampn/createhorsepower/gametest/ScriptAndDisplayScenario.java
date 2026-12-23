package net.steampn.createhorsepower.gametest;

import com.simibubi.create.api.behaviour.display.DisplaySource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.compat.kubejs.KubeJSProfileRegistry;
import net.steampn.createhorsepower.content.path.PathEvaluator;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

final class ScriptAndDisplayScenario {
    private ScriptAndDisplayScenario() {}

    static void scripts(GameTestHelper helper) {
        if (!Boolean.parseBoolean(System.getenv("CHP_KUBE_SEMANTIC"))) {
            helper.succeed();
            return;
        }
        var workerProfile = KubeJSProfileRegistry.getWorker(EntityType.PARROT);
        helper.assertTrue(workerProfile.isPresent(), "Semantic startup fixture missing");
        helper.assertTrue(workerProfile.get().baseRpm() == 7f && workerProfile.get().stressCapacity() == 432f,
                "Startup profile values changed");
        var path = KubeJSProfileRegistry.getPathBlock(Blocks.EMERALD_BLOCK);
        helper.assertTrue(path.isPresent() && path.get().speedMultiplier() == 1.25f
                && path.get().stressMultiplier() == 1.5f, "Startup path registration changed");
        helper.assertTrue(KubeJSProfileRegistry.getPathBlock(Blocks.DIAMOND_BLOCK).isEmpty(),
                "Invalid path profile was accepted");

        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(12, 3, 12));
        var worker = helper.spawn(EntityType.PARROT, new BlockPos(12, 4, 12));
        var hooks = CHPApi.scripts();
        var sample = new PathEvaluator.Result(true, 0.75f, 0.9f, 4, 0, 4, 75);
        helper.assertTrue(hooks.fireBeforeAttach(null, worker, pos, level, WorkerResolver.ResolvedWorker.INVALID)
                && hooks.fireBeforeWorkStart(worker, pos, level), "Unselected worker was cancelled");
        var original = hooks.fireOutputCalculated(worker, pos, level, 8, 256);
        helper.assertTrue(original[0] == 1f && original[1] == 1f, "Unselected output was modified");
        var originalPath = hooks.firePathEvaluated(pos, level, sample);
        helper.assertTrue(originalPath[0] == 0.75f && originalPath[1] == 0.9f,
                "Unselected path was modified");

        worker.addTag("chp_semantic_probe");
        helper.assertTrue(!hooks.fireBeforeAttach(null, worker, pos, level, WorkerResolver.ResolvedWorker.INVALID),
                "Actual JavaScript beforeAttach cancellation was lost");
        helper.assertTrue(!hooks.fireBeforeWorkStart(worker, pos, level),
                "Actual JavaScript beforeWorkStart cancellation was lost");
        var changed = hooks.fireOutputCalculated(worker, pos, level, 8, 256);
        helper.assertTrue(changed[0] == 1.75f && changed[1] == 0.5f,
                "Actual JavaScript output multipliers were lost");
        var changedPath = hooks.firePathEvaluated(pos, level, sample);
        helper.assertTrue(changedPath[0] == 0.25f && changedPath[1] == 1.25f,
                "Actual JavaScript path overrides must be absolute values");
        helper.succeed();
    }

    static void display(GameTestHelper helper, Player player) {
        var center = new BlockPos(12, 3, 12);
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            var floor = center.offset(x, -1, z);
            helper.setBlock(floor.above(), Blocks.AIR);
            helper.setBlock(floor.above(2), Blocks.AIR);
            helper.setBlock(floor, Blocks.POLISHED_ANDESITE);
        }
        helper.setBlock(center, BlockRegister.HORSE_CRANK.get());
        var level = helper.getLevel();
        var pos = helper.absolutePos(center);
        var machine = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
        var source = DisplaySource.get(CHPApi.modId("animal_power"));
        helper.assertTrue(source != null && DisplaySource.getAll(level, pos).contains(source),
                "Create must expose the registered animal-power source for the crank");
        helper.assertTrue(HorseCrankInteractions.comparatorOutput(level, pos) == 0,
                "Empty crank should not emit a signal under the default comparator mode");
        helper.assertTrue(machine.statusLine().contains("0/1"), "Empty worker status not reflected");
        var cow = helper.spawn(EntityType.COW, center.offset(2, 0, 0));
        cow.setPos(pos.getX() + 3.0, pos.getY(), pos.getZ() + 0.5);
        cow.setLeashedTo(player, true);
        HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, new ItemStack(Items.LEAD));
        helper.succeedWhen(() -> {
            helper.assertTrue(machine.getGeneratedSpeed() != 0, "Worker did not generate power");
            helper.assertTrue(HorseCrankInteractions.comparatorOutput(level, pos) > 0,
                    "Powered crank should emit a comparator signal");
            helper.assertTrue(machine.statusLine().contains("1/1") && !machine.workerDetails(false).isEmpty(),
                    "Powered worker state missing from display data");
        });
    }
}
