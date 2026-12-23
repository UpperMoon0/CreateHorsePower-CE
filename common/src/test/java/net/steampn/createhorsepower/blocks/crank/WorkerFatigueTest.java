package net.steampn.createhorsepower.blocks.crank;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorkerFatigueTest {
    @Test void optionalAndBoundedWorkload() {
        assertEquals(0, WorkerFatigue.shiftLimit(0, 8));
        assertEquals(1, WorkerFatigue.shiftLimit(2, 0.25f));
        assertEquals(10000000, WorkerFatigue.shiftLimit(10000000, 8));
        assertEquals(150, WorkerFatigue.shiftLimit(100, 1.5f));
    }

    @Test void fullCycleAndFeeding() {
        WorkerFatigue state = new WorkerFatigue(0, 0);
        for(int i=0;i<9;i++) state = state.tick(10, 6, true, true);
        assertEquals(new WorkerFatigue(9, 0), state);
        assertEquals(0.6f, state.stressFactor(10, 0.5f, 0.5f), 0.001f);
        assertEquals(new WorkerFatigue(0, 6), state.tick(10, 6, true, true));
        state = state.tick(10, 6, true, true).tick(10, 6, true, false);
        assertEquals(new WorkerFatigue(0, 5), state);
        state = state.feed(3);
        assertEquals(new WorkerFatigue(0, 2), state);
        state = state.tick(10, 6, true, false).tick(10, 6, true, false);
        assertEquals(new WorkerFatigue(0, 0), state);
        assertEquals(new WorkerFatigue(1, 0), state.tick(10, 6, true, true));
    }

    @Test void unavailableDoesNotAccumulateOrRecoverAndDisabledClears() {
        var working = new WorkerFatigue(7, 0);
        var resting = new WorkerFatigue(0, 3);
        assertEquals(working, working.tick(10, 5, false, true));
        assertEquals(resting, resting.tick(10, 5, false, false));
        assertEquals(new WorkerFatigue(6, 0), working.tick(10, 5, true, false));
        assertEquals(new WorkerFatigue(0, 0), resting.tick(0, 5, false, false));
        assertEquals(1f, working.stressFactor(10, 0.5f, 1));
    }
}
