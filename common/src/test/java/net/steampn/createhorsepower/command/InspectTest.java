package net.steampn.createhorsepower.command;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class InspectTest {
    @Test void formatsFloatEfficiencyForEmptyAndOccupiedMachines() {
        assertEquals("Path Efficiency: 100% (Valid: false, Invalid Tiles: 0)",
                CHPCommandHandlers.pathSummary(100f, false, 0));
        assertEquals("Path Efficiency: 83% (Valid: true, Invalid Tiles: 2)",
                CHPCommandHandlers.pathSummary(82.6f, true, 2));
    }
}
