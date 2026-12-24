package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.compat.IcyTestActors;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.attachment.AttachmentSelection;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

/** Actual Rhino callback on one sweep invalidates another prepared sweep. */
public final class GinCrossArmCallbackScenario {
    private GinCrossArmCallbackScenario() {}

    private static void minimum(GameTestHelper h, int minimum) {
        minimum(h, minimum, 0);
    }

    private static void minimum(GameTestHelper h, int minimum, float minHealth) {
        var json = new JsonObject();
        json.addProperty("minimum", minimum);
        json.addProperty("min_health", minHealth);
        new MachineRules.Loader().apply(Map.of(CHPApi.modId("horse_gin"), json),
                h.getLevel().getServer().getResourceManager(), InactiveProfiler.INSTANCE);
    }

    private static Cow cowAt(GameTestHelper h, Vec3 start) {
        var cow = java.util.Objects.requireNonNull(EntityType.COW.create(h.getLevel()));
        cow.setPersistenceRequired();
        cow.moveTo(start.x, start.y, start.z, 0, 0);
        h.assertTrue(h.getLevel().addFreshEntity(cow) && h.getLevel().getEntity(cow.getUUID()) == cow, "Native Gin worker unavailable");
        return cow;
    }

    public static void run(GameTestHelper h) {
        for (String hook : new String[]{"before", "start", "stop", "excluded"}) runVariant(h, hook);
    }

