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

        staleRepairCallbacks(h,player);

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

    /** Actual stale loaded paid leash repair fires the earlier WorkerDetached
     * hook before the next player's ordinary beforeAttach authorization. */
    private static void staleRepairCallbacks(GameTestHelper h, net.minecraft.world.entity.player.Player player) {
        var center = new BlockPos(12,3,12);
        var pos = h.absolutePos(center);
        var level = h.getLevel();
        var registry = net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.all();
        var custom = new net.steampn.createhorsepower.content.attachment.AttachmentProfile(
                net.steampn.createhorsepower.platform.CHPApi.modId("test_stale_paid_leash"), Integer.MAX_VALUE,
                java.util.Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.STONE)),
                java.util.Set.of(),net.steampn.createhorsepower.content.attachment.AttachmentMode.VANILLA_LEASH,
                6, java.util.Set.of(),java.util.Set.of(),java.util.Set.of(),true,true,1);
        var profiles = new java.util.ArrayList<>(registry);
        profiles.add(custom);
        net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.replace(profiles);
        try {
            for(String variant:new String[]{"remove","replace","stack","move","selection"}) {
                player.setPos(pos.getX()+2.5,pos.getY(),pos.getZ()+1.5);
                for(int x=-6;x<=6;x++) for(int z=-6;z<=6;z++) {
                    h.setBlock(center.offset(x,-1,z),Blocks.POLISHED_ANDESITE);
                    for(int y=0;y<=3;y++) h.setBlock(center.offset(x,y,z),Blocks.AIR);
                }
                boolean gin=variant.equals("replace");
                h.setBlock(center,gin?BlockRegister.HORSE_GIN.get():BlockRegister.HORSE_CRANK.get());
                var original=(AbstractHorseCrankBlockEntity)level.getBlockEntity(pos);
                var old=java.util.Objects.requireNonNull(EntityType.COW.create(level));
                var origin=Vec3.atBottomCenterOf(pos);
                old.moveTo(origin.x+3,origin.y,origin.z,0,0);
                old.setPersistenceRequired();
                h.assertTrue(level.addFreshEntity(old)&&level.getEntity(old.getUUID())==old,"Stale old worker unloaded");
                old.addTag("chp_stale_"+variant);
                old.setLeashedTo(player,true);
                var paid=new ItemStack(Items.STONE);
                player.setItemInHand(InteractionHand.MAIN_HAND,paid);
                h.assertTrue(HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,paid,InteractionHand.MAIN_HAND)
                                ==HorseCrankInteractions.Outcome.SUCCESS && paid.isEmpty()
                                && WorkerAttachmentControl.hasMarker(old) && original.occupied()==1,
                        "Paid former worker fixture failed");
                var foreign=LeashFenceKnotEntity.getOrCreateKnot(level,pos.offset(0,0,6));
                old.setLeashedTo(foreign,true);
                h.assertTrue(!original.engineFor(old.getUUID()).isWorkerAttachmentValid(old),
                        "Former paid worker must have genuinely stale backend");

                var next=java.util.Objects.requireNonNull(EntityType.COW.create(level));
                next.moveTo(origin.x-3,origin.y,origin.z,0,0);
                next.setPersistenceRequired();
                h.assertTrue(level.addFreshEntity(next)&&level.getEntity(next.getUUID())==next,"New worker unloaded");
                next.setLeashedTo(player,true);
                var held=variant.equals("selection")?new ItemStack(BlockRegister.HARNESS.get(),2):new ItemStack(Items.STONE,2);
                player.setItemInHand(InteractionHand.MAIN_HAND,held);
                if(variant.equals("selection"))
                    h.assertTrue(AttachmentSelection.select(player,next,held),"New explicit selection missing");
                var beforePosition=player.position();
                var result=HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,held,InteractionHand.MAIN_HAND);
                h.assertTrue(old.getTags().contains("chp_stale_mutated") && old.getTags().contains("chp_stale_notified")
                                && !old.getTags().contains("chp_stale_duplicate"),
                        "Actual uncancelled stale WorkerDetached callback did not execute exactly once: "+variant);
                h.assertTrue(result==HorseCrankInteractions.Outcome.FAIL && !WorkerAttachmentControl.hasMarker(next)
                                && next.getLeashHolder()==player && original.occupied()==0
                                && !WorkerAttachmentControl.hasMarker(old) && old.getLeashHolder()==foreign
                                && held.getCount()==(variant.equals("stack")?1:2)
                                && player.getItemInHand(InteractionHand.MAIN_HAND)==held,
                        "Stale repair callback committed new worker/payment or disturbed old foreign leash: "+variant);
                h.assertTrue(player.position().equals(beforePosition)!=variant.equals("move"),"Actor mutation witness missing");
                if(variant.equals("remove")) h.assertTrue(level.getBlockState(pos).isAir() && level.getBlockEntity(pos)==null,
                        "Stale repair resurrected removed crank");
                else if(variant.equals("replace")) h.assertTrue(level.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity replacement
                                && replacement!=original && replacement.occupied()==0 && replacement.isGin(),
                        "Stale repair touched replacement Gin");
                else h.assertTrue(level.getBlockEntity(pos)==original && !level.getBlockState(pos)
                                .getValue(net.steampn.createhorsepower.blocks.crank.CrankProperties.HAS_WORKER),
                        "Same live crank must remain cleared without new worker");
                var refunded=level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(pos).inflate(7),
                        entity->entity.getItem().is(Items.STONE));
                h.assertTrue(refunded.stream().mapToInt(item->item.getItem().getCount()).sum()==1,
                        "Former paid equipment must refund exactly once: "+variant);
                refunded.forEach(net.minecraft.world.entity.item.ItemEntity::discard);
                AttachmentSelection.finish(player,held,net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.resolve(held).orElseThrow());
                next.dropLeash(false,false);
                old.discard();next.discard();foreign.discard();
                h.setBlock(center,Blocks.AIR);
            }
            staleRepairPositive(h,player);
        } finally {
            net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.replace(registry);
        }
    }


    private static void staleRepairPositive(GameTestHelper h, net.minecraft.world.entity.player.Player player) {
        var center=new BlockPos(12,3,12);
        var pos=h.absolutePos(center);
        var level=h.getLevel();
        var origin=Vec3.atBottomCenterOf(pos);
        player.setPos(pos.getX()+2.5,pos.getY(),pos.getZ()+1.5);
        h.setBlock(center,BlockRegister.HORSE_GIN.get());
        var gin=(AbstractHorseCrankBlockEntity)level.getBlockEntity(pos);
        var generation=gin.diagnosticArms().get(0).crankInstanceUuid();
        Cow old=null, good=null, next=null;
        LeashFenceKnotEntity foreign=null;
        try {
            old=java.util.Objects.requireNonNull(EntityType.COW.create(level));
            good=java.util.Objects.requireNonNull(EntityType.COW.create(level));
            next=java.util.Objects.requireNonNull(EntityType.COW.create(level));
            Cow[] workers={old,good,next};
            Vec3[] positions={origin.add(4.5,0,0),origin.add(-4.5,0,0),origin.add(0,0,4.5)};
            for(int i=0;i<workers.length;i++) {
                var worker=workers[i];
                var start=positions[i];
                worker.moveTo(start.x,start.y,start.z,0,0);
                worker.setPersistenceRequired();
                h.assertTrue(level.addFreshEntity(worker)&&level.getEntity(worker.getUUID())==worker,
                        "Positive stale repair fixture worker unavailable");
                if(i==2) break;
                worker.setLeashedTo(player,true);
                var item=new ItemStack(Items.STONE);
                player.setItemInHand(InteractionHand.MAIN_HAND,item);
                h.assertTrue(HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,item,InteractionHand.MAIN_HAND)
                                ==HorseCrankInteractions.Outcome.SUCCESS && item.isEmpty(),
                        "Paid original sweep fixture failed");
            }
            var oldArm=gin.engineFor(old.getUUID());
            var goodArm=gin.engineFor(good.getUUID());
            h.assertTrue(oldArm==gin.diagnosticArms().get(0) && goodArm!=oldArm && gin.engine()==oldArm
                            && gin.occupied()==2,"Expected stale first occupied arm and later intact arm");
            var goodGeneration=goodArm.crankInstanceUuid();
            var goodKnot=good.getLeashHolder();
            foreign=LeashFenceKnotEntity.getOrCreateKnot(level,pos.offset(0,0,6));
            old.setLeashedTo(foreign,true);
            next.setLeashedTo(player,true);
            var replacement=new ItemStack(Items.STONE);
            player.setItemInHand(InteractionHand.MAIN_HAND,replacement);
            var outcome=HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,replacement,InteractionHand.MAIN_HAND);
            h.assertTrue(outcome==HorseCrankInteractions.Outcome.SUCCESS && replacement.isEmpty()
                            && level.getBlockEntity(pos)==gin && generation.equals(gin.diagnosticArms().get(0).crankInstanceUuid())
                            && gin.occupied()==2 && !oldArm.isAssignedWorker(old.getUUID())
                            && gin.engineFor(next.getUUID()).isAssignedWorker(next.getUUID())
                            && goodArm.isAssignedWorker(good.getUUID()) && goodGeneration.equals(goodArm.crankInstanceUuid())
                            && good.getLeashHolder()==goodKnot && old.getLeashHolder()==foreign
                            && !WorkerAttachmentControl.hasMarker(old) && WorkerAttachmentControl.hasMarker(next),
                    "Legitimate first-arm stale repair must preserve live Gin generation and commit new payment");
            var refunds=level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(pos).inflate(7),
                    entity->entity.getItem().is(Items.STONE));
            h.assertTrue(refunds.stream().mapToInt(item->item.getItem().getCount()).sum()==1,"Exactly one old stale payment must return");
            refunds.forEach(net.minecraft.world.entity.item.ItemEntity::discard);
        } finally {
            h.setBlock(center,Blocks.AIR);
            if(old!=null)old.discard();
            if(good!=null)good.discard();
            if(next!=null)next.discard();
            if(foreign!=null)foreign.discard();
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(pos).inflate(7),
                    entity->entity.getItem().is(Items.STONE)).forEach(net.minecraft.world.entity.item.ItemEntity::discard);
        }
    }

}
