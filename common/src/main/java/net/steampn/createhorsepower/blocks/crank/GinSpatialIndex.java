package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Loaded Gin owners, indexed by their center chunk. No proxies or chunk tickets. */
public final class GinSpatialIndex {
    private static final Map<Level,Map<Long,Map<BlockPos,WeakReference<AbstractHorseCrankBlockEntity>>>> LEVELS=new WeakHashMap<>();
    // A proto-to-level publication can precede its source FULL visibility.
    // Weak chunk identity prevents an unpublished same-coordinate copy or
    // replacement from overwriting the currently loaded owner's index.
    private static final Map<Level,Map<LevelChunk,Map<BlockPos,WeakReference<AbstractHorseCrankBlockEntity>>>> PENDING=new WeakHashMap<>();
    private static final ThreadLocal<Boolean> VANILLA_CLIP=ThreadLocal.withInitial(()->false);
    private GinSpatialIndex(){}
    public static boolean vanillaClip(){return VANILLA_CLIP.get();}
    public static boolean beginVanillaClip(){boolean previous=VANILLA_CLIP.get();VANILLA_CLIP.set(true);return previous;}
    public static void endVanillaClip(boolean previous){if(previous)VANILLA_CLIP.set(true);else VANILLA_CLIP.remove();}
    public static synchronized boolean register(AbstractHorseCrankBlockEntity be){
        Level level=be.getLevel();
        if(level==null||!be.isGin()||be.isRemoved())return false;
        BlockPos pos=be.getBlockPos();
        var source=level.getChunkSource();
        if(source==null)return false;
        var chunk=source.getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        // A virtual/copy BE can have a level and the same coordinates as a
        // real one; only the chunk's actual owner may claim the index entry.
        if(chunk==null||chunk.getBlockEntities().get(pos)!=be)return false;
        record(level, pos, be);
        return true;
    }

    /** Native LevelChunk.setBlockEntity publishes its owner AFTER setLevel and
     * clearRemoved. Remember that publication even if the chunk has not yet
     * appeared in the source's FULL map. Collection independently requires
     * the current loaded chunk's exact owner before exposing any geometry. */
    public static synchronized void registerPublished(LevelChunk published,
                                                      AbstractHorseCrankBlockEntity be) {
        Level level=be.getLevel();
        if(level==null||!be.isGin()||be.isRemoved())return;
        BlockPos pos=be.getBlockPos();
        if(published.getLevel()!=level||published.getBlockEntities().get(pos)!=be||level.getChunkSource()==null)return;
        var current=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(current==published) {
            record(level,pos,be);
        } else {
            PENDING.computeIfAbsent(level,k->new WeakHashMap<>()).computeIfAbsent(published,k->new HashMap<>())
                    .put(pos.immutable(),new WeakReference<>(be));
        }
    }

    private static void promotePublished(Level level) {
        var pending=PENDING.get(level);
        if(pending==null)return;
        var source=level.getChunkSource();
        if(source==null)return;
        pending.entrySet().removeIf(entry->{
            LevelChunk chunk=entry.getKey();
            if(chunk==null)return true;
            var owners=entry.getValue();
            owners.values().removeIf(ref->{
                var be=ref.get();
                return be==null||be.isRemoved()||be.getLevel()!=level;
            });
            if(owners.isEmpty())return true;
            // Never read an unloaded world cell or ask the source to load it.
            if(source.getChunkNow(chunk.getPos().x,chunk.getPos().z)!=chunk)return false;
            owners.forEach((pos,ref)->{
                var be=ref.get();
                if(be!=null && !be.isRemoved() && be.getLevel()==level && chunk.getBlockEntities().get(pos)==be)
                    record(level,pos,be);
            });
            return true;
        });
        if(pending.isEmpty())PENDING.remove(level);
    }

