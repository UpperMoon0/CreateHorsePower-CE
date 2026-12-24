package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.registry.BlockRegister;

final class AttachmentSelectionScenario {
    private AttachmentSelectionScenario() {}

    static void run(GameTestHelper h, Player player, Player rival) {
        BlockPos center = new BlockPos(12,3,12), pos = h.absolutePos(center);
        var level = h.getLevel();
        for (int x=-6; x<=6; x++) for (int z=-6; z<=6; z++) {
            h.setBlock(center.offset(x,-1,z), Blocks.POLISHED_ANDESITE);
            h.setBlock(center.offset(x,0,z), Blocks.AIR);
            h.setBlock(center.offset(x,1,z), Blocks.AIR);
            h.setBlock(center.offset(x,2,z), Blocks.AIR);
        }
        h.setBlock(center, BlockRegister.HORSE_CRANK.get());
        var crank = HorsePowerGameScenarios.requireCrank(h, center);
        var cow = h.spawn(EntityType.COW, center.east(3));
        var other = h.spawn(EntityType.COW, center.west(3));
        var foreign = h.spawn(EntityType.COW, center.north(3));
        var harness = new ItemStack(BlockRegister.HARNESS.get(), 2);
        var rivalHarness = new ItemStack(BlockRegister.HARNESS.get(), 2);
        player.getAbilities().instabuild = false;
        rival.getAbilities().instabuild = false;
        player.setItemInHand(InteractionHand.MAIN_HAND, harness);
        rival.setItemInHand(InteractionHand.MAIN_HAND, rivalHarness);
        // The actual Player.interactOn pipeline must consume the equipment click
        // without equipping, moving, leashing, or spending any item.
        h.assertTrue(player.interactOn(cow, InteractionHand.MAIN_HAND).consumesAction(), "Harness must select through player interaction");
        h.assertTrue(harness.getCount()==2 && !cow.isLeashed() && !WorkerAttachmentControl.hasMarker(cow), "Selection mutated the worker or equipment");
        h.assertTrue(player.interactOn(cow, InteractionHand.MAIN_HAND).consumesAction(), "Second click must cancel");
        attach(h,pos,player,harness);
        h.assertTrue(crank.occupied()==0 && harness.getCount()==2, "Cancelled selection cannot attach");
        other.setLeashedTo(player,true);
        foreign.setLeashedTo(rival,true);
        player.interactOn(foreign,InteractionHand.MAIN_HAND);
        attach(h,pos,player,harness);
        h.assertTrue(crank.occupied()==0 && foreign.getLeashHolder()==rival && other.getLeashHolder()==player
                && harness.getCount()==2, "Rejected selection cannot steal a lead or select an unrelated lead");
        // A saved but unresolved foreign leash is also protected before the first entity tick.
        var snapshot=foreign.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        snapshot.putUUID("UUID",java.util.UUID.randomUUID());
        var pending=EntityType.COW.create(level);
        h.assertTrue(pending!=null,"Pending cow fixture could not be created");
        pending.load(snapshot);
        h.assertTrue(level.addFreshEntity(pending) && pending.getLeashHolder()==null,"Fixture must retain unresolved foreign leash");
        player.interactOn(pending,InteractionHand.MAIN_HAND);
        attach(h,pos,player,harness);
        h.assertTrue(crank.occupied()==0 && other.getLeashHolder()==player && harness.getCount()==2
                && !WorkerAttachmentControl.hasMarker(pending),"Unresolved foreign leash cannot be stolen");
        pending.discard();
        var horse=h.spawn(EntityType.HORSE,center.south(3));
        horse.setTamed(true);
        h.assertTrue(player.interactOn(horse,InteractionHand.MAIN_HAND).consumesAction()
                && !player.isPassenger() && !horse.isLeashed() && harness.getCount()==2,
                "Harness click on a horse must select rather than mount or spend an item");
        player.interactOn(horse,InteractionHand.MAIN_HAND);
        horse.discard();

        // Both users can point at an unowned animal, but only the first successful
        // attach obtains ownership. Explicit selection trumps the old lead fallback.
        player.interactOn(cow,InteractionHand.MAIN_HAND);
        rival.interactOn(cow,InteractionHand.MAIN_HAND);
        attach(h,pos,player,harness);
        h.assertTrue(crank.occupied()==1 && crank.engine().isAssignedWorker(cow.getUUID())
                && crank.engine().attachmentMode()==AttachmentMode.HARNESS && harness.getCount()==1
                && other.getLeashHolder()==player && !cow.isLeashed(), "Direct selection must attach the exact worker without spending/dropping a lead");
        h.assertTrue(items(h,pos,Items.LEAD)==0, "Direct attachment minted a lead");
        var crankPacket=new net.minecraft.nbt.CompoundTag();
        crank.writeArms(crankPacket,true);
        h.assertTrue(crankPacket.contains("SweepEntity0") && crankPacket.getInt("SweepEntity0")==cow.getId()
                && crankPacket.getString("AttachmentMode").equals("harness"),
                "Crank worker packet must include resolved identity and attachment type for custom tether rendering");
        // Free a second machine rather than rely on the occupied check for the race.
        crank.detachWorker(true);
        h.assertTrue(items(h,pos,BlockRegister.HARNESS.get())==1 && items(h,pos,Items.LEAD)==0, "Detach must return exactly one attachment");
        // Select again; then attach via rival's retained selection while the first now owns it.
        player.interactOn(cow,InteractionHand.MAIN_HAND);
        attach(h,pos,player,harness);
        h.assertTrue(crank.engine().isAssignedWorker(cow.getUUID()), "Repeated direct attachment did not consume second item");
        // Second hub within the same search area.
        BlockPos second=center.south(5), secondPos=h.absolutePos(second);
        h.setBlock(second,BlockRegister.HORSE_CRANK.get());
        var secondCrank=HorsePowerGameScenarios.requireCrank(h,second);
        attach(h,secondPos,rival,rivalHarness);
        h.assertTrue(secondCrank.occupied()==0 && rivalHarness.getCount()==2 && foreign.getLeashHolder()==rival, "Stale explicit selection must not steal a worker or fall back to a different lead");
        crank.detachWorker(true);
        h.setBlock(second,Blocks.AIR);

        // The Gin-only yoke preserves selection on an incompatible crank, then
        // attaches directly when the same hub is converted to a Gin.
        var yoke=new ItemStack(BlockRegister.YOKE.get(),2);
        player.setItemInHand(InteractionHand.OFF_HAND,yoke);
        h.assertTrue(player.interactOn(cow,InteractionHand.OFF_HAND).consumesAction(), "Offhand yoke selection was not handled");
        attach(h,pos,player,yoke);
        h.assertTrue(crank.occupied()==0 && yoke.getCount()==2, "Yoke must not attach to crank");
        h.setBlock(center,BlockRegister.HORSE_GIN.get());
        var gin=HorsePowerGameScenarios.requireCrank(h,center);
        attach(h,pos,player,yoke);
        h.assertTrue(gin.occupied()==1 && gin.engineFor(cow.getUUID()).attachmentMode()==AttachmentMode.YOKE
                && yoke.getCount()==1 && !cow.isLeashed() && other.getLeashHolder()==player, "Direct yoke did not use retained selection");
        h.assertTrue(gin.diagnosticArms().stream().anyMatch(arm->arm.isAssignedWorker(cow.getUUID())
                && net.steampn.createhorsepower.blocks.crank.GinAttachmentAppearance.of(arm.attachmentMode()).rigidYoke()),
                "Yoke must contribute the rigid crossbar mask");
        assertCrossbar(h,gin,pos,cow,true);
        gin.detachWorker(true);
        h.assertTrue(items(h,pos,BlockRegister.YOKE.get())==1 && items(h,pos,Items.LEAD)==0, "Direct yoke duplicated equipment or lead");
        var harness2=new ItemStack(BlockRegister.HARNESS.get());
        player.setItemInHand(InteractionHand.MAIN_HAND,harness2);
        player.interactOn(cow,InteractionHand.MAIN_HAND);
        attach(h,pos,player,harness2);
        h.assertTrue(gin.engineFor(cow.getUUID()).attachmentMode()==AttachmentMode.HARNESS
                && !net.steampn.createhorsepower.blocks.crank.GinAttachmentAppearance.of(gin.engineFor(cow.getUUID()).attachmentMode()).rigidYoke(),
                "Harness must not contribute a phantom yoke");
        assertCrossbar(h,gin,pos,cow,false);
        gin.detachWorker(true);
        cow.discard();other.discard();foreign.discard();
        h.succeed();
    }
    // The loader adapters invoke its actual hooks and record the registered
    // protection listeners. All attempts run synchronously in this test tick.
    static void protectedSelection(GameTestHelper h, Player player,
            java.util.function.IntConsumer phase,
            java.util.function.BiFunction<Player,Cow,net.minecraft.world.InteractionResult> specific) {
        BlockPos center = new BlockPos(12,3,12), pos = h.absolutePos(center);
        h.setBlock(center, Blocks.AIR);
        h.setBlock(center, BlockRegister.HORSE_CRANK.get());
        var crank=HorsePowerGameScenarios.requireCrank(h,center);
        var cow=h.spawn(EntityType.COW,center.east(3));
        var equipment=new ItemStack(BlockRegister.HARNESS.get(),2);
        player.getAbilities().instabuild=false;
        player.setItemInHand(InteractionHand.MAIN_HAND,equipment);
        var profile=net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.resolve(equipment).orElseThrow();
        for (int mode=0;mode<2;mode++) {
            phase.accept(mode);
            var normal=player.interactOn(cow,InteractionHand.MAIN_HAND);
            var at=specific.apply(player,cow);
            h.assertTrue(normal==net.minecraft.world.InteractionResult.FAIL && at==net.minecraft.world.InteractionResult.FAIL,
                    "Native denied interaction must retain the final protection result, phase "+mode);
            h.assertTrue(!net.steampn.createhorsepower.content.attachment.AttachmentSelection.hasSelection(player,equipment,profile),
                    "Denied native livestock interaction left selection");
            attach(h,pos,player,equipment);
            h.assertTrue(crank.occupied()==0 && equipment.getCount()==2 && !cow.isLeashed()
                    && !WorkerAttachmentControl.hasMarker(cow),"Denied selection attached or consumed equipment");
        }
        phase.accept(2);
        for (int pipeline=0;pipeline<2;pipeline++) {
            var result=pipeline==0?player.interactOn(cow,InteractionHand.MAIN_HAND):specific.apply(player,cow);
            h.assertTrue(result!=null && result.consumesAction()
                    && net.steampn.createhorsepower.content.attachment.AttachmentSelection.hasSelection(player,equipment,profile),
                    "Uncancelled native interaction must select exactly once");
            int count=equipment.getCount();
            attach(h,pos,player,equipment);
            h.assertTrue(crank.engine().isAssignedWorker(cow.getUUID()) && equipment.getCount()==count-1,
                    "Allowed native selection must attach exactly that cow once");
            crank.detachWorker(true);
        }
        cow.discard();
    }

