package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.compat.IcyTestActors;
import net.steampn.createhorsepower.content.attachment.AttachmentSelection;
import net.steampn.createhorsepower.registry.BlockRegister;

/** Real Rhino callbacks change the world between authorization and attachment. */
final class AttachmentTransactionScenario {
    private AttachmentTransactionScenario() {}

    static void run(GameTestHelper h) {
        var center = new BlockPos(12, 3, 12);
        var pos = h.absolutePos(center);
        var level = h.getLevel();
        var player = IcyTestActors.survival(h);
        player.getAbilities().instabuild = false;
        player.setPos(pos.getX()+2.5, pos.getY(), pos.getZ()+1.5);

        for (String variant : new String[]{"remove", "stone", "replace", "stack", "leash"}) {
            for (int x=-6; x<=6; x++) for (int z=-6; z<=6; z++) {
                h.setBlock(center.offset(x, -1, z), Blocks.POLISHED_ANDESITE);
                for (int y=0; y<=3; y++) h.setBlock(center.offset(x, y, z), Blocks.AIR);
            }
            boolean gin = variant.equals("replace");
            h.setBlock(center, gin ? BlockRegister.HORSE_GIN.get() : BlockRegister.HORSE_CRANK.get());
            var original = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
            h.assertTrue(original != null, "Initial controller missing: "+variant);

            Vec3 start = Vec3.atBottomCenterOf(pos).add(3, 0, 0);
            Cow cow = java.util.Objects.requireNonNull(EntityType.COW.create(level));
            cow.setPersistenceRequired();
            cow.moveTo(start.x, start.y, start.z, 0, 0);
            h.assertTrue(level.addFreshEntity(cow) && level.getEntity(cow.getUUID()) == cow,
                    "Native worker spawn rejected or unavailable: "+variant);
            cow.addTag("chp_attach_"+variant);
            cow.setLeashedTo(player, true);
            boolean harness = !variant.equals("remove") && !variant.equals("leash");
            var held = harness ? new ItemStack(BlockRegister.HARNESS.get(), 2) : new ItemStack(Items.LEAD, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            if (harness) {
                h.assertTrue(AttachmentSelection.select(player, cow, held), "Harness selection unavailable: "+variant);
            }
            int before = held.getCount();
            var outcome = HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, held, InteractionHand.MAIN_HAND);

            h.assertTrue(cow.getTags().contains("chp_attach_mutated"),
                    "Real uncancelled KubeJS callback did not mutate variant "+variant);
            h.assertTrue(outcome == HorseCrankInteractions.Outcome.FAIL,
                    "Stale attachment committed after callback mutation: "+variant+" result="+outcome);
            h.assertTrue(!WorkerAttachmentControl.hasMarker(cow) && original.occupied() == 0,
                    "Orphan reservation/equipment marker written: "+variant);
            h.assertTrue(level.getEntitiesOfClass(LeashFenceKnotEntity.class, new AABB(pos).inflate(1)).isEmpty(),
                    "Stale attachment created a leash knot: "+variant);
            h.assertTrue(cow.getLeashHolder() == (variant.equals("leash") ? null : player),
                    "CHP changed the worker's callback-authorized leash state: "+variant);
            h.assertTrue(held.getCount() == (variant.equals("stack") ? 1 : before)
                            && player.getItemInHand(InteractionHand.MAIN_HAND) == held,
                    "CHP consumed or replaced equipment after failed transaction: "+variant);
            switch (variant) {
                case "remove" -> h.assertTrue(level.getBlockState(pos).isAir() && level.getBlockEntity(pos) == null,
                        "Removed hub resurrected");
                case "stone" -> h.assertTrue(level.getBlockState(pos).is(Blocks.STONE) && level.getBlockEntity(pos) == null,
                        "Different replacement overwritten");
                case "replace" -> h.assertTrue(level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity replacement
                                && replacement != original && replacement.occupied() == 0,
                        "New same-block controller acquired stale reservation");
                default -> h.assertTrue(level.getBlockEntity(pos) == original && original.occupied() == 0,
                        "Unchanged controller acquired stale reservation");
            }
            AttachmentSelection.finish(player, held,
                    net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.resolve(held).orElseThrow());
            cow.dropLeash(false, false);
            cow.discard();
            h.setBlock(center, Blocks.AIR);
        }

        for (String variant : new String[]{"output", "path", "attached"}) {
            h.setBlock(center, BlockRegister.HORSE_CRANK.get());
            var original = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
            var cow = java.util.Objects.requireNonNull(EntityType.COW.create(level));
            Vec3 start = Vec3.atBottomCenterOf(pos).add(3, 0, 0);
            cow.setPersistenceRequired();
            cow.moveTo(start.x, start.y, start.z, 0, 0);
            h.assertTrue(level.addFreshEntity(cow) && level.getEntity(cow.getUUID()) == cow, "Commit worker spawn failed");
            cow.addTag("chp_commit_"+variant);
            var held = new ItemStack(BlockRegister.HARNESS.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            h.assertTrue(AttachmentSelection.select(player, cow, held), "Commit harness selection unavailable");
            var outcome = HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, held, InteractionHand.MAIN_HAND);
            h.assertTrue(cow.getTags().contains("chp_commit_mutated"), "Commit callback failed to mutate: "+variant);
            h.assertTrue(outcome == HorseCrankInteractions.Outcome.FAIL && held.isEmpty(),
                    "Committed/refunded reservation must debit exactly once and stop stale attach: "+variant);
            h.assertTrue(original.occupied() == 0 && !WorkerAttachmentControl.hasMarker(cow)
                            && !cow.getTags().contains("chp_commit_unexpected_attached"),
                    "Detached commit leaked reservation or stale WorkerAttached: "+variant);
            h.assertTrue(cow.getTags().contains("chp_commit_expected_attached") == variant.equals("attached"),
                    "WorkerAttached must only publish if the reservation survived prior callbacks");
            if (variant.equals("output")) {
                h.assertTrue(cow.getTags().contains("chp_commit_reentered")
                                && level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity replacement
                                && replacement != original && replacement.occupied() == 0,
                        "Reentrant attachment reused source or touched replacement");
            } else {
                h.assertTrue(level.getBlockState(pos).isAir() && level.getBlockEntity(pos) == null,
                        "Callback-removed hub resurrected: "+variant);
            }
            var refunded = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(pos).inflate(7), item -> item.getItem().is(BlockRegister.HARNESS.get()));
            h.assertTrue(refunded.stream().mapToInt(item -> item.getItem().getCount()).sum() == 1,
                    "Exactly one paid harness must be returned: "+variant);
            refunded.forEach(net.minecraft.world.entity.item.ItemEntity::discard);
            cow.discard();
            h.setBlock(center, Blocks.AIR);
        }

