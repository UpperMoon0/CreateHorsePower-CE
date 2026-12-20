package net.steampn.createhorsepower.content.stats;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Map;
import java.util.Optional;

/** Canonical built-in profiles shared by every supported loader. */
public final class BuiltinProfiles {
    private BuiltinProfiles() {}

    /**
     * Legacy output tier used by the 1.1 server config. The default stress
     * values are also the sentinel values that mean "keep the richer 1.2
     * species profile"; a changed value is an intentional pack balance override.
     */
    public enum WorkerTier {
        SMALL(128),
        MEDIUM(256),
        LARGE(512);

        private final int legacyDefaultStress;

        WorkerTier(int legacyDefaultStress) {
            this.legacyDefaultStress = legacyDefaultStress;
        }

        public int legacyDefaultStress() {
            return legacyDefaultStress;
        }
    }

    public static final WorkerStats SMALL = new WorkerStats(4.0f, 128.0f, 2.5f, 0.0f, 0.225f, 0.0f, 20.0f, false, false);
    public static final WorkerStats MEDIUM = new WorkerStats(4.0f, 256.0f, 2.5f, 0.0f, 0.225f, 0.0f, 20.0f, false, false);
    public static final WorkerStats LARGE = new WorkerStats(4.0f, 512.0f, 2.5f, 0.5f, 0.225f, 0.2f, 20.0f, false, false);

    public static final WorkerStats HORSE = new WorkerStats(5.0f, 600.0f, 2.5f, 0.75f, 0.225f, 0.25f, 22.0f, false, false);
    public static final WorkerStats DONKEY = new WorkerStats(4.0f, 650.0f, 2.5f, 0.50f, 0.175f, 0.30f, 20.0f, false, false);
    public static final WorkerStats MULE = new WorkerStats(4.5f, 700.0f, 2.5f, 0.60f, 0.200f, 0.35f, 24.0f, false, false);
    public static final WorkerStats CAMEL = new WorkerStats(4.0f, 750.0f, 2.5f, 0.40f, 0.090f, 0.40f, 32.0f, false, false);
    public static final WorkerStats LLAMA = new WorkerStats(3.5f, 350.0f, 2.5f, 0.30f, 0.175f, 0.20f, 20.0f, false, false);
    public static final WorkerStats COW = new WorkerStats(3.0f, 300.0f, 2.5f, 0.0f, 0.200f, 0.20f, 10.0f, false, false);
    public static final WorkerStats PIG = new WorkerStats(3.5f, 200.0f, 2.5f, 0.20f, 0.200f, 0.10f, 10.0f, false, false);
    public static final WorkerStats SHEEP = new WorkerStats(3.0f, 180.0f, 2.5f, 0.0f, 0.200f, 0.10f, 8.0f, false, false);
    public static final WorkerStats WOLF = new WorkerStats(4.0f, 150.0f, 2.5f, 0.0f, 0.300f, 0.0f, 20.0f, false, false);
    // Powered robotic draft animal, not a vanilla horse. Its fixed base speed/health
    // are not genetically variable and therefore do not receive animal-stat scaling.
    public static final WorkerStats BIONICS_OXHAULER = new WorkerStats(
            4.5f, 800.0f, 3.0f, 0.0f, 0.225f, 0.0f, 50.0f, false, false);

    public static final PathStats DIRT = PathStats.of(0.70f, 0.90f);
    public static final PathStats COARSE_DIRT = PathStats.of(0.75f, 0.90f);
    public static final PathStats GRAVEL = PathStats.of(1.10f, 1.00f);
    public static final PathStats MOSSY_STONE_BRICKS = PathStats.of(1.15f, 1.05f);
    public static final PathStats CRACKED_STONE_BRICKS = PathStats.of(1.10f, 1.00f);
    public static final PathStats ICE = PathStats.of(2.00f, 1.10f);

    private static final Map<EntityType<?>, WorkerStats> WORKERS = Map.ofEntries(
            Map.entry(EntityType.HORSE, HORSE), Map.entry(EntityType.DONKEY, DONKEY),
            Map.entry(EntityType.MULE, MULE), Map.entry(EntityType.CAMEL, CAMEL),
            Map.entry(EntityType.LLAMA, LLAMA), Map.entry(EntityType.TRADER_LLAMA, LLAMA),
            Map.entry(EntityType.COW, COW), Map.entry(EntityType.PIG, PIG),
            Map.entry(EntityType.SHEEP, SHEEP), Map.entry(EntityType.WOLF, WOLF));

    private static final Map<EntityType<?>, WorkerTier> WORKER_TIERS = Map.ofEntries(
            Map.entry(EntityType.HORSE, WorkerTier.LARGE), Map.entry(EntityType.DONKEY, WorkerTier.LARGE),
            Map.entry(EntityType.MULE, WorkerTier.LARGE), Map.entry(EntityType.CAMEL, WorkerTier.LARGE),
            Map.entry(EntityType.LLAMA, WorkerTier.MEDIUM), Map.entry(EntityType.TRADER_LLAMA, WorkerTier.MEDIUM),
            Map.entry(EntityType.COW, WorkerTier.MEDIUM), Map.entry(EntityType.PIG, WorkerTier.MEDIUM),
            Map.entry(EntityType.SHEEP, WorkerTier.MEDIUM), Map.entry(EntityType.WOLF, WorkerTier.SMALL));

