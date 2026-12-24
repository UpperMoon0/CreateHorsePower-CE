package net.steampn.createhorsepower.mixin;

import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.steampn.createhorsepower.content.attachment.AttachmentSelection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Select only after the final native entity event has completed. No event is reposted. */
@Mixin(value=CommonHooks.class, remap=false)
public abstract class EquipmentInteractionMixin {
    // The exact loader hook posts the event, then tests cancellation, then
    // returns its cancellation result or null (vanilla behavior). Observe the
    // final event, not a priority slot or an ambiguous nullable result.
    @Redirect(method="onInteractEntity(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;",
            at=@At(value="INVOKE", target="Lnet/neoforged/neoforge/event/entity/player/PlayerInteractEvent$EntityInteract;isCanceled()Z"), remap=false)
    private static boolean chp$afterEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.isCanceled()) return true;
        Mob mob = chp$equipmentTarget(event.getTarget());
        if (mob == null || !AttachmentSelection.select(event.getEntity(), mob, event.getItemStack())) return false;
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        event.setCanceled(true);
        return true;
    }

    // The HitResult overload delegates to this Vec3 overload; do not intercept twice.
    @Redirect(method="onInteractEntityAt(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;",
            at=@At(value="INVOKE", target="Lnet/neoforged/neoforge/event/entity/player/PlayerInteractEvent$EntityInteractSpecific;isCanceled()Z"), remap=false)
    private static boolean chp$afterEntityInteractAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.isCanceled()) return true;
        Mob mob = chp$equipmentTarget(event.getTarget());
        if (mob == null || !AttachmentSelection.select(event.getEntity(), mob, event.getItemStack())) return false;
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        event.setCanceled(true);
        return true;
    }

    @Unique
    private static Mob chp$equipmentTarget(Entity target) {
        if (target instanceof Mob mob) return mob;
        // Preserve the previous optional Oxhauler part-to-body mapping.
        if (target instanceof net.neoforged.neoforge.entity.PartEntity<?> part && part.getParent() instanceof Mob parent
                && net.steampn.createhorsepower.compat.CreateBionicsCompat.shouldRedirectPartLead(
                        net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(parent.getType()).toString(), true, true)) {
            return parent;
        }
        return null;
    }
}
