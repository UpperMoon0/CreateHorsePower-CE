package net.steampn.createhorsepower.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.client.attachment.GinLeadAnchor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
public abstract class GinLeadRenderMixin {
    @WrapOperation(method = "renderLeash", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getRopeHoldPosition(F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 chp$ginArmAnchor(Entity holder, float partialTick, Operation<Vec3> original,
                                  @Local(argsOnly = true, ordinal = 0) Entity worker) {
        return GinLeadAnchor.redirect(worker, holder, partialTick, original.call(holder, partialTick));
    }
}
