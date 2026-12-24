package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GinPerimeterTest {
    private static final BlockPos HUB = new BlockPos(15, 64, 15);

    @Test void exactlyThreeExternalInputsPerCardinalSide() {
        Set<BlockPos> cells = new HashSet<>();
        for (var port : GinPerimeter.ports()) {
            assertTrue(cells.add(port.external(HUB)));
            assertEquals(port.outward(), GinPerimeter.outward(HUB, port.external(HUB)));
            assertEquals(HUB.getY(), port.external(HUB).getY());
            assertEquals(port.external(HUB), port.part(HUB).relative(port.outward()));
            assertEquals(2, Math.max(Math.abs(port.external(HUB).getX()-HUB.getX()),
                    Math.abs(port.external(HUB).getZ()-HUB.getZ())));
        }
        assertEquals(12, cells.size());
        for (Direction dir : Direction.Plane.HORIZONTAL)
            assertEquals(3, GinPerimeter.ports().stream().filter(p -> p.outward() == dir).count());
        assertNull(GinPerimeter.outward(HUB, HUB));
        assertNull(GinPerimeter.outward(HUB, HUB.offset(2, 0, 2)));
        assertNull(GinPerimeter.outward(HUB, HUB.above(2)));
        assertNull(GinPerimeter.outward(HUB, HUB.east(3)));
    }

    @Test void everyPortAcceptsOnlyDirectionCorrectWeakPowerAndSkipsUnloadedParts() {
        for (var port : GinPerimeter.ports()) {
            Probe p = new Probe();
            p.weak = port.external(HUB);
            p.direction = port.outward();
            assertTrue(GinPerimeter.hasSignal(HUB, p), port.toString());
            p.direction = port.outward().getOpposite();
            assertFalse(GinPerimeter.hasSignal(HUB, p));
            p.direction = port.outward();
            p.unloaded.add(port.external(HUB));
            assertFalse(GinPerimeter.hasSignal(HUB, p));
            p.unloaded.clear();
            p.unloaded.add(port.part(HUB));
            assertFalse(GinPerimeter.hasSignal(HUB, p));
            p.unloaded.clear();
            p.owned.remove(port.part(HUB));
            assertFalse(GinPerimeter.hasSignal(HUB, p));
        }
    }

    @Test void conductorChecksLoadedExternalNeighborsButNeverOwnBase() {
        Probe p = new Probe();
        p.conductor = HUB.north(2);
        p.strong = HUB.north();
        p.direction = Direction.SOUTH;
        assertFalse(GinPerimeter.hasSignal(HUB, p), "A proxy/master signal must not feed itself");
        p.strong = HUB.north(3);
        p.direction = Direction.NORTH;
        assertTrue(GinPerimeter.hasSignal(HUB, p));
        p.unloaded.add(p.strong);
        assertFalse(GinPerimeter.hasSignal(HUB, p));
        p.unloaded.add(HUB);
        assertFalse(GinPerimeter.hasSignal(HUB, p));
    }

    private static final class Probe implements GinPerimeter.SignalProbe {
        final Set<BlockPos> owned = new HashSet<>();
        final Set<BlockPos> unloaded = new HashSet<>();
        BlockPos weak, strong, conductor;
        Direction direction;
        Probe() {
            owned.add(HUB);
            GinPerimeter.ports().forEach(port -> owned.add(port.part(HUB)));
        }
        @Override public boolean loaded(BlockPos pos) { return !unloaded.contains(pos); }
        private void check(BlockPos pos) { assertTrue(loaded(pos), "Read unloaded cell " + pos); }
        @Override public boolean owned(BlockPos pos) { check(pos); return owned.contains(pos); }
        @Override public boolean weakSignal(BlockPos pos, Direction dir) { check(pos); return pos.equals(weak) && dir == direction; }
        @Override public boolean conductor(BlockPos pos, Direction dir) { check(pos); return pos.equals(conductor); }
        @Override public boolean directSignal(BlockPos pos, Direction dir) { check(pos); return pos.equals(strong) && dir == direction; }
    }
}
