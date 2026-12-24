package net.steampn.createhorsepower.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinHitboxes;
import net.steampn.createhorsepower.registry.BlockRegister;

final class GinHitboxScenarios {
    private GinHitboxScenarios(){}
    private static final BlockPos CENTER=new BlockPos(12,3,12);
    static void geometry(GameTestHelper h){
        var level=h.getLevel();
        for(int x=-6;x<=6;x++)for(int y=0;y<=5;y++)for(int z=-6;z<=6;z++)h.setBlock(CENTER.offset(x,y,z),Blocks.AIR);
        h.setBlock(CENTER,BlockRegister.HORSE_GIN.get());
        BlockPos pos=h.absolutePos(CENTER);
        Vec3 origin=Vec3.atBottomCenterOf(pos);
        Vec3 a=origin.add(3.5,3.3,-2),b=origin.add(3.5,3.3,2);
        var probe = EntityType.ARMOR_STAND.create(level);
        h.assertTrue(probe!=null,"Failed to create native collision probe");
        // This callback is still in the placement tick. Native publication,
        // not a subsequent block-entity tick, must make the remote beam visible.
        var earlyRay=level.clip(new ClipContext(a,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,probe));
        h.assertTrue(earlyRay.getType()==HitResult.Type.BLOCK && earlyRay.getBlockPos().equals(pos),
                "Freshly published Gin has no distal ray before its first tick");
        Vec3 beam=origin.add(3.5,3.3,0);
        var earlyBox=new AABB(beam.add(-.08,-.08,-.08),beam.add(.08,.08,.08));
        h.assertTrue(level.getBlockCollisions(probe,earlyBox).iterator().hasNext(),
                "Freshly published Gin has no distal collision before its first tick");
        h.runAfterDelay(3,()->{
            var be=(AbstractHorseCrankBlockEntity)level.getBlockEntity(pos);
            h.assertTrue(be!=null&&be.isGin(),"Gin controller absent");
            var ray=level.clip(new ClipContext(a,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,probe));
            h.assertTrue(ray.getType()==HitResult.Type.BLOCK&&ray.getBlockPos().equals(pos),
                    "Native side-on ray did not select the outer Gin beam from another cell: "+ray);
            Vec3 g1=origin.add(2,3.3,1.5),g2=origin.add(4,3.3,1.5);
            h.assertTrue(level.clip(new ClipContext(g1,g2,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,probe)).getType()==HitResult.Type.MISS,
                    "Empty gap between Gin beams was incorrectly selected");
            BlockPos occluder=BlockPos.containing(a.add(0,0,.25));
            level.setBlockAndUpdate(occluder,Blocks.STONE.defaultBlockState());
            // Ray starts outside occluding block; the normal block must win.
            Vec3 outside=a.add(0,0,-1);
            var blocked=level.clip(new ClipContext(outside,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,probe));
            h.assertTrue(blocked.getBlockPos().equals(occluder),"Gin selection ignored foreground block");
            level.setBlockAndUpdate(occluder,Blocks.AIR.defaultBlockState());
            AABB solid=new AABB(origin.add(3.25,3.15,-.1),origin.add(3.75,3.45,.1));
            AABB gap=new AABB(origin.add(3.25,3.15,1.2),origin.add(3.75,3.45,1.6));
            h.assertTrue(intersects(level,solid),"Actual native block collision missing at outer beam");
            h.assertTrue(!intersects(level,gap),"Collision incorrectly filled space between beams");
            AABB ring=new AABB(origin.add(4.25,.05,-.35),origin.add(4.75,1.8,.35));
            h.assertTrue(!intersects(level,ring),"Horse walking path obstructed by rigid geometry");
            probe.setPos(origin.x+3.5,origin.y+3.2,origin.z-1.5);
            probe.setNoGravity(true);
            h.assertTrue(level.addFreshEntity(probe),"Failed to index movement probe");
            probe.move(MoverType.SELF,new Vec3(0,0,2));
            h.assertTrue(probe.getZ()<origin.z-.2,"Native moving entity passed through outer beam");
            probe.discard();
            // Native exact outer-beam ray resolves the one master. Breaking it
            // by this hit must clean every reserved physical cell.
            h.assertTrue(level.destroyBlock(ray.getBlockPos(),true),"Remote selected Gin could not be destroyed");
            for (BlockPos part : net.steampn.createhorsepower.blocks.crank.GinStructure.parts(pos))
                h.assertTrue(level.getBlockState(part).isAir(),"Remote selected Gin left a structural proxy");
            int ginDrops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(pos).inflate(3), e -> e.getItem().is(BlockRegister.HORSE_GIN.get().asItem()))
                    .stream().mapToInt(e -> e.getItem().getCount()).sum();
            h.assertTrue(ginDrops==1,"Remote selected Gin must drop exactly one machine");
            h.assertTrue(level.clip(new ClipContext(a,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,probe)).getType()==HitResult.Type.MISS,
                    "Removed Gin left a phantom ray target");
            h.assertTrue(!intersects(level,solid),"Removed Gin left an outer collision");
            // A second controller in the neighboring cells owns its own distal
            // parts. Removing the first must not allow it to steal their hits.
            BlockPos other=CENTER.offset(0,0,8);
            h.setBlock(other,BlockRegister.HORSE_GIN.get());
            BlockPos otherPos=h.absolutePos(other);
            Vec3 otherOrigin=Vec3.atBottomCenterOf(otherPos);
            h.runAfterDelay(3,()->{
                Vec3 c=otherOrigin.add(3.5,3.3,-2),d=otherOrigin.add(3.5,3.3,2);
                var otherHit=level.clip(new ClipContext(c,d,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,probe));
                h.assertTrue(otherHit.getType()==HitResult.Type.BLOCK&&otherHit.getBlockPos().equals(otherPos),
                        "Neighboring Gin did not own its distal hit");
                h.setBlock(other,Blocks.AIR);
                h.succeed();
            });
        });
    }
    static void rotatedCollisionContract(GameTestHelper h) {
        var level=h.getLevel();
        for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++) {
            h.setBlock(CENTER.offset(x,-1,z),Blocks.POLISHED_ANDESITE);
            for(int y=0;y<=4;y++)h.setBlock(CENTER.offset(x,y,z),Blocks.AIR);
        }
        h.setBlock(CENTER,BlockRegister.HORSE_GIN.get());
        BlockPos pos=h.absolutePos(CENTER);
        var origin=Vec3.atBottomCenterOf(pos);
        var gin=(AbstractHorseCrankBlockEntity)level.getBlockEntity(pos);
        gin.setRedstoneMode(net.steampn.createhorsepower.content.crank.RedstoneMode.HIGH_RUNS);
        var cow=h.spawn(EntityType.COW,CENTER.offset(3,0,3));
        double offset=4.5/Math.sqrt(2);
        cow.setPos(origin.x+offset,origin.y,origin.z+offset);
        cow.setLeashedTo(net.minecraft.world.entity.decoration.LeashFenceKnotEntity.getOrCreateKnot(level,pos),false);
        var arm=gin.diagnosticArms().get(0);
        arm.attachWorker(cow,net.steampn.createhorsepower.content.stats.WorkerResolver.resolve(cow,arm.machinePolicy().id().toString()));
        h.assertTrue(Math.abs(gin.sweepAngle(1)-Math.PI/4)<1e-6,"Actual Gin must be anchored at 45 degrees");
        var geometry=gin.ginGeometry();
        var gap=new AABB(1.38,3.28,2.23,1.42,3.32,2.27);
        var beam=new AABB(2.94,3.28,2.94,3.02,3.32,3.02);
        h.assertTrue(geometry.intersects(gap,BlockPos.ZERO)
                && !Shapes.joinIsNotEmpty(geometry.shape(),Shapes.create(gap),BooleanOp.AND),
                "Witness must occupy an empty corner of the rotated broad-phase cuboid");
        h.assertTrue(Shapes.joinIsNotEmpty(geometry.shape(),Shapes.create(beam),BooleanOp.AND),
                "Positive witness must intersect actual rotated voxels");
        var worldGap=gap.move(pos); var worldBeam=beam.move(pos);
        h.assertTrue(!level.getBlockCollisions(null,worldGap).iterator().hasNext()
                && level.noCollision(null,worldGap),
                "Native collision iterator/noCollision incorrectly blocks the empty corner");
        h.assertTrue(level.getBlockCollisions(null,worldBeam).iterator().hasNext()
                && !level.noCollision(null,worldBeam),
                "Native collision iterator/noCollision missed the rotated solid beam");
        com.mojang.logging.LogUtils.getLogger().info("CHP_ROTATED_COLLISION gap=clear beam=solid native_noCollision=true");
        h.succeed();
    }

    static void mixedAttachmentOutline(GameTestHelper h) {
        var world=h.getLevel();
        for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++) {
            h.setBlock(CENTER.offset(x,-1,z),Blocks.POLISHED_ANDESITE);
            for(int y=0;y<=4;y++)h.setBlock(CENTER.offset(x,y,z),Blocks.AIR);
        }
        h.setBlock(CENTER,BlockRegister.HORSE_GIN.get());
        BlockPos pos=h.absolutePos(CENTER);
        Vec3 origin=Vec3.atBottomCenterOf(pos);
        var gin=(AbstractHorseCrankBlockEntity)world.getBlockEntity(pos);
        gin.setRedstoneMode(net.steampn.createhorsepower.content.crank.RedstoneMode.HIGH_RUNS);
        var knot=net.minecraft.world.entity.decoration.LeashFenceKnotEntity.getOrCreateKnot(world,pos);
        for(int slot=0;slot<4;slot++) {
            double angle=.23+slot*Math.PI/2;
            var cow=h.spawn(EntityType.COW,CENTER.offset((int)Math.round(Math.cos(angle)*4.5),0,(int)Math.round(Math.sin(angle)*4.5)));
            cow.setPos(origin.x+4.5*Math.cos(angle),origin.y,origin.z+4.5*Math.sin(angle));
            var arm=gin.diagnosticArms().get(slot);
            var profile=net.steampn.createhorsepower.content.stats.WorkerResolver.resolve(cow,arm.machinePolicy().id().toString());
            if(slot==0) {
                cow.setLeashedTo(knot,false);
                arm.attachWorker(cow,profile);
            }else {
                var item=new net.minecraft.world.item.ItemStack(slot==2?BlockRegister.HARNESS.get():BlockRegister.YOKE.get());
                var attachment=net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry.resolve(item).orElseThrow();
                arm.attachWorker(cow,profile,attachment,item);
            }
            h.assertTrue(arm.isAssignedWorker(cow.getUUID()),"Native mixed sweep failed to attach at slot "+slot);
        }
        h.assertTrue(gin.occupied()==4,"All four real workers must remain occupied");
        double tickAngle=gin.sweepAngle(1), frameAngle=tickAngle+.35;
        // Production selection takes this exact snapshot and the client interpolates it.
        var tick=gin.ginGeometry(); var frame=tick.atAngle(frameAngle);
        h.assertTrue(tick.rigidYokeMask()==0b1010 && frame.rigidYokeMask()==tick.rigidYokeMask(),
                "Only actual YOKE backends may contribute rigid parts on tick and frame");
        for(int slot=0;slot<4;slot++) {
            int original=radialSelection(tick,pos,tickAngle,slot,4.5,2.78);
            int interpolated=radialSelection(frame,pos,frameAngle,slot,4.5,2.78);
            h.assertTrue(original==interpolated && (original>=0)==(slot==1||slot==3),
                    "Yoke hit ordinal differs or phantom crossbar at mixed slot "+slot);
            if(original>=0) h.assertTrue(tick.selectionBox(original).halfExtents().equals(frame.selectionBox(interpolated).halfExtents()),
                    "Frame highlighted a different yoke cuboid at slot "+slot);
            int oldBeam=radialSelection(tick,pos,tickAngle,slot,3.5,3.3);
            int frameBeam=radialSelection(frame,pos,frameAngle,slot,3.5,3.3);
            h.assertTrue(oldBeam>=0 && oldBeam==frameBeam
                    && tick.selectionBox(oldBeam).halfExtents().equals(frame.selectionBox(frameBeam).halfExtents()),
                    "Earlier non-rigid attachment shifted the selected beam ordinal at slot "+slot);
        }
        h.succeed();
    }

    private static int radialSelection(GinHitboxes.Geometry geometry,BlockPos pos,double angle,int slot,double radius,double height) {
        double direction=angle+slot*Math.PI/2;
        Vec3 at=Vec3.atBottomCenterOf(pos).add(radius*Math.cos(direction),height,radius*Math.sin(direction));
        Vec3 side=new Vec3(-Math.sin(direction),0,Math.cos(direction));
        return geometry.selectionIndex(at.subtract(side.scale(.8)),at.add(side.scale(.8)),pos);
    }
    private static boolean intersects(net.minecraft.world.level.Level level,AABB query){
        for(var shape:level.getBlockCollisions(null,query))
            if(Shapes.joinIsNotEmpty(shape,Shapes.create(query),BooleanOp.AND))return true;
        return false;
    }
}
