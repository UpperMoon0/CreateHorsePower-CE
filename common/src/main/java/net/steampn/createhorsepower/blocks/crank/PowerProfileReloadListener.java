package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.steampn.createhorsepower.content.attachment.AttachmentProfile;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileRegistry;
import net.steampn.createhorsepower.content.attachment.AttachmentProfileReloadListener;
import net.steampn.createhorsepower.content.stats.WorkerProfileRegistry;
import net.steampn.createhorsepower.content.stats.WorkerProfileReloadListener;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Validate all three directories before the reload barrier. A rejected profile must
 * never leave the server running new equipment costs against old worker rules. */
public final class PowerProfileReloadListener extends SimplePreparableReloadListener<PowerProfileReloadListener.Profiles> {
    private static final Gson GSON = new Gson();

    record Profiles(List<AttachmentProfile> attachments, MachineRules.Pair machines,
                    List<WorkerProfileRegistry.Entry> workers) {}

    @Override
    protected Profiles prepare(ResourceManager manager, ProfilerFiller profiler) {
        return decode(scan(manager, AttachmentProfileReloadListener.DIRECTORY),
                scan(manager, MachineRules.Loader.DIRECTORY), scan(manager, WorkerProfileReloadListener.DIRECTORY));
    }

    private static Map<ResourceLocation, JsonElement> scan(ResourceManager manager, String directory) {
        var data = new HashMap<ResourceLocation, JsonElement>();
        // Vanilla scanDirectory logs malformed resources and silently drops them.
        // Keep pack precedence, but reject the entire reload on any broken override.
        var files = FileToIdConverter.json(directory);
        for (var entry : files.listMatchingResources(manager).entrySet()) {
            var path = entry.getKey();
            var id = files.fileToId(path);
            try (var reader = new JsonReader(entry.getValue().openAsReader())) {
                var json = readValue(reader);
                if (reader.peek() != JsonToken.END_DOCUMENT)
                    throw new IllegalArgumentException("Unexpected trailing JSON");
                if (data.putIfAbsent(id, json) != null)
                    throw new IllegalArgumentException("Duplicate profile ID");
            } catch (IOException | RuntimeException ex) {
                throw new IllegalStateException("Cannot read Create Horse Power profile " + id
                        + " from " + path + ": " + ex.getMessage(), ex);
            }
        }
        return data;
    }

    // Gson's tree adapter silently replaces an earlier field with the last
    // value. Check names while the stream still contains both occurrences.
    private static JsonElement readValue(JsonReader reader) throws IOException {
        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
            var object = new JsonObject();
            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                if (object.has(name)) throw new IOException("Duplicate field " + reader.getPath());
                object.add(name, readValue(reader));
            }
            reader.endObject();
            return object;
        }
        if (reader.peek() == JsonToken.BEGIN_ARRAY) {
            var array = new JsonArray();
            reader.beginArray();
            while (reader.hasNext()) array.add(readValue(reader));
            reader.endArray();
            return array;
        }
        return GSON.getAdapter(JsonElement.class).read(reader);
    }

    static Profiles decode(Map<ResourceLocation, JsonElement> attachments,
                           Map<ResourceLocation, JsonElement> machines,
                           Map<ResourceLocation, JsonElement> workers) {
        return new Profiles(AttachmentProfileReloadListener.parseAll(attachments),
                MachineRules.Loader.decode(machines), WorkerProfileReloadListener.parseAll(workers));
    }

    @Override
    protected void apply(Profiles profiles, ResourceManager manager, ProfilerFiller profiler) {
        AttachmentProfileRegistry.replace(profiles.attachments());
        profiles.machines().publish();
        WorkerProfileRegistry.replace(profiles.workers());
    }
}
