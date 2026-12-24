package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComparatorBlock;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Predicate;

/** Refresh only actual exterior neighbors affected by an invisible proxy's
 * formation/removal. Deferred faces contain coordinates, never an old owner. */
final class GinNeighborRefresh {
    private GinNeighborRefresh() {}

    record Notice(BlockPos part, Direction side) {
        Notice { part = part.immutable(); }
        BlockPos target() { return part.relative(side); }
    }

    static List<Notice> notices(BlockPos hub, Collection<BlockPos> changedParts) {
        var notices = new ArrayList<Notice>();
        for (BlockPos part : changedParts) {
            for (Direction dir : Direction.values()) {
                BlockPos target = part.relative(dir);
                if (target.getY() == hub.getY() && Math.abs(target.getX() - hub.getX()) <= 1
                        && Math.abs(target.getZ() - hub.getZ()) <= 1) continue;
                notices.add(new Notice(part, dir));
            }
        }
        return notices;
    }

    static void changed(Level level, BlockPos hub, Collection<BlockPos> parts) {
        if (!(level instanceof ServerLevel server) || parts.isEmpty()) return;
        for (Notice notice : notices(hub, parts)) GinNeighborRefreshData.submit(server, notice);
    }

    /** Vanilla shape, diode and dust updates inspect nearby blocks, including
     * wire-adjacent cells around the changed face. Wait for that bounded loaded
     * neighborhood rather than requesting a missing chunk or scheduling a ticket. */
    static boolean ready(Notice notice, Predicate<BlockPos> loaded) {
        if (!loaded.test(notice.part())) return false;
        return neighborhoodReady(notice.target(), loaded);
    }

    /** Four corners cover all chunks touched by native local +/-2 reads. */
    static boolean neighborhoodReady(BlockPos target, Predicate<BlockPos> loaded) {
        if (!loaded.test(target)) return false;
        for (int x : new int[]{-2, 2}) for (int z : new int[]{-2, 2})
            if (!loaded.test(target.offset(x, 0, z))) return false;
        return true;
    }

    /** A farther diode is a separate native destination: target +/-2 does
     * not cover all of its input/alternate/prioritization reads. */
    private static boolean throughComparatorReady(ServerLevel level, Notice notice,
                                                   net.minecraft.world.level.block.state.BlockState state) {
        if (!notice.side().getAxis().isHorizontal()) return true;
        BlockPos target = notice.target(), further = target.relative(notice.side());
        return !state.isRedstoneConductor(level, target)
                || !GinStructure.loaded(level, further)
                || !(level.getBlockState(further).getBlock() instanceof ComparatorBlock)
                || neighborhoodReady(further, pos -> GinStructure.loaded(level, pos));
    }

    static boolean apply(ServerLevel level, Notice notice) {
        if (!ready(notice, pos -> GinStructure.loaded(level, pos))) return false;
        BlockPos part = notice.part(), target = notice.target();
        var current = level.getBlockState(target);
        if (!throughComparatorReady(level, notice, current)) return false;
        // Re-read actual source and target at delivery: if a new block/GIN is
        // already there, update for that current state; never resurrect or remove
        // anything based on the stale ownership of the former structural block.
        var updated = current.updateShape(notice.side().getOpposite(), level.getBlockState(part), level, target, part);
        if (!throughComparatorReady(level, notice, updated)) return false;
        if (updated != current) {
            // Normal drop/survival behavior for detached wall controls, with no
            // recursive bulk shape sweep initiated by this multi-block helper.
            Block.updateOrDestroy(current, updated, level, target, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        if (!throughComparatorReady(level, notice, level.getBlockState(target))) return false;
        Block block = BlockRegister.GIN_STRUCTURE.get();
        level.neighborChanged(target, block, part);
        // Comparators may read analog output through a single solid conductor.
        if (notice.side().getAxis().isHorizontal()
                && level.getBlockState(target).isRedstoneConductor(level, target)) {
            BlockPos further = target.relative(notice.side());
            if (GinStructure.loaded(level, further) && level.getBlockState(further).getBlock() instanceof ComparatorBlock) {
                if (!neighborhoodReady(further, pos -> GinStructure.loaded(level, pos))) return false;
                level.neighborChanged(further, block, part);
            }
        }
        return true;
    }

    /** Durable and deduplicated. A blocked face is rotated to the tail so it
     * cannot starve loaded work; only actual delivery removes it from storage. */
    static final class Pending {
        private final LinkedHashSet<Notice> entries = new LinkedHashSet<>();
        boolean add(Notice notice) { return entries.add(notice); }
        boolean remove(Notice notice) { return entries.remove(notice); }
        int size() { return entries.size(); }
        boolean process(int limit, Predicate<Notice> deliver) {
            var batch = entries.stream().limit(limit).toList();
            boolean changed = false;
            for (Notice notice : batch) {
                if (!entries.remove(notice)) continue;
                boolean delivered = false;
                try {
                    delivered = deliver.test(notice);
                    if (delivered) changed = true;
                } finally {
                    if (!delivered) entries.add(notice);
                }
            }
            return changed;
        }
        CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (Notice notice : entries) {
                var entry = new CompoundTag();
                entry.putLong("Part", notice.part().asLong());
                entry.putInt("Side", notice.side().get3DDataValue());
                list.add(entry);
            }
            tag.put("Faces", list);
            return tag;
        }
        static Pending load(CompoundTag tag) {
            Pending pending = new Pending();
            var list = tag.getList("Faces", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                var entry = list.getCompound(i);
                if (!entry.contains("Part", Tag.TAG_LONG) || !entry.contains("Side", Tag.TAG_INT)) continue;
                int dir = entry.getInt("Side");
                if (dir >= 0 && dir < Direction.values().length)
                    pending.add(new Notice(BlockPos.of(entry.getLong("Part")), Direction.from3DDataValue(dir)));
            }
            return pending;
        }
    }
}
