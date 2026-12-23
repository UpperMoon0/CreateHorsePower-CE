package net.steampn.createhorsepower.content.path;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MachineWorkAreaTest {
    private static final class Probe implements MachineWorkArea.StructureProbe {
        final Set<BlockPos> unavailable = new HashSet<>();
        final Set<BlockPos> obstructed = new HashSet<>();
        final Set<BlockPos> missingSupport = new HashSet<>();
        int reads;
        private BlockPos column(int x, int z) { return new BlockPos(x, 0, z); }
        @Override public boolean loaded(int x, int y, int z) {
            return !unavailable.contains(column(x,z));
        }
        private void read(int x, int z) {
            assertFalse(unavailable.contains(column(x,z)), "Structure cannot read missing chunk columns");
            reads++;
        }
        @Override public boolean clear(int x, int y, int z) {
            read(x,z);
            return !obstructed.contains(new BlockPos(x,y,z));
        }
        @Override public boolean sturdy(int x, int y, int z) {
            read(x,z);
            return !missingSupport.contains(new BlockPos(x,y,z));
        }
    }

    @Test void crankHasNoGinFoundationOrCrownRequirements() {
        var probe = new Probe();
        probe.unavailable.add(BlockPos.ZERO);
        assertEquals("", MachineWorkArea.CRANK.inspectStructure(probe, 2.5f));
        assertEquals(0, probe.reads);
        var ring = MachineWorkArea.CRANK.offsets(2.5f);
        assertArrayEquals(MachineWorkArea.ringOffsets(2.5f), ring);
        var positions = new HashSet<>(Arrays.asList(ring));
        assertEquals(ring.length, positions.size());
        assertFalse(positions.contains(new BlockPos(0,-1,0)));
        assertTrue(positions.contains(new BlockPos(2,-1,0)));
        assertTrue(positions.contains(new BlockPos(3,-1,0)));
    }

    @Test void ginReportsSupportCrownAndSweepAtBothCustomRadii() {
        for (float radius : new float[]{3, 6}) {
            var probe = new Probe();
            assertEquals("", MachineWorkArea.GIN.inspectStructure(probe, radius));
            probe.missingSupport.add(new BlockPos(1,-1,0));
            assertEquals("Missing 3x3 foundation", MachineWorkArea.GIN.inspectStructure(probe, radius));
            probe.missingSupport.clear();
            probe.obstructed.add(new BlockPos(0,1,0));
            assertEquals("Crown obstructed", MachineWorkArea.GIN.inspectStructure(probe, radius));
            probe.obstructed.clear();
            probe.obstructed.add(new BlockPos((int)radius,3,0));
            assertEquals("Sweep obstructed", MachineWorkArea.GIN.inspectStructure(probe, radius));
            probe.obstructed.clear();
            probe.obstructed.add(new BlockPos((int)radius+2,3,0));
            assertEquals("", MachineWorkArea.GIN.inspectStructure(probe, radius));
        }
    }

    @Test void unavailableColumnStopsBeforeReadingItsBlocksAndRecovers() {
        var probe = new Probe();
        probe.unavailable.add(new BlockPos(4,0,0));
        assertEquals("Waiting for sweep area", MachineWorkArea.GIN.inspectStructure(probe, 4.5f));
        probe.unavailable.clear();
        assertEquals("", MachineWorkArea.GIN.inspectStructure(probe, 4.5f));
    }
}
