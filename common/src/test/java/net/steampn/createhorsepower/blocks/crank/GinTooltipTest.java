package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GinTooltipTest {
    private static final String PREFIX = "tooltip.createhorsepower.gin.";

    private CompoundTag observation(String status, int count) {
        var data = new CompoundTag();
        data.putString("Status", status);
        data.putInt("Occupied", count);
        data.putInt("Slots", 4);
        data.putInt("Minimum", 2);
        data.putFloat("Rpm", 6.25f);
        data.putFloat("Stress", 9259.686f);
        data.putInt("Efficiency", 100);
        data.putString("Redstone", "high_stops");
        data.putString("Comparator", "workers");
        data.putInt("Signal", count);
        var workers = new ListTag();
        for (int i = 0; i < count; i++) {
            var worker = new CompoundTag();
            worker.putString("Name", "Horse");
            worker.putString("Status", "working");
            worker.putString("Attachment", "vanilla_leash");
            worker.putInt("Slot", i + 1);
            for (String trait : new String[]{"Rpm", "Stress", "Efficiency", "Workload", "Fatigue"})
                worker.putFloat(trait, 1f);
            workers.add(worker);
        }
        data.put("Workers", workers);
        return data;
    }

    private static TranslatableContents contents(Component component) {
        return assertInstanceOf(TranslatableContents.class, component.getContents());
    }

    private static String key(Component component) { return contents(component).getKey(); }

    @Test void compactFourWorkerOverviewHasNoDefaultTraitSpam() {
        var data = observation("working", 4);
        var lines = GinTooltip.lines(data, false, true);
        assertEquals(8, lines.size());
        assertEquals(PREFIX + "workers_status", key(lines.get(0)));
        assertEquals(4, contents(lines.get(0)).getArgs()[0]);
        assertEquals(4, contents(lines.get(0)).getArgs()[1]);
        assertEquals(PREFIX + "status.working", key((Component) contents(lines.get(0)).getArgs()[2]));
        assertEquals(PREFIX + "output", key(lines.get(5)));
        assertArrayEquals(new Object[]{"6.25", "9259.69"}, contents(lines.get(5)).getArgs());
        assertEquals(PREFIX + "efficiency", key(lines.get(6)));
        assertEquals("tooltip.createhorsepower.goggles.redstone_mode", key(lines.get(7)));
        for (int i = 0; i < 4; i++) {
            var slot = contents(lines.get(1 + i));
            assertEquals(PREFIX + "slot", slot.getKey());
            assertEquals(i + 1, slot.getArgs()[0]);
            assertEquals("Horse", ((Component) slot.getArgs()[1]).getString());
            assertEquals(PREFIX + "status.working", key((Component) slot.getArgs()[2]));
            assertEquals(PREFIX + "attachment.vanilla_leash", key((Component) slot.getArgs()[3]));
        }
        var detailed = GinTooltip.lines(data, true, true);
        assertEquals(9, detailed.size(), "Only comparator is added for default modifiers");
        assertEquals(PREFIX + "comparator", key(detailed.get(8)));
        for (int i = 1; i <= 4; i++) assertEquals(PREFIX + "slot", key(detailed.get(i)));
    }

    @Test void absentAndEmptySnapshotsDoNotInventWorkerState() {
        assertTrue(GinTooltip.lines(new CompoundTag(), false, true).isEmpty());
        var empty = observation("empty", 0);
        var lines = GinTooltip.lines(empty, false, false);
        assertEquals(3, lines.size());
        assertEquals(PREFIX + "status.empty", key((Component) contents(lines.get(0)).getArgs()[2]));
        assertEquals(PREFIX + "speed", key(lines.get(1)), "Create goggles must not duplicate native capacity line");
    }

    @Test void advancedDetailsIncludeRealModifiersAndRestWithoutDefaultTraitNoise() {
        var data = observation("idle", 1);
        var worker = data.getList("Workers", 10).getCompound(0);
        worker.putString("Status", "rest");
        worker.putString("Attachment", "harness");
        worker.putInt("RestTicks", 60);
        worker.putFloat("Rpm", 1.5f);
        worker.putFloat("Fatigue", .75f);
        var compact = GinTooltip.lines(data, false, true);
        assertEquals(PREFIX + "status.rest", key((Component) contents(compact.get(1)).getArgs()[2]));
        assertEquals(PREFIX + "attachment.harness", key((Component) contents(compact.get(1)).getArgs()[3]));
        assertEquals(PREFIX + "fatigue", key(compact.get(2)));
        assertEquals(PREFIX + "output", key(compact.get(3)));
        var advanced = GinTooltip.lines(data, true, true);
        assertEquals(List.of(PREFIX + "rest_remaining", PREFIX + "modifier.rpm", PREFIX + "modifier.fatigue"),
                advanced.subList(2, 5).stream().map(GinTooltipTest::key).toList());
        assertEquals("3", contents(advanced.get(2)).getArgs()[0]);
        var goggles = GinTooltip.lines(data, true, false);
        assertEquals(PREFIX + "rest_remaining", key(goggles.get(2)));
        assertEquals(PREFIX + "speed", key(goggles.get(5)));
        assertEquals(PREFIX + "output", key(advanced.get(5)));
    }

    @Test void attachmentRowsUseActualIndependentModifiersAndHideNeutralValues() {
        var data = observation("working", 4);
        var workers = data.getList("Workers", 10);
        workers.getCompound(0).putString("Attachment", "vanilla_leash");
        workers.getCompound(1).putString("Attachment", "harness");
        workers.getCompound(1).putFloat("AttachmentRpmMultiplier", 1f);
        workers.getCompound(1).putFloat("AttachmentStressMultiplier", 1.10f);
        workers.getCompound(2).putString("Attachment", "yoke");
        workers.getCompound(2).putFloat("AttachmentRpmMultiplier", 1.15f);
        workers.getCompound(2).putFloat("AttachmentStressMultiplier", 1.15f);
        workers.getCompound(3).putString("Attachment", "virtual_tether");
        workers.getCompound(3).putFloat("AttachmentRpmMultiplier", .95f);
        workers.getCompound(3).putFloat("AttachmentStressMultiplier", 1.20f);
        for (boolean includeCapacity : new boolean[]{false, true}) {
            var lines = GinTooltip.lines(data, false, includeCapacity);
            var neutral = (Component) contents(lines.get(1)).getArgs()[3];
            assertTrue(neutral.getSiblings().isEmpty());
            assertBonus(lines.get(2), "harness", "su", "+10%");
            assertBonus(lines.get(3), "yoke", "both", "+15%");
            assertBonus(lines.get(4), "virtual_tether", "mixed", "-5%", "+20%");
            assertEquals(PREFIX + (includeCapacity ? "output" : "speed"), key(lines.get(5)));
        }
        workers.getCompound(3).putFloat("AttachmentStressMultiplier", 1f);
        assertBonus(GinTooltip.lines(data, false, true).get(4), "virtual_tether", "rpm", "-5%");
    }

    @Test void sharedCrankAttachmentBonusOmittedForNeutralOrMissingValues() {
        var data = new CompoundTag();
        assertTrue(GinTooltip.attachmentBonus(data).isEmpty());
        data.putString("Attachment", "vanilla_leash");
        assertTrue(GinTooltip.attachmentBonus(data).isEmpty());
        data.putFloat("AttachmentRpmMultiplier", 1f);
        data.putFloat("AttachmentStressMultiplier", 1f);
        assertTrue(GinTooltip.attachmentBonus(data).isEmpty());
        data.putString("Attachment", "harness");
        data.putFloat("AttachmentStressMultiplier", 1.1f);
        var attachment = GinTooltip.attachmentBonus(data).orElseThrow();
        assertEquals(PREFIX + "attachment.harness", key(attachment));
        assertEquals(PREFIX + "attachment_bonus.su", key(attachment.getSiblings().get(1)));
        assertArrayEquals(new Object[]{"+10%"}, contents(attachment.getSiblings().get(1)).getArgs());
    }

    private static void assertBonus(Component slot, String mode, String bonusKey, String... args) {
        var attachment = (Component) contents(slot).getArgs()[3];
        assertEquals(PREFIX + "attachment." + mode, key(attachment));
        assertEquals(2, attachment.getSiblings().size());
        var bonus = contents(attachment.getSiblings().get(1));
        assertEquals(PREFIX + "attachment_bonus." + bonusKey, bonus.getKey());
        assertArrayEquals(args, bonus.getArgs());
    }

    @Test void attachmentRadiusDiagnosticReportsBothLimits() {
        var data = observation("idle", 1);
        var worker = data.getList("Workers", 10).getCompound(0);
        worker.putString("Status", "radius_limit");
        worker.putFloat("AttachmentRadius", 4.5f);
        worker.putFloat("RequiredRadius", 5f);
        var state = (Component) contents(GinTooltip.lines(data, false, true).get(1)).getArgs()[2];
        assertEquals(PREFIX + "status.radius_limit", key(state));
        assertArrayEquals(new Object[]{4.5f, 5f}, contents(state).getArgs());
    }

    @Test void allStructureMessagesUseLocalizableStableStatus() {
        assertEquals("waiting_area", GinTooltip.structureStatus("Waiting for sweep area"));
        assertEquals("sweep_obstructed", GinTooltip.structureStatus("Sweep obstructed"));
        assertEquals("missing_foundation", GinTooltip.structureStatus("Missing 3x3 foundation"));
        assertEquals("crown_obstructed", GinTooltip.structureStatus("Crown obstructed"));
        assertEquals("structure_invalid", GinTooltip.structureStatus("future unsupported reason"));
    }
}
