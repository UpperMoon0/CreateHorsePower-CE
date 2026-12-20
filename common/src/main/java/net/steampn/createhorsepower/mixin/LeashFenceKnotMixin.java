package net.steampn.createhorsepower.mixin;

import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.steampn.createhorsepower.registry.BlockRegister;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LeashFenceKnotEntity.class)
abstract class LeashFenceKnotMixin {
    // Forge production uses the 1.20.1 SRG name. Dev runs and NeoForge use Mojang names.
    @Inject(method = {"survives()Z", "m_7088_()Z"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void createhorsepower$allowCrankAnchor(CallbackInfoReturnable<Boolean> callback) {
        LeashFenceKnotEntity knot = (LeashFenceKnotEntity) (Object) this;
        // A higher-priority datapack may remove the crank from the vanilla fence tag.
        if (knot.level().getBlockState(knot.getPos()).getBlock() instanceof net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlock) {
            callback.setReturnValue(true);
        }
    }
}
