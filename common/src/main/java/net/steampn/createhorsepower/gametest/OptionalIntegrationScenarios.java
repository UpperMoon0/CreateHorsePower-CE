package net.steampn.createhorsepower.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.content.stats.BuiltinProfiles;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

/** Real registry entities and Create receiver tests, also exercised in dependency-absent runs. */
final class OptionalIntegrationScenarios {
    private static final BlockPos CENTER = new BlockPos(12, 3, 12);
    private OptionalIntegrationScenarios() {}

    @SuppressWarnings("unchecked")
    private static EntityType<? extends Mob> dragnType(GameTestHelper h, boolean horse) {
        var id = CHPApi.id("dragnlivestock", horse ? "o_horse" : "o_cow");
        boolean present = BuiltInRegistries.ENTITY_TYPE.containsKey(id);
        h.assertTrue(present == Boolean.getBoolean("createhorsepower.dragnExpected"),
                "Unexpected presence of released DragN entity " + id);
        if (!present) return null;
        var type = BuiltInRegistries.ENTITY_TYPE.get(id);
        var expected = horse ? BuiltinProfiles.HORSE : BuiltinProfiles.COW;
        h.assertTrue(BuiltinProfiles.worker(type).orElseThrow().equals(expected), "Wrong default species profile");
        h.assertTrue(BuiltinProfiles.workerTier(type).orElseThrow() ==
                (horse ? BuiltinProfiles.WorkerTier.LARGE : BuiltinProfiles.WorkerTier.MEDIUM), "Wrong species tier");
        return (EntityType<? extends Mob>) type;
    }

    private static AbstractHorseCrankBlockEntity prepare(GameTestHelper h, boolean gin) {
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            var floor = CENTER.offset(x, -1, z);
            h.setBlock(floor, Math.abs(x) <= 1 && Math.abs(z) <= 1 ? Blocks.POLISHED_ANDESITE : Blocks.ICE);
            h.setBlock(floor.above(), Blocks.AIR);
            h.setBlock(floor.above(2), Blocks.AIR);
        }
        h.setBlock(CENTER.below(), AllBlocks.SHAFT.getDefaultState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        h.setBlock(CENTER, gin ? BlockRegister.HORSE_GIN.get() : BlockRegister.HORSE_CRANK.get());
        return (AbstractHorseCrankBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(CENTER));
    }

    private static Mob spawn(GameTestHelper h, Player player, EntityType<? extends Mob> type, Direction direction, int radius) {
        Mob worker = h.spawn(type, CENTER.relative(direction, radius));
        if (worker instanceof AgeableMob adult) adult.setAge(0);
        worker.setLeashedTo(player, true);
        return worker;
    }

