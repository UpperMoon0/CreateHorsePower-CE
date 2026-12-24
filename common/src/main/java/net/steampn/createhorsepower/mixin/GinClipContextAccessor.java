package net.steampn.createhorsepower.mixin;

import net.minecraft.world.level.ClipContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClipContext.class)
public interface GinClipContextAccessor {
    @Accessor("block")
    ClipContext.Block chp$getBlockMode();
}

