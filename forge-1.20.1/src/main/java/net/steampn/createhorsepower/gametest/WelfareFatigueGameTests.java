package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("createhorsepower_welfare")
@PrefixGameTestTemplate(false)
public final class WelfareFatigueGameTests {
    @GameTest(template = "kinetic_network", timeoutTicks = 240)
    public static void realHorseWelfareAndFatigue(GameTestHelper helper) {
        WelfareFatigueScenario.realHorseWelfareAndFatigue(helper, helper.makeMockPlayer());
    }
}
