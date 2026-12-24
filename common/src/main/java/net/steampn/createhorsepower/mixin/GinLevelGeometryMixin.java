package net.steampn.createhorsepower.mixin;

import com.google.common.collect.Iterables;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.steampn.createhorsepower.blocks.crank.GinSpatialIndex;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/** Extend the actual Level query entry points, not the worldgen/other BlockGetters.
 * Vanilla still supplies every normal block, fluid and world-border decision. */
@Mixin(Level.class)
public abstract class GinLevelGeometryMixin implements LevelAccessor {
    @Override
    public Iterable<VoxelShape> getBlockCollisions(@Nullable Entity entity,AABB query){
        Iterable<VoxelShape> vanilla=GinSpatialIndex.vanillaCollisions(this,entity,query);
        var gin=GinSpatialIndex.collisions((Level)(Object)this,query);
        return gin.isEmpty()?vanilla:Iterables.concat(vanilla,gin);
    }

    @Override
    public BlockHitResult clip(ClipContext context){
        var mode=((GinClipContextAccessor)(Object)context).chp$getBlockMode();
        if(mode!=ClipContext.Block.OUTLINE&&mode!=ClipContext.Block.COLLIDER&&mode!=ClipContext.Block.VISUAL)
            return GinSpatialIndex.vanillaRaycast(this,context);
        boolean previous=GinSpatialIndex.beginVanillaClip();
        BlockHitResult vanilla;
        try{vanilla=GinSpatialIndex.vanillaRaycast(this,context);}
        finally{GinSpatialIndex.endVanillaClip(previous);}
        return GinSpatialIndex.clip((Level)(Object)this,context.getFrom(),context.getTo(),vanilla);
    }
}

