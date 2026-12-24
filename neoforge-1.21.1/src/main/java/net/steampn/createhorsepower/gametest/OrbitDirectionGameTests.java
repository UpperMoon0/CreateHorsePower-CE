package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("minecraft")
@PrefixGameTestTemplate(false)
public final class OrbitDirectionGameTests {
    private OrbitDirectionGameTests() {}
    @GameTest(template="kinetic_network",batch="chp_orbit_direction",timeoutTicks=220)
    public static void crankPositiveOrbit(GameTestHelper helper) { OrbitDirectionScenario.run(helper,false,1); }
    @GameTest(template="kinetic_network",batch="chp_orbit_direction",timeoutTicks=220)
    public static void crankReverseOrbit(GameTestHelper helper) { OrbitDirectionScenario.run(helper,false,-1); }
    @GameTest(template="kinetic_network",batch="chp_orbit_direction",timeoutTicks=220)
    public static void ginPositiveOrbit(GameTestHelper helper) { OrbitDirectionScenario.run(helper,true,1); }
    @GameTest(template="kinetic_network",batch="chp_orbit_direction",timeoutTicks=220)
    public static void ginReverseOrbit(GameTestHelper helper) { OrbitDirectionScenario.run(helper,true,-1); }
}
