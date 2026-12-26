package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MachineRulesTest {
    private MachineRules rules(boolean gin, String json) {
        return MachineRules.parse(gin, JsonParser.parseString(json).getAsJsonObject());
    }

    @Test void releasedRecordConstructorsKeepNewFactorsNeutral() {
        var trait = new MachineRules.Trait(net.minecraft.resources.ResourceLocation.tryParse("test:power"),
                10f, 0.5f, 1f, 0.25f, 2f, false);
        assertEquals(0f, trait.efficiency());
        assertEquals(0f, trait.workload());
        var old = new MachineRules(0f, 1f, 1f, 1, 0f, false, false, 0, 1200, 0,
                "minecraft:wheat", 0f, 0f, "efficiency", 1, 1f,
                java.util.List.of(1f), java.util.List.of(trait), 0f);
        assertEquals(0.5f, old.fatigueStart());
        assertEquals(1f, old.fatigueMinStress());
        assertEquals(java.util.List.of(trait), old.traits());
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

    @Test void crankValidatesSharedSettingsWithoutApplyingGinGeometry() {
        var crank = rules(false, "{slots:4,radius:2.5}");
        assertEquals(1, crank.slots());
        assertEquals(0f, crank.radius());
        for (String json : new String[]{"{slots:'many'}", "{slots:1.5}", "{radius:false}", "{radius:'3'}"}) {
            var error = assertThrows(IllegalArgumentException.class, () -> rules(false, json), json);
            assertTrue(error.getMessage().contains(json.contains("slots") ? "slots" : "radius"));
        }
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

    @Test void extendedTraitsAndOptInWelfare() {
        var defaults = rules(false, "{}");
        assertEquals(MachineRules.WelfareReason.NONE, defaults.welfare(1,20,true,true));
        assertEquals(1f, defaults.fatigueMinStress());
        var custom = rules(false, "{min_health:0.5,avoid_fire:true,require_dry:true,fatigue_start:0.2,fatigue_min_stress:0.3,traits:[{attribute:'minecraft:generic.max_health',reference:20,efficiency:0.5,workload:1}]}");
        assertEquals(MachineRules.WelfareReason.LOW_HEALTH, custom.welfare(9,20,false,false));
        assertEquals(MachineRules.WelfareReason.BURNING, custom.welfare(10,20,true,false));
        assertEquals(MachineRules.WelfareReason.WET, custom.welfare(10,20,false,true));
        assertEquals(MachineRules.WelfareReason.NONE, custom.welfare(10,20,false,false));
        assertEquals(0.3f, custom.fatigueMinStress());
        var trait = custom.traits().get(0);
        assertEquals(1.5f, trait.factor(40,trait.efficiency()));
        assertEquals(2f, trait.factor(40,trait.workload()));
    }

    @Test void defaultNamespaceFoodMatchesCanonicalRegistryKey() {
        assertEquals("minecraft:carrot", rules(true, "{food:'carrot'}").food());
    }

    @Test void malformedPackFieldsCannotSilentlyChangeMachinePolicy() {
        for (String json : new String[]{"{work_ticks:9999999.1}", "{work_tick:600}", "{avoid_fire:'yes'}",
                "{food:'minecraft:air'}", "{weights:['1']}", "{traits:[{attribute:'test:x',requried:true}]}",
                "{traits:[{attribute:'test:x',required:1}]}", "{speed:'2'}"}) {
            assertThrows(IllegalArgumentException.class, () -> rules(true, json), json);
        }
    }

    @Test void rejectsInvalidLimitsAndMappings() {
        for (String json : new String[]{"{slots:5}", "{slots:2,minimum:3}", "{radius:8}",
                "{work_ticks:-1}", "{rest_ticks:0}", "{weights:[-1]}", "{traits:[{attribute:'test:x',reference:0}]}",
                "{traits:[{attribute:'UPPER'}]}", "{coverage:2}", "{speed:NaN}", "{slots:1.5}", "{fatigue_start:1}", "{fatigue_min_stress:0}", "{traits:[{attribute:'test:x',workload:9}]}"})
            assertThrows(IllegalArgumentException.class, () -> rules(true, json), json);
    }
}