    private static void assertCrossbar(GameTestHelper h, net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity gin,
                                       BlockPos pos, Cow worker, boolean expected) {
        int slot=0;
        while(slot<4 && !gin.diagnosticArms().get(slot).isAssignedWorker(worker.getUUID())) slot++;
        h.assertTrue(slot<4,"Missing test worker slot");
        double direction=gin.sweepAngle(1)+slot*Math.PI/2;
        double radius=Math.round(gin.sweepRadius()*16)/16.0;
        var origin=net.minecraft.world.phys.Vec3.atBottomCenterOf(pos);
        var center=origin.add(Math.cos(direction)*radius,2.78,Math.sin(direction)*radius);
        var side=new net.minecraft.world.phys.Vec3(-Math.sin(direction),0,Math.cos(direction));
        var hit=gin.ginGeometry().clip(center.add(side.scale(-.8)),center.add(side.scale(.8)),pos);
        h.assertTrue((hit!=null)==expected,"Rigid crossbar selection must match actual equipped attachment");
    }
    private static void attach(GameTestHelper h,BlockPos pos,Player player,ItemStack equipment) {
        HorseCrankInteractions.attachAt(h.getLevel(),pos,h.getLevel().getBlockState(pos),player,equipment);
    }
    private static int items(GameTestHelper h,BlockPos pos,net.minecraft.world.item.Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(7),e->e.getItem().is(item))
                .stream().mapToInt(e->e.getItem().getCount()).sum();
    }
}