    // Optional compatibility by registry ID keeps TFC completely absent from
    // CHP's compile/runtime dependency graph. TFC 1.20.x and 1.21.x register
    // horse, donkey and mule under these stable IDs.
    private static final Map<String, WorkerStats> OPTIONAL_WORKERS = Map.ofEntries(
            Map.entry("dragnlivestock:o_horse", HORSE),
            Map.entry("dragnlivestock:o_cow", COW),
            Map.entry("tfc:horse", HORSE),
            Map.entry("tfc:donkey", DONKEY),
            Map.entry("tfc:mule", MULE),
            Map.entry("tfc:cow", COW),
            Map.entry("tfc:pig", PIG),
            Map.entry("tfc:sheep", SHEEP),
            // TFC 1.21.x camel variants extend vanilla Camel through AbstractCamel.
            Map.entry("tfc:dromedary_camel", CAMEL),
            Map.entry("tfc:bactrian_camel", CAMEL),
            Map.entry("createbionics:replete", BIONICS_OXHAULER),
            Map.entry("createbionics:oxhauler", BIONICS_OXHAULER));

    private static final Map<String, WorkerTier> OPTIONAL_WORKER_TIERS = Map.ofEntries(
            Map.entry("dragnlivestock:o_horse", WorkerTier.LARGE),
            Map.entry("dragnlivestock:o_cow", WorkerTier.MEDIUM),
            Map.entry("tfc:horse", WorkerTier.LARGE),
            Map.entry("tfc:donkey", WorkerTier.LARGE),
            Map.entry("tfc:mule", WorkerTier.LARGE),
            Map.entry("tfc:cow", WorkerTier.MEDIUM),
            Map.entry("tfc:pig", WorkerTier.MEDIUM),
            Map.entry("tfc:sheep", WorkerTier.MEDIUM),
            Map.entry("tfc:dromedary_camel", WorkerTier.LARGE),
            Map.entry("tfc:bactrian_camel", WorkerTier.LARGE),
            Map.entry("createbionics:replete", WorkerTier.LARGE),
            Map.entry("createbionics:oxhauler", WorkerTier.LARGE));

    private static final Map<Block, PathStats> PATHS = Map.ofEntries(
            Map.entry(Blocks.DIRT_PATH, PathStats.NORMAL), Map.entry(Blocks.DIRT, DIRT), Map.entry(Blocks.GRASS_BLOCK, DIRT),
            Map.entry(Blocks.COARSE_DIRT, COARSE_DIRT), Map.entry(Blocks.GRAVEL, GRAVEL),
            Map.entry(Blocks.STONE_BRICKS, PathStats.GREAT), Map.entry(Blocks.MOSSY_STONE_BRICKS, MOSSY_STONE_BRICKS),
            Map.entry(Blocks.CRACKED_STONE_BRICKS, CRACKED_STONE_BRICKS), Map.entry(Blocks.COBBLESTONE, PathStats.NORMAL),
            Map.entry(Blocks.MOSSY_COBBLESTONE, PathStats.NORMAL), Map.entry(Blocks.POLISHED_ANDESITE, PathStats.GREAT),
            Map.entry(Blocks.POLISHED_DIORITE, PathStats.GREAT), Map.entry(Blocks.POLISHED_GRANITE, PathStats.GREAT),
            Map.entry(Blocks.POLISHED_DEEPSLATE, PathStats.GREAT), Map.entry(Blocks.SMOOTH_STONE, PathStats.GREAT),
            Map.entry(Blocks.ICE, ICE), Map.entry(Blocks.PACKED_ICE, ICE), Map.entry(Blocks.BLUE_ICE, ICE));

    public static Optional<WorkerStats> worker(EntityType<?> type) {
        WorkerStats exact = WORKERS.get(type);
        if (exact != null) {
            return Optional.of(exact);
        }
        String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        return optionalWorker(id);
    }

    public static Optional<WorkerTier> workerTier(EntityType<?> type) {
        WorkerTier exact = WORKER_TIERS.get(type);
        if (exact != null) {
            return Optional.of(exact);
        }
        String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        return net.steampn.createhorsepower.compat.IcyBetterHorses.isBreed(id)
                ? Optional.of(WorkerTier.LARGE) : Optional.ofNullable(OPTIONAL_WORKER_TIERS.get(id));
    }

    static Optional<WorkerStats> optionalWorker(String entityId) {
        return net.steampn.createhorsepower.compat.IcyBetterHorses.isBreed(entityId)
                ? Optional.of(HORSE) : Optional.ofNullable(OPTIONAL_WORKERS.get(entityId));
    }

    public static Optional<PathStats> path(Block block) {
        PathStats exact = PATHS.get(block);
        if (exact != null) {
            return Optional.of(exact);
        }
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString();
        return optionalPath(id);
    }

    /**
     * TFC generates families of soil/rock blocks under stable registry path
     * prefixes (for example tfc:grass/alfisol and tfc:rock/gravel/basalt).
     * Prefix matching covers every rock/soil variant without a compile-time TFC dependency.
     */
    static Optional<PathStats> optionalPath(String blockId) {
        if (blockId == null || !blockId.startsWith("tfc:")) {
            return Optional.empty();
        }
        if (blockId.startsWith("tfc:grass/")
                || blockId.startsWith("tfc:dirt/")
                || blockId.startsWith("tfc:clay_grass/")
                || blockId.startsWith("tfc:clay/")) {
            return Optional.of(DIRT);
        }
        if (blockId.startsWith("tfc:rock/gravel/")) {
            return Optional.of(GRAVEL);
        }
        if (blockId.startsWith("tfc:rock/cobble/")
                || blockId.startsWith("tfc:rock/mossy_cobble/")) {
            return Optional.of(PathStats.NORMAL);
        }
        if (blockId.startsWith("tfc:rock/smooth/")
                || blockId.startsWith("tfc:rock/bricks/")
                || blockId.startsWith("tfc:rock/mossy_bricks/")) {
            return Optional.of(PathStats.GREAT);
        }
        return Optional.empty();
    }
}
