package net.steampn.createhorsepower.mixin;

import net.minecraft.world.level.Level;
import net.steampn.createhorsepower.blocks.crank.GinLevelQueries;
import org.spongepowered.asm.mixin.Mixin;

/** Add the inherited query hooks without shadowing them with concrete Level methods. */
@Mixin(Level.class)
public abstract class GinLevelGeometryMixin implements GinLevelQueries {}
