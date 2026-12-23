package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;

@GameTestHolder("minecraft")
@PrefixGameTestTemplate(false)
public final class AttachmentDurabilityGameTests {
    @GameTest(template = "kinetic_network")
    public static void harnessWorkDurability(GameTestHelper helper) {
        AttachmentDurabilityScenario.run(helper, AttachmentMode.HARNESS);
    }

    @GameTest(template = "kinetic_network")
    public static void yokeWorkDurability(GameTestHelper helper) {
        AttachmentDurabilityScenario.run(helper, AttachmentMode.YOKE);
    }
}
