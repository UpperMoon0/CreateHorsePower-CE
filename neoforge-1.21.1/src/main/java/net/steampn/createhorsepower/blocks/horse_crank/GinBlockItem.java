package net.steampn.createhorsepower.blocks.horse_crank;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.steampn.createhorsepower.blocks.crank.GinStructure;

/** Keep all nine cells in NeoForge's native placement snapshot transaction. */
public final class GinBlockItem extends BlockItem {
    public GinBlockItem(Block block, Properties properties) { super(block, properties); }

    @Override protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        var level = context.getLevel();
        var hub = context.getClickedPos();
        if (!GinStructure.canPlace(level, hub, context.getPlayer())) return false;
        if (level.isClientSide()) return super.placeBlock(context, state);
        var prior = BlockSnapshot.create(level.dimension(), level, hub);
        int snapshotStart = level.capturedBlockSnapshots.size();
        if (!super.placeBlock(context, state)) return false;
        if (GinStructure.ensure(level, hub).isEmpty()) return true;
        // A placement callback may have changed the footprint after preflight.
        // Restore only this attempt; use snapshots to preserve replaceable BE data.
        boolean capturing = level.captureBlockSnapshots;
        boolean restoring = level.restoringBlockSnapshots;
        level.captureBlockSnapshots = false;
        level.restoringBlockSnapshots = true;
        try {
            if (capturing) {
                for (int i = level.capturedBlockSnapshots.size() - 1; i >= snapshotStart; i--) {
                    var snapshot = level.capturedBlockSnapshots.remove(i);
                    snapshot.restore(snapshot.getFlags() | Block.UPDATE_CLIENTS);
                }
            } else {
                prior.restore(Block.UPDATE_ALL);
            }
        } finally {
            level.captureBlockSnapshots = capturing;
            level.restoringBlockSnapshots = restoring;
        }
        return false;
    }
}
