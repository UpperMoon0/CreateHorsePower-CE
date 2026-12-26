package net.steampn.createhorsepower.blocks.crank;

import com.google.common.collect.Iterables;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.steampn.createhorsepower.mixin.GinClipContextAccessor;
import org.jetbrains.annotations.Nullable;

/**
 * Keep the interface-super calls in ordinary bytecode. In a class mixin Forge
 * can rewrite the owner of invokespecial to Level (an invalid interface ref).
 * Delegating here also keeps other mods' BlockGetter and CollisionGetter hooks.
 */
public interface GinLevelQueries extends LevelAccessor {
    @Override
    default Iterable<VoxelShape> getBlockCollisions(@Nullable Entity entity, AABB query) {
        var inherited = LevelAccessor.super.getBlockCollisions(entity, query);
        var gin = GinSpatialIndex.collisions((Level) this, query);
        return gin.isEmpty() ? inherited : Iterables.concat(inherited, gin);
    }

    @Override
    default BlockHitResult clip(ClipContext context) {
        var mode = ((GinClipContextAccessor) (Object) context).chp$getBlockMode();
        boolean include = mode == ClipContext.Block.OUTLINE || mode == ClipContext.Block.COLLIDER
                || mode == ClipContext.Block.VISUAL;
        Level previous = GinSpatialIndex.beginClip(include ? (Level) this : null);
        try {
            if (!include) return LevelAccessor.super.clip(context);
            var hit = LevelAccessor.super.clip(context);
            // Forge 1.20.1 cannot inject into interface methods and has no Sable builds.
            // NeoForge compares parts inside each traversal, before projection.
            if (this instanceof GinSpatialIndex.PerTraversal)
                return MachineSpace.includeOverhang((Level) this, context.getFrom(), context.getTo(), hit);
            return GinSpatialIndex.clip((Level) this, context.getFrom(), context.getTo(), hit);
        } finally {
            GinSpatialIndex.endClip(previous);
        }
    }
}
