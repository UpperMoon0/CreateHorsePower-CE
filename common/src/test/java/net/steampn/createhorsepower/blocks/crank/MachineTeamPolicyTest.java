package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.steampn.createhorsepower.content.machine.AnimalPowerMachinePolicy;
import net.steampn.createhorsepower.content.path.MachineWorkArea;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MachineTeamPolicyTest {
    @Test void driveSpecificChoicesRemainExplicit() {
        var crank = new AnimalPowerMachinePolicy(ResourceLocation.tryParse("createhorsepower:horse_crank"), 1);
        var gin = new AnimalPowerMachinePolicy(ResourceLocation.tryParse("createhorsepower:horse_gin"), 1);
        assertEquals(1, crank.physicalSlots());
        assertEquals(4, gin.physicalSlots());
        assertEquals(MachineWorkArea.CRANK, crank.workArea());
        assertEquals(MachineWorkArea.GIN, gin.workArea());
        assertTrue(crank.allowsNearbyRecovery());
        assertFalse(gin.allowsNearbyRecovery(), "A missing Gin sweep cannot adopt another sweep's worker");
        assertFalse(crank.refreshAfterDetach());
        assertTrue(gin.refreshAfterDetach());
        assertEquals(2.5f, crank.workingRadius(3, 2.5f));
        assertEquals(gin.rules().radius(), gin.workingRadius(3, 2.5f));
        assertTrue(crank.supportsAttachmentRadius(2.5f));
        assertFalse(gin.supportsAttachmentRadius(2.5f));
        assertTrue(gin.supportsAttachmentRadius(gin.rules().radius()));
    }

    @Test void ginPreservesSignedSlowestActiveRpmAndMinimum() {
        assertEquals(-8f, MachineTeamPolicy.teamRpm(new float[]{-12, -8, 0, -16}, 3, 1));
        assertEquals(-4f, MachineTeamPolicy.teamRpm(new float[]{-12, -8, 0, -16}, 3, .5f));
        assertEquals(0f, MachineTeamPolicy.teamRpm(new float[]{-12, 0, 0, 0}, 2, 1));
        assertEquals(0f, MachineTeamPolicy.teamRpm(new float[]{0, 0, 0, 0}, 1, 1));
        assertEquals(8f, MachineTeamPolicy.teamRpm(new float[]{12, 8, 0, 16}, 3, 1));
    }

    @Test void capacityUsesPhysicalSlotsAndActiveRankAndNeverGhostsZeroRpm() {
        var rules = MachineRules.parse(true, JsonParser.parseString("{weights:[1,2,3,4],retention:0.5}").getAsJsonObject());
        assertEquals((100f + 300f * 3 * .5f) / 8,
                MachineTeamPolicy.aggregateCapacity(-8, new float[]{100,0,300,0}, rules));
        assertEquals(0f, MachineTeamPolicy.aggregateCapacity(0, new float[]{100,0,300,0}, rules));
    }
}
