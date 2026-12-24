package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.api.equipment.goggles.IProxyHoveringInformation;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.steampn.createhorsepower.registry.BlockRegister;

/** Invisible occupancy block. Geometry, kinetics, data and worker ownership belong to the hub. */
public abstract class GinStructuralBlock extends Block implements IWrenchable, IProxyHoveringInformation {
    public static final IntegerProperty DX = IntegerProperty.create("dx", 0, 2);
    public static final IntegerProperty DZ = IntegerProperty.create("dz", 0, 2);
    protected GinStructuralBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(DX, 0).setValue(DZ, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ);
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    // Structure templates and Create schematics transform block coordinates and
    // block states separately. Transform the stored relative owner offset too.
    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        int x = state.getValue(DX) - 1;
        int z = state.getValue(DZ) - 1;
        return switch (rotation) {
            case NONE -> state;
            case CLOCKWISE_90 -> offsetState(state, -z, x);
            case CLOCKWISE_180 -> offsetState(state, -x, -z);
            case COUNTERCLOCKWISE_90 -> offsetState(state, z, -x);
        };
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        int x = state.getValue(DX) - 1;
        int z = state.getValue(DZ) - 1;
        return switch (mirror) {
            case NONE -> state;
            case LEFT_RIGHT -> offsetState(state, x, -z);
            case FRONT_BACK -> offsetState(state, -x, z);
        };
    }

    private static BlockState offsetState(BlockState state, int x, int z) {
        return state.setValue(DX, x + 1).setValue(DZ, z + 1);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
        return GinHitboxes.baseCell(state.getValue(DX) - 1, state.getValue(DZ) - 1);
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
        return getShape(state, getter, pos, context);
    }

    @Override public float getDestroyProgress(BlockState state, Player player, BlockGetter getter, BlockPos pos) {
        if (getter instanceof LevelReader level) {
            var owner = GinStructure.owner(level, pos);
            if (owner != null && !owner.equals(pos))
                return level.getBlockState(owner).getDestroyProgress(player, getter, owner);
            var expected = GinStructure.offsetOwner(pos, state);
            if (expected != null && !GinStructure.loaded(level, expected)) return 0;
        }
        return super.getDestroyProgress(state, player, getter, pos);
    }

    @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(state, level, pos, oldState, moving);
        if (!level.isClientSide() && !level.restoringBlockSnapshots) {
            level.scheduleTick(pos, this, 1);
            if (!oldState.is(this)) GinStructure.partPlaced(level, pos, state);
        }
    }

    @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.is(this)) GinStructure.validatePart(level, pos, state);
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!newState.is(this)) GinStructure.removeHubFromPart(level, pos, state, true);
        super.onRemove(state, level, pos, newState, moving);
    }

    protected void creativeDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (player.isCreative()) GinStructure.removeHubFromPart(level, pos, state, false);
    }

    @Override public BlockPos getInformationSource(Level level, BlockPos pos, BlockState state) {
        var owner = GinStructure.owner(level, pos);
        return owner == null ? pos : owner;
    }

    @Override public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        var owner = GinStructure.owner(context.getLevel(), context.getClickedPos());
        if (owner == null || context.getPlayer() == null) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer) return InteractionResult.FAIL;
        if (!context.getLevel().mayInteract(context.getPlayer(), owner)) return InteractionResult.FAIL;
        return BlockRegister.HORSE_GIN.get().onWrenched(context.getLevel().getBlockState(owner),
                new UseOnContext(context.getPlayer(), context.getHand(), forwardedHit(context, owner)));
    }

    @Override public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        var owner = GinStructure.owner(context.getLevel(), context.getClickedPos());
        if (owner == null || context.getPlayer() == null) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer) return InteractionResult.FAIL;
        if (!context.getLevel().mayInteract(context.getPlayer(), owner)) return InteractionResult.FAIL;
        return BlockRegister.HORSE_GIN.get().onSneakWrenched(context.getLevel().getBlockState(owner),
                new UseOnContext(context.getPlayer(), context.getHand(), forwardedHit(context, owner)));
    }

    private static net.minecraft.world.phys.BlockHitResult forwardedHit(UseOnContext context, BlockPos owner) {
        return new net.minecraft.world.phys.BlockHitResult(context.getClickLocation(), context.getClickedFace(),
                owner, context.isInside());
    }

    @Override public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos neighbor, boolean moving) {
        GinPerimeter.onNeighborChanged(level, pos, neighbor);
    }
    @Override public boolean canConnectRedstone(BlockState state, BlockGetter getter, BlockPos pos,
                                                net.minecraft.core.Direction side) {
        return side != null && side.getAxis().isHorizontal();
    }
    @Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) { return GinPerimeter.analogOutput(level, pos); }
}
