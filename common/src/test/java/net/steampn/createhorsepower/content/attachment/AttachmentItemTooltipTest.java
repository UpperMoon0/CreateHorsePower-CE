package net.steampn.createhorsepower.content.attachment;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AttachmentItemTooltipTest {
    private static final String PREFIX = "tooltip.createhorsepower.attachment.";
    private static final String PROFILE_ROOT = "/data/createhorsepower/createhorsepower/attachment_profiles/";

    @Test void bothItemsHaveConciseDistinctDefaultsAndSameInstructions() {
        var harness = new ArrayList<Component>();
        var yoke = new ArrayList<Component>();
        AttachmentItemTooltip.append(AttachmentItemTooltip.Kind.HARNESS, harness);
        AttachmentItemTooltip.append(AttachmentItemTooltip.Kind.YOKE, yoke);
        var common = List.of(PREFIX + "lead_worker", PREFIX + "click_hub", PREFIX + "work_tether",
                PREFIX + "detach", PREFIX + "datapack");
        for (var tooltip : List.of(harness, yoke)) {
            assertEquals(6, tooltip.size());
            assertEquals(common, tooltip.subList(1, 6).stream().map(AttachmentItemTooltipTest::key).toList());
            assertEquals(ChatFormatting.AQUA.getColor(), tooltip.get(0).getStyle().getColor().getValue());
        }
        assertEquals(PREFIX + "harness.default", key(harness.get(0)));
        assertEquals(PREFIX + "yoke.default", key(yoke.get(0)));
    }

    @Test void stockProfileGuidanceMatchesBundledData() throws Exception {
        var harness = load(PROFILE_ROOT + "work_harness.json");
        var yoke = load(PROFILE_ROOT + "yoke.json");
        assertProfile(harness, "harness", Set.of("createhorsepower:horse_crank", "createhorsepower:horse_gin"), 1f);
        assertProfile(yoke, "yoke", Set.of("createhorsepower:horse_gin"), 1.15f);
        var locale = load("/assets/createhorsepower/lang/en_us.json");
        assertTrue(locale.get(PREFIX + "harness.default").getAsString().contains("Normal output"));
        assertTrue(locale.get(PREFIX + "yoke.default").getAsString().contains("+15% worker RPM and SU"));
        assertTrue(locale.get(PREFIX + "datapack").getAsString().contains("defaults"));
    }

    @Test void helperKeysAreAvailableInBothEnglishLocales() throws Exception {
        var normal = load("/assets/createhorsepower/lang/en_us.json");
        var upsideDown = load("/assets/createhorsepower/lang/en_ud.json");
        for (var kind : AttachmentItemTooltip.Kind.values()) {
            var tooltip = new ArrayList<Component>();
            AttachmentItemTooltip.append(kind, tooltip);
            for (var line : tooltip) {
                String key = key(line);
                assertTrue(normal.has(key));
                assertTrue(upsideDown.has(key));
                assertFalse(normal.get(key).getAsString().isBlank());
                assertFalse(upsideDown.get(key).getAsString().isBlank());
            }
        }
    }

    private static void assertProfile(JsonObject profile, String mode, Set<String> machines, float multiplier) {
        assertEquals(mode, profile.get("mode").getAsString());
        var actualMachines = new java.util.HashSet<String>();
        profile.getAsJsonArray("machines").forEach(machine -> actualMachines.add(machine.getAsString()));
        assertEquals(machines, actualMachines);
        assertTrue(profile.get("consume_on_attach").getAsBoolean());
        assertTrue(profile.get("drop_on_detach").getAsBoolean());
        assertEquals(multiplier, profile.get("output_multiplier").getAsFloat(), .0001f);
    }

    private static String key(Component line) {
        return assertInstanceOf(TranslatableContents.class, line.getContents()).getKey();
    }

    private static JsonObject load(String path) throws Exception {
        try (var stream = AttachmentItemTooltipTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
