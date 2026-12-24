package net.steampn.createhorsepower.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.steampn.createhorsepower.blocks.crank.GinReach;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class GinUsePacketMixin {
    @Shadow public ServerPlayer player;
    @Unique private BlockHitResult chp$validatedGinPart;

    // getHitResult occurs after PacketUtils.ensureRunningOnSameThread.
    @Redirect(method="handleUseItemOn",at=@At(value="INVOKE",target="Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;getHitResult()Lnet/minecraft/world/phys/BlockHitResult;"))
    private BlockHitResult chp$validatePart(ServerboundUseItemOnPacket packet){
        chp$validatedGinPart=null;
        BlockHitResult original=packet.getHitResult();
        BlockHitResult canonical=GinReach.canonicalRemoteHit(player,packet.getHand(),original,player.blockInteractionRange());
        if(canonical==null)return original;
        chp$validatedGinPart=canonical;
        return canonical;
    }

    @Redirect(method="handleUseItemOn",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean chp$validatedReach(ServerPlayer player,BlockPos pos,double padding){
        boolean part=chp$validatedGinPart!=null && pos.equals(chp$validatedGinPart.getBlockPos());
        return part||player.canInteractWithBlock(pos,padding);
    }
    // Only dispatches that actually passed native packet validation can establish the scope.
    @Redirect(method="handleUseItemOn",at=@At(value="INVOKE",
            target="Lnet/minecraft/server/level/ServerPlayerGameMode;useItemOn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult chp$useValidatedPart(ServerPlayerGameMode gameMode, ServerPlayer player,
                                                   Level level, ItemStack stack, InteractionHand hand, BlockHitResult hit) {
        boolean normalized = hit == chp$validatedGinPart;
        chp$validatedGinPart = null;
        return normalized ? GinReach.useNormalized(gameMode, player, level, stack, hand, hit)
                : gameMode.useItemOn(player, level, stack, hand, hit);
    }
}
