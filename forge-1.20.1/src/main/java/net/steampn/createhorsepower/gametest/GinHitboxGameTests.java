package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("createhorsepower")
@PrefixGameTestTemplate(false)
public final class GinHitboxGameTests {
    private GinHitboxGameTests(){}
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginRigidPartCollisionAndRaycast(GameTestHelper helper){
        GinHitboxScenarios.geometry(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginStructuralFormationAndCleanup(GameTestHelper helper){
        GinStructureScenarios.formationAndCleanup(helper, helper.makeMockSurvivalPlayer(), helper.makeMockPlayer());
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginStructuralLegacyAndOrphan(GameTestHelper helper){
        GinStructureScenarios.legacyAndOrphan(helper);
    }
}