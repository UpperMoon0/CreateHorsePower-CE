package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinStructure;
import net.steampn.createhorsepower.blocks.crank.WorkerActivityControl;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.registry.BlockRegister;
import net.steampn.createhorsepower.utils.CHPUtils;

import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;

/** Worker ownership through Sable assembly and interrupted copies. */
@GameTestHolder("createhorsepower_sable")
@PrefixGameTestTemplate(false)
public final class SableAssemblyGameTests {
    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void assemblePendingLead(GameTestHelper h) throws ReflectiveOperationException {
        var deck = SableGameTests.Deck.build(h);
        var from = deck.center().above();
        var source = SableGameTests.place(h.getLevel(), from);
        var cow = SableGameTests.attach(h, from, Items.LEAD, 0);
        var partner = SableGameTests.attach(h, from, BlockRegister.HARNESS.get(), 2);
        source.tick();
        SableGameTests.verify(h, source, cow);
        SableGameTests.verify(h, source, partner);

        // Restore the saved leash before vanilla's first tick resolves its holder.
        var knot = cow.getLeashHolder();
        var saved = new CompoundTag();
        cow.saveWithoutId(saved);
        cow.setLeashData(cow.readLeashData(saved));
        h.assertTrue(saved.contains("leash", 11) && cow.getLeashHolder() == null
                && cow.getLeashData() != null, "Expected a pending vanilla knot leash");
        // A separate lead on a harnessed worker is outside the machine's control.
        partner.setLeashedTo(knot, true);
        var to = SableGameTests.hub(deck.launch(true));
        h.assertTrue(partner.getLeashHolder() == knot, "Harness transfer moved an unrelated lead");
        partner.dropLeash(true, false);
        h.runAfterDelay(10, () -> {
            h.assertTrue(CHPUtils.isLeashedToKnotAt(cow, to) && to.equals(WorkerAttachmentControl.markerCrankPos(cow)),
                    "Pending lead restored at the wrong hub");
            var gin = (AbstractHorseCrankBlockEntity) h.getLevel().getBlockEntity(to);
            SableGameTests.verify(h, gin, cow);
            SableGameTests.verify(h, gin, partner);
            h.succeed();
        });
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void missingAssemblyDestination(GameTestHelper h) {
        failedCopy(h, false, false);
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void replacedAssemblyDestination(GameTestHelper h) {
        failedCopy(h, true, false);
    }

    @GameTest(template = "kinetic_network", timeoutTicks = 120)
    public static void mismatchedAssemblyEquipment(GameTestHelper h) {
        failedCopy(h, true, true);
    }

    private static void failedCopy(GameTestHelper h, boolean replaced, boolean changeMode) {
        var level = h.getLevel();
        var from = SableGameTests.Deck.build(h).center().above();
        var to = from.west(6);
        var source = SableGameTests.place(level, from);
        var cow = SableGameTests.attach(h, from, BlockRegister.HARNESS.get(), 0);
        source.tick();
        SableGameTests.verify(h, source, cow);
        h.assertTrue(cow.isNoAi() && WorkerActivityControl.hasMarker(cow), "No AI lease to recover");
        IntSupplier harnesses = () -> level.getEntitiesOfClass(ItemEntity.class, new AABB(from).inflate(8),
                item -> item.getItem().is(BlockRegister.HARNESS.get())).stream()
                .mapToInt(item -> item.getItem().getCount()).sum();
        int before = harnesses.getAsInt();
        var failure = new IllegalStateException("Simulated interrupted move");
        try {
            GinStructure.movingTogether(level, Map.of(from, to), () -> {
                if (replaced) {
                    // A matching worker UUID alone cannot authorize a different generation.
                    var tag = new CompoundTag();
                    source.writeArms(tag, false);
                    var replacement = SableGameTests.place(level, to);
                    if (changeMode) tag.putString("AttachmentMode", "yoke");
                    replacement.readArms(tag, false);
                    var arm = replacement.engineFor(cow.getUUID());
                    if (changeMode) {
                        var original = source.engineFor(cow.getUUID());
                        h.assertTrue(arm.isAssignedWorker(cow.getUUID())
                                && arm.crankInstanceUuid().equals(original.crankInstanceUuid())
                                && arm.attachmentMode() != original.attachmentMode(), "Expected only equipment to differ");
                    } else {
                        arm.setCrankInstanceUuidForTesting(UUID.randomUUID());
                    }
                }
                for (var part : GinStructure.parts(from)) level.setBlockAndUpdate(part, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(from, Blocks.AIR.defaultBlockState());
                if (replaced) throw failure;
            });
            h.assertTrue(!replaced, "Move failure was swallowed");
        } catch (IllegalStateException ex) {
            if (ex != failure) throw ex;
        }
        h.assertTrue(level.isEmptyBlock(from) && from.equals(WorkerAttachmentControl.markerCrankPos(cow)),
                "A missing or foreign destination claimed the worker");
        h.runAfterDelay(5, () -> {
            h.assertTrue(!cow.isNoAi() && !WorkerActivityControl.hasMarker(cow)
                    && !WorkerAttachmentControl.hasMarker(cow), "Worker stranded after assembly failure");
            h.assertTrue(harnesses.getAsInt() == before + 1, "Expected exactly one paid harness refund");
            WorkerAttachmentControl.recoverIfOrphaned(cow, level);
            h.assertTrue(harnesses.getAsInt() == before + 1, "Repeated recovery duplicated equipment");
            h.succeed();
        });
    }
}
