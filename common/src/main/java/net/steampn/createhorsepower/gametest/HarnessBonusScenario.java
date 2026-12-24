package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.GinTooltip;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.registry.BlockRegister;

/** Actual same-animal mechanical A/B; the default harness must boost SU only. */
final class HarnessBonusScenario {
    private HarnessBonusScenario() {}

    static void run(GameTestHelper h, Player player, boolean isGin) {
        BlockPos center = new BlockPos(12,3,12);
        BlockPos pos = h.absolutePos(center);
        var level = h.getLevel();
        for (int x=-6;x<=6;x++) for (int z=-6;z<=6;z++) {
            h.setBlock(center.offset(x,-1,z),Blocks.POLISHED_ANDESITE);
            for (int y=0;y<=5;y++) h.setBlock(center.offset(x,y,z),Blocks.AIR);
        }
        h.setBlock(center,isGin?BlockRegister.HORSE_GIN.get():BlockRegister.HORSE_CRANK.get());
        var machine=HorsePowerGameScenarios.requireCrank(h,center);
        Vec3 starting=Vec3.atBottomCenterOf(pos).add(isGin?4.5:2.5,0,0);
        // GameTest's mock is constructed at world zero, and the helper's spawn
        // first registers at its block center before the test relocates it.
        // Establish the exact intended worker/actor positions and native entity
        // visibility before the single real attach attempt.
        var cow=java.util.Objects.requireNonNull(EntityType.COW.create(level));
        cow.setPersistenceRequired();
        cow.moveTo(starting.x,starting.y,starting.z,0,0);
        cow.setNoAi(true);
        h.assertTrue(level.addFreshEntity(cow),"Native fixture cow spawn rejected");
        player.setPos(starting.x+1.5,starting.y,starting.z);
        player.getAbilities().instabuild=false;
        h.startSequence().thenWaitUntil(()->{
            h.assertTrue(level.getEntity(cow.getUUID())==cow
                            && level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                                    new net.minecraft.world.phys.AABB(pos).inflate(7.0D),
                                    mob->mob==cow).contains(cow),
                    "Native fixture cow is not yet visible to the attachment search at "+pos);
        }).thenExecute(()->{
            cow.setNoAi(false);
            cow.setLeashedTo(player,true);
            h.assertTrue(cow.isLeashed() && cow.getLeashHolder()==player,
                    "Native fixture worker did not acquire the player leash at "+pos);
            var baseline=HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,new ItemStack(Items.LEAD));
            h.assertTrue(baseline==HorseCrankInteractions.Outcome.SUCCESS,
                    "Baseline vanilla lead attach failed at "+pos+": "+baseline);
            h.runAfterDelay(15,()->{
                var arm=machine.engineFor(cow.getUUID());
                h.assertTrue(arm.isWorking() && arm.attachmentMode()==AttachmentMode.VANILLA_LEASH,"Lead baseline is not working");
                float rpm=Math.abs(machine.getGeneratedSpeed());
                float stress=rpm*machine.calculateAddedStressCapacity();
                h.assertTrue(rpm>0 && stress>0,"Lead did not generate real power");
                h.assertTrue(arm.attachmentRpmMultiplier()==1f && arm.attachmentStressMultiplier()==1f,"Lead bonus must be neutral");
                arm.detachWorker(true);
                cow.setPos(starting.x,starting.y,starting.z);
                var equipment=new ItemStack(BlockRegister.HARNESS.get());
                player.setItemInHand(InteractionHand.MAIN_HAND,equipment);
                h.assertTrue(player.interactOn(cow,InteractionHand.MAIN_HAND).consumesAction(),"Harness select failed");
                h.assertTrue(HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,equipment)
                        ==HorseCrankInteractions.Outcome.SUCCESS && equipment.isEmpty(),"Harness attach failed");
                h.runAfterDelay(15,()->{
                    var attached=machine.engineFor(cow.getUUID());
                    float actualRpm=Math.abs(machine.getGeneratedSpeed());
                    float actualStress=actualRpm*machine.calculateAddedStressCapacity();
                    h.assertTrue(attached.isWorking() && attached.attachmentMode()==AttachmentMode.HARNESS,"Harness is not working");
                    h.assertTrue(Math.abs(actualRpm-rpm)<.001f,
                            "Harness must preserve generated RPM: "+rpm+" -> "+actualRpm);
                    h.assertTrue(Math.abs(actualStress-stress*1.1f)<Math.max(.02f,stress*.001f),
                            "Harness must increase delivered SU by 10%: "+stress+" -> "+actualStress);
                    h.assertTrue(attached.attachmentRpmMultiplier()==1f && Math.abs(attached.attachmentStressMultiplier()-1.1f)<.0001f,
                            "Harness must capture distinct factors");
                    CompoundTag saved=new CompoundTag(), packet=new CompoundTag();
                    machine.writeArms(saved,false);
                    machine.writeArms(packet,true);
                    var copy=new net.steampn.createhorsepower.blocks.horse_crank.HorseCrankTileEntity(
                            machine.getType(),pos,level.getBlockState(pos));
                    copy.readArms(saved,false);
                    h.assertTrue(copy.engineFor(cow.getUUID()).attachmentRpmMultiplier()==1f
                                    && Math.abs(copy.engineFor(cow.getUUID()).attachmentStressMultiplier()-1.1f)<.0001f,
                            "Saved independent attachment factors were lost");
                    copy.readArms(packet,true);
                    h.assertTrue(copy.engineFor(cow.getUUID()).attachmentRpmMultiplier()==1f
                                    && Math.abs(copy.engineFor(cow.getUUID()).attachmentStressMultiplier()-1.1f)<.0001f,
                            "Client packet independent factors were lost");
                    if(isGin) {
                        var worker=packet.getCompound(GinTooltip.DATA_KEY).getList("Workers",10).getCompound(0);
                        h.assertTrue(worker.getFloat("AttachmentRpmMultiplier")==1f
                                        && Math.abs(worker.getFloat("AttachmentStressMultiplier")-1.1f)<.0001f,
                                "Jade packet must expose this worker's actual captured bonus");
                    }
                    attached.detachWorker(true);
                    h.assertTrue(attached.attachmentRpmMultiplier()==1f && attached.attachmentStressMultiplier()==1f,
                            "Detach must clear both factors");
                    h.setBlock(center,Blocks.AIR);
                    cow.discard();
                    h.succeed();
                });
            });
        });
    }
}
