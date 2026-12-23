package net.steampn.createhorsepower.compat.kubejs;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.steampn.createhorsepower.content.stats.PathStats;

import java.util.Map;

public class PathProfilesKubeEvent extends PowerEvent {

    public void add(String blockId, Object profile) {
        ResourceLocation id = java.util.Objects.requireNonNull(ResourceLocation.tryParse(blockId));
        KubeJSProfileRegistry.registerPathBlock(id, parseProfile(profile));
    }

    // One entry point avoids Rhino's record coercion of JavaScript object literals.
    private static PathStats parseProfile(Object profile) {
        if (profile instanceof PathStats stats) return stats;
        if (!(profile instanceof Map<?, ?> properties)) {
            throw new IllegalArgumentException("path profile must be an object or PathStats");
        }
        for (Object key : properties.keySet()) {
            if (!key.equals("speedMultiplier") && !key.equals("stressMultiplier")) {
                throw new IllegalArgumentException("Unknown path profile property: " + key);
            }
        }
        return PathStats.of(number(properties, "speedMultiplier"), number(properties, "stressMultiplier"));
    }

    private static float number(Map<?, ?> properties, String key) {
        if (!properties.containsKey(key)) return 1.0f;
        if (!(properties.get(key) instanceof Number number)) {
            throw new IllegalArgumentException(key + " must be a number");
        }
        return number.floatValue();
    }

    public void addTag(String tagId, Object profile) {
        TagKey<Block> tag = TagKey.create(Registries.BLOCK, java.util.Objects.requireNonNull(ResourceLocation.tryParse(tagId)));
        KubeJSProfileRegistry.registerPathTag(tag, parseProfile(profile));
    }
}
