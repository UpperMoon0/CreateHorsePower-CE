package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.HashSet;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class GinNeighborRefreshTest {
    @Test void onlyExteriorFacesAreNotified() {
        var hub = new BlockPos(15, 60, 15);
        var notices = GinNeighborRefresh.notices(hub, GinStructure.parts(hub));
        assertEquals(28, notices.size()); // twelve side faces, sixteen top/bottom
        assertEquals(notices.size(), new HashSet<>(notices).size());
        assertTrue(notices.stream().allMatch(n -> n.target().getY() != hub.getY()
                || Math.abs(n.target().getX() - hub.getX()) > 1
                || Math.abs(n.target().getZ() - hub.getZ()) > 1));
    }

    @Test void unavailableNeighborhoodNeverDeliversAndJournalReplaysOnceReady() {
        var pending = new GinNeighborRefresh.Pending();
        var blocked = new GinNeighborRefresh.Notice(new BlockPos(15, 60, 15), Direction.EAST);
        var ready = new GinNeighborRefresh.Notice(new BlockPos(5, 60, 5), Direction.NORTH);
        assertTrue(pending.add(blocked));
        assertFalse(pending.add(blocked)); // coalesce repeated transitions
        assertTrue(pending.add(ready));
        var recovered = GinNeighborRefresh.Pending.load(pending.save(new CompoundTag()));
        assertEquals(2, recovered.size());
        var completed = new AtomicInteger();
        // No block reads: readiness consumes only loaded predicates.
        var loaded = new HashSet<Long>();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
            loaded.add(new BlockPos(x, 60, z).asLong());
        assertFalse(recovered.process(1, n -> {
            if (!GinNeighborRefresh.ready(n, p -> loaded.contains(p.asLong()))) return false;
            completed.incrementAndGet(); return true;
        }));
        assertEquals(2, recovered.size());
        assertEquals(0, completed.get());
        assertTrue(recovered.process(1, n -> {
            if (!GinNeighborRefresh.ready(n, p -> loaded.contains(p.asLong()))) return false;
            assertEquals(ready, n);
            completed.incrementAndGet(); return true;
        }));
        assertEquals(1, recovered.size());
        assertEquals(1, completed.get());
        // No world or chunk loading is implied; caller has now observed all chunks loaded.
        assertTrue(recovered.process(1, n -> {
            assertEquals(blocked, n);
            assertTrue(GinNeighborRefresh.ready(n, p -> true));
            completed.incrementAndGet(); return true;
        }));
        assertEquals(0, recovered.size());
        assertFalse(recovered.process(1, n -> { fail("Delivered entry replayed"); return true; }));
    }

    @Test void actualFartherComparatorNeedsItsOwnNeighborhood() {
        var notice=new GinNeighborRefresh.Notice(new BlockPos(12,64,8),Direction.EAST);
        var farther=notice.target().east();
        var loaded=new HashSet<Long>();
        loaded.add(net.minecraft.world.level.ChunkPos.asLong(0,0));
        java.util.function.Predicate<BlockPos> present=p->loaded.contains(net.minecraft.world.level.ChunkPos.asLong(p));
        assertTrue(GinNeighborRefresh.ready(notice,present));
        assertFalse(GinNeighborRefresh.neighborhoodReady(farther,present));
        loaded.add(net.minecraft.world.level.ChunkPos.asLong(1,0));
        assertTrue(GinNeighborRefresh.neighborhoodReady(farther,present));
    }
}
