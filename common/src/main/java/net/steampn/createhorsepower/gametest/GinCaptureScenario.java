package net.steampn.createhorsepower.gametest;

import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.CrankProperties;
import net.steampn.createhorsepower.blocks.crank.GinStructuralBlock;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.blocks.crank.HorseCrankInteractions;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.content.attachment.AttachmentSelection;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.Set;
import java.util.UUID;

/** A real native item use calls a modded bonemeal listener inside loader
 * capture; a real MultiPlace listener denies/approves the ordinary writes. */
public final class GinCaptureScenario {
    final GameTestHelper h;
    final Player player;
    final BlockPos center=new BlockPos(12,3,12);
    final BlockPos hub,proxy,trigger,first,second;
    int phase, bonemealEvents, placementEvents;
    private AbstractHorseCrankBlockEntity gin;
    private Cow worker;
    private int initialGins, initialHarnesses;
    private UUID generation;
    private net.minecraft.world.level.block.state.BlockState proxyState;

    GinCaptureScenario(GameTestHelper h,Player player) {
        this.h=h;this.player=player;
        hub=h.absolutePos(center);proxy=hub.east();
        trigger=hub.south(6);first=hub.offset(6,0,0);second=hub.offset(6,0,1);
    }

    void capturedWrites() {
        var level=h.getLevel();
        bonemealEvents++;
        h.assertTrue(level.captureBlockSnapshots && !level.restoringBlockSnapshots,
                "Native item use did not enable capture");
        // An external mod tries both raw replacement and native destroy.
        h.assertTrue(!level.setBlock(proxy,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL)
                        && !level.setBlock(proxy,proxyState.setValue(GinStructuralBlock.DX,0),Block.UPDATE_ALL)
                        && !level.setBlock(hub,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL)
                        && !level.destroyBlock(proxy,true) && !level.destroyBlock(hub,true),
                "Capture must refuse machine replacement, owner reassignment and destroy");
        h.assertTrue(!GinStructure.protectCapturedMutation(level,level.getBlockState(hub),
                        level.getBlockState(hub).setValue(CrankProperties.HAS_WORKER,false)),
                "Ordinary same-hub worker property update must not be rejected");
        unchanged();
        h.assertTrue(level.setBlock(first,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL)
                        && level.setBlock(second,Blocks.COBBLESTONE.defaultBlockState(),Block.UPDATE_ALL),
                "Ordinary captured writes were incorrectly rejected");
    }

    void placement(Set<BlockPos> snapshots) {
        placementEvents++;
        h.assertTrue(snapshots.equals(Set.of(first,second)),
                "Native MultiPlace must contain only successful ordinary writes, no rejected proxy/hub snapshot: "+snapshots);
        // This runs BEFORE native acceptance/cancellation, while all real
        // reservations and structural cells are still untouched.
        unchanged();
    }

    void run() {
        var level=h.getLevel();
        for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++){
            h.setBlock(center.offset(x,-1,z),Blocks.POLISHED_ANDESITE);
            for(int y=0;y<=4;y++)h.setBlock(center.offset(x,y,z),Blocks.AIR);
        }
        // The Forge GameTest server can reuse a world with drops from a prior
        // run. This scenario executes synchronously, so compare exact deltas.
        initialGins = drops(BlockRegister.HORSE_GIN.get().asItem());
        initialHarnesses = drops(BlockRegister.HARNESS.get());
        h.setBlock(center,BlockRegister.HORSE_GIN.get());
        gin=(AbstractHorseCrankBlockEntity)level.getBlockEntity(hub);
        h.assertTrue(gin!=null&&GinStructure.ensure(level,hub).isEmpty(),"Gin capture fixture not formed");
        proxyState=level.getBlockState(proxy);
        generation=gin.diagnosticArms().get(0).crankInstanceUuid();
        worker=h.spawn(EntityType.COW,center.east(4));
        worker.setPos(hub.getX()+5.0,hub.getY(),hub.getZ()+.5);
        player.getAbilities().instabuild=false;
        var paid=new ItemStack(BlockRegister.HARNESS.get());
        player.setItemInHand(InteractionHand.MAIN_HAND,paid);
        h.assertTrue(AttachmentSelection.select(player,worker,paid)
                        && HorseCrankInteractions.attachAt(level,hub,level.getBlockState(hub),player,paid,InteractionHand.MAIN_HAND)
                        == HorseCrankInteractions.Outcome.SUCCESS && paid.isEmpty() && gin.occupied()==1,
                "Real paid worker fixture failed");
        unchanged();

