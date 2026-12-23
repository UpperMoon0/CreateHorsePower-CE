package net.steampn.createhorsepower.compat.kubejs;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.steampn.createhorsepower.content.stats.PathStats;

import java.util.Map;

public class PathProfilesKubeEvent extends PowerEvent {

    public void add(String blockId, Map<String, Object> properties) {
        ResourceLocation id = java.util.Objects.requireNonNull(ResourceLocation.tryParse(blockId));
        KubeJSProfileRegistry.registerPathBlock(id, parseProperties(properties));
    }

    private static PathStats parseProperties(Map<String, Object> properties) {
        for (String key : properties.keySet()) {
            if (!key.equals("speedMultiplier") && !key.equals("stressMultiplier")) {
                throw new IllegalArgumentException("Unknown path profile property: " + key);
            }
        }
        return PathStats.of(number(properties, "speedMultiplier"), number(properties, "stressMultiplier"));
    }

    private static float number(Map<String, Object> properties, String key) {
        if (!properties.containsKey(key)) return 1.0f;
        if (!(properties.get(key) instanceof Number number)) {
            throw new IllegalArgumentException(key + " must be a number");
        }
        return number.floatValue();
    }

    public void add(String blockId, PathStats stats) {
        KubeJSProfileRegistry.registerPathBlock(java.util.Objects.requireNonNull(ResourceLocation.tryParse(blockId)), stats);
    }

    public void addTag(String tagId, Map<String, Object> properties) {
        TagKey<Block> tag = TagKey.create(Registries.BLOCK, java.util.Objects.requireNonNull(ResourceLocation.tryParse(tagId)));
        KubeJSProfileRegistry.registerPathTag(tag, parseProperties(properties));
    }

    public void addTag(String tagId, PathStats stats) {
        TagKey<Block> tag = TagKey.create(Registries.BLOCK, java.util.Objects.requireNonNull(ResourceLocation.tryParse(tagId)));
        KubeJSProfileRegistry.registerPathTag(tag, stats);
    }
}
