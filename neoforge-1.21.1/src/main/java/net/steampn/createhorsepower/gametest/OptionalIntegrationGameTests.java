package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("createhorsepower_integration")
@PrefixGameTestTemplate(false)
public final class OptionalIntegrationGameTests {
    private OptionalIntegrationGameTests() {}

    @GameTest(template = "kinetic_network", timeoutTicks = 260)
    public static void dragnHorseCrank(GameTestHelper h) {
        OptionalIntegrationScenarios.dragnCrank(h, h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL), true);
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 260)
    public static void dragnCowCrank(GameTestHelper h) {
        OptionalIntegrationScenarios.dragnCrank(h, h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL), false);
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 260)
    public static void dragnMixedGin(GameTestHelper h) {
        OptionalIntegrationScenarios.dragnGin(h, h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL));
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 260)
    public static void tiersCrankAndReceiver(GameTestHelper h) {
        OptionalIntegrationScenarios.tiers(h, h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL), false);
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 260)
    public static void tiersGinVariableTeam(GameTestHelper h) {
        OptionalIntegrationScenarios.tiers(h, h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL), true);
    }
}