    private static void record(Level level, BlockPos pos, AbstractHorseCrankBlockEntity be) {
        LEVELS.computeIfAbsent(level,k->new HashMap<>()).computeIfAbsent(ChunkPos.asLong(pos),k->new HashMap<>())
                .put(pos.immutable(),new WeakReference<>(be));
    }
    public static synchronized void unregister(AbstractHorseCrankBlockEntity be){
        Level level=be.getLevel();if(level==null)return;
        var chunks=LEVELS.get(level);if(chunks==null)return;
        long key=ChunkPos.asLong(be.getBlockPos());
        var owners=chunks.get(key);if(owners==null)return;
        var owner=owners.get(be.getBlockPos());
        if(owner!=null&&owner.get()==be)owners.remove(be.getBlockPos());
        if(owners.isEmpty())chunks.remove(key);
        if(chunks.isEmpty())LEVELS.remove(level);
    }
    private static synchronized List<AbstractHorseCrankBlockEntity> candidates(Level level,AABB query){
        promotePublished(level);
        var chunks=LEVELS.get(level);if(chunks==null||chunks.isEmpty())return List.of();
        int minX=((int)Math.floor(query.minX-GinHitboxes.MAX_EXTENT))>>4,maxX=((int)Math.floor(query.maxX+GinHitboxes.MAX_EXTENT))>>4;
        int minZ=((int)Math.floor(query.minZ-GinHitboxes.MAX_EXTENT))>>4,maxZ=((int)Math.floor(query.maxZ+GinHitboxes.MAX_EXTENT))>>4;
        List<AbstractHorseCrankBlockEntity> results=new ArrayList<>();
        long count=(long)(maxX-minX+1)*(maxZ-minZ+1);
        if(count<=chunks.size()){
            for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)collect(chunks.get(ChunkPos.asLong(x,z)),level,query,results);
        }else for(var entry:chunks.entrySet()){
            ChunkPos chunk=new ChunkPos(entry.getKey());
            if(chunk.x>=minX&&chunk.x<=maxX&&chunk.z>=minZ&&chunk.z<=maxZ)collect(entry.getValue(),level,query,results);
        }
        return results;
    }
    private static void collect(Map<BlockPos,WeakReference<AbstractHorseCrankBlockEntity>> entries,Level level,AABB query,List<AbstractHorseCrankBlockEntity> out){
        if(entries==null)return;
        entries.values().removeIf(ref->{
            var be=ref.get();
            if(be==null||be.isRemoved()||be.getLevel()!=level)return true;
            BlockPos pos=be.getBlockPos();
            // Verify the loaded chunk actually owns this BE; a virtual Ponder
            // object or an unloaded/stale entry cannot create phantom geometry.
            var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            if(chunk==null||chunk.getBlockEntities().get(pos)!=be)return false;
            if(pos.getY()+5>=query.minY&&pos.getY()<=query.maxY
                    &&pos.getX()+1+GinHitboxes.MAX_EXTENT>=query.minX&&pos.getX()-GinHitboxes.MAX_EXTENT<=query.maxX
                    &&pos.getZ()+1+GinHitboxes.MAX_EXTENT>=query.minZ&&pos.getZ()-GinHitboxes.MAX_EXTENT<=query.maxZ)out.add(be);
            return false;
        });
    }
    // The native default methods are inherited from interfaces. Mixin rewrites
    // an interface-super call in a class mixin on Forge into an invalid
    // InterfaceMethodref on Level. Use the same native iterator and traversal
    // through ordinary Java code, retaining block/interaction/fluid semantics.
    public static Iterable<VoxelShape> vanillaCollisions(CollisionGetter getter,Entity entity,AABB query){
        return ()->new BlockCollisions<>(getter,entity,query,false,(pos,shape)->shape);
    }
    public static BlockHitResult vanillaRaycast(BlockGetter getter,ClipContext context){
        return BlockGetter.traverseBlocks(context.getFrom(),context.getTo(),context,(ctx,pos)->{
            var block=getter.getBlockState(pos);
            var fluid=getter.getFluidState(pos);
            Vec3 a=ctx.getFrom(),b=ctx.getTo();
            var hit=getter.clipWithInteractionOverride(a,b,pos,ctx.getBlockShape(block,getter,pos),block);
            var fluidHit=ctx.getFluidShape(fluid,getter,pos).clip(a,b,pos);
            double d=hit==null?Double.MAX_VALUE:a.distanceToSqr(hit.getLocation());
            double f=fluidHit==null?Double.MAX_VALUE:a.distanceToSqr(fluidHit.getLocation());
            return d<=f?hit:fluidHit;
        },ctx->{
            Vec3 reverse=ctx.getFrom().subtract(ctx.getTo());
            return BlockHitResult.miss(ctx.getTo(),Direction.getNearest(reverse.x,reverse.y,reverse.z),BlockPos.containing(ctx.getTo()));
        });
    }

    public static List<VoxelShape> collisions(Level level,AABB query){
        List<VoxelShape> collisions=new ArrayList<>();
        for(var be:candidates(level,query)){
            BlockPos pos=be.getBlockPos();
            var geometry=be.ginGeometry();
            collisions.addAll(geometry.collisions(query,pos));
        }
        return collisions;
    }
    public static BlockHitResult clip(Level level,Vec3 start,Vec3 end,BlockHitResult vanilla){
        if(start.distanceToSqr(end)<1e-12)return vanilla;
        AABB region=new AABB(start,end).inflate(1e-6);
        BlockHitResult best=vanilla;
        double distance=vanilla.getType()==HitResult.Type.MISS?Double.POSITIVE_INFINITY:start.distanceToSqr(vanilla.getLocation());
        for(var be:candidates(level,region)){
            var hit=be.ginGeometry().clip(start,end,be.getBlockPos());
            if(hit!=null){
                double hitDistance=start.distanceToSqr(hit.getLocation());
                if(hitDistance<distance-1e-8){best=hit;distance=hitDistance;}
            }
        }
        return best;
    }
}

