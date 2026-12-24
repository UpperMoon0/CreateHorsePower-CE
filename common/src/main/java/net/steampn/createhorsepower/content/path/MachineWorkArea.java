package net.steampn.createhorsepower.content.path;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.steampn.createhorsepower.blocks.crank.GinHitboxes;

import java.util.ArrayList;
import java.util.List;

/**
 * Existing machine geometries, independent of worker ownership and engine ticking.
 * Both walking rings share the same path sampler; the overhead gin additionally
 * checks the player-owned foundation, crown and sweep clearance.
 */
public enum MachineWorkArea {
    CRANK {
        @Override public String inspectStructure(StructureProbe probe, float radius, boolean rigidYoke) {
            return "";
        }
    },
    GIN {
        @Override public String inspectStructure(StructureProbe probe, float radius, boolean rigidYoke) {
            double clearance = radius + .5;
            // Both the metal tip and an equipped wooden yoke hang below
            // the usual y=3 overhead disk. Derive their exact full-turn
            // radial envelopes from the same cuboids as model collision.
            // Flexible leads/harness traces have no additional clearance.
            var tipSweep = GinHitboxes.tipAndYokeSweep(radius, rigidYoke);
            for (var ring : tipSweep) clearance = Math.max(clearance, Math.sqrt(ring.outerSquared()));
            int extent = (int) Math.ceil(clearance);
            for (int x = -extent; x <= extent; x++) {
                for (int z = -extent; z <= extent; z++) {
                    double dx = Math.max(0, Math.abs(x) - .5);
                    double dz = Math.max(0, Math.abs(z) - .5);
                    if (dx * dx + dz * dz >= clearance * clearance) continue;
                    // All subsequent reads in this column are within the same
                    // loaded chunk. Never query a missing column's block state.
                    if (!probe.loaded(x, 3, z)) return "Waiting for sweep area";
                    if (!probe.clear(x, 3, z)) return "Sweep obstructed";
                    for (var ring : tipSweep) {
                        for (int y = (int) Math.floor(ring.minY()); y < Math.ceil(ring.maxY()); y++) {
                            if (y != 3 && ring.intersectsCell(x, y, z) && !probe.clear(x, y, z))
                                return "Sweep obstructed";
                        }
                    }
                    if (Math.abs(x) <= 1 && Math.abs(z) <= 1 && (x != 0 || z != 0)
                            && !probe.sturdy(x, -1, z)) return "Missing 3x3 foundation";
                    if (dx * dx + dz * dz < 2.56) {
                        for (int y = 0; y <= 2; y++) {
                            if (x == 0 && z == 0 && y == 0) continue;
                            if (!probe.clear(x, y, z)) return "Crown obstructed";
                        }
                    }
                }
            }
            return "";
        }
    };

    /** Narrow world-facing interface, also used by deterministic geometry tests. */
    public interface StructureProbe {
        boolean loaded(int x, int y, int z);
        boolean clear(int x, int y, int z);
        boolean sturdy(int x, int y, int z);
    }

    public abstract String inspectStructure(StructureProbe probe, float radius, boolean rigidYoke);

    public String inspectStructure(StructureProbe probe, float radius) {
        return inspectStructure(probe, radius, false);
    }

    public String inspectStructure(Level level, BlockPos center, float radius) {
        return inspectStructure(level, center, radius, false);
    }

    public String inspectStructure(Level level, BlockPos center, float radius, boolean rigidYoke) {
        return inspectStructure(new StructureProbe() {
            @Override public boolean loaded(int x, int y, int z) {
                return MachineWorkArea.this == GIN
                        ? net.steampn.createhorsepower.blocks.crank.GinStructure.loaded(level, center.offset(x, y, z))
                        : level.hasChunkAt(center.offset(x, y, z));
            }

            @Override public boolean clear(int x, int y, int z) {
                BlockPos pos = center.offset(x, y, z);
                var state = level.getBlockState(pos);
                if (MachineWorkArea.this == GIN && y == 0) {
                    // The eight actual structural cells form the machine itself,
                    // and only cells owned by this exact hub are exempted.
                    if (center.equals(net.steampn.createhorsepower.blocks.crank.GinStructure.owner(level, pos))) return true;
                    Direction outward = net.steampn.createhorsepower.blocks.crank.GinPerimeter.outward(center, pos);
                    if (outward != null) {
                        if (state.getBlock() instanceof net.minecraft.world.level.block.DiodeBlock
                                || state.is(net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK)) return true;
                        if (state.is(com.simibubi.create.AllBlocks.DISPLAY_LINK.get())
                                && state.getValue(com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock.FACING)
                                == outward) return true;
                    }
                }
                return state.getCollisionShape(level, pos).isEmpty();
            }

            @Override public boolean sturdy(int x, int y, int z) {
                BlockPos pos = center.offset(x, y, z);
                return level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
            }
        }, radius, rigidYoke);
    }

    public BlockPos[] offsets(float radius) { return ringOffsets(radius); }

    /** The original small-ring sampler, also used with the configured gin radius. */
    public static BlockPos[] ringOffsets(float radius) {
        List<BlockPos> offsets = new ArrayList<>();
        int rInt = (int) Math.ceil(radius + 1.0f);
        double minSq = Math.max(0.5, (radius - 0.75) * (radius - 0.75));
        double maxSq = (radius + 0.75) * (radius + 0.75);
        for (int z = -rInt; z <= rInt; z++) {
            for (int x = -rInt; x <= rInt; x++) {
                double distSq = x * x + z * z;
                if (distSq >= minSq && distSq <= maxSq) offsets.add(new BlockPos(x, -1, z));
            }
        }
        return offsets.toArray(new BlockPos[0]);
    }
}
