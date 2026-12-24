package net.steampn.createhorsepower.compat.jade;

import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.registry.BlockRegister;
import snownee.jade.api.Accessor;
import snownee.jade.api.BlockAccessor;

import java.util.function.Supplier;

/** Jade has no Create IProxyHoveringInformation redirect. Normalize a real
 * structural hit through Jade's own accessor/request path, without loading a
 * chunk or substituting a stale/mismatched target. */
public final class GinJadeTarget {
    private GinJadeTarget() {}

    public static Accessor<?> normalize(HitResult hit, Accessor<?> current,
                                        Supplier<BlockAccessor.Builder> builders) {
        if (!(hit instanceof BlockHitResult ray) || hit.getType() != HitResult.Type.BLOCK
                || !(current instanceof BlockAccessor block) || block.isFakeBlock()
                || !ray.getBlockPos().equals(block.getPosition())
                || !block.getBlockState().is(BlockRegister.GIN_STRUCTURE.get())) return current;
        var level = block.getLevel();
        var part = block.getPosition();
        // Check the current actual structural state as well as the accessor
        // snapshot, so a stale hit cannot forward through a replaced cell.
        if (!GinStructure.loaded(level, part)
                || !level.getBlockState(part).is(BlockRegister.GIN_STRUCTURE.get())) return current;
        var hub = GinStructure.owner(level, part);
        if (hub == null || hub.equals(part)) return current;
        var state = level.getBlockState(hub);
        if (!(level.getBlockEntity(hub) instanceof AbstractHorseCrankBlockEntity gin)
                || gin.isRemoved() || !gin.isGin()) return current;
        // The hub is the actual data position, provider target and picked item.
        // Preserve Jade's details/connection configuration and require its
        // coordinate verification so cached data from another hit is rejected.
        return builders.get().from(block)
                .hit(new BlockHitResult(Vec3.atCenterOf(hub), ray.getDirection(), hub, false))
                .blockState(state).blockEntity(gin).requireVerification().build();
    }
}
