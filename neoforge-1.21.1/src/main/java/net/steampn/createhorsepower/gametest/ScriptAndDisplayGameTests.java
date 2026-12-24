package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("minecraft")
@PrefixGameTestTemplate(false)
public final class ScriptAndDisplayGameTests {
    private ScriptAndDisplayGameTests() {}

    @GameTest(template = "kinetic_network", batch = "chp_script_semantics")
    public static void scriptSemantics(GameTestHelper helper) {
        ScriptAndDisplayScenario.scripts(helper);
    }

    @GameTest(template = "kinetic_network", batch = "chp_display", timeoutTicks = 240)
    public static void displayComparator(GameTestHelper helper) {
        ScriptAndDisplayScenario.display(helper, helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL) );
    }
    @GameTest(template = "kinetic_network", batch = "chp_gin_control", timeoutTicks = 400)
    public static void ginRedstoneComparatorAndDisplay(GameTestHelper helper) {
        GinControlScenario.controls(helper);
    }
    @GameTest(template = "kinetic_network", batch = "chp_gin_comparator_edge", timeoutTicks = 400)
    public static void ginNativeComparatorLoadedEdge(GameTestHelper helper) {
        net.steampn.createhorsepower.blocks.crank.GinComparatorEdgeScenario.run(helper);
    }
}
