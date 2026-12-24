package net.steampn.createhorsepower.blocks.horse_crank;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.steampn.createhorsepower.blocks.crank.GinReach;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.blocks.crank.GinStructuralBlock;
import net.steampn.createhorsepower.registry.BlockRegister;

public final class GinStructuralPlatformBlock extends GinStructuralBlock {
    public static final MapCodec<GinStructuralPlatformBlock> CODEC = simpleCodec(GinStructuralPlatformBlock::new);
    public GinStructuralPlatformBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<? extends GinStructuralPlatformBlock> codec() { return CODEC; }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        var hub = GinStructure.owner(level, pos);
        if (hub == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!GinReach.isMachineInteraction(stack)) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (player instanceof ServerPlayer) return ItemInteractionResult.FAIL;
        if (!level.mayInteract(player, hub)) return ItemInteractionResult.FAIL;
        return BlockRegister.HORSE_GIN.get().useItemOn(stack, level.getBlockState(hub), level, hub, player, hand, hit.withPosition(hub));
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        var hub = GinStructure.owner(level, pos);
        if (hub == null) return InteractionResult.PASS;
        if (player instanceof ServerPlayer) return InteractionResult.FAIL;
        if (!level.mayInteract(player, hub)) return InteractionResult.FAIL;
        return BlockRegister.HORSE_GIN.get().useWithoutItem(level.getBlockState(hub), level, hub, player, hit.withPosition(hub));
    }
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        creativeDestroy(level, pos, state, player);
        return super.playerWillDestroy(level, pos, state, player);
    }
    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return GinStructure.owner(level, pos) != null ? new ItemStack(BlockRegister.HORSE_GIN.get()) : ItemStack.EMPTY;
    }
}
