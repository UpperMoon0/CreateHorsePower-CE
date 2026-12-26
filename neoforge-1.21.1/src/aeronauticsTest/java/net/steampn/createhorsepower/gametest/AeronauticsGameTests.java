package net.steampn.createhorsepower.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.steampn.createhorsepower.registry.BlockRegister;

@GameTestHolder("createhorsepower_sable")
@PrefixGameTestTemplate(false)
public final class AeronauticsGameTests {
    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void poweredPropeller(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var pos = SableGameTests.hub(SableGameTests.Deck.build(h).launch(false));
        var propeller = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("aeronautics:wooden_propeller"))
                .orElseThrow();
        level.setBlockAndUpdate(pos.below(), AllBlocks.SHAFT.getDefaultState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        level.setBlockAndUpdate(pos.below(2), propeller.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        var gin = SableGameTests.place(level, pos);
        var prop = (KineticBlockEntity) level.getBlockEntity(pos.below(2));
        var thrust = prop.getClass().getMethod("getThrust");
        h.assertTrue(prop.getSpeed() == 0, "Unexpected initial drive");
        var cow = SableGameTests.attach(h, pos, BlockRegister.HARNESS.get(), 0);
        h.runAfterDelay(55, () -> {
            SableGameTests.verify(h, gin, cow);
            try {
                double force = ((Number) thrust.invoke(prop)).doubleValue();
                h.assertTrue(level.getBlockEntity(pos.below(2)) == prop && prop.getSpeed() == gin.getGeneratedSpeed()
                        && Double.isFinite(force) && Math.abs(force) > 0,
                        "No propulsion, speed=" + prop.getSpeed() + " thrust=" + force);
                com.mojang.logging.LogUtils.getLogger().info("CHP_AERO_THRUST rpm={} thrust={}", prop.getSpeed(), force);
                h.succeed();
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        });
    }
}
