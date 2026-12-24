package net.steampn.createhorsepower.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.client.attachment.GinLeadAnchor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MobRenderer.class)
public abstract class GinLeadRenderMixin {
    // ForgeGradle's reobfJar retains annotation strings. Match the exact Mojang
    // development and 1.20.1 SRG production names (createSrgToMcp/output.srg),
    // requiring one and only one native rope endpoint hook.
    @WrapOperation(method = {"renderLeash", "m_115461_"}, at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getRopeHoldPosition(F)Lnet/minecraft/world/phys/Vec3;", remap = false),
            @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;m_7398_(F)Lnet/minecraft/world/phys/Vec3;", remap = false)
    }, remap = false, require = 1, allow = 1)
    private Vec3 chp$ginArmAnchor(Entity holder, float partialTick, Operation<Vec3> original,
                                  @Local(argsOnly = true, ordinal = 0) Mob worker) {
        return GinLeadAnchor.redirect(worker, holder, partialTick, original.call(holder, partialTick));
    }
}
