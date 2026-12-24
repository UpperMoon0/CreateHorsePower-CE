package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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
        GinStructureScenarios.formationAndCleanup(helper, helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL), helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE));
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginStructuralLegacyAndOrphan(GameTestHelper helper){
        GinStructureScenarios.legacyAndOrphan(helper);
    }
}