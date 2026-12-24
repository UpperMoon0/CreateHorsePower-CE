package net.steampn.createhorsepower.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.steampn.createhorsepower.blocks.crank.GinReach;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerPlayerGameMode.class)
public abstract class GinBreakPacketMixin {
    @Redirect(method="handleBlockBreakAction",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"))
    private boolean chp$partReach(ServerPlayer player,BlockPos pos,double padding){
        return player.canInteractWithBlock(pos,padding)||GinReach.canBreakPart(player,pos,player.blockInteractionRange());
    }
}
