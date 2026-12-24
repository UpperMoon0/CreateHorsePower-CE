package net.steampn.createhorsepower.blocks.horse_crank;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.steampn.createhorsepower.blocks.crank.GinReach;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.blocks.crank.GinStructuralBlock;
import net.steampn.createhorsepower.registry.BlockRegister;

public final class GinStructuralPlatformBlock extends GinStructuralBlock {
    public GinStructuralPlatformBlock(Properties properties) { super(properties); }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        var hub = GinStructure.owner(level, pos);
        if (hub == null) return InteractionResult.PASS;
        if (!GinReach.isMachineInteraction(player.getItemInHand(hand))) return InteractionResult.PASS;
        if (player instanceof ServerPlayer) return InteractionResult.FAIL;
        if (!level.mayInteract(player, hub)) return InteractionResult.FAIL;
        return BlockRegister.HORSE_GIN.get().use(level.getBlockState(hub), level, hub, player, hand, hit.withPosition(hub));
    }
    @Override public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        creativeDestroy(level, pos, state, player);
        super.playerWillDestroy(level, pos, state, player);
    }
    @Override public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return level instanceof LevelReader reader && GinStructure.owner(reader, pos) != null
                ? new ItemStack(BlockRegister.HORSE_GIN.get()) : ItemStack.EMPTY;
    }
}
