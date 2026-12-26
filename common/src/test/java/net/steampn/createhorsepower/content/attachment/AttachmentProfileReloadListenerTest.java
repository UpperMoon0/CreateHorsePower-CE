package net.steampn.createhorsepower.content.attachment;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AttachmentProfileReloadListenerTest {

    @Test void rejectsCoercedFieldsAndInvalidPriorities() {
        for (String fields : List.of("items:['minecraft:lead'],consume_on_attach:'yes'",
                "items:['minecraft:lead'],drop_on_detach:1",
                "items:['minecraft:lead'],max_working_radius:'3'",
                "items:['minecraft:lead'],priority:1.5",
                "items:['minecraft:lead'],priority:2147483648")) {
            var error = assertThrows(IllegalStateException.class, () -> parseAll("example:broken", "{" + fields + "}"), fields);
            assertTrue(error.getMessage().contains("example:broken"));
        }
    }

    @Test void selectorsRequireFlatArraysOfResourceIdStrings() {
        for (String key : List.of("items", "item_tags", "workers", "worker_tags", "machines")) {
            String prefix = key.equals("items") ? "{" : "{items:['minecraft:lead'],";
            var scalar = assertThrows(IllegalStateException.class,
                    () -> parseAll("example:broken", prefix + key + ":'minecraft:lead'}"));
            assertTrue(scalar.getMessage().contains(key + " must be an array"));
            for (String value : List.of("['minecraft:lead']", "null", "false", "4", "{}", "'bad id'")) {
                String json = prefix + key + ":['minecraft:saddle'," + value + "]}";
                var error = assertThrows(IllegalStateException.class, () -> parseAll("example:broken", json), json);
                assertTrue(error.getMessage().contains("example:broken"));
                assertTrue(error.getMessage().contains(key + "[1]"), error.getMessage());
            }
        }
    }

    @AfterEach
    void clearRegistry() {
        AttachmentProfileRegistry.replace(List.of());
    }

    @Test
    void omittedFieldsUseDocumentedDefaults() {
        AttachmentProfile profile = parse("example:minimal", """
                {"items":["minecraft:lead"]}
                """);
        assertEquals(0, profile.priority());
        assertEquals(AttachmentMode.VANILLA_LEASH, profile.mode());
        assertEquals(6.0f, profile.maxWorkingRadius());
        assertFalse(profile.consumeOnAttach());
        assertTrue(profile.dropOnDetach());
        assertEquals(1.0f, profile.outputMultiplier());
        assertEquals(1.0f, profile.rpmMultiplier());
        assertEquals(1.0f, profile.stressMultiplier());
        assertTrue(profile.workers().isEmpty());
        assertTrue(profile.workerTags().isEmpty());
        assertTrue(profile.machines().isEmpty());
    }

    @Test
    void exactAndTagSelectorsAndAllModesParse() {
        for (AttachmentMode mode : AttachmentMode.values()) {
            AttachmentProfile profile = parse("example:" + mode.serializedName(), """
                    {
                      "priority": 7,
                      "items": ["minecraft:saddle"],
                      "item_tags": ["createhorsepower:attachment_items"],
                      "mode": "%s",
                      "max_working_radius": 4.5,
                      "workers": ["minecraft:horse"],
                      "worker_tags": ["createhorsepower:workers_large"],
                      "machines": ["createhorsepower:horse_crank"],
                      "consume_on_attach": true,
                      "drop_on_detach": false,
                      "output_multiplier": 1.25
                    }
                    """.formatted(mode.serializedName()));
            assertEquals(mode, profile.mode());
            assertTrue(profile.items().contains(ResourceLocation.parse("minecraft:saddle")));
            assertTrue(profile.itemTags().contains(ResourceLocation.parse("createhorsepower:attachment_items")));
            assertTrue(profile.workers().contains(ResourceLocation.parse("minecraft:horse")));
            assertTrue(profile.workerTags().contains(ResourceLocation.parse("createhorsepower:workers_large")));
            assertTrue(profile.machines().contains(ResourceLocation.parse("createhorsepower:horse_crank")));
            assertEquals(4.5f, profile.maxWorkingRadius());
            assertTrue(profile.consumeOnAttach());
            assertFalse(profile.dropOnDetach());
            assertEquals(1.25f, profile.outputMultiplier());
            assertEquals(1.25f, profile.rpmMultiplier());
            assertEquals(1.25f, profile.stressMultiplier());
        }
    }

    @Test
    void independentChannelsOverrideOnlyTheirOwnLegacyDefault() {
        var stress = parse("example:stress", "{\"items\":[\"minecraft:lead\"],\"stress_multiplier\":1.10}");
        assertEquals(1f, stress.rpmMultiplier());
        assertEquals(1.10f, stress.stressMultiplier());
        var both = parse("example:both", "{\"items\":[\"minecraft:lead\"],\"output_multiplier\":1.5,\"rpm_multiplier\":0.9}");
        assertEquals(0.9f, both.rpmMultiplier());
        assertEquals(1.5f, both.stressMultiplier());
        var split = parse("example:split", "{\"items\":[\"minecraft:lead\"],\"output_multiplier\":1.5,\"rpm_multiplier\":1.0,\"stress_multiplier\":1.10}");
        assertEquals(1f, split.rpmMultiplier());
        assertEquals(1.10f, split.stressMultiplier());
    }

    @Test
    void invalidIndependentFactorsFailTheReloadBoundary() {
        for (String value : List.of("0", "-1", "1e100", "\"1.1\"", "null")) {
            String json = "{\"items\":[\"minecraft:lead\"],\"stress_multiplier\":" + value + "}";
            assertThrows(IllegalStateException.class, () -> parseAll("example:bad_stress", json));
            assertThrows(IllegalStateException.class, () -> parseAll("example:bad_rpm", json.replace("stress_multiplier", "rpm_multiplier")));
        }
    }

    @Test
    void malformedIdsTypesAndModesFailTheReloadBoundary() {
        assertThrows(IllegalStateException.class, () -> parseAll("example:bad_id", """
                {"items":["not_namespaced"]}
                """));
        assertThrows(IllegalStateException.class, () -> parseAll("example:bad_type", """
                {"items":"minecraft:lead"}
                """));
        assertThrows(IllegalStateException.class, () -> parseAll("example:bad_mode", """
                {"items":["minecraft:lead"],"mode":"rope_magic"}
                """));
        assertThrows(IllegalStateException.class, () -> parseAll("example:bad_radius", """
                {"items":["minecraft:lead"],"max_working_radius":6.01}
                """));
        assertThrows(IllegalStateException.class, () -> parseAll("example:unknown_field", """
                {"items":["minecraft:lead"],"movementRadius":2.0}
                """));
    }

    @Test
    void parsedJsonActuallyFlowsIntoRuntimeResolution() {
        List<AttachmentProfile> loaded = parseAll("example:saddle_harness", """
                {
                  "items":["minecraft:saddle"],
                  "mode":"harness",
                  "priority":50,
                  "consume_on_attach":true,
                  "output_multiplier":1.5
                }
                """);
        AttachmentProfileRegistry.replace(loaded);

        AttachmentProfile resolved = AttachmentProfileRegistry.byId("example:saddle_harness").orElseThrow();
        assertEquals(ResourceLocation.parse("example:saddle_harness"), resolved.id());
        assertEquals(AttachmentMode.HARNESS, resolved.mode());
        assertTrue(resolved.consumeOnAttach());
        assertEquals(1.5f, resolved.outputMultiplier());
    }

    private static AttachmentProfile parse(String id, String json) {
        return AttachmentProfileReloadListener.decode(
                ResourceLocation.parse(id), JsonParser.parseString(json).getAsJsonObject());
    }

    private static List<AttachmentProfile> parseAll(String id, String json) {
        Map<ResourceLocation, JsonElement> objects = Map.of(
                ResourceLocation.parse(id), JsonParser.parseString(json));
        return AttachmentProfileReloadListener.parseAll(objects);
    }
}