        // Consuming custom vanilla-leash attachment: output callback removes
        // the live knot backend but leaves the persisted ownership marker.
        var profiles = net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.all();
        try {
            var custom = new net.steampn.createhorsepower.content.attachment.AttachmentProfile(
                    net.steampn.createhorsepower.platform.CHPApi.modId("test_consuming_leash"), Integer.MAX_VALUE,
                    java.util.Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.STONE)),
                    java.util.Set.of(), net.steampn.createhorsepower.content.attachment.AttachmentMode.VANILLA_LEASH,
                    6, java.util.Set.of(), java.util.Set.of(), java.util.Set.of(), true, true, 1);
            net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.replace(java.util.List.of(custom));
            h.setBlock(center, BlockRegister.HORSE_CRANK.get());
            var original = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
            var cow = java.util.Objects.requireNonNull(EntityType.COW.create(level));
            Vec3 start = Vec3.atBottomCenterOf(pos).add(3, 0, 0);
            cow.setPersistenceRequired();
            cow.moveTo(start.x, start.y, start.z, 0, 0);
            h.assertTrue(level.addFreshEntity(cow) && level.getEntity(cow.getUUID()) == cow, "Backend worker spawn failed");
            cow.addTag("chp_commit_backend");
            cow.setLeashedTo(player, true);
            var held = new ItemStack(Items.STONE);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            var outcome = HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, held, InteractionHand.MAIN_HAND);
            h.assertTrue(cow.getTags().contains("chp_commit_mutated") && outcome == HorseCrankInteractions.Outcome.FAIL
                            && held.isEmpty() && !cow.getTags().contains("chp_commit_unexpected_attached"),
                    "Lost live knot backend was announced or not debited");
            h.assertTrue(level.getBlockEntity(pos) == original && original.occupied() == 0
                            && !WorkerAttachmentControl.hasMarker(cow) && cow.getLeashHolder() == null,
                    "Lost backend left ghost worker reservation");
            var refunded = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(pos).inflate(7), item -> item.getItem().is(Items.STONE));
            h.assertTrue(refunded.stream().mapToInt(item -> item.getItem().getCount()).sum() == 1,
                    "Exactly one paid custom attachment must be refunded after backend loss");
            refunded.forEach(net.minecraft.world.entity.item.ItemEntity::discard);
            cow.discard();
            h.setBlock(center, Blocks.AIR);
        } finally {
            net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.replace(profiles);
        }

        for (String variant : new String[]{"before", "started", "stopped"}) {
            h.setBlock(center, BlockRegister.HORSE_CRANK.get());
            var original = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
            original.setRedstoneMode(net.steampn.createhorsepower.content.crank.RedstoneMode.HIGH_STOPS);
            var cow = java.util.Objects.requireNonNull(EntityType.COW.create(level));
            Vec3 start = Vec3.atBottomCenterOf(pos).add(2.5, 0, 0);
            cow.setPersistenceRequired();
            cow.moveTo(start.x, start.y, start.z, 0, 0);
            h.assertTrue(level.addFreshEntity(cow) && level.getEntity(cow.getUUID()) == cow, "Work callback worker spawn failed");
            cow.addTag("chp_work_"+variant+"_remove");
            var held = new ItemStack(BlockRegister.HARNESS.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            h.assertTrue(AttachmentSelection.select(player, cow, held), "Work callback harness selection failed");
            h.assertTrue(HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, held, InteractionHand.MAIN_HAND)
                            == HorseCrankInteractions.Outcome.SUCCESS && held.isEmpty(),
                    "Work callback fixture failed to attach");
            original.tick();
            if (variant.equals("stopped")) {
                h.assertTrue(original.engine().isWorking(), "Work-stopped scenario must first start normally");
                h.setBlock(center.below(), Blocks.REDSTONE_BLOCK);
                original.tick();
                h.setBlock(center.below(), Blocks.POLISHED_ANDESITE);
            }
            h.assertTrue(cow.getTags().contains("chp_work_mutated") && level.getBlockState(pos).isAir()
                            && level.getBlockEntity(pos) == null && !WorkerAttachmentControl.hasMarker(cow)
                            && original.occupied() == 0 && original.getGeneratedSpeed() == 0,
                    "Work callback removed hub but stale update survived: "+variant);
            h.assertTrue(!cow.getTags().contains("chp_work_unexpected_started")
                            && cow.getTags().contains("chp_work_expected_started") == variant.equals("started"),
                    "Work callback publication out of order: "+variant);
            if (!variant.equals("stopped")) h.assertTrue(cow.position().distanceToSqr(start) < 1e-8,
                    "Removed work-start callback still moved the original worker");
            var refunded = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(pos).inflate(7), item -> item.getItem().is(BlockRegister.HARNESS.get()));
            h.assertTrue(refunded.stream().mapToInt(item -> item.getItem().getCount()).sum() == 1,
                    "Work callback removal must refund one attachment: "+variant);
            refunded.forEach(net.minecraft.world.entity.item.ItemEntity::discard);
            cow.discard();
        }

        for (String variant : new String[]{"discard", "detach", "rebind"}) {
            h.setBlock(center, BlockRegister.HORSE_CRANK.get());
            var original = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
            original.setRedstoneMode(net.steampn.createhorsepower.content.crank.RedstoneMode.HIGH_STOPS);
            var cow = java.util.Objects.requireNonNull(EntityType.COW.create(level));
            Vec3 start = Vec3.atBottomCenterOf(pos).add(2.5, 0, 0);
            cow.setPersistenceRequired();
            cow.moveTo(start.x, start.y, start.z, 0, 0);
            h.assertTrue(level.addFreshEntity(cow) && level.getEntity(cow.getUUID()) == cow, "Invalidation fixture worker unavailable");
            cow.addTag(switch (variant) {
                case "discard" -> "chp_work_discard";
                case "rebind" -> "chp_detach_rebind";
                default -> "chp_detach_nested";
            });
            var held = new ItemStack(BlockRegister.HARNESS.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            h.assertTrue(AttachmentSelection.select(player, cow, held), "Invalidation harness selection failed");
            h.assertTrue(HorseCrankInteractions.attachAt(level, pos, level.getBlockState(pos), player, held, InteractionHand.MAIN_HAND)
                            == HorseCrankInteractions.Outcome.SUCCESS && held.isEmpty(), "Invalidation fixture attach failed");
            if (variant.equals("discard")) {
                original.tick();
                h.assertTrue(cow.getTags().contains("chp_work_mutated") && cow.isRemoved()
                                && !original.engine().isWorkerResolved() && !original.engine().isWorkerEligible()
                                && !original.engine().isWorking() && original.getGeneratedSpeed() == 0
                                && cow.position().distanceToSqr(start) < 1e-8,
                        "Discarded work-start body retained stale resolved output or motion");
                // Normal removal preserves the durable cleanup policy for a
                // worker entity that is no longer indexed; never synthesize a refund.
                h.setBlock(center, Blocks.AIR);
            } else if (variant.equals("rebind")) {
                var replacementItem = new ItemStack(BlockRegister.HARNESS.get());
                player.setItemInHand(InteractionHand.MAIN_HAND,replacementItem);
                original.engine().detachWorker(true);
                h.assertTrue(cow.getTags().contains("chp_detach_rebound")
                                && replacementItem.isEmpty() && level.getBlockEntity(pos)==original
                                && original.occupied()==1 && original.engine().isAssignedWorker(cow.getUUID())
                                && WorkerAttachmentControl.hasMarker(cow),
                        "Successful callback reattachment to surviving hub was cleared by old detach");
                var refunded = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new AABB(pos).inflate(7), item -> item.getItem().is(BlockRegister.HARNESS.get()));
                h.assertTrue(refunded.stream().mapToInt(item -> item.getItem().getCount()).sum() == 1,
                        "Rebinding must return old payment once and debit new payment");
                refunded.forEach(net.minecraft.world.entity.item.ItemEntity::discard);
                original.engine().detachWorker(false);
                h.setBlock(center, Blocks.AIR);
                cow.discard();
            } else {
                original.engine().detachWorker(true);
                h.assertTrue(cow.getTags().contains("chp_detach_notified")
                                && cow.getTags().contains("chp_detach_outer_returned")
                                && !cow.getTags().contains("chp_detach_duplicate")
                                && level.getBlockState(pos).isAir() && original.occupied() == 0
                                && !WorkerAttachmentControl.hasMarker(cow),
                        "WorkerDetached callback re-entered a stale reservation");
                var refunded = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new AABB(pos).inflate(7), item -> item.getItem().is(BlockRegister.HARNESS.get()));
                h.assertTrue(refunded.stream().mapToInt(item -> item.getItem().getCount()).sum() == 1,
                        "Nested detach must return exactly one paid attachment");
                refunded.forEach(net.minecraft.world.entity.item.ItemEntity::discard);
                cow.discard();
            }
        }
    }
}
