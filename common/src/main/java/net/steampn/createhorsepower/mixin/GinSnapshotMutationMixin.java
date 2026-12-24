package net.steampn.createhorsepower.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Reject captured raw replacement at the native write boundary, without
 * adding chunk tickets or changing restoration/ordinary destruction behavior. */
@Mixin(Level.class)
public abstract class GinSnapshotMutationMixin {
    @Redirect(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunk;setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"), require = 1)
    private BlockState chp$protectCapturedWrite(LevelChunk chunk, BlockPos pos, BlockState state, boolean moving) {
        Level level=(Level)(Object)this;
        if (level.captureBlockSnapshots && !level.restoringBlockSnapshots
                && GinStructure.protectCapturedMutation(level,chunk.getBlockState(pos),state))
            // Both loaders remove their just-created snapshot and return
            // false when the native chunk write returns null.
            return null;
        return chunk.setBlockState(pos,state,moving);
    }

    @Redirect(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"), require = 1)
    private BlockState chp$protectCapturedDestroy(Level level, BlockPos pos) {
        BlockState current=level.getBlockState(pos);
        // The native destructor checks isAir before block break effects and
        // loot are emitted, so its ordinary failure path is side-effect free.
        return GinStructure.protectCapturedMutation(level,current,Blocks.AIR.defaultBlockState())
                ? Blocks.AIR.defaultBlockState() : current;
    }
}