    private static void runVariant(GameTestHelper h, String hook) {
        var center = new BlockPos(12, 3, 12);
        var pos = h.absolutePos(center);
        var level = h.getLevel();
        for (int x=-8; x<=8; x++) for (int z=-8; z<=8; z++) {
            h.setBlock(center.offset(x,-1,z), Blocks.POLISHED_ANDESITE);
            for (int y=0;y<=5;y++) h.setBlock(center.offset(x,y,z), Blocks.AIR);
        }
        var originalProfiles = AttachmentProfileRegistry.all();
        var custom = new AttachmentProfile(CHPApi.modId("test_cross_paid_leash"), Integer.MAX_VALUE,
                Set.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.STONE)), Set.of(),
                AttachmentMode.VANILLA_LEASH, 6, Set.of(), Set.of(), Set.of(), true, true, 1);
        var profiles = new ArrayList<>(originalProfiles);
        profiles.add(custom);
        AttachmentProfileRegistry.replace(profiles);
        try {
            var current = MachineRules.class.getDeclaredField("current");
            current.setAccessible(true);
            var originalRules = current.get(null);
            Cow first = null, second = null;
            try {
                minimum(h,1);
                h.setBlock(center, BlockRegister.HORSE_GIN.get());
                var gin = (AbstractHorseCrankBlockEntity) level.getBlockEntity(pos);
                var player = IcyTestActors.survival(h);
                player.getAbilities().instabuild = false;
                player.setPos(pos.getX()+1.5,pos.getY(),pos.getZ()+1.5);

                first = cowAt(h, Vec3.atBottomCenterOf(pos).add(4.5,0,0));
                first.addTag("chp_cross_first");
                first.setLeashedTo(player,true);
                var stone = new ItemStack(Items.STONE);
                player.setItemInHand(InteractionHand.MAIN_HAND,stone);
                h.assertTrue(HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,stone,InteractionHand.MAIN_HAND)
                                == HorseCrankInteractions.Outcome.SUCCESS && stone.isEmpty(), "First paid leash failed to attach");
                var firstArm = gin.engineFor(first.getUUID());
                gin.tick();
                h.assertTrue(firstArm.isWorking() && firstArm.outputStress()>0 && gin.getGeneratedSpeed()!=0,
                        "First sweep must already be running before later callback");

                second = cowAt(h, Vec3.atBottomCenterOf(pos).add(-4.5,0,0));
                second.addTag(switch (hook) {
                    case "start" -> "chp_cross_second_start";
                    case "stop" -> "chp_cross_second_stop";
                    case "excluded" -> "chp_cross_excluded";
                    default -> "chp_cross_second";
                });
                var attachment = hook.equals("excluded") ? new ItemStack(Items.STONE) : new ItemStack(BlockRegister.HARNESS.get());
                player.setItemInHand(InteractionHand.MAIN_HAND,attachment);
                if (hook.equals("excluded")) second.setLeashedTo(player,true);
                else h.assertTrue(AttachmentSelection.select(player,second,attachment),"Second sweep selection failed");
                h.assertTrue(HorseCrankInteractions.attachAt(level,pos,level.getBlockState(pos),player,attachment,InteractionHand.MAIN_HAND)
                                == HorseCrankInteractions.Outcome.SUCCESS && attachment.isEmpty(), "Second sweep failed to attach");
                var secondArm=gin.engineFor(second.getUUID());
                h.assertTrue(firstArm!=secondArm && gin.occupied()==2,"Distinct native sweeps missing");
                if (hook.equals("excluded")) {
                    // Reproduce the exact final stabilization state: earlier
                    // working candidate plus an excluded idle reservation.
                    // The latter's detach callback drops the former's knot.
                    var field=AbstractHorseCrankBlockEntity.class.getDeclaredField("team");
                    field.setAccessible(true);
                    var team=(MachineTeamPolicy) field.get(gin);
                    var stabilize=team.getClass().getDeclaredMethod("stabilize",int.class,long[].class,int.class);
                    stabilize.setAccessible(true);
                    var revisions=new long[team.arms.length];
                    int mask=0, excludedIndex=-1;
                    for (int i=0;i<team.arms.length;i++) {
                        revisions[i]=team.arms[i].lifecycleRevision();
                        if (team.arms[i]==firstArm) mask=1<<i;
                        if (team.arms[i]==secondArm) excludedIndex=i;
                    }
                    h.assertTrue(mask!=0 && Integer.numberOfTrailingZeros(mask)<excludedIndex
                                    && firstArm.isWorking() && !secondArm.isWorking(),
                            "Must validate excluded idle worker after earlier working worker");
                    second.dropLeash(false,false);
                    int finalMask=(int) stabilize.invoke(team,mask,revisions,(1<<team.arms.length)-1);
                    h.assertTrue(second.getTags().contains("chp_cross_excluded_detached")
                                    && finalMask==0 && gin.occupied()==0 && gin.getGeneratedSpeed()==0
                                    && !WorkerAttachmentControl.hasMarker(first) && !WorkerAttachmentControl.hasMarker(second),
                            "Excluded idle detach callback must converge and invalidate earlier candidate in same stabilization pass");
                    var refunds=level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(7),e->e.getItem().is(Items.STONE));
                    h.assertTrue(refunds.stream().mapToInt(e->e.getItem().getCount()).sum()==2,
                            "Both invalidated paid leashes must refund exactly once");
                    refunds.forEach(ItemEntity::discard);
                    return;
                }
                if (hook.equals("stop")) {
                    gin.tick();
                    h.assertTrue(firstArm.isWorking() && secondArm.isWorking(), "Both sweeps must run before stop callback");
                    second.setHealth(1);
                }
                Vec3 firstBefore=first.position(), secondBefore=second.position();
                if (hook.equals("stop")) minimum(h,1,.5f);
                else minimum(h,2);
                gin.tick();
                h.assertTrue(second.getTags().contains("chp_cross_mutated")
                                && second.getTags().contains("chp_cross_start_event")==hook.equals("start")
                                && second.getTags().contains("chp_cross_stop_event")==hook.equals("stop"),
                        "Later sweep callback never removed earlier knot: "+hook);
                h.assertTrue(!firstArm.isWorking() && !firstArm.isAssignedWorker(first.getUUID())
                                && firstArm.outputStress()==0 && first.getLeashHolder()==null
                                && !WorkerAttachmentControl.hasMarker(first)
                                && first.position().distanceToSqr(firstBefore)<1e-8,
                        "Invalidated earlier sweep moved, generated, or retained ownership");
                h.assertTrue(secondArm.isAssignedWorker(second.getUUID()) && !secondArm.isWorking()
                                && !second.getTags().contains("chp_cross_second_started")
                                && second.position().distanceToSqr(secondBefore)<1e-8
                                && gin.getGeneratedSpeed()==0 && gin.occupied()==1,
                        "Team minimum was not recomputed after earlier sweep invalidation");
                var refunds=level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(7),e->e.getItem().is(Items.STONE));
                h.assertTrue(refunds.stream().mapToInt(e->e.getItem().getCount()).sum()==1,
                        "Invalidated first sweep must refund exactly one paid attachment");
                refunds.forEach(ItemEntity::discard);

                minimum(h,1);
                second.setHealth(second.getMaxHealth());
                gin.tick();
                h.assertTrue(secondArm.isWorking() && gin.getGeneratedSpeed()!=0 && secondArm.outputStress()>0
                                && second.position().distanceToSqr(secondBefore)>1e-8,
                        "Unaffected attached worker must resume when minimum is compatible");
            } finally {
                current.set(null,originalRules);
                h.setBlock(center,Blocks.AIR);
                if(first!=null) first.discard();
                if(second!=null) second.discard();
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot isolate machine rules for callback test",e);
        } finally {
            AttachmentProfileRegistry.replace(originalProfiles);
        }
    }
}
