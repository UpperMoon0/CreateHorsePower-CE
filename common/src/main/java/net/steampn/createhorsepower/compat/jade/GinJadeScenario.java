package net.steampn.createhorsepower.compat.jade;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.blocks.crank.GinStructuralBlock;
import net.steampn.createhorsepower.blocks.crank.GinTooltip;
import net.steampn.createhorsepower.compat.IcyTestActors;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.registry.BlockRegister;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.ITooltip;
import snownee.jade.impl.BlockAccessorImpl;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/** Pinned Jade implementation and genuine native request handler, exercised
 * without a graphical client. No synthetic Jade accessor implementation. */
public final class GinJadeScenario {
    private GinJadeScenario() {}

    public static void run(GameTestHelper h, BiFunction<BlockAccessor, ServerPlayer, CompoundTag> serverRequest) {
        var level = h.getLevel();
        var center = new BlockPos(12,3,12);
        var hub = h.absolutePos(center);
        for(int x=-6;x<=6;x++) for(int z=-6;z<=6;z++) {
            h.setBlock(center.offset(x,-1,z), Blocks.POLISHED_ANDESITE);
            for(int y=0;y<=4;y++) h.setBlock(center.offset(x,y,z),Blocks.AIR);
        }
        h.setBlock(center,BlockRegister.HORSE_GIN.get());
        var gin=(AbstractHorseCrankBlockEntity) level.getBlockEntity(hub);
        h.assertTrue(gin!=null && GinStructure.ensure(level,hub).isEmpty(),"Gin fixture not formed");
        var player=IcyTestActors.serverPlayer(h);
        player.moveTo(hub.getX()+3.5,hub.getY(),hub.getZ()+.5,90,0);
        var origin=Vec3.atBottomCenterOf(hub);
        var harnessCow=h.spawn(EntityType.COW,center.east(4));
        var yokeCow=h.spawn(EntityType.COW,center.west(4));
        harnessCow.setPos(origin.x+4.5,origin.y,origin.z);
        yokeCow.setPos(origin.x-4.5,origin.y,origin.z);
        var harness=new ItemStack(BlockRegister.HARNESS.get());
        var yoke=new ItemStack(BlockRegister.YOKE.get());
        gin.diagnosticArms().get(0).attachWorker(harnessCow,WorkerResolver.resolve(harnessCow,"createhorsepower:horse_gin"),
                AttachmentProfileRegistry.resolve(harness).orElseThrow(),harness,false);
        gin.diagnosticArms().get(2).attachWorker(yokeCow,WorkerResolver.resolve(yokeCow,"createhorsepower:horse_gin"),
                AttachmentProfileRegistry.resolve(yoke).orElseThrow(),yoke,false);
        gin.tick();
        h.assertTrue(gin.occupied()==2 && gin.getGeneratedSpeed()!=0,"Actual paid-mode Gin team must generate");

        // Find a real exposed structural face using the model's actual cell
        // bounds and Minecraft's native raycast, not a hub hit.
        BlockHitResult hit=null;
        search: for(var port:net.steampn.createhorsepower.blocks.crank.GinPerimeter.ports()) {
            var part=port.part(hub);
            var side=port.outward();
            for(var b:level.getBlockState(part).getShape(level,part).toAabbs()) {
                double x=part.getX()+(b.minX+b.maxX)/2;
                double y=part.getY()+(b.minY+b.maxY)/2;
                double z=part.getZ()+(b.minZ+b.maxZ)/2;
                if(side.getStepX()!=0) x=part.getX()+(side.getStepX()>0?b.maxX:b.minX);
                if(side.getStepZ()!=0) z=part.getZ()+(side.getStepZ()>0?b.maxZ:b.minZ);
                Vec3 face=new Vec3(x,y,z);
                Vec3 direction=new Vec3(side.getStepX(),0,side.getStepZ());
                var ray=level.clip(new ClipContext(face.add(direction.scale(1.5)),
                        face.subtract(direction.scale(.25)),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
                if(ray.getType()==HitResult.Type.BLOCK && ray.getBlockPos().equals(part)
                        && level.getBlockEntity(part)==null) {hit=ray;break search;}
            }
        }
        h.assertTrue(hit!=null,"No real exposed proxy ray in Jade fixture");
        var part=hit.getBlockPos();
        var wrong=coordinates(part);
        var original=accessor(h,player,hit,wrong);
        var result=GinJadeTarget.normalize(hit,original,BlockAccessorImpl.Builder::new);
        h.assertTrue(result instanceof BlockAccessor,"Normalized Jade accessor missing");
        var normalized=(BlockAccessor)result;
        h.assertTrue(normalized!=original && normalized.getPosition().equals(hub)
                        && normalized.getBlockEntity()==gin && normalized.getBlockState()==level.getBlockState(hub)
                        && normalized.isServerConnected() && normalized.showDetails()
                        && !normalized.verifyData(wrong),
                "Actual Jade builder must target the hub and reject mismatched cached coordinates");

        // Actual server request handler parses normal Jade request data, finds
        // the registered HorseCrankJadeProvider on the real server BE and
        // returns the exact authoritative data. Ordinary hub request is equal.
        var directHit=new BlockHitResult(Vec3.atCenterOf(hub),Direction.UP,hub,false);
        var direct=accessor(h,player,directHit,new CompoundTag());
        var directData=serverRequest.apply(direct,player);
        var proxyData=serverRequest.apply(normalized,player);
        h.assertTrue(proxyData!=null && directData!=null && normalized.verifyData(proxyData)
                        && proxyData.contains(GinTooltip.DATA_KEY) && directData.contains(GinTooltip.DATA_KEY)
                        && proxyData.getCompound(GinTooltip.DATA_KEY).equals(directData.getCompound(GinTooltip.DATA_KEY)),
                "Real Jade request must return same server Gin observation for proxy and hub");
        var team=proxyData.getCompound(GinTooltip.DATA_KEY);
        var workers=team.getList("Workers",10);
        h.assertTrue(team.getInt("Occupied")==2 && workers.size()==2 && team.getFloat("Rpm")!=0
                        && team.getFloat("Stress")>0
                        && workers.getCompound(0).getString("Attachment").equals("harness")
                        && Math.abs(workers.getCompound(0).getFloat("AttachmentStressMultiplier")-1.10f)<.001f
                        && workers.getCompound(1).getString("Attachment").equals("yoke")
                        && Math.abs(workers.getCompound(1).getFloat("AttachmentRpmMultiplier")-1.15f)<.001f
                        && Math.abs(workers.getCompound(1).getFloat("AttachmentStressMultiplier")-1.15f)<.001f,
                "Authoritative Jade team payload lost actual workers or attachment bonuses");
        var proxyRender=new BlockAccessorImpl.Builder().from(normalized).serverData(proxyData).requireVerification().build();
        var directRender=new BlockAccessorImpl.Builder().from(direct).serverData(directData).requireVerification().build();
        var proxyLines=lines(proxyRender);
        var directLines=lines(directRender);
        h.assertTrue(proxyLines.equals(directLines) && proxyLines.size()>=6,
                "Actual Jade component rows must match direct hub with both workers before output");

        // Ordinary, fake and stale/missing proxy hits must stay untouched.
        h.assertTrue(GinJadeTarget.normalize(directHit,direct,()->{throw new AssertionError("Builder called for hub");})==direct,
                "Direct hub must remain original accessor");
        var ordinary=center.offset(6,0,6);
        h.setBlock(ordinary,BlockRegister.HORSE_CRANK.get());
        var ordinaryPos=h.absolutePos(ordinary);
        var ordinaryHit=new BlockHitResult(Vec3.atCenterOf(ordinaryPos),Direction.UP,ordinaryPos,false);
        var crank=accessor(h,player,ordinaryHit,new CompoundTag());
        h.assertTrue(GinJadeTarget.normalize(ordinaryHit,crank,()->{throw new AssertionError("Builder called for crank");})==crank,
                "Ordinary Horse Crank must remain unchanged");
        var fake=new BlockAccessorImpl.Builder().from(original).fakeBlock(new ItemStack(Blocks.STONE)).build();
        h.assertTrue(GinJadeTarget.normalize(hit,fake,()->{throw new AssertionError("Builder called for fake");})==fake,
                "Camouflaged blocks must not be remapped");
        h.setBlock(center,Blocks.AIR);
        h.assertTrue(GinJadeTarget.normalize(hit,original,()->{throw new AssertionError("Builder called for stale proxy");})==original,
                "Stale proxy ray must not create an authoritative hub");
        absentOwner(h,player);
        h.setBlock(ordinary,Blocks.AIR);
        harnessCow.discard();
        yokeCow.discard();
        com.mojang.logging.LogUtils.getLogger().info("CHP_JADE_PROXY hub={} proxy={} workers={} rows={}",hub,part,workers.size(),proxyLines.size());
        h.succeed();
    }

    private static CompoundTag coordinates(BlockPos pos) {
        var tag=new CompoundTag();
        tag.putInt("x",pos.getX());tag.putInt("y",pos.getY());tag.putInt("z",pos.getZ());
        return tag;
    }
    private static BlockAccessor accessor(GameTestHelper h,ServerPlayer player,BlockHitResult hit,CompoundTag data) {
        var level=h.getLevel();
        return new BlockAccessorImpl.Builder().level(level).player(player).serverData(data).serverConnected(true)
                .showDetails(true).hit(hit).blockState(level.getBlockState(hit.getBlockPos()))
                .blockEntity(()->level.getBlockEntity(hit.getBlockPos())).requireVerification().build();
    }
    private static List<Component> lines(BlockAccessor accessor) {
        var components=new ArrayList<Component>();
        var tooltip=(ITooltip)Proxy.newProxyInstance(ITooltip.class.getClassLoader(),new Class<?>[]{ITooltip.class},
                (proxy,method,args)-> {
                    if(method.getName().equals("add") && args.length==1 && args[0] instanceof Component component) {
                        components.add(component);
                        return null;
                    }
                    throw new AssertionError("Unexpected tooltip call "+method);
                });
        HorseCrankJadeProvider.INSTANCE.appendTooltip(tooltip,accessor,null);
        return components;
    }
    private static void absentOwner(GameTestHelper h,ServerPlayer player) {
        var level=h.getLevel();
        int cx=480,cz=480;
        var chunk=level.getChunk(cx,cz);
        var part=new BlockPos(cx<<4,64,(cz<<4)+8);
        var hub=part.west();
        var section=chunk.getSection(level.getSectionIndex(part.getY()));
        var previous=section.setBlockState(part.getX()&15,part.getY()&15,part.getZ()&15,
                BlockRegister.GIN_STRUCTURE.get().defaultBlockState().setValue(GinStructuralBlock.DX,2).setValue(GinStructuralBlock.DZ,1));
        try {
            h.assertTrue(!GinStructure.loaded(level,hub),"Expected absent owner in native boundary fixture");
            var hit=new BlockHitResult(Vec3.atCenterOf(part),Direction.EAST,part,false);
            var original=accessor(h,player,hit,new CompoundTag());
            var method=net.minecraft.server.level.DistanceManager.class.getDeclaredMethod("getTicketDebugString",long.class);
            method.setAccessible(true);
            var manager=level.getChunkSource().chunkMap.getDistanceManager();
            var key=net.minecraft.world.level.ChunkPos.asLong(hub);
            var before=method.invoke(manager,key);
            h.assertTrue(GinJadeTarget.normalize(hit,original,()->{throw new AssertionError("Builder called for missing hub");})==original
                            && !GinStructure.loaded(level,hub) && before.equals(method.invoke(manager,key)),
                    "Jade must not load or ticket an absent owner");
        } catch(ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot witness native Jade owner tickets",ex);
        } finally {
            section.setBlockState(part.getX()&15,part.getY()&15,part.getZ()&15,previous);
        }
    }
}
