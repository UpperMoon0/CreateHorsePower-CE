package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SignalGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.List;

/** The 12 external horizontal control faces of the 3x3 Gin base, all at hub height. */
public final class GinPerimeter {
    private GinPerimeter() {}

    public record Port(BlockPos offset, Direction outward) {
        public BlockPos part(BlockPos hub) { return hub.offset(offset); }
        public BlockPos external(BlockPos hub) { return part(hub).relative(outward); }
    }

    private static final List<Port> PORTS = createPorts();

    private static List<Port> createPorts() {
        var ports = new ArrayList<Port>(12);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            for (int lateral = -1; lateral <= 1; lateral++) {
                BlockPos part = dir.getAxis() == Direction.Axis.X
                        ? new BlockPos(dir.getStepX(), 0, lateral)
                        : new BlockPos(lateral, 0, dir.getStepZ());
                ports.add(new Port(part, dir));
            }
        }
        return List.copyOf(ports);
    }

    public static List<Port> ports() { return PORTS; }

    /** Null for interior, diagonal, above/below and non-adjacent cells. */
    public static Direction outward(BlockPos hub, BlockPos external) {
        for (Port port : PORTS) if (port.external(hub).equals(external)) return port.outward();
        return null;
    }

    private static boolean insideBase(BlockPos hub, BlockPos pos) {
        return hub.getY() == pos.getY() && Math.abs(hub.getX() - pos.getX()) <= 1
                && Math.abs(hub.getZ() - pos.getZ()) <= 1;
    }

    private static boolean isOwnedPort(Level level, BlockPos hub, Port port) {
        return hub.equals(GinStructure.owner(level, port.part(hub)));
    }

    /** Wire power recalculates neighboring connections inside getSignal, so
     * bounding only the first cell would still force a chunk read. This view
     * preserves the vanilla SignalGetter contract for all nested reads while
     * treating unavailable chunks as air (not a new signal or conductor). */
    private record LoadedSignalView(Level level) implements SignalGetter {
        @Override public BlockEntity getBlockEntity(BlockPos pos) {
            return GinStructure.loaded(level, pos) ? level.getBlockEntity(pos) : null;
        }
        @Override public BlockState getBlockState(BlockPos pos) {
            return GinStructure.loaded(level, pos) ? level.getBlockState(pos) : Blocks.AIR.defaultBlockState();
        }
        @Override public FluidState getFluidState(BlockPos pos) {
            return GinStructure.loaded(level, pos) ? level.getFluidState(pos) : Fluids.EMPTY.defaultFluidState();
        }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }

    interface SignalProbe {
        boolean loaded(BlockPos pos);
        boolean owned(BlockPos pos);
        boolean weakSignal(BlockPos pos, Direction fromReceiver);
        boolean conductor(BlockPos pos, Direction fromReceiver);
        boolean directSignal(BlockPos pos, Direction fromReceiver);
    }

    /** Vanilla SignalGetter semantics, except an unloaded cell is never read and
     * a cell inside the base is never considered an input, directly or through a conductor. */
    public static boolean hasSignal(Level level, BlockPos hub) {
        var view = new LoadedSignalView(level);
        return hasSignal(hub, new SignalProbe() {
            @Override public boolean loaded(BlockPos pos) { return GinStructure.loaded(level, pos); }
            @Override public boolean owned(BlockPos pos) { return hub.equals(GinStructure.owner(level, pos)); }
            @Override public boolean weakSignal(BlockPos pos, Direction fromReceiver) {
                return view.getBlockState(pos).getSignal(view, pos, fromReceiver) > 0;
            }
            @Override public boolean conductor(BlockPos pos, Direction fromReceiver) {
                // Both Forge and NeoForge expose this extension; respect modded conductors.
                return view.getBlockState(pos).shouldCheckWeakPower(view, pos, fromReceiver);
            }
            @Override public boolean directSignal(BlockPos pos, Direction fromReceiver) {
                return view.getBlockState(pos).getDirectSignal(view, pos, fromReceiver) > 0;
            }
        });
    }

    static boolean hasSignal(BlockPos hub, SignalProbe probe) {
        if (!probe.loaded(hub) || !probe.owned(hub)) return false;
        for (Port port : PORTS) {
            if (!probe.loaded(port.part(hub)) || !probe.owned(port.part(hub))) continue;
            BlockPos external = port.external(hub);
            if (!probe.loaded(external)) continue;
            if (probe.weakSignal(external, port.outward())) return true;
            if (probe.conductor(external, port.outward())) {
                for (Direction side : Direction.values()) {
                    BlockPos incoming = external.relative(side);
                    if (insideBase(hub, incoming) || !probe.loaded(incoming)) continue;
                    if (probe.directSignal(incoming, side)) return true;
                }
            }
        }
        return false;
    }

    /** Called by a structural proxy when an outer neighbor changes. The one
     * master invalidates its shared sample; the normal kinetic tick handles the
     * transition, rather than recursively updating four generators. */
    public static void onNeighborChanged(Level level, BlockPos part, BlockPos source) {
        if (level.isClientSide()) return;
        BlockPos hub = GinStructure.owner(level, part);
        if (hub == null || insideBase(hub, source)) return;
        if (level.getBlockEntity(hub) instanceof AbstractHorseCrankBlockEntity machine && machine.isGin()) {
            machine.invalidatePerimeterSignal();
        }
    }

    /** A structural proxy never owns a block entity, never emits weak or strong
     * power, and exposes only the current master's single comparator value. */
    public static int analogOutput(Level level, BlockPos part) {
        BlockPos hub = GinStructure.owner(level, part);
        if (hub == null || !(level.getBlockEntity(hub) instanceof AbstractHorseCrankBlockEntity machine)
                || !machine.isGin()) return 0;
        return HorseCrankInteractions.comparatorOutput(level, hub);
    }

    /** Confirm a source is the actual outward-facing control face of its master. */
    static AbstractHorseCrankBlockEntity displayMachine(Level level, BlockPos source, BlockPos link) {
        BlockPos hub = GinStructure.owner(level, source);
        if (hub == null || !GinStructure.loaded(level, hub)) return null;
        for (Port port : PORTS) {
            if (port.part(hub).equals(source) && port.external(hub).equals(link)
                    && isOwnedPort(level, hub, port)) {
                var entity = level.getBlockEntity(hub);
                if (entity instanceof AbstractHorseCrankBlockEntity machine && machine.isGin()) return machine;
            }
        }
        return null;
    }

    private static boolean comparatorReady(Level level, BlockPos comparator) {
        return GinNeighborRefresh.neighborhoodReady(comparator, pos -> GinStructure.loaded(level, pos));
    }

    /**
     * Each bit describes a deliverable direct comparator or a comparator beyond
     * one conductor, including the destination's native side-input, rear-input
     * conductor and forward-priority reads. A missing side chunk is not an
     * input value; wait for its natural arrival and then change the bit.
     */
    public static int loadedOutputPorts(Level level, BlockPos hub) {
        int mask = 0;
        var view = new LoadedSignalView(level);
        for (int i = 0; i < PORTS.size(); i++) {
            Port port = PORTS.get(i);
            if (!isOwnedPort(level, hub, port)) continue;
            BlockPos outer = port.external(hub);
            if (!GinStructure.loaded(level, outer)) continue;
            BlockState target = level.getBlockState(outer);
            if (target.getBlock() instanceof ComparatorBlock) {
                if (comparatorReady(level, outer)) mask |= 1 << i;
            } else if (target.isRedstoneConductor(view, outer)) {
                BlockPos further = outer.relative(port.outward());
                if (comparatorReady(level, further)
                        && level.getBlockState(further).getBlock() instanceof ComparatorBlock)
                    mask |= 1 << (i + 12);
            }
        }
        return mask;
    }

    /** Deliver native comparator semantics only when the actual destination's
     * bounded read neighborhood is available. Recheck immediately before
     * delivery: a formerly ready mask is not permission to load a chunk. */
    public static void notifyComparatorOutputs(Level level, BlockPos hub, int loadedMask) {
        var view = new LoadedSignalView(level);
        for (int i = 0; i < PORTS.size(); i++) {
            int directBit = 1 << i, throughBit = 1 << (i + 12);
            if ((loadedMask & (directBit | throughBit)) == 0) continue;
            Port port = PORTS.get(i);
            BlockPos part = port.part(hub);
            BlockPos outer = port.external(hub);
            if (!isOwnedPort(level, hub, port) || !GinStructure.loaded(level, outer)) continue;
            BlockState source = level.getBlockState(part);
            BlockState target = level.getBlockState(outer);
            if ((loadedMask & directBit) != 0 && target.getBlock() instanceof ComparatorBlock
                    && comparatorReady(level, outer)) {
                level.neighborChanged(outer, source.getBlock(), part);
            } else if ((loadedMask & throughBit) != 0
                    && target.isRedstoneConductor(view, outer)) {
                BlockPos further = outer.relative(port.outward());
                if (comparatorReady(level, further)
                        && level.getBlockState(further).getBlock() instanceof ComparatorBlock) {
                    level.neighborChanged(further, source.getBlock(), part);
                }
            }
        }
    }
}