        var bone=new ItemStack(Items.BONE_MEAL,2);
        player.setItemInHand(InteractionHand.MAIN_HAND,bone);
        // A registered vanilla item with actual loader event subscriber doing
        // raw modded writes, not a simulated capture boolean.
        phase=0;
        var cancel=bone.useOn(context(trigger));
        h.assertTrue(cancel==InteractionResult.FAIL && bone.getCount()==2
                        && level.getBlockState(first).isAir() && level.getBlockState(second).isAir()
                        && bonemealEvents==1 && placementEvents==1 && !level.captureBlockSnapshots,
                "Native canceled MultiPlace must restore ordinary writes and source payment: result="+cancel
                        +" count="+bone.getCount()+" first="+level.getBlockState(first)
                        +" second="+level.getBlockState(second)+" bonemeal="+bonemealEvents+" placement="+placementEvents
                        +" capture="+level.captureBlockSnapshots);
        unchanged();
        phase=1;
        var accept=bone.useOn(context(trigger));
        h.assertTrue(accept.consumesAction() && bone.getCount()==1
                        && level.getBlockState(first).is(Blocks.STONE) && level.getBlockState(second).is(Blocks.COBBLESTONE)
                        && bonemealEvents==2 && placementEvents==2 && !level.captureBlockSnapshots,
                "Native approved MultiPlace must commit only ordinary writes and one item: result="+accept
                        +" count="+bone.getCount()+" first="+level.getBlockState(first)
                        +" second="+level.getBlockState(second)+" bonemeal="+bonemealEvents+" placement="+placementEvents
                        +" capture="+level.captureBlockSnapshots);
        unchanged();

        var wrench=AllItems.WRENCH.asStack();
        player.setItemInHand(InteractionHand.MAIN_HAND,wrench);
        int beforeItems=inventoryGinAndHarness();
        player.setShiftKeyDown(true);
        var pickup=wrench.useOn(context(hub));
        player.setShiftKeyDown(false);
        h.assertTrue(pickup==InteractionResult.FAIL && inventoryGinAndHarness()==beforeItems && wrench.getCount()==1,
                "Captured native Create sneak wrench must decline before pregranting loot");
        unchanged();
        var mode=gin.getRedstoneMode();
        var ordinary=wrench.useOn(context(hub));
        h.assertTrue(ordinary.consumesAction() && gin.getRedstoneMode()!=mode,
                "Ordinary captured Create wrench must still control redstone");
        unchanged();

        // Actual native destruction outside item capture remains supported.
        h.assertTrue(level.destroyBlock(proxy,true)&&level.getBlockState(hub).isAir()
                        && !WorkerAttachmentControl.hasMarker(worker),
                "Ordinary uncaptured destruction failed to dismantle exact Gin");
        for(var part:GinStructure.parts(hub)) h.assertTrue(level.getBlockState(part).isAir(),"Uncaptured break left proxy");
        h.assertTrue(drops(BlockRegister.HORSE_GIN.get().asItem())==initialGins + 1
                        && drops(BlockRegister.HARNESS.get())==initialHarnesses + 1,
                "Normal break must drop exactly one machine and one actual paid attachment");
        worker.discard();
        com.mojang.logging.LogUtils.getLogger().info("CHP_CAPTURE_PROTECTION canceled={} accepted={} wrench=denied_safe native_break=one_each existing_gins={} existing_harnesses={}",cancel,accept,initialGins,initialHarnesses);
        h.succeed();
    }

    private UseOnContext context(BlockPos pos) {
        return new UseOnContext(player,InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
    }
    private void unchanged() {
        var level=h.getLevel();
        h.assertTrue(level.getBlockEntity(hub)==gin && !gin.isRemoved()
                        && generation.equals(gin.diagnosticArms().get(0).crankInstanceUuid())
                        && gin.occupied()==1 && gin.engineFor(worker.getUUID()).isAssignedWorker(worker.getUUID())
                        && WorkerAttachmentControl.hasMarker(worker) && !worker.isLeashed()
                        && level.getBlockState(proxy)==proxyState
                        && drops(BlockRegister.HORSE_GIN.get().asItem())==initialGins && drops(BlockRegister.HARNESS.get())==initialHarnesses,
                "Captured callback changed the machine or worker, occupied=" + gin.occupied()
                        + " marked=" + WorkerAttachmentControl.hasMarker(worker) + " leashed=" + worker.isLeashed()
                        + " Gin delta=" + (drops(BlockRegister.HORSE_GIN.get().asItem()) - initialGins)
                        + " harness delta=" + (drops(BlockRegister.HARNESS.get()) - initialHarnesses));
        for(var part:GinStructure.parts(hub)) h.assertTrue(hub.equals(GinStructure.owner(level,part)),
                "Captured callback altered an owned structural cell");
    }
    private int drops(net.minecraft.world.item.Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class,new AABB(hub).inflate(7),e->e.getItem().is(item))
                .stream().mapToInt(e->e.getItem().getCount()).sum();
    }
    private int inventoryGinAndHarness() {
        int count=0;
        for(int i=0;i<player.getInventory().getContainerSize();i++) {
            var stack=player.getInventory().getItem(i);
            if(stack.is(BlockRegister.HORSE_GIN.get().asItem())||stack.is(BlockRegister.HARNESS.get()))count+=stack.getCount();
        }
        return count;
    }
}
