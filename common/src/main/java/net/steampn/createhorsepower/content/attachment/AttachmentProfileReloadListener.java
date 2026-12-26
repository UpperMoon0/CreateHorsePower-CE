package net.steampn.createhorsepower.content.attachment;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.steampn.createhorsepower.content.ProfileJson;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Server-data reload listener for namespaced createhorsepower/attachment_profiles JSON resources. */
public final class AttachmentProfileReloadListener extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "createhorsepower/attachment_profiles";
    private static final Gson GSON = new Gson();
    private static final Set<String> ALLOWED_KEYS = Set.of(
            "priority", "items", "item_tags", "mode", "max_working_radius",
            "workers", "worker_tags", "machines", "consume_on_attach", "drop_on_detach", "output_multiplier", "rpm_multiplier", "stress_multiplier", "durability_work_ticks"
    );

    public AttachmentProfileReloadListener() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
        AttachmentProfileRegistry.replace(parseAll(objects));
    }

    public static List<AttachmentProfile> parseAll(Map<ResourceLocation, JsonElement> objects) {
        List<AttachmentProfile> loaded = new ArrayList<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            try {
                loaded.add(decode(entry.getKey(), entry.getValue().getAsJsonObject()));
            } catch (RuntimeException ex) {
                throw new IllegalStateException("Invalid Create Horse Power attachment profile " + entry.getKey() + ": " + ex.getMessage(), ex);
            }
        }
        return List.copyOf(loaded);
    }

    public static AttachmentProfile decode(ResourceLocation id, JsonObject json) {
        rejectUnknownKeys(json, ALLOWED_KEYS, "attachment profile");
        int priority = ProfileJson.integer(json, "priority", 0);
        Set<ResourceLocation> items = ids(json, "items");
        Set<ResourceLocation> itemTags = ids(json, "item_tags");
        AttachmentMode mode = AttachmentMode.parse(ProfileJson.string(json, "mode", "vanilla_leash"));
        float radius = factor(json, "max_working_radius", 6.0f);
        Set<ResourceLocation> workers = ids(json, "workers");
        Set<ResourceLocation> workerTags = ids(json, "worker_tags");
        Set<ResourceLocation> machines = ids(json, "machines");
        boolean consume = ProfileJson.bool(json, "consume_on_attach", false);
        boolean drop = ProfileJson.bool(json, "drop_on_detach", true);
        float output = factor(json, "output_multiplier", 1.0f);
        // Each independent channel replaces (not compounds) the legacy shared default.
        float rpm = factor(json, "rpm_multiplier", output);
        float stress = factor(json, "stress_multiplier", output);
        int durability = ProfileJson.integer(json, "durability_work_ticks", 0);
        return new AttachmentProfile(id, priority, items, itemTags, mode, radius, workers, workerTags, machines, consume, drop, output, durability, rpm, stress);
    }


    private static float factor(JsonObject json, String key, float fallback) {
        return json.has(key) ? ProfileJson.number(json.get(key), key) : fallback;
    }

    private static void rejectUnknownKeys(JsonObject json, Set<String> allowed, String context) {
        for (String key : json.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException(context + " has unknown field '" + key + "'");
            }
        }
    }

    private static Set<ResourceLocation> ids(JsonObject json, String key) {
        if (!json.has(key)) return Set.of();
        if (!json.get(key).isJsonArray())
            throw new IllegalArgumentException(key + " must be an array of resource IDs");
        JsonArray array = json.getAsJsonArray(key);
        LinkedHashSet<ResourceLocation> result = new LinkedHashSet<>();
        for (int i = 0; i < array.size(); i++) {
            JsonElement element = array.get(i);
            String field = key + "[" + i + "]";
            if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString())
                throw new IllegalArgumentException(field + " must be a resource ID string");
            result.add(parseId(field, element.getAsString()));
        }
        return Set.copyOf(result);
    }

    private static ResourceLocation parseId(String field, String value) {
        int colon = value.indexOf(':');
        if (colon <= 0 || colon == value.length() - 1) {
            throw new IllegalArgumentException(field + " must be namespace:path, got " + value);
        }
        ResourceLocation parsed = ResourceLocation.tryParse(value);
        if (parsed == null) {
            throw new IllegalArgumentException(field + " has invalid resource ID " + value);
        }
        return parsed;
    }
}