    private static void attach(GameTestHelper h, Player player) {
        var level = h.getLevel();
        var pos = h.absolutePos(CENTER);
        HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, new ItemStack(Items.LEAD));
    }

    private static void powered(GameTestHelper h, AbstractHorseCrankBlockEntity generator) {
        var receiver = (KineticBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(CENTER.below()));
        h.assertTrue(generator.getGeneratedSpeed() != 0 && generator.calculateAddedStressCapacity() > 0
                && receiver != null && receiver.getSpeed() != 0
                && Math.abs(receiver.getSpeed() - generator.getSpeed()) < .001f, "Actual receiver lacks generator power");
        h.assertTrue(generator.hasNetwork() && receiver.hasNetwork()
                && generator.getOrCreateNetwork() == receiver.getOrCreateNetwork(), "Receiver is in the wrong kinetic network");
        var network = receiver.getOrCreateNetwork();
        h.assertTrue(network.sources.containsKey(generator) && network.calculateCapacity() > 0, "Missing real network source capacity");
    }

    private static void stopped(GameTestHelper h, AbstractHorseCrankBlockEntity generator) {
        var receiver = (KineticBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(CENTER.below()));
        h.assertTrue(generator.getGeneratedSpeed() == 0 && generator.calculateAddedStressCapacity() == 0
                && receiver != null && receiver.getSpeed() == 0 && receiver.getTheoreticalSpeed() == 0,
                "Detached generator or receiver retains residual power");
    }

    static void dragnCrank(GameTestHelper h, Player player, boolean horse) {
        var type = dragnType(h, horse);
        if (type == null) { h.succeed(); return; }
        var crank = prepare(h, false);
        var worker = spawn(h, player, type, Direction.EAST, 3);
        var resolved = WorkerResolver.resolve(worker);
        h.assertTrue(resolved.isValid() && resolved.baseStats().equals(horse ? BuiltinProfiles.HORSE : BuiltinProfiles.COW),
                "Released DragN entity was not resolved to its default profile");
        attach(h, player);
        h.assertTrue(crank.occupied() == 1 && crank.engineFor(worker.getUUID()) != null, "DragN entity was not attached");
        var second = spawn(h, player, type, Direction.WEST, 3);
        attach(h, player);
        h.assertTrue(crank.occupied() == 1 && second.getLeashHolder() == player, "Crank accepted a second worker");
        second.discard();
        var first = new Vec3[] { worker.position() };
        h.runAfterDelay(30, () -> { powered(h, crank); first[0] = worker.position(); });
        h.runAfterDelay(60, () -> {
            powered(h, crank);
            h.assertTrue(worker.position().distanceToSqr(first[0]) > .01, "Released DragN worker did not sustain movement");
            crank.engineFor(worker.getUUID()).detachWorker(true);
        });
        h.runAfterDelay(90, () -> { stopped(h, crank); h.succeed(); });
    }

    static void dragnGin(GameTestHelper h, Player player) {
        var horse = dragnType(h, true);
        var cow = dragnType(h, false);
        if (horse == null || cow == null) { h.succeed(); return; }
        team(h, player, horse, cow);
    }

    private static void team(GameTestHelper h, Player player, EntityType<? extends Mob> first, EntityType<? extends Mob> second) {
        var gin = prepare(h, true);
        var workers = new Mob[4];
        var directions = new Direction[]{Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH};
        float[] total = {0};
        for (int i = 0; i < 4; i++) {
            final int n = i;
            h.runAfterDelay(10 + 20 * i, () -> {
                workers[n] = spawn(h, player, n % 2 == 0 ? first : second, directions[n], 4);
                attach(h, player);
                h.assertTrue(gin.occupied() == n + 1, "Did not add independent sweep " + n);
            });
            h.runAfterDelay(25 + 20 * i, () -> {
                powered(h, gin);
                var stress = gin.calculateAddedStressCapacity() * Math.abs(gin.getGeneratedSpeed());
                h.assertTrue(stress > total[0], "New worker contributed no power");
                total[0] = stress;
            });
        }
        for (int i = 0; i < 4; i++) {
            final int n = i;
            h.runAfterDelay(100 + 20 * i, () -> gin.engineFor(workers[n].getUUID()).detachWorker(true));
            h.runAfterDelay(115 + 20 * i, () -> {
                h.assertTrue(gin.occupied() == 3 - n, "Incorrect remaining team");
                if (n == 3) { stopped(h, gin); h.succeed(); return; }
                powered(h, gin);
                var stress = gin.calculateAddedStressCapacity() * Math.abs(gin.getGeneratedSpeed());
                h.assertTrue(stress < total[0], "Removed worker left stale contribution");
                total[0] = stress;
            });
        }
    }

    static void tiers(GameTestHelper h, Player player, boolean gin) {
        boolean present;
        try { Class.forName("com.createtiers.api.IAttachedTierBlockEntity"); present = true; }
        catch (ClassNotFoundException e) { present = false; }
        h.assertTrue(present == Boolean.getBoolean("createhorsepower.tiersExpected"), "Unexpected Create Tiers runtime");
        if (!present) { h.succeed(); return; }
        // Tiered fixture is separate from the mandatory dependency-free suite.
        var shaft = BuiltInRegistries.BLOCK.get(CHPApi.id("createtiers", "shaft_chp_acceptance"));
        h.assertTrue(shaft != Blocks.AIR, "Create Tiers startup fixture did not register real shaft");
        var generator = prepare(h, gin);
        var axis = RotatedPillarKineticBlock.AXIS;
        var low = BuiltInRegistries.BLOCK.get(CHPApi.id("createtiers", "shaft_chp_low"));
        h.assertTrue(low != Blocks.AIR, "Missing low-limit Create Tiers shaft");
        var workers = new Mob[gin ? 4 : 1];
        var directions = new Direction[]{Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH};
        for (int i = 0; i < workers.length; i++) {
            final int n = i;
            h.runAfterDelay(10 + i * 20, () -> {
                workers[n] = spawn(h, player, EntityType.COW, directions[n], gin ? 4 : 3);
                attach(h, player);
            });
            h.runAfterDelay(25 + i * 20, () -> {
                h.assertTrue(generator.occupied() == n + 1, "Incorrect team size");
                powered(h, generator);
                if (n == 0) h.setBlock(CENTER.below(), shaft.defaultBlockState().setValue(axis, Direction.Axis.Y));
            });
        }
        h.runAfterDelay(100, () -> powered(h, generator));
        h.runAfterDelay(105, () -> h.setBlock(CENTER.below(), low.defaultBlockState().setValue(axis, Direction.Axis.Y)));
        h.runAfterDelay(125, () -> {
            var receiver = h.getLevel().getBlockEntity(h.absolutePos(CENTER.below()));
            h.assertTrue(!(receiver instanceof KineticBlockEntity kinetic) || Math.abs(kinetic.getSpeed()) <= 1,
                    "Tier speed cap was bypassed");
            h.setBlock(CENTER.below(), shaft.defaultBlockState().setValue(axis, Direction.Axis.Y));
        });
        h.runAfterDelay(145, () -> powered(h, generator));
        for (int i = 0; i < workers.length; i++) {
            final int n = i;
            h.runAfterDelay(150 + 20 * i, () -> generator.engineFor(workers[n].getUUID()).detachWorker(true));
            h.runAfterDelay(165 + 20 * i, () -> {
                h.assertTrue(generator.occupied() == workers.length - n - 1, "Removed worker remained assigned");
                if (n == workers.length - 1) { stopped(h, generator); h.succeed(); }
                else powered(h, generator);
            });
        }
    }
}
