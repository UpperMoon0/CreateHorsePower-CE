package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.steampn.createhorsepower.registry.BlockRegister;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** Exactly eight physical base cells owned by the one Gin hub. No chunk promotion. */
public final class GinStructure {
    public static final String UNAVAILABLE = "Gin base cells unavailable";
    public static final String OBSTRUCTED = "Gin base obstructed";
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private record Removal(Level level, BlockPos owner) {}
    private static final ThreadLocal<Set<Removal>> REMOVING = ThreadLocal.withInitial(HashSet::new);
    private static final ThreadLocal<Set<Removal>> FORMING = ThreadLocal.withInitial(HashSet::new);
    private GinStructure() {}

    private static final ThreadLocal<Map<Removal, AbstractHorseCrankBlockEntity>> MOVING = new ThreadLocal<>();

    static boolean moving(Level level, BlockPos pos, AbstractHorseCrankBlockEntity source) {
        var owners = MOVING.get();
        return owners != null && owners.get(new Removal(level, pos)) == source;
    }

    /** Protect only the original machines while Sable moves their complete structures.
     * Sable can report a per-block copy failure and still remove the source cells. */
    public static void movingTogether(ServerLevel level, Map<BlockPos, BlockPos> targets, Runnable move) {
        var previous = MOVING.get();
        var active = REMOVING.get();
        var added = new HashMap<Removal, AbstractHorseCrankBlockEntity>();
        var transfers = new ArrayList<WorkerAttachmentControl.Transfer>();
        try {
            targets.forEach((from, to) -> {
                var key = new Removal(level, from);
                if (level.getBlockEntity(from) instanceof AbstractHorseCrankBlockEntity source && active.add(key)) {
                    added.put(key, source);
                    for (var arm : source.diagnosticArms()) {
                        if (arm.getWorkerUuid() != null) {
                            transfers.add(new WorkerAttachmentControl.Transfer(from, to, source.isGin(),
                                    arm.getWorkerUuid(), arm.crankInstanceUuid(), arm.attachmentMode()));
                        }
                    }
                }
            });
            MOVING.set(added);
            move.run();
        } finally {
            if (previous == null) MOVING.remove();
            else MOVING.set(previous);
            active.removeAll(added.keySet());
            if (active.isEmpty()) REMOVING.remove();
            for (var transfer : transfers) transfer.finish(level);
        }
    }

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

