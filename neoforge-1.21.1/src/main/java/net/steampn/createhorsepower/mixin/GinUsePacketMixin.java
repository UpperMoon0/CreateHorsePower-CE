package net.steampn.createhorsepower.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.phys.BlockHitResult;
import net.steampn.createhorsepower.blocks.crank.GinReach;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class GinUsePacketMixin {
    @Shadow public ServerPlayer player;
    @Unique private BlockPos chp$validatedGinPart;

    // getHitResult occurs after PacketUtils.ensureRunningOnSameThread.
    @Redirect(method="handleUseItemOn",at=@At(value="INVOKE",target="Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;getHitResult()Lnet/minecraft/world/phys/BlockHitResult;"))
    private BlockHitResult chp$validatePart(ServerboundUseItemOnPacket packet){
        chp$validatedGinPart=null;
        BlockHitResult original=packet.getHitResult();
        BlockHitResult canonical=GinReach.canonicalRemoteHit(player,packet.getHand(),original,player.blockInteractionRange());
        if(canonical==null)return original;
        chp$validatedGinPart=canonical.getBlockPos();
        return canonical;
    }

    @Redirect(method="handleUseItemOn",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean chp$validatedReach(ServerPlayer player,BlockPos pos,double padding){
        boolean part=pos.equals(chp$validatedGinPart);
        chp$validatedGinPart=null;
        return part||player.canInteractWithBlock(pos,padding);
    }
}
