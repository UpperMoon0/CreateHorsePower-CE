package net.steampn.createhorsepower.blocks.crank;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.steampn.createhorsepower.utils.CHPShapes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shared Horse Crank block. Interaction entry points stay in the platform
 * blocks (1.20.1 has one {@code use} method, 1.21.1 splits
 * {@code useItemOn}/{@code useWithoutItem}); everything else is version-stable.
 */
public abstract class AbstractHorseCrankBlock extends KineticBlock implements ICogWheel, IWrenchable {
    public static final BooleanProperty HAS_WORKER = CrankProperties.HAS_WORKER;
    public static final BooleanProperty SMALL_WORKER_STATE = CrankProperties.SMALL_WORKER_STATE;
    public static final BooleanProperty MEDIUM_WORKER_STATE = CrankProperties.MEDIUM_WORKER_STATE;
    public static final BooleanProperty LARGE_WORKER_STATE = CrankProperties.LARGE_WORKER_STATE;

    private final boolean gin;

    public AbstractHorseCrankBlock(Properties properties) {
        this(properties, false);
    }

    public AbstractHorseCrankBlock(Properties properties, boolean gin) {
        super(properties);
        this.gin = gin;
        registerDefaultState(defaultBlockState()
                .setValue(HAS_WORKER, false)
                .setValue(SMALL_WORKER_STATE, false)
                .setValue(MEDIUM_WORKER_STATE, false)
                .setValue(LARGE_WORKER_STATE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder.add(HAS_WORKER, SMALL_WORKER_STATE, MEDIUM_WORKER_STATE, LARGE_WORKER_STATE));
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter getter, @NotNull BlockPos pos, @NotNull CollisionContext context) {
        if (!gin)
            return CHPShapes.HORSE_CRANK;
        // The actual level raycast tests all rigid parts exactly, without the
        // broad voxel outline falsely intersecting a neighboring empty cell.
        if (GinSpatialIndex.vanillaClip()) return GinHitboxes.baseCell(0, 0);
        var geometry = getter.getBlockEntity(pos) instanceof AbstractHorseCrankBlockEntity be && be.isGin()
                ? be.ginGeometry() : GinHitboxes.emptyGin();
        // A player looking at an individual part should outline that rigid
        // part rather than render a giant 3D voxel grid every frame.
        if(context instanceof net.minecraft.world.phys.shapes.EntityCollisionContext entityContext
                && entityContext.getEntity() instanceof net.minecraft.world.entity.player.Player player){
            var eye=player.getEyePosition();
            return geometry.outline(eye,eye.add(player.getViewVector(1).scale(14)),pos);
        }
        return geometry.shape();
    }

    @Override
    public @NotNull VoxelShape getCollisionShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
        // Other-level accessors and placement checks retain the visible base.
        // Live Level queries supplement it with the actual rotating assembly.
        if (gin) return GinHitboxes.baseCell(0, 0);
        return CHPShapes.HORSE_CRANK;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(@NotNull BlockPlaceContext context) {
        if (gin && !GinStructure.canPlace(context.getLevel(), context.getClickedPos(), context.getPlayer())) return null;
        return super.getStateForPlacement(context);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(state, level, pos, oldState, moving);
        if (gin && oldState.getBlock() != state.getBlock() && !level.isClientSide()) GinStructure.ensure(level, pos);
    }

    @Override
    public void onRemove(BlockState pState, Level pLevel, BlockPos pPos, BlockState pNewState, boolean pIsMoving) {
        if ((!gin || !pLevel.restoringBlockSnapshots) && pState.getBlock() != pNewState.getBlock()
                && pLevel.getBlockEntity(pPos) instanceof AbstractHorseCrankBlockEntity be
                && !GinStructure.moving(pLevel, pPos, be)) {
            be.onCrankRemoved();
        }
        if (gin && pState.getBlock() != pNewState.getBlock()) GinStructure.cleanup(pLevel, pPos);
        super.onRemove(pState, pLevel, pPos, pNewState, pIsMoving);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return Direction.Axis.Y;
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == Direction.DOWN;
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return switch (HorseCrankInteractions.wrench(state, context)) {
            case SUCCESS -> InteractionResult.SUCCESS;
            case FAIL -> InteractionResult.FAIL;
            default -> InteractionResult.PASS;
        };
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        // Create's default grants inventory loot before checking whether
        // destroyBlock succeeded. Captured raw replacement is deliberately
        // refused, so decline pickup before the default can duplicate items.
        if (!context.getLevel().isClientSide() && context.getLevel().captureBlockSnapshots) {
            if (context.getPlayer()!=null)
                context.getPlayer().displayClientMessage(net.minecraft.network.chat.Component.translatable(
                        "tooltip.createhorsepower.wrench_snapshot_pickup_unavailable"),true);
            return InteractionResult.FAIL;
        }
        return super.onSneakWrenched(state,context);
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return HorseCrankInteractions.comparatorOutput(level, pos);
    }
}
