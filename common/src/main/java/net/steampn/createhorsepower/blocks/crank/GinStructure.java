package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.steampn.createhorsepower.registry.BlockRegister;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Exactly eight physical base cells owned by the one Gin hub. No chunk promotion. */
public final class GinStructure {
    public static final String UNAVAILABLE = "Gin base cells unavailable";
    public static final String OBSTRUCTED = "Gin base obstructed";
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private record Removal(Level level, BlockPos owner) {}
    private static final ThreadLocal<Set<Removal>> REMOVING = ThreadLocal.withInitial(HashSet::new);
    private GinStructure() {}

    public static List<BlockPos> parts(BlockPos hub) {
        var parts = new ArrayList<BlockPos>(8);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (x != 0 || z != 0) parts.add(hub.offset(x, 0, z));
        return parts;
    }

    public static boolean loaded(LevelReader level, BlockPos pos) {
        if (level instanceof Level world)
            return world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
        return level.hasChunkAt(pos);
    }

    static boolean isHub(BlockState state) {
        return state.is(BlockRegister.HORSE_GIN.get());
    }

    static boolean isPart(BlockState state) {
        return state.is(BlockRegister.GIN_STRUCTURE.get());
    }

    @Nullable
    static BlockPos offsetOwner(BlockPos part, BlockState state) {
        if (!isPart(state)) return null;
        int x = state.getValue(GinStructuralBlock.DX) - 1;
        int z = state.getValue(GinStructuralBlock.DZ) - 1;
        return x == 0 && z == 0 ? null : part.offset(-x, 0, -z);
    }

    static boolean owns(BlockPos hub, BlockPos part, BlockState state) {
        return hub.equals(offsetOwner(part, state));
    }

    /** Find only the direct owner of a real currently loaded block, not a nearby Gin. */
    @Nullable
    public static BlockPos owner(LevelReader level, BlockPos part) {
        if (!loaded(level, part)) return null;
        BlockState state = level.getBlockState(part);
        if (isHub(state)) return part;
        return ownerFromState(level, part, state);
    }

    @Nullable
    static BlockPos ownerFromState(LevelReader level, BlockPos part, BlockState state) {
        var hub = offsetOwner(part, state);
        return hub != null && loaded(level, hub) && isHub(level.getBlockState(hub)) ? hub : null;
    }

    /** Strict placement: even replaceable plants, fluids or orphaned proxies are not vacant. */
    public static boolean canPlace(LevelReader level, BlockPos hub) {
        for (BlockPos part : parts(hub))
            if (!loaded(level, part) || !level.getBlockState(part).isAir()) return false;
        return true;
    }

    /** Reconcile old single-block saves only after a read-only all-cell preflight. */
    public static String ensure(Level level, BlockPos hub) {
        if (!loaded(level, hub) || !isHub(level.getBlockState(hub))) return UNAVAILABLE;
        List<BlockPos> missing = new ArrayList<>(8);
        for (BlockPos part : parts(hub)) {
            if (!loaded(level, part)) return UNAVAILABLE;
            BlockState state = level.getBlockState(part);
            if (owns(hub, part, state)) continue;
            if (!state.isAir()) return OBSTRUCTED;
            missing.add(part);
        }
        if (level.isClientSide()) return missing.isEmpty() ? "" : UNAVAILABLE;
        List<BlockPos> created = new ArrayList<>(missing.size());
        for (BlockPos part : missing) {
            if (!level.getBlockState(part).isAir() || !level.setBlock(part,
                    BlockRegister.GIN_STRUCTURE.get().defaultBlockState()
                            .setValue(GinStructuralBlock.DX, part.getX() - hub.getX() + 1)
                            .setValue(GinStructuralBlock.DZ, part.getZ() - hub.getZ() + 1), UPDATE)) {
                cleanup(level, hub, created);
                return OBSTRUCTED;
            }
            created.add(part);
        }
        GinNeighborRefresh.changed(level, hub, created);
        return "";
    }

    static void cleanup(Level level, BlockPos hub) {
        cleanup(level, hub, parts(hub));
    }

    private static void cleanup(Level level, BlockPos hub, List<BlockPos> parts) {
        if (level.isClientSide()) return;
        var key = new Removal(level, hub.immutable());
        var active = REMOVING.get();
        if (!active.add(key)) return;
        try {
            var removed = new ArrayList<BlockPos>(parts.size());
            for (BlockPos part : parts)
                if (loaded(level, part) && owns(hub, part, level.getBlockState(part))
                        && level.setBlock(part, Blocks.AIR.defaultBlockState(), UPDATE))
                    removed.add(part);
            GinNeighborRefresh.changed(level, hub, removed);
        } finally {
            active.remove(key);
            if (active.isEmpty()) REMOVING.remove();
        }
    }

    static void removeHubFromPart(Level level, BlockPos part, BlockState oldState, boolean drop) {
        if (level.isClientSide()) return;
        BlockPos expected = offsetOwner(part, oldState);
        if (expected == null) return;
        var key = new Removal(level, expected);
        if (REMOVING.get().contains(key)) return;
        // onRemove runs after the structural cell was replaced. Cleanup can
        // only find remaining owned parts, so this old face needs its own
        // notice even if its owner is currently unloaded.
        boolean alreadyRemoved = !owns(expected, part, level.getBlockState(part));
        BlockPos hub = ownerFromState(level, part, oldState);
        if (hub != null) level.destroyBlock(hub, drop);
        if (alreadyRemoved) GinNeighborRefresh.changed(level, expected, List.of(part));
    }

    static void validatePart(Level level, BlockPos part, BlockState state) {
        BlockPos hub = offsetOwner(part, state);
        if (hub == null || (loaded(level, hub) && !isHub(level.getBlockState(hub)))) {
            level.setBlock(part, Blocks.AIR.defaultBlockState(), UPDATE);
            return;
        }
        // A saved scheduled tick survives chunk unload and keeps unavailable
        // owners pending, instead of force-loading their chunk or deleting valid parts.
        level.scheduleTick(part, state.getBlock(), 100);
    }
}
