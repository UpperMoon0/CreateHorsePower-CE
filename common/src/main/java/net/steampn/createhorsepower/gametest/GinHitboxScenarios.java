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
    private static boolean intersects(net.minecraft.world.level.Level level,AABB query){
        for(var shape:level.getBlockCollisions(null,query))
            if(Shapes.joinIsNotEmpty(shape,Shapes.create(query),BooleanOp.AND))return true;
        return false;
    }
}
