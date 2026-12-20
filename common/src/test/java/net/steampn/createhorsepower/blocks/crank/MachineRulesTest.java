package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MachineRulesTest {
    private MachineRules rules(boolean gin, String json) {
        return MachineRules.parse(gin, JsonParser.parseString(json).getAsJsonObject());
    }

    @Test void defaultsAndOneWorkerInvariant() {
        var crank = rules(false, "{slots:4,weights:[2]}");
        assertEquals(1f, crank.weight(0, 0));
        assertEquals(1, crank.slots());
        assertEquals(0, crank.shift());
        assertEquals(1, crank.speed());
        assertEquals(1, crank.torque());
        var gin = rules(true, "{}");
        assertEquals(4, gin.slots());
        assertEquals(4.5f, gin.radius());
        assertEquals(1, gin.speed());
        assertEquals(2.5f, gin.torque());
        assertEquals(1, gin.weight(3, 3));
    }

    @Test void physicalSlotWeightsAndActiveRankAreIndependent() {
        var gin = rules(true, "{slots:3,minimum:2,weights:[1,0.8,0.6],retention:0.5}");
        assertEquals(2, gin.minimum());
        assertEquals(0.3f, gin.weight(2, 1));
        assertEquals(0.6f, gin.weight(2, 0));
    }

    @Test void clampsAndMissingTraits() {
        var t = rules(false, "{traits:[{attribute:'test:mass',reference:10,rpm:-1,stress:2},{attribute:'test:power',required:true}]}").traits();
        assertEquals(0.25f, t.get(0).factor(20, -1));
        assertEquals(2, t.get(0).factor(20, 2));
        assertEquals(1, t.get(0).factor(Double.NaN, 2));
        assertEquals(0, t.get(1).factor(Double.NaN, 1));
    }

    @Test void rejectsInvalidLimitsAndMappings() {
        for (String json : new String[]{"{slots:5}", "{slots:2,minimum:3}", "{radius:8}",
                "{work_ticks:-1}", "{rest_ticks:0}", "{weights:[-1]}", "{traits:[{attribute:'test:x',reference:0}]}",
                "{traits:[{attribute:'UPPER'}]}", "{coverage:2}", "{speed:NaN}", "{slots:1.5}"})
            assertThrows(IllegalArgumentException.class, () -> rules(true, json), json);
    }
}
