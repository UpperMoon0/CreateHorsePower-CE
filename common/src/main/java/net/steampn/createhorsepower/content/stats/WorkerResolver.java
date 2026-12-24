package net.steampn.createhorsepower.content.stats;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.steampn.createhorsepower.compat.kubejs.KubeJSProfileRegistry;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.platform.CHPConfig;
import net.steampn.createhorsepower.utils.CHPTags;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public class WorkerResolver {

    // 1.20.1 EntityTypeTags has no UNDEAD constant; reference the vanilla tag id directly.
    private static net.minecraft.tags.TagKey<EntityType<?>> undeadTag() {
        return net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,
                CHPApi.id("minecraft", "undead"));
    }

    public record ResolvedWorker(
            WorkerStats baseStats,
            float effectiveRpm,
            float effectiveStressCapacity,
            float speedBonusPercent,
            float healthBonusPercent,
            boolean isValid,
            String source,
            String machineId,
            boolean machineOverrideApplied
    ) {
        public ResolvedWorker(WorkerStats baseStats, float effectiveRpm, float effectiveStressCapacity,
                              float speedBonusPercent, float healthBonusPercent, boolean isValid) {
            this(baseStats, effectiveRpm, effectiveStressCapacity, speedBonusPercent, healthBonusPercent,
                    isValid, "unknown", "createhorsepower:horse_crank", false);
        }

        public static final ResolvedWorker INVALID = new ResolvedWorker(WorkerStats.DEFAULT, 0.0f, 0.0f,
                0.0f, 0.0f, false, "none", "createhorsepower:horse_crank", false);
    }

    record SelectedProfile(WorkerStats stats, String source) {}

    private static Optional<BuiltinProfiles.WorkerTier> legacyTier(EntityType<?> type) {
        CHPConfig config = CHPApi.config();
        String entityKey = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();

        // Explicit legacy lists are packmaker intent and therefore outrank CE's
        // built-in tags/default classification. This matters for packs such as
        // TFG, which deliberately classifies TFC donkey/pig/sheep differently.
        if (config.smallCreatures().contains(entityKey)) {
            return Optional.of(BuiltinProfiles.WorkerTier.SMALL);
        }
        if (config.mediumCreatures().contains(entityKey)) {
            return Optional.of(BuiltinProfiles.WorkerTier.MEDIUM);
        }
        if (config.largeCreatures().contains(entityKey)) {
            return Optional.of(BuiltinProfiles.WorkerTier.LARGE);
        }

        if (type.is(CHPTags.Entities.WORKERS_SMALL) || type.is(CHPTags.Entities.SMALL_WORKER_TAG)) {
            return Optional.of(BuiltinProfiles.WorkerTier.SMALL);
        }
        if (type.is(CHPTags.Entities.WORKERS_MEDIUM) || type.is(CHPTags.Entities.MEDIUM_WORKER_TAG)) {
            return Optional.of(BuiltinProfiles.WorkerTier.MEDIUM);
        }
        if (type.is(CHPTags.Entities.WORKERS_LARGE) || type.is(CHPTags.Entities.LARGE_WORKER_TAG)) {
            return Optional.of(BuiltinProfiles.WorkerTier.LARGE);
        }

        return BuiltinProfiles.workerTier(type);
    }

    private static WorkerStats applyLegacyOutputOverrides(EntityType<?> type, WorkerStats profile) {
        Optional<BuiltinProfiles.WorkerTier> tier = legacyTier(type);
        if (tier.isEmpty()) {
            return profile;
        }
        return createLegacyAwareProfile(profile, tier.get());
    }

    private static WorkerStats createLegacyAwareProfile(WorkerStats profile, BuiltinProfiles.WorkerTier tier) {
        CHPConfig config = CHPApi.config();
        return LegacyOutputBalance.apply(
                profile,
                tier,
                config.baseCreatureRpm(),
                config.smallCreatureStress(),
                config.mediumCreatureStress(),
                config.largeCreatureStress()
        );
    }

    private static WorkerStats createLegacyProfile(BuiltinProfiles.WorkerTier tier) {
        CHPConfig config = CHPApi.config();
        return LegacyOutputBalance.legacyProfile(
                tier,
                config.baseCreatureRpm(),
                config.smallCreatureStress(),
                config.mediumCreatureStress(),
                config.largeCreatureStress()
        );
    }

    static Optional<SelectedProfile> selectPackStats(
            net.minecraft.resources.ResourceLocation entityId,
            Optional<WorkerStats> platformStats
    ) {
        Optional<WorkerStats> kjsStats = KubeJSProfileRegistry.getWorker(entityId);
        if (kjsStats.isPresent()) return Optional.of(new SelectedProfile(kjsStats.get(), "kubejs"));

        Optional<WorkerStats> datapackStats = WorkerProfileRegistry.get(entityId);
        if (datapackStats.isPresent()) return Optional.of(new SelectedProfile(datapackStats.get(), "datapack_json"));

        if (platformStats.isPresent()) return Optional.of(new SelectedProfile(platformStats.get(), "platform_data"));
        return Optional.empty();
    }

    private static Optional<SelectedProfile> selectBaseStats(EntityType<?> type) {
        var entityId = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
        Optional<SelectedProfile> packStats = selectPackStats(entityId, CHPApi.config().lookupWorkerStats(type));
        if (packStats.isPresent()) return packStats;

        Optional<WorkerStats> builtinStats = BuiltinProfiles.worker(type);
        if (builtinStats.isPresent()) return Optional.of(new SelectedProfile(applyLegacyOutputOverrides(type, builtinStats.get()), "builtin"));

        String entityKey = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        if (CHPApi.config().smallCreatures().contains(entityKey)) return Optional.of(new SelectedProfile(createLegacyProfile(BuiltinProfiles.WorkerTier.SMALL), "legacy_config"));
        if (CHPApi.config().mediumCreatures().contains(entityKey)) return Optional.of(new SelectedProfile(createLegacyProfile(BuiltinProfiles.WorkerTier.MEDIUM), "legacy_config"));
        if (CHPApi.config().largeCreatures().contains(entityKey)) return Optional.of(new SelectedProfile(createLegacyProfile(BuiltinProfiles.WorkerTier.LARGE), "legacy_config"));
        if (type.is(CHPTags.Entities.WORKERS_SMALL) || type.is(CHPTags.Entities.SMALL_WORKER_TAG)) return Optional.of(new SelectedProfile(createLegacyProfile(BuiltinProfiles.WorkerTier.SMALL), "worker_tag"));
        if (type.is(CHPTags.Entities.WORKERS_MEDIUM) || type.is(CHPTags.Entities.MEDIUM_WORKER_TAG)) return Optional.of(new SelectedProfile(createLegacyProfile(BuiltinProfiles.WorkerTier.MEDIUM), "worker_tag"));
        if (type.is(CHPTags.Entities.WORKERS_LARGE) || type.is(CHPTags.Entities.LARGE_WORKER_TAG)) return Optional.of(new SelectedProfile(createLegacyProfile(BuiltinProfiles.WorkerTier.LARGE), "worker_tag"));
        return Optional.empty();
    }
    public static Optional<WorkerStats> getBaseStats(EntityType<?> type) {
        var entityId = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
        Optional<SelectedProfile> packStats = selectPackStats(entityId, CHPApi.config().lookupWorkerStats(type));
        if (packStats.isPresent()) {
            return Optional.of(packStats.get().stats());
        }

        Optional<WorkerStats> builtinStats = BuiltinProfiles.worker(type);
        if (builtinStats.isPresent()) {
            return Optional.of(applyLegacyOutputOverrides(type, builtinStats.get()));
        }

        // Explicit legacy lists also outrank generic CE tags, allowing a pack to
        // deliberately reclassify a tagged worker without needing a Data Map.
        String entityKey = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        if (CHPApi.config().smallCreatures().contains(entityKey)) {
            return Optional.of(createLegacyProfile(BuiltinProfiles.WorkerTier.SMALL));
        }
        if (CHPApi.config().mediumCreatures().contains(entityKey)) {
            return Optional.of(createLegacyProfile(BuiltinProfiles.WorkerTier.MEDIUM));
        }
        if (CHPApi.config().largeCreatures().contains(entityKey)) {
            return Optional.of(createLegacyProfile(BuiltinProfiles.WorkerTier.LARGE));
        }

        // Fallback to worker tags with the same legacy-aware output semantics.
        if (type.is(CHPTags.Entities.WORKERS_SMALL) || type.is(CHPTags.Entities.SMALL_WORKER_TAG)) {
            return Optional.of(createLegacyProfile(BuiltinProfiles.WorkerTier.SMALL));
        }
        if (type.is(CHPTags.Entities.WORKERS_MEDIUM) || type.is(CHPTags.Entities.MEDIUM_WORKER_TAG)) {
            return Optional.of(createLegacyProfile(BuiltinProfiles.WorkerTier.MEDIUM));
        }
        if (type.is(CHPTags.Entities.WORKERS_LARGE) || type.is(CHPTags.Entities.LARGE_WORKER_TAG)) {
            return Optional.of(createLegacyProfile(BuiltinProfiles.WorkerTier.LARGE));
        }

        return Optional.empty();
    }

    public static ResolvedWorker resolve(@Nullable Mob mob) {
        return resolve(mob, "createhorsepower:horse_crank");
    }

    public static ResolvedWorker resolve(@Nullable Mob mob, String machineId) {
        if (mob == null || !mob.isAlive()
                || !net.steampn.createhorsepower.compat.IcyBetterHorses.canWork(mob)
                || !net.steampn.createhorsepower.compat.CreateBionicsCompat.canWork(mob)) {
            return ResolvedWorker.INVALID;
        }

        Optional<SelectedProfile> selectedOpt = selectBaseStats(mob.getType());
        if (selectedOpt.isEmpty()) {
            return new ResolvedWorker(WorkerStats.DEFAULT, 0, 0, 0, 0, false, "none", machineId, false);
        }

        SelectedProfile selected = selectedOpt.get();
        boolean machineOverride = selected.stats().hasMachineOverride(machineId);
        WorkerStats stats = selected.stats().forMachine(machineId);

        // Check baby constraint
        if (mob.isBaby() && !stats.allowBaby() && !CHPApi.config().allowBabies()) {
            return ResolvedWorker.INVALID;
        }

        // Check undead constraint
        if (!CHPApi.config().allowUndeadWorkers()) {
            if (mob.isInvertedHealAndHarm() || mob.getType().is(undeadTag())) {
                return ResolvedWorker.INVALID;
            }
        }

        // Bionics Oxhaulers are assembled machines, not tameable livestock.
        // Forge reports them tamed, while NeoForge inherits a false tame flag
        // and supplies no taming mechanic. Preserve the exact animal policy
        // for every other worker and both require-tame configuration sources.
        boolean tamingRequired = stats.requiresTamed() || CHPApi.config().requireTamedHorse();
        boolean isTamed = true; // Non-tameable worker types have no tame constraint.
        if (mob instanceof AbstractHorse horse) isTamed = horse.isTamed();
        if (mob instanceof TamableAnimal tamable) isTamed = tamable.isTame();
        if (!net.steampn.createhorsepower.compat.CreateBionicsCompat.meetsTamingPolicy(
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString(),
                tamingRequired, isTamed)) {
            return ResolvedWorker.INVALID;
        }

        double baseRpm = stats.baseRpm();
        double baseStress = stats.stressCapacity();

        double speedBonus = 0;
        double healthBonus = 0;

        if (CHPApi.config().enableIndividualAnimalStats()) {
            // Speed scaling -> RPM
            if (stats.speedScaling() > 0.0f && mob.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED)) {
                double speed = mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
                double baseSpeedRef = stats.speedReference();
                double ratio = speed / baseSpeedRef;
                double clamped = Mth.clamp(ratio, CHPApi.config().minSpeedScalingClamp(), CHPApi.config().maxSpeedScalingClamp());
                speedBonus = (clamped - 1.0) * stats.speedScaling();
                baseRpm *= (1.0f + speedBonus);
            }

            // Health scaling -> Stress
            if (stats.healthScaling() > 0.0f && mob.getAttributes().hasAttribute(Attributes.MAX_HEALTH)) {
                double maxHealth = mob.getAttributeValue(Attributes.MAX_HEALTH);
                double baseHealthRef = stats.healthReference();
                double ratio = maxHealth / baseHealthRef;
                double clamped = Mth.clamp(ratio, CHPApi.config().minHealthScalingClamp(), CHPApi.config().maxHealthScalingClamp());
                healthBonus = (clamped - 1.0) * stats.healthScaling();
                baseStress *= (1.0f + healthBonus);
            }
        }

        baseRpm *= CHPApi.config().globalRpmMultiplier();
        baseStress *= CHPApi.config().globalStressMultiplier();

        if (!representable(baseRpm) || !representable(baseStress)
                || !representable(speedBonus * 100) || !representable(healthBonus * 100)) {
            return new ResolvedWorker(stats, 0, 0, 0, 0, false, selected.source(), machineId, machineOverride);
        }
        return new ResolvedWorker(
                stats,
                (float) baseRpm,
                (float) baseStress,
                (float) (speedBonus * 100),
                (float) (healthBonus * 100),
                true, selected.source(), machineId, machineOverride
        );
    }

    private static boolean representable(double value) {
        return Double.isFinite(value) && Math.abs(value) <= Float.MAX_VALUE;
    }
}
