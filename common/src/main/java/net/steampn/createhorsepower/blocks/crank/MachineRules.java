package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.*;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.steampn.createhorsepower.content.ProfileJson;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Mob;
import net.steampn.createhorsepower.CHPConstants;

/** Whole-file datapack replacement. Absent fields retain per-machine defaults. */
public record MachineRules(float radius, float speed, float torque, int slots, float health,
        boolean avoidFire, boolean dry, int shift, int rest, int feed, String food,
        float speedToStress, float healthToRpm, String comparator,
        int minimum, float retention, java.util.List<Float> weights, java.util.List<Trait> traits, float coverage,
        float fatigueStart, float fatigueMinStress) {
    /** Retains the previous public constructor; welfare stress reduction remains opt-in. */
    public MachineRules(float radius, float speed, float torque, int slots, float health,
            boolean avoidFire, boolean dry, int shift, int rest, int feed, String food,
            float speedToStress, float healthToRpm, String comparator,
            int minimum, float retention, java.util.List<Float> weights, java.util.List<Trait> traits, float coverage) {
        this(radius, speed, torque, slots, health, avoidFire, dry, shift, rest, feed, food,
                speedToStress, healthToRpm, comparator, minimum, retention, weights, traits, coverage,
                0.5f, 1f);
    }

    public record Trait(ResourceLocation id, float reference, float rpm, float stress, float efficiency, float workload,
                        float min, float max, boolean required) {
        /** Retains the previous public constructor; the new trait dimensions are neutral. */
        public Trait(ResourceLocation id, float reference, float rpm, float stress, float min, float max, boolean required) {
            this(id, reference, rpm, stress, 0f, 0f, min, max, required);
        }

        float factor(double value, float slope) {
            if (!Double.isFinite(value)) return required ? 0 : 1;
            return (float) Math.max(min, Math.min(max, 1 + slope * (value / reference - 1)));
        }
    }

    float weight(int slot, int rank) {
        return weights.get(slot) * (float) Math.pow(retention, rank);
    }

    private static final Set<String> FIELDS = Set.of("comparator", "food", "slots", "weights", "traits",
            "radius", "speed", "stress", "min_health", "avoid_fire", "require_dry", "work_ticks", "rest_ticks",
            "feed_ticks", "speed_to_stress", "health_to_rpm", "minimum", "retention", "coverage",
            "fatigue_start", "fatigue_min_stress");
    private static final Set<String> TRAIT_FIELDS = Set.of("attribute", "reference", "rpm", "stress", "efficiency",
            "workload", "min", "max", "required");

    private static volatile Pair current = new Pair(parse(false, new JsonObject()), parse(true, new JsonObject()));
    record Pair(MachineRules crank, MachineRules gin) {
        void publish() { current = this; }
    }
    public static MachineRules gin() { return current.gin; }
    public static MachineRules forMachine(boolean gin) { return gin ? current.gin : current.crank; }

    static MachineRules parse(boolean gin, JsonObject data) {
        for (String key : data.keySet())
            if (!FIELDS.contains(key)) throw new IllegalArgumentException("Unknown machine field " + key);
        String mode = ProfileJson.string(data, "comparator", "efficiency");
        if (!java.util.Set.of("efficiency", "workers", "working", "rpm", "rest").contains(mode))
            throw new IllegalArgumentException("Invalid comparator mode " + mode);
        var item = ResourceLocation.tryParse(ProfileJson.string(data, "food", "minecraft:wheat"));
        if (item == null || item.getPath().isEmpty() || item.toString().equals("minecraft:air"))
            throw new IllegalArgumentException("Invalid food ID");
        // Shared profiles may supply Gin settings on a Crank. Validate their
        // types before keeping the single slot and worker-defined radius.
        int slots = gin ? count(data, "slots", 4, 1, 4) : 1;
        if (!gin) {
            ProfileJson.integer(data, "slots", 1);
            if (data.has("radius")) ProfileJson.number(data.get("radius"), "radius");
        }
        var weights = new java.util.ArrayList<Float>();
        if (data.has("weights")) for (var value : data.getAsJsonArray("weights")) {
            float w = ProfileJson.number(value, "weights");
            if (!Float.isFinite(w) || w <= 0 || w > 8 || weights.size() >= 4)
                throw new IllegalArgumentException("Expected up to four positive weights <= 8");
            weights.add(gin ? w : 1f);
        }
        while (weights.size() < 4) weights.add(1f);
        var traits = new java.util.ArrayList<Trait>();
        if (data.has("traits")) for (var value : data.getAsJsonArray("traits")) {
            var t = value.getAsJsonObject();
            for (String key : t.keySet())
                if (!TRAIT_FIELDS.contains(key)) throw new IllegalArgumentException("Unknown trait field " + key);
            var id = ResourceLocation.tryParse(ProfileJson.string(t, "attribute", ""));
            if (id == null || id.getPath().isEmpty() || traits.size() >= 8) throw new IllegalArgumentException("Invalid attribute or too many traits");
            float min = number(t,"min",0.25f,0,1);
            traits.add(new Trait(id,number(t,"reference",1,0.00001f,1000000),
                    number(t,"rpm",0,-8,8),number(t,"stress",0,-8,8),
                    number(t,"efficiency",0,-8,8),number(t,"workload",0,-8,8),min,number(t,"max",2,1,8),
                    ProfileJson.bool(t, "required", false)));
        }
        return new MachineRules(gin ? number(data,"radius",4.5f,3,6) : 0,
                number(data,"speed",1,0.01f,8), number(data,"stress",gin ? 2.5f : 1,0.01f,32),
                slots, number(data,"min_health",0,0,1),
                ProfileJson.bool(data, "avoid_fire", false),
                ProfileJson.bool(data, "require_dry", false),
                count(data,"work_ticks",0,0,10000000), count(data,"rest_ticks",1200,1,10000000),
                count(data,"feed_ticks",0,0,10000000), item.toString(), number(data,"speed_to_stress",0,-4,4),
                number(data,"health_to_rpm",0,-4,4), mode,
                count(data,"minimum",1,1,slots),number(data,"retention",1,0.01f,1),
                java.util.List.copyOf(weights),java.util.List.copyOf(traits),number(data,"coverage",0,0,1),
                number(data,"fatigue_start",0.5f,0,0.99f),number(data,"fatigue_min_stress",1,0.01f,1));
    }

    private static int count(JsonObject data, String key, int fallback, int min, int max) {
        int count = ProfileJson.integer(data, key, fallback);
        if (count < min || count > max) throw new IllegalArgumentException(key + " must be in " + min + ".." + max);
        return count;
    }

    private static float number(JsonObject data, String key, float fallback, float min, float max) {
        float f = data.has(key) ? ProfileJson.number(data.get(key), key) : fallback;
        if (!Float.isFinite(f) || f < min || f > max) throw new IllegalArgumentException("Invalid " + key);
        return f;
    }

    enum WelfareReason {
        NONE(""), LOW_HEALTH("low health"), BURNING("burning"), WET("in water");
        final String description;
        WelfareReason(String description) { this.description = description; }
    }

    WelfareReason welfare(Mob mob) {
        return welfare(mob.getHealth(), mob.getMaxHealth(), mob.isOnFire(), mob.isInWater());
    }

    WelfareReason welfare(float current, float maximum, boolean burning, boolean wet) {
        if (current < health * maximum) return WelfareReason.LOW_HEALTH;
        if (avoidFire && burning) return WelfareReason.BURNING;
        if (dry && wet) return WelfareReason.WET;
        return WelfareReason.NONE;
    }

    boolean safe(Mob mob) {
        return welfare(mob) == WelfareReason.NONE;
    }

    public static final class Loader extends SimpleJsonResourceReloadListener {
        static final String DIRECTORY = "createhorsepower/machines";
        public Loader() { super(new Gson(), DIRECTORY); }
        @Override protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager manager, ProfilerFiller profiler) {
            decode(data).publish();
        }
        static Pair decode(Map<ResourceLocation, JsonElement> data) {
            for (var id : data.keySet()) {
                if (id.getNamespace().equals(CHPConstants.MODID)
                        && !id.getPath().equals("horse_crank") && !id.getPath().equals("horse_gin")) {
                    throw new IllegalStateException("Unknown machine rules " + id
                            + ". Expected horse_crank.json or horse_gin.json in " + DIRECTORY);
                }
            }
            return new Pair(read(data, false), read(data, true));
        }
        private static MachineRules read(Map<ResourceLocation, JsonElement> data, boolean gin) {
            var id = ResourceLocation.tryParse(CHPConstants.MODID + (gin ? ":horse_gin" : ":horse_crank"));
            try {
                return parse(gin, data.getOrDefault(id, new JsonObject()).getAsJsonObject());
            } catch (RuntimeException ex) {
                throw new IllegalStateException("Invalid machine rules " + id + ": " + ex.getMessage(), ex);
            }
        }
    }
}
