package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.compat.IcyTestActors;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.attachment.AttachmentSelection;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.ArrayList;
import java.util.Set;

/** Native script/attachment and aggregated float network boundaries. */
public final class PowerOutputScenario {
    private PowerOutputScenario() {}

    public static void run(GameTestHelper h) {
        for (String variant : new String[]{"attachment", "script", "team"}) runVariant(h, variant);
    }

    private static void runVariant(GameTestHelper h, String variant) {
        boolean team=variant.equals("team");
        var center=new BlockPos(12,3,12);
        var pos=h.absolutePos(center);
        var level=h.getLevel();
        for(int x=-8;x<=8;x++) for(int z=-8;z<=8;z++) {
            h.setBlock(center.offset(x,-1,z),Blocks.POLISHED_ANDESITE);
            for(int y=0;y<=5;y++) h.setBlock(center.offset(x,y,z),Blocks.AIR);
        }
        var originalProfiles=AttachmentProfileRegistry.all();
        if(variant.equals("attachment")) {
            var custom=new AttachmentProfile(CHPApi.modId("test_overflow_attachment"),Integer.MAX_VALUE,
                    Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(BlockRegister.HARNESS.get())),Set.of(),
                    AttachmentMode.HARNESS,6,Set.of(),Set.of(),Set.of(),true,true,1,0,Float.MAX_VALUE,1);
            var profiles=new ArrayList<>(originalProfiles);
            profiles.add(custom);
            AttachmentProfileRegistry.replace(profiles);
        }
        var workers=new ArrayList<Cow>();
        Object originalRules=null;
        java.lang.reflect.Field currentRules=null;
        try {
            if (team) {
                currentRules=MachineRules.class.getDeclaredField("current");
                currentRules.setAccessible(true);
                originalRules=currentRules.get(null);
                var json=new com.google.gson.JsonObject();
                json.addProperty("stress",1);
                json.addProperty("speed",1);
                new MachineRules.Loader().apply(java.util.Map.of(CHPApi.modId("horse_gin"),json),
                        level.getServer().getResourceManager(),net.minecraft.util.profiling.InactiveProfiler.INSTANCE);
            }
            h.setBlock(center,team ? BlockRegister.HORSE_GIN.get() : BlockRegister.HORSE_CRANK.get());
            var machine=(AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
            var player=IcyTestActors.survival(h);
            player.getAbilities().instabuild=false;
            player.setPos(pos.getX()+1.5,pos.getY(),pos.getZ()+1.5);
            for(int i=0;i<(team?2:1);i++) {
                var cow=java.util.Objects.requireNonNull(EntityType.COW.create(level));
                var start=Vec3.atBottomCenterOf(pos).add((team?4.5:2.5)*(i==0?1:-1),0,0);
                cow.moveTo(start.x,start.y,start.z,0,0);
                cow.setPersistenceRequired();
                h.assertTrue(level.addFreshEntity(cow) && level.getEntity(cow.getUUID())==cow,"Native overflow worker unavailable");
                workers.add(cow);
                if(variant.equals("script")) cow.addTag("chp_overflow_output");
                if(team) cow.addTag("chp_overflow_team");
                var stack=new ItemStack(BlockRegister.HARNESS.get());
                player.setItemInHand(InteractionHand.MAIN_HAND,stack);
                h.assertTrue(AttachmentSelection.select(player,cow,stack)
                                && HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,stack,InteractionHand.MAIN_HAND)
                                ==HorseCrankInteractions.Outcome.SUCCESS && stack.isEmpty(),"Extreme profile must remain attached and paid: "+variant+" arm "+i);
            }
            var before=workers.stream().map(Cow::position).toList();
            machine.tick();
            h.assertTrue(machine.occupied()==workers.size() && machine.getGeneratedSpeed()==0
                            && machine.calculateAddedStressCapacity()==0 && machine.getMachineStress()==0
                            && Float.isFinite(machine.getSpeed()),
                    "Unsafe derived output escaped actual machine/network boundary: "+variant);
            for(int i=0;i<workers.size();i++) {
                var cow=workers.get(i); var arm=machine.engineFor(cow.getUUID());
                h.assertTrue(arm.isAssignedWorker(cow.getUUID()) && WorkerAttachmentControl.hasMarker(cow)
                                && !arm.isWorking() && cow.position().distanceToSqr(before.get(i))<1e-8,
                        "Invalid output must not detach or move the worker: "+variant);
                if(team) {
                    PowerOutput output=arm.prospectivePower();
                    com.mojang.logging.LogUtils.getLogger().info("CHP_EXTREME_TEAM_ARM {} baseRPM={} baseSU={} prospective={} torque={}",
                            i,arm.getEffectiveBaseRpm(),arm.getEffectiveBaseStress(),output,MachineRules.gin().torque());
                    h.assertTrue(cow.getTags().contains("chp_overflow_team_calculated")
                                    && output.rpm()!=0 && output.stress()>Float.MAX_VALUE/2 && output.capacity()>0
                                    && Float.isFinite(output.capacity()),
                            "Team arms must have individually finite but unrepresentable aggregate: "+output
                                    +" baseRPM="+arm.getEffectiveBaseRpm()+" baseSU="+arm.getEffectiveBaseStress()
                                    +" torque="+MachineRules.gin().torque());
                }
            }
            if(variant.equals("attachment")) {
                AttachmentProfileRegistry.replace(originalProfiles);
                var cow=workers.get(0);
                machine.engineFor(cow.getUUID()).detachWorker(false);
                var stack=new ItemStack(BlockRegister.HARNESS.get());
                player.setItemInHand(InteractionHand.MAIN_HAND,stack);
                h.assertTrue(AttachmentSelection.select(player,cow,stack)
                                && HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,stack,InteractionHand.MAIN_HAND)
                                ==HorseCrankInteractions.Outcome.SUCCESS,"Captured invalid attachment should recover when replaced");
            } else {
                var timer=AnimalPowerEngine.class.getDeclaredField("statRefreshTimer");
                timer.setAccessible(true);
                for(var cow:workers) {
                    cow.removeTag("chp_overflow_output");
                    cow.removeTag("chp_overflow_team");
                    timer.setInt(machine.engineFor(cow.getUUID()),60);
                }
            }
            machine.tick();
            h.assertTrue(machine.occupied()==workers.size() && machine.getGeneratedSpeed()!=0
                            && Float.isFinite(machine.getGeneratedSpeed()) && machine.calculateAddedStressCapacity()>0
                            && Float.isFinite(machine.calculateAddedStressCapacity()) && Float.isFinite(machine.getSpeed())
                            && machine.getMachineStress()>0 && Float.isFinite(machine.getMachineStress()),
                    "Corrected output must recover finite positive machine power: "+variant);
        } catch(ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot exercise periodic output re-resolution",e);
        } finally {
            if (currentRules != null) {
                try { currentRules.set(null,originalRules); }
                catch (IllegalAccessException e) { throw new IllegalStateException("Cannot restore machine rules",e); }
            }
            h.setBlock(center,Blocks.AIR);
            workers.forEach(Cow::discard);
            AttachmentProfileRegistry.replace(originalProfiles);
        }
    }
}
