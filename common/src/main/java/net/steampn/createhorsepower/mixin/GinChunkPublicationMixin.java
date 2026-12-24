package net.steampn.createhorsepower.mixin;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinSpatialIndex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Register the exact native map owner before its first block-entity tick. */
@Mixin(LevelChunk.class)
public abstract class GinChunkPublicationMixin {
    @Inject(method={"setBlockEntity(Lnet/minecraft/world/level/block/entity/BlockEntity;)V",
            "m_142169_(Lnet/minecraft/world/level/block/entity/BlockEntity;)V"},
            at=@At("RETURN"),remap=false,require=1)
    private void chp$publishedGin(BlockEntity entity, CallbackInfo ci) {
        if(entity instanceof AbstractHorseCrankBlockEntity gin && gin.isGin())
            GinSpatialIndex.registerPublished((LevelChunk)(Object)this,gin);
    }
}