    /** Loader snapshot capture does not roll back entity loot, worker ownership
     * or the original live kinetic block entity. A machine is nonreplaceable:
     * raw item-driven block replacement is not an approved dismantle operation. */
    public static boolean protectCapturedMutation(Level level, BlockState current, BlockState replacement) {
        if (level.isClientSide() || !level.captureBlockSnapshots || level.restoringBlockSnapshots) return false;
        if (isPart(current))
            return !isPart(replacement) || !current.getValue(GinStructuralBlock.DX).equals(replacement.getValue(GinStructuralBlock.DX))
                    || !current.getValue(GinStructuralBlock.DZ).equals(replacement.getValue(GinStructuralBlock.DZ));
        return current.getBlock() instanceof AbstractHorseCrankBlock && current.getBlock() != replacement.getBlock();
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

    public static boolean hasUnloadedOwner(LevelReader level, BlockPos part, BlockState state) {
        var owner = offsetOwner(part, state);
        return owner != null && !loaded(level, owner);
    }

    /** Strict placement: even replaceable plants, fluids or orphaned proxies are not vacant. */
    public static boolean canPlace(LevelReader level, BlockPos hub) {
        if (level.isOutsideBuildHeight(hub) || !level.getWorldBorder().isWithinBounds(hub)) return false;
        for (BlockPos part : parts(hub))
            if (!loaded(level, part) || !level.getWorldBorder().isWithinBounds(part)
                    || !level.getBlockState(part).isAir()) return false;
        return true;
    }

    /** Fresh placement respects every physical cell's vanilla protection and
     * exact future collision shape. The loader then sees all nine snapshots in
     * its native multi-place protection event. Legacy reconciliation is separate. */
    public static boolean canPlace(Level level, BlockPos hub, @Nullable net.minecraft.world.entity.player.Player player) {
        if (!canPlace(level, hub)) return false;
        if (player != null && !level.mayInteract(player, hub)) return false;
        // Same CollisionContext and Level.isUnobstructed as BlockItem.canPlace
        // on both loaders; no entity is excluded from the native collision test.
        CollisionContext context = player == null ? CollisionContext.empty() : CollisionContext.of(player);
        for (BlockPos part : parts(hub)) {
            if (player != null && !level.mayInteract(player, part)) return false;
            if (!level.isUnobstructed(partState(hub, part), part, context)) return false;
        }
        return true;
    }

    private static BlockState partState(BlockPos hub, BlockPos part) {
        return BlockRegister.GIN_STRUCTURE.get().defaultBlockState()
                .setValue(GinStructuralBlock.DX, part.getX() - hub.getX() + 1)
                .setValue(GinStructuralBlock.DZ, part.getZ() - hub.getZ() + 1);
    }

    /** Reconcile old single-block saves only after a read-only all-cell preflight. */
    public static String ensure(Level level, BlockPos hub) {
        if (level.restoringBlockSnapshots || !loaded(level, hub) || !isHub(level.getBlockState(hub))) return UNAVAILABLE;
        List<BlockPos> missing = new ArrayList<>(8);
        for (BlockPos part : parts(hub)) {
            if (!loaded(level, part)) return UNAVAILABLE;
            BlockState state = level.getBlockState(part);
            if (owns(hub, part, state)) continue;
            if (!state.isAir() || !level.getWorldBorder().isWithinBounds(part)) return OBSTRUCTED;
            missing.add(part);
        }
        if (level.isClientSide()) return missing.isEmpty() ? "" : UNAVAILABLE;
        if (missing.isEmpty()) return "";
        List<BlockPos> created = new ArrayList<>(missing.size());
        var key = new Removal(level, hub.immutable());
        var active = FORMING.get();
        if (!active.add(key)) return UNAVAILABLE;
        try {
            for (BlockPos part : missing) {
                if (!level.getBlockState(part).isAir() || !level.setBlock(part,
                        partState(hub, part), UPDATE)) {
                    cleanup(level, hub, created);
                    return OBSTRUCTED;
                }
                created.add(part);
            }
            if (!level.captureBlockSnapshots) GinNeighborRefresh.changed(level, hub, created);
            return "";
        } finally {
            active.remove(key);
            if (active.isEmpty()) FORMING.remove();
        }
    }

    static void cleanup(Level level, BlockPos hub) {
        cleanup(level, hub, parts(hub));
    }

    private static void cleanup(Level level, BlockPos hub, List<BlockPos> parts) {
        if (level.isClientSide() || level.restoringBlockSnapshots) return;
        var key = new Removal(level, hub.immutable());
        var active = REMOVING.get();
        if (!active.add(key)) return;
        try {
            var removed = new ArrayList<BlockPos>(parts.size());
            for (BlockPos part : parts)
                if (loaded(level, part) && owns(hub, part, level.getBlockState(part))
                        && level.setBlock(part, Blocks.AIR.defaultBlockState(), UPDATE))
                    removed.add(part);
            if (!level.captureBlockSnapshots) GinNeighborRefresh.changed(level, hub, removed);
        } finally {
            active.remove(key);
            if (active.isEmpty()) REMOVING.remove();
        }
    }

    static void removeHubFromPart(Level level, BlockPos part, BlockState oldState, boolean drop) {
        if (level.isClientSide() || level.restoringBlockSnapshots) return;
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
        if (alreadyRemoved && !level.captureBlockSnapshots) GinNeighborRefresh.changed(level, expected, List.of(part));
    }

    /** During loader snapshot capture onPlace is deferred. On commit it runs
     * here, with every cell already present; no outside updates happen before approval. */
    static void partPlaced(Level level, BlockPos part, BlockState state) {
        if (level.isClientSide() || level.captureBlockSnapshots || level.restoringBlockSnapshots) return;
        var hub = offsetOwner(part, state);
        if (hub != null && !FORMING.get().contains(new Removal(level, hub)))
            GinNeighborRefresh.changed(level, hub, List.of(part));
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
