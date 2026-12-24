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
        assertEquals(PREFIX + "output", key(lines.get(1)));
        assertArrayEquals(new Object[]{"6.25", "9259.69"}, contents(lines.get(1)).getArgs());
        assertEquals(PREFIX + "efficiency", key(lines.get(2)));
        assertEquals("tooltip.createhorsepower.goggles.redstone_mode", key(lines.get(3)));
        for (int i = 0; i < 4; i++) {
            var slot = contents(lines.get(4 + i));
            assertEquals(PREFIX + "slot", slot.getKey());
            assertEquals(i + 1, slot.getArgs()[0]);
            assertEquals("Horse", ((Component) slot.getArgs()[1]).getString());
            assertEquals(PREFIX + "status.working", key((Component) slot.getArgs()[2]));
            assertEquals(PREFIX + "attachment.vanilla_leash", key((Component) slot.getArgs()[3]));
        }
        var detailed = GinTooltip.lines(data, true, true);
        assertEquals(9, detailed.size(), "Only comparator is added for default modifiers");
        assertEquals(PREFIX + "comparator", key(detailed.get(4)));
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
        assertEquals(PREFIX + "status.rest", key((Component) contents(compact.get(4)).getArgs()[2]));
        assertEquals(PREFIX + "attachment.harness", key((Component) contents(compact.get(4)).getArgs()[3]));
        assertEquals(PREFIX + "fatigue", key(compact.get(5)));
        var advanced = GinTooltip.lines(data, true, true);
        assertEquals(List.of(PREFIX + "rest_remaining", PREFIX + "modifier.rpm", PREFIX + "modifier.fatigue"),
                advanced.subList(6, advanced.size()).stream().map(GinTooltipTest::key).toList());
        assertEquals("3", contents(advanced.get(6)).getArgs()[0]);
    }

    @Test void allStructureMessagesUseLocalizableStableStatus() {
        assertEquals("waiting_area", GinTooltip.structureStatus("Waiting for sweep area"));
        assertEquals("sweep_obstructed", GinTooltip.structureStatus("Sweep obstructed"));
        assertEquals("missing_foundation", GinTooltip.structureStatus("Missing 3x3 foundation"));
        assertEquals("crown_obstructed", GinTooltip.structureStatus("Crown obstructed"));
        assertEquals("structure_invalid", GinTooltip.structureStatus("future unsupported reason"));
    }
}
