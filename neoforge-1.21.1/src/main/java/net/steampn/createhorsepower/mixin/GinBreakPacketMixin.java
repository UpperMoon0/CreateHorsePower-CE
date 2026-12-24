package net.steampn.createhorsepower.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.level.ServerLevel;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.registry.BlockRegister;
import net.steampn.createhorsepower.blocks.crank.GinReach;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
public abstract class GinBreakPacketMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    // Exact 1.20.1 and 1.21.1 destroyBlock flow: loader's cancellable
    // BlockEvent.BreakEvent for the clicked cell has already succeeded before
    // this getBlockEntity call. Break the master through native destroyBlock
    // as well, so its own claim/adventure/tool/loot checks are not bypassed.
    @Inject(method="destroyBlock", at=@At(value="INVOKE",
            target="Lnet/minecraft/server/level/ServerLevel;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"),
            cancellable=true)
    private void chp$breakGinOwner(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (!GinStructure.loaded(level, pos)) return;
        var state = level.getBlockState(pos);
        if (!state.is(BlockRegister.GIN_STRUCTURE.get())) return;
        BlockPos owner = GinStructure.owner(level, pos);
        if (owner == null) {
            // An actual orphan can be broken normally. An unavailable owner
            // is not an orphan; do not destroy a valid remote reservation.
            if (GinStructure.hasUnloadedOwner(level, pos, state)) cir.setReturnValue(false);
            return;
        }
        if (!level.mayInteract(player, owner)) {
            cir.setReturnValue(false);
            return;
        }
        cir.setReturnValue(((ServerPlayerGameMode)(Object)this).destroyBlock(owner));
    }
    @Redirect(method="handleBlockBreakAction",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean chp$partReach(ServerPlayer player,BlockPos pos,double padding){
        return player.canInteractWithBlock(pos,padding)||GinReach.canBreakPart(player,pos,player.blockInteractionRange());
    }
    // Process the clicked structural cell's own native protection event
    // first, then route approved machine interactions through the hub's
    // native useItemOn. Cancel only the outer dispatch so item/loot behavior
    // and advancements cannot run twice.
    @Redirect(method="useItemOn", at=@At(value="INVOKE", target="Lnet/neoforged/neoforge/common/CommonHooks;onRightClickBlock(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/neoforged/neoforge/event/entity/player/PlayerInteractEvent$RightClickBlock;"))
    private net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock chp$proxyUse(Player clicking, InteractionHand hand, BlockPos pos, BlockHitResult hit) {
        var event = net.neoforged.neoforge.common.CommonHooks.onRightClickBlock(clicking, hand, pos, hit);
        if (!event.isCanceled() && clicking instanceof ServerPlayer scoped
                && GinReach.machineOnlyItemUse(scoped, hand, pos, hit)) {
            // Native denial blocks both onItemUseFirst and the eventual useOn fallback,
            // without consuming the block interaction or overriding native claim cancellation.
            event.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
        }
        if (event.isCanceled() || !(clicking instanceof ServerPlayer server)
                || !GinStructure.loaded(level, pos) || !level.getBlockState(pos).is(BlockRegister.GIN_STRUCTURE.get())
                || !GinReach.isMachineInteraction(server.getItemInHand(hand))) return event;
        InteractionResult result = InteractionResult.FAIL;
        if (event.getUseBlock() != net.neoforged.neoforge.common.util.TriState.FALSE && event.getUseItem() != net.neoforged.neoforge.common.util.TriState.FALSE && !server.isSpectator()) {
            var canonical = GinReach.canonicalProxyHit(server, hand, hit, server.blockInteractionRange());
            if (canonical != null)
                result = GinReach.useNormalized((ServerPlayerGameMode)(Object)this, server, level, server.getItemInHand(hand), hand, canonical);
        }
        event.setCancellationResult(result);
        event.setCanceled(true);
        return event;
    }
}