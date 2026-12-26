package net.steampn.createhorsepower.mixin;

import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.GinSpatialIndex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Compare hits in the coordinate system of each traversal. Sable runs one for
 * the world and one per projected plot, then compares the resulting distances.
 * A second comparison after projection would mix plot and world coordinates.
 */
@Mixin(BlockGetter.class)
public interface GinTraversalMixin extends GinSpatialIndex.PerTraversal {
    @Inject(method = "traverseBlocks", at = @At("RETURN"), cancellable = true, require = 1)
    private static void chp$includeGin(Vec3 from, Vec3 to, Object context, BiFunction<?, ?, ?> visit,
                                       Function<?, ?> miss, CallbackInfoReturnable<Object> result) {
        if (!(context instanceof ClipContext) || !(result.getReturnValue() instanceof BlockHitResult hit)) return;
        var level = GinSpatialIndex.clippingLevel();
        if (level == null) return;
        var nearest = GinSpatialIndex.clip(level, from, to, hit);
        if (nearest != hit) result.setReturnValue(nearest);
    }
}
