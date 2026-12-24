package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.blocks.crank.WorkerActivityControl;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.content.stats.WorkerStats;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.Set;
import java.util.UUID;

public final class AttachmentDurabilityScenario {
    private AttachmentDurabilityScenario() {}

    public static void run(GameTestHelper h, AttachmentMode mode) {
        BlockPos center = new BlockPos(12, 3, 12);
        BlockPos worldCenter = h.absolutePos(center);
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            h.setBlock(center.offset(x, -1, z), Blocks.COBBLESTONE);
            h.setBlock(center.offset(x, 0, z), Blocks.AIR);
            h.setBlock(center.offset(x, 1, z), Blocks.AIR);
            h.setBlock(center.offset(x, 2, z), Blocks.AIR);
            h.setBlock(center.offset(x, 3, z), Blocks.AIR);
        }
        h.setBlock(center, mode == AttachmentMode.YOKE ? BlockRegister.HORSE_GIN.get() : BlockRegister.HORSE_CRANK.get());
        var crank = HorsePowerGameScenarios.requireCrank(h, center);
        var engine = crank.engine();
        crank.setRedstoneMode(net.steampn.createhorsepower.content.crank.RedstoneMode.HIGH_STOPS);
        var horse = h.spawn(EntityType.HORSE, center.east(3));
        horse.setNoAi(false);
        WorkerStats stats = new WorkerStats(16f, 32f, 3f, 0f, WorkerStats.DEFAULT_SPEED_REF,
                0f, WorkerStats.DEFAULT_HEALTH_REF, false, false);
        var worker = new WorkerResolver.ResolvedWorker(stats, 16f, 32f, 0f, 0f, true);
        var profile = new AttachmentProfile(CHPApi.modId("test_durable"), 0,
                Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.DIAMOND_SWORD)),
                Set.of(), mode, mode == AttachmentMode.YOKE ? 6f : 3f, Set.of(), Set.of(), Set.of(), true, true, 1f, 3);
        ItemStack equipment = new ItemStack(Items.DIAMOND_SWORD);
        equipment.setDamageValue(37);
        h.assertTrue(CHPApi.itemStacks().attachmentWear(equipment) == 0, "Fresh equipment starts at zero wear");
        engine.attachWorker(horse, worker, profile, equipment, true);
        // Gin reads the 12 exterior control faces, never the shaft/foundation.
        // Keep the original under-crank input for the single-worker machine.
        BlockPos power = mode == AttachmentMode.YOKE ? center.east(2) : center.below();
        h.setBlock(power, Blocks.REDSTONE_BLOCK);
        engine.afterHostTick();
        h.assertTrue(!engine.isWorking(), "Redstone stops worker");
        h.assertTrue(!WorkerAttachmentControl.wearAfterSuccessfulWork(horse, worldCenter, UUID.randomUUID()),
                "Foreign machine cannot wear even an owned work item");
        var marker = horse.getPersistentData().getCompound(WorkerAttachmentControl.MARKER_KEY);
        h.assertTrue(marker.getInt("EquipmentWearTicks") == 0, "Idle or foreign calls do not wear equipment");
        h.setBlock(power, mode == AttachmentMode.YOKE ? Blocks.AIR : Blocks.COBBLESTONE);
        // Run exactly one successful engine tick, with normal movement and fuel gates.
        engine.afterHostTick();
        h.assertTrue(engine.isWorking() && marker.getInt("EquipmentWearTicks") == 1,
                "One successful work tick consumes exactly one durability: " + engine.details()
                        + " coverage=" + engine.getCoveragePercent() + " redstone=" + engine.isStoppedByRedstone()
                        + " wear=" + marker.getInt("EquipmentWearTicks") + " pos=" + horse.position());
        // Simulate the persistent compound round-trip (not a fresh-process restart).
        horse.getPersistentData().put(WorkerAttachmentControl.MARKER_KEY, marker.copy());
        engine.detachWorker(true);
        ItemEntity returned = h.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(worldCenter).inflate(6), e -> e.getItem().is(Items.DIAMOND_SWORD)).stream()
                .findFirst().orElseThrow(() -> new AssertionError("Consumed equipment was not returned"));
        ItemStack worn = returned.getItem().copy();
        h.assertTrue(worn.getCount() == 1 && worn.getDamageValue() == 37
                        && CHPApi.itemStacks().attachmentWear(worn) == 1,
                "Returned stack must preserve native damage and cumulative work wear");
        returned.discard();
        engine.attachWorker(horse, worker, profile, worn, true);
        engine.afterHostTick();
        h.assertTrue(engine.isWorking(), "Worn equipment still has one final tick");
        engine.afterHostTick();
        h.assertTrue(!engine.isAssignedWorker(horse.getUUID()) && !horse.isNoAi()
                        && !WorkerAttachmentControl.hasMarker(horse) && !WorkerActivityControl.hasMarker(horse)
                        && engine.generatedSpeed() == 0,
                "Equipment breaks at its captured limit, clears ownership/restores AI and drops power");
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(worldCenter).inflate(6),
                e -> e.getItem().is(Items.DIAMOND_SWORD)).isEmpty(), "Broken equipment must not drop");
        // Creative/unconsumed equipment is never worn, never returned, and cannot duplicate.
        engine.attachWorker(horse, worker, profile, equipment, false);
        for (int i = 0; i < 4; i++) engine.afterHostTick();
        h.assertTrue(engine.isAssignedWorker(horse.getUUID())
                        && CHPApi.itemStacks().attachmentWear(equipment) == 0,
                "Unconsumed attachment bypasses durability");
        engine.detachWorker(true);
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(worldCenter).inflate(6),
                e -> e.getItem().is(Items.DIAMOND_SWORD)).isEmpty(), "Unconsumed attachment must not drop");
        horse.discard();
        h.succeed();
    }
}
