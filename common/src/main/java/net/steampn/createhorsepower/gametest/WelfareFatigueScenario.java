package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankEngine;
import net.steampn.createhorsepower.blocks.crank.MachineRules;
import net.steampn.createhorsepower.registry.BlockRegister;

/** Dedicated process with its own rule resources, never mutates global rules during GameTests. */
public final class WelfareFatigueScenario {
    private WelfareFatigueScenario() {}

    public static void realHorseWelfareAndFatigue(GameTestHelper h, Player player) {
        var rules = MachineRules.forMachine(false);
        h.assertTrue(rules.shift() == 40 && rules.rest() == 40 && rules.feed() == 25
                && rules.fatigueMinStress() == 0.5f && rules.health() == 0.75f,
                "Missing isolated welfare datapack; run -PchpWelfareTest=true");
        var center = new BlockPos(12, 3, 12);
        var pos = h.absolutePos(center);
        var level = h.getLevel();
        h.setBlock(center, BlockRegister.HORSE_CRANK.get());
        for (BlockPos offset : HorseCrankEngine.generateOffsetsForRadius(HorseCrankEngine.DEFAULT_RADIUS)) {
            level.setBlock(pos.offset(offset).below(), Blocks.BEDROCK.defaultBlockState(), 3);
            level.setBlock(pos.offset(offset), Blocks.COBBLESTONE.defaultBlockState(), 3);
        }
        var crank = new AbstractHorseCrankBlockEntity[1];
        var horse = new Horse[1];
        var initialStress = new float[1];
        var food = new ItemStack(Items.WHEAT, 2);
        var wetPos = new BlockPos[1];
        var wetPrevious = new net.minecraft.world.level.block.state.BlockState[1];
        var sequence = h.startSequence();
        sequence.thenIdle(8).thenExecute(() -> {
            crank[0] = HorsePowerLifecycleGameScenarios.requireCrank(h, center);
            horse[0] = HorsePowerLifecycleGameScenarios.attachFixtureHorse(h, level, crank[0], 0.225D).horse();
        }).thenWaitUntil(() -> h.assertTrue(crank[0].engine().isWorking()
                && crank[0].getGeneratedSpeed() != 0, "Horse must start working"))
                .thenExecute(() -> {
                    var saved = snapshot(crank[0]);
                    near(h, saved.getFloat("TraitRPM"), 1.5f, "RPM trait");
                    near(h, saved.getFloat("TraitStress"), 1.75f, "Stress trait");
                    near(h, saved.getFloat("TraitEfficiency"), 1.25f, "Efficiency trait");
                    near(h, saved.getFloat("TraitWorkload"), 1.5f, "Workload trait");
                    initialStress[0] = crank[0].engine().outputStress();
                    h.assertTrue(initialStress[0] > 0 && saved.getFloat("FatigueStress") == 1,
                            "Healthy initial output");
                    h.assertTrue(!crank[0].tryFeed(food, player) && food.getCount() == 2,
                            "Active workers must not consume feed");
                    horse[0].setHealth(10);
                }).thenWaitUntil(() -> {
                    h.assertTrue(crank[0].workerDetails(false).contains("unsafe: low health")
                                    && !crank[0].engine().isWorking()
                                    && crank[0].getGeneratedSpeed() == 0
                                    && crank[0].engine().isAssignedWorker(horse[0].getUUID()),
                            "Low health must stop power with a diagnostic, without detaching");
                }).thenExecute(() -> horse[0].setHealth(horse[0].getMaxHealth()))
                .thenWaitUntil(() -> h.assertTrue(crank[0].getGeneratedSpeed() != 0,
                        "Healthy horse must resume"))
                .thenWaitUntil(() -> {
                    var saved = snapshot(crank[0]);
                    h.assertTrue(saved.getInt("WorkTicks") >= 45
                                    && saved.getInt("RestTicks") == 0
                                    && saved.getFloat("FatigueStress") < 0.92f
                                    && crank[0].engine().outputStress() < initialStress[0]
                                    && crank[0].getGeneratedSpeed() != 0,
                            "Workload must extend the base 40-tick shift and fatigue must lower stress without stopping RPM");
                }).thenWaitUntil(() -> {
                    var saved = snapshot(crank[0]);
                    h.assertTrue(saved.getInt("RestTicks") > 0 && saved.getInt("WorkTicks") == 0
                                    && !crank[0].engine().isWorking()
                                    && crank[0].getGeneratedSpeed() == 0
                                    && crank[0].workerDetails(false).contains("rest ")
                                    && crank[0].engine().isAssignedWorker(horse[0].getUUID()),
                            "Expired workload-adjusted shift must enter attached rest");
                }).thenExecute(() -> {
                    int before = snapshot(crank[0]).getInt("RestTicks");
                    var persistent = horse[0].getPersistentData();
                    var key = net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl.MARKER_KEY;
                    var marker = persistent.getCompound(key).copy();
                    persistent.remove(key);
                    h.assertTrue(crank[0].engine().isWorkerResolved()
                                    && !crank[0].tryFeed(food, player) && food.getCount() == 2
                                    && snapshot(crank[0]).getInt("RestTicks") == before,
                            "Same-tick ownership loss must not consume feed or shorten rest");
                    persistent.put(key, marker);
                    h.assertTrue(crank[0].tryFeed(food, player) && food.getCount() == 1,
                            "Resting worker must consume exactly one configured feed");
                    h.assertTrue(snapshot(crank[0]).getInt("RestTicks") == Math.max(0, before - 25),
                            "Feed shortens rest by exactly its configured ticks");
                }).thenWaitUntil(() -> h.assertTrue(crank[0].engine().isWorking()
                                && crank[0].getGeneratedSpeed() != 0
                                && snapshot(crank[0]).getInt("RestTicks") == 0
                                && snapshot(crank[0]).getFloat("FatigueStress") == 1,
                        "Fed and recovered worker must resume with restored stress"))
                .thenExecute(() -> h.assertTrue(!crank[0].tryFeed(food, player) && food.getCount() == 1,
                        "Resumed worker must not consume another feed"))
                .thenExecute(() -> horse[0].setRemainingFireTicks(40))
                .thenWaitUntil(() -> h.assertTrue(crank[0].workerDetails(false).contains("unsafe: burning")
                        && crank[0].getGeneratedSpeed() == 0
                        && crank[0].engine().isAssignedWorker(horse[0].getUUID()),
                        "Burning horse must retain attachment but stop generation"))
                .thenExecute(() -> {
                    horse[0].setRemainingFireTicks(0);
                    horse[0].setHealth(horse[0].getMaxHealth());
                }).thenWaitUntil(() -> h.assertTrue(crank[0].getGeneratedSpeed() != 0,
                        "Extinguished horse must resume"))
                .thenExecute(() -> {
                    wetPos[0] = horse[0].blockPosition();
                    wetPrevious[0] = level.getBlockState(wetPos[0]);
                    h.assertTrue(wetPrevious[0].isAir(), "Wet-worker fixture requires clear feet space");
                    level.setBlock(wetPos[0], Blocks.WATER.defaultBlockState(), 3);
                }).thenWaitUntil(() -> h.assertTrue(horse[0].isInWater()
                        && crank[0].workerDetails(false).contains("unsafe: in water")
                        && crank[0].getGeneratedSpeed() == 0
                        && crank[0].engine().isAssignedWorker(horse[0].getUUID()),
                        "Wet horse must retain attachment but stop generation"))
                .thenExecute(() -> level.setBlock(wetPos[0], wetPrevious[0], 3))
                .thenWaitUntil(() -> h.assertTrue(!horse[0].isInWater()
                        && crank[0].getGeneratedSpeed() != 0, "Dry horse must resume"))
                .thenExecute(() -> com.mojang.logging.LogUtils.getLogger().info("CHP_WELFARE_PASS {}", System.getenv("CHP_WELFARE_RUN")))
                .thenSucceed();
    }

    private static CompoundTag snapshot(AbstractHorseCrankBlockEntity crank) {
        var tag = new CompoundTag();
        crank.engine().write(tag, false);
        return tag;
    }

    private static void near(GameTestHelper h, float actual, float expected, String what) {
        h.assertTrue(Math.abs(actual - expected) < 0.001f, what + ": expected " + expected + " got " + actual);
    }
}
