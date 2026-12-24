package net.steampn.createhorsepower.gametest;

import com.mojang.logging.LogUtils;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import net.minecraft.core.Direction;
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
        assertBinaryBridge(helper, net.steampn.createhorsepower.compat.kubejs.WorkerProfilesKubeEvent.class,
                "add", java.util.Map.class);
        assertBinaryBridge(helper, net.steampn.createhorsepower.compat.kubejs.WorkerProfilesKubeEvent.class,
                "add", net.steampn.createhorsepower.content.stats.WorkerStats.class);
        for (String method : new String[]{"add", "addTag"}) {
            assertBinaryBridge(helper, net.steampn.createhorsepower.compat.kubejs.PathProfilesKubeEvent.class,
                    method, java.util.Map.class);
            assertBinaryBridge(helper, net.steampn.createhorsepower.compat.kubejs.PathProfilesKubeEvent.class,
                    method, net.steampn.createhorsepower.content.stats.PathStats.class);
        }
        var workerProfile = KubeJSProfileRegistry.getWorker(EntityType.PARROT);
        helper.assertTrue(workerProfile.isPresent(), "Semantic startup fixture missing");
        helper.assertTrue(workerProfile.get().baseRpm() == 7f && workerProfile.get().stressCapacity() == 432f
                && workerProfile.get().movementRadius() == 2.5f
                && workerProfile.get().forMachine("createhorsepower:horse_gin").baseRpm() == 9f,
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
        AttachmentTransactionScenario.run(helper);
        net.steampn.createhorsepower.blocks.crank.GinCrossArmCallbackScenario.run(helper);
        net.steampn.createhorsepower.blocks.crank.PowerOutputScenario.run(helper);
        LogUtils.getLogger().info("CHP_KUBE_SEMANTIC_PASS {}", System.getenv("CHP_KUBE_SEMANTIC_RUN"));
        helper.succeed();
    }

    private static void assertBinaryBridge(GameTestHelper helper, Class<?> event, String method, Class<?> payload) {
        try {
            var bridge = event.getMethod(method, String.class, payload);
            var visible = event.getMethod(method, String.class, Object.class);
            helper.assertTrue(bridge.getReturnType() == void.class
                            && bridge.isAnnotationPresent(dev.latvian.mods.rhino.util.HideFromJS.class)
                            && !visible.isAnnotationPresent(dev.latvian.mods.rhino.util.HideFromJS.class),
                    "Released Java signature or sole script entry point lost: " + bridge);
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException("Missing released KubeJS Java method descriptor", missing);
        }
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
        helper.setBlock(center.above(), AllBlocks.DISPLAY_LINK.getDefaultState()
                .setValue(DisplayLinkBlock.FACING, Direction.UP));
        var link = (DisplayLinkBlockEntity) level.getBlockEntity(pos.above());
        var context = new DisplayLinkContext(level, link);
        helper.assertTrue(context.getSourceBlockEntity() == machine, "Display Link must face the crank");
        var display = new DisplayTargetStats(4, 100, null);
        helper.assertTrue(source.provideText(context, display).get(0).getString().contains("0/1"),
                "Actual Display Link source omitted empty worker status");
        helper.assertTrue(HorseCrankInteractions.comparatorOutput(level, pos) == 0,
                "Empty crank should not emit a signal under the default comparator mode");
        helper.assertTrue(machine.statusLine().contains("0/1"), "Empty worker status not reflected");
        var cow = helper.spawn(EntityType.COW, center.offset(2, 0, 0));
        cow.setPos(pos.getX() + 3.0, pos.getY(), pos.getZ() + 0.5);
        cow.setLeashedTo(player, true);
        HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, new ItemStack(Items.LEAD));
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(machine.getGeneratedSpeed() != 0, "Worker did not generate power");
            helper.assertTrue(HorseCrankInteractions.comparatorOutput(level, pos) > 0,
                    "Powered crank should emit a comparator signal");
            helper.assertTrue(machine.statusLine().contains("1/1") && !machine.workerDetails(false).isEmpty(),
                    "Powered worker state missing from display data");
            var text = source.provideText(context, display).get(0).getString();
            helper.assertTrue(text.contains("1/1") && text.contains(machine.statusLine()),
                    "Actual Display Link source omitted active worker status");
        }).thenExecute(() -> HorseCrankInteractions.detachAt(level, pos, level.getBlockState(pos)))
                .thenWaitUntil(() -> {
                    helper.assertTrue(machine.occupied() == 0 && machine.getGeneratedSpeed() == 0,
                            "Detaching must stop machine");
                    helper.assertTrue(HorseCrankInteractions.comparatorOutput(level, pos) == 0,
                            "Detached machine still emits a comparator signal");
                    helper.assertTrue(source.provideText(context, display).get(0).getString().contains("0/1"),
                            "Actual Display Link source retained detached worker status");
                }).thenSucceed();
    }
}
