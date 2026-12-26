package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.steampn.createhorsepower.blocks.crank.MachineSpace;

import java.util.function.Predicate;
import java.util.function.Supplier;

@GameTestHolder("createhorsepower_sable")
@PrefixGameTestTemplate(false)
public final class SableClipGameTests {
    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void mountedBeamFilters(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var deck = SableGameTests.Deck.build(h).launch(false);
        var hub = SableGameTests.hub(deck);
        SableGameTests.place(level, hub);
        var extension = Class.forName("dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension");
        var subLevel = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
        var disable = extension.getMethod("sable$setDoNotProject", boolean.class);
        var ignore = extension.getMethod("sable$setIgnoredSubLevel", subLevel);
        var filter = extension.getMethod("sable$setSubLevelIgnoring", Predicate.class);

        h.runAfterDelay(3, () -> {
            // Both ends sit above the physical plot. Only the overhanging
            // timber beam can intersect this short ray.
            var space = MachineSpace.at(level, hub);
            var localStart = Vec3.atBottomCenterOf(hub).add(3.5, 4.25, 0);
            var localEnd = localStart.add(0, -1.25, 0);
            var start = space.world(localStart);
            var end = space.world(localEnd);
            var probe = EntityType.ARMOR_STAND.create(level);
            Supplier<ClipContext> ray = () -> new ClipContext(start, end, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, probe);
            h.assertTrue(level.clip(ray.get()).getBlockPos().equals(hub), "Overhanging beam missed");
            for (var mixed : new ClipContext[]{
                    new ClipContext(start, localEnd, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, probe),
                    new ClipContext(localStart, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, probe)}) {
                h.assertTrue(level.clip(mixed).getBlockPos().equals(hub), "Mixed-coordinate beam missed");
            }
            try {
                var raw = ray.get();
                disable.invoke(raw, true);
                h.assertTrue(level.clip(raw).getType() == HitResult.Type.MISS, "Projection explicitly disabled");
                var excluded = ray.get();
                ignore.invoke(excluded, deck);
                h.assertTrue(level.clip(excluded).getType() == HitResult.Type.MISS, "Ignored deck stole hit");
                var filtered = ray.get();
                filter.invoke(filtered, (Predicate<Object>) plot -> plot == deck);
                h.assertTrue(level.clip(filtered).getType() == HitResult.Type.MISS, "Filtered deck stole hit");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
            h.assertTrue(level.clip(ray.get()).getBlockPos().equals(hub), "Ignored plot leaked to next ray");
            h.succeed();
        });
    }
}
