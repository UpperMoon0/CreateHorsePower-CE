package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.stats.WorkerProfileRegistry;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class PowerProfileReloadListenerTest {
    private static final ResourceLocation GIN = ResourceLocation.tryParse("createhorsepower:horse_gin");
    private static final ResourceLocation PROFILE = ResourceLocation.tryParse("example:profile");
    private static final ResourceLocation COW = ResourceLocation.tryParse("minecraft:cow");

    private static Map<ResourceLocation, JsonElement> profile(String json) {
        return Map.of(PROFILE, JsonParser.parseString(json));
    }

    private record SingleResource(ResourceLocation path, Resource resource) implements ResourceManager {
        @Override public Set<String> getNamespaces() { return Set.of(path.getNamespace()); }
        @Override public Optional<Resource> getResource(ResourceLocation id) {
            return path.equals(id) ? Optional.of(resource) : Optional.empty();
        }
        @Override public List<Resource> getResourceStack(ResourceLocation id) {
            return getResource(id).stream().toList();
        }
        @Override public Map<ResourceLocation, Resource> listResources(String directory, Predicate<ResourceLocation> filter) {
            return path.getPath().startsWith(directory + "/") && filter.test(path) ? Map.of(path, resource) : Map.of();
        }
        @Override public Map<ResourceLocation, List<Resource>> listResourceStacks(String directory, Predicate<ResourceLocation> filter) {
            return listResources(directory, filter).isEmpty() ? Map.of() : Map.of(path, List.of(resource));
        }
        @Override public Stream<PackResources> listPacks() { return Stream.empty(); }
    }

    @Test void prepareRejectsBrokenOverridesInsteadOfDroppingThem() {
        var loader = new PowerProfileReloadListener();
        var path = ResourceLocation.tryParse("example:createhorsepower/worker_profiles/profile.json");
        var valid = "{\"entity\":\"minecraft:cow\",\"rpm\":3}";
        var prepared = loader.prepare(new SingleResource(path, jsonResource(valid)), null);
        assertEquals(PROFILE, prepared.workers().get(0).id());
        for (var broken : List.of(jsonResource("{\"entity\":"), jsonResource(valid + " {}"),
                new Resource(null, () -> { throw new IOException("unreadable"); }))) {
            var error = assertThrows(IllegalStateException.class,
                    () -> loader.prepare(new SingleResource(path, broken), null));
            assertTrue(error.getMessage().contains(path.toString()));
            assertTrue(error.getMessage().contains(PROFILE.toString()));
        }
    }

    @Test void rejectsDuplicateKeysAndMisspelledMachineFiles() {
        var loader = new PowerProfileReloadListener();
        var dir = "createhorsepower:createhorsepower/machines/";
        var gin = ResourceLocation.tryParse(dir + "horse_gin.json");
        for (var duplicate : List.of("{\"slots\":99,\"slots\":2}", "{\"x\":[{\"v\":1,\"v\":2}]}")) {
            var error = assertThrows(IllegalStateException.class,
                    () -> loader.prepare(new SingleResource(gin, jsonResource(duplicate)), null));
            assertTrue(error.getMessage().contains("Duplicate field"));
        }
        var typo = ResourceLocation.tryParse(dir + "horse_gni.json");
        var error = assertThrows(IllegalStateException.class,
                () -> loader.prepare(new SingleResource(typo, jsonResource("{}")), null));
        assertTrue(error.getMessage().contains("createhorsepower:horse_gni"));
    }

    private static Resource jsonResource(String json) {
        return new Resource(null, () -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test void onlyPublishAfterAllThreeDirectoriesValidate() {
        var loader = new PowerProfileReloadListener();
        var previous = new MachineRules.Pair(MachineRules.forMachine(false), MachineRules.gin());
        var previousAttachments = AttachmentProfileRegistry.all();
        try {
            var original = PowerProfileReloadListener.decode(profile("{items:['minecraft:lead']}"),
                    Map.of(GIN, JsonParser.parseString("{slots:2}")), profile("{entity:'minecraft:cow',rpm:3}"));
            loader.apply(original, null, null);
            var attachments = profile("{items:['minecraft:saddle'],consume_on_attach:true}");
            Map<ResourceLocation, JsonElement> machines = Map.of(GIN, JsonParser.parseString("{slots:4}"));
            var invalid = assertThrows(IllegalStateException.class, () -> PowerProfileReloadListener.decode(
                    attachments, machines, profile("{entity:'minecraft:cow',rpm:'fast'}")));
            assertTrue(invalid.getMessage().contains("example:profile"));
            assertOriginal();
            var valid = PowerProfileReloadListener.decode(attachments, machines, profile("{entity:'minecraft:cow',rpm:8}"));
            assertOriginal();
            loader.apply(valid, null, null);
            assertTrue(AttachmentProfileRegistry.byId(PROFILE.toString()).orElseThrow().consumeOnAttach());
            assertEquals(4, MachineRules.gin().slots());
            assertEquals(8f, WorkerProfileRegistry.get(COW).orElseThrow().baseRpm());
        } finally {
            previous.publish();
            AttachmentProfileRegistry.replace(previousAttachments);
            WorkerProfileRegistry.clear();
        }
    }

    private static void assertOriginal() {
        assertFalse(AttachmentProfileRegistry.byId(PROFILE.toString()).orElseThrow().consumeOnAttach());
        assertEquals(2, MachineRules.gin().slots());
        assertEquals(3f, WorkerProfileRegistry.get(COW).orElseThrow().baseRpm());
    }
}
