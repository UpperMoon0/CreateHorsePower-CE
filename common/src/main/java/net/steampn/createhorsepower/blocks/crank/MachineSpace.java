package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.function.Predicate;

/** Blocks live in plot coordinates. Entities and player eyes live in world coordinates.
 * Resolve the current pose per operation, never retain a sublevel across ticks. */
public final class MachineSpace {
    private static final MachineSpace WORLD = new MachineSpace(null);
    private static final Companion API = Companion.load();
    private static final ClipApi CLIP = API == null ? null : ClipApi.load();
    private final Object pose;

    private MachineSpace(Object pose) {
        this.pose = pose;
    }

    public static MachineSpace at(Level level, BlockPos pos) {
        if (API == null || level == null) return WORLD;
        Object plot = invoke(API.containing, API.helper, level, pos);
        return plot == null ? WORLD : new MachineSpace(invoke(API.pose, plot));
    }

    boolean mounted() {
        return pose != null;
    }

    public Vec3 local(Vec3 world) {
        return mounted() ? (Vec3) invoke(API.inverse, pose, world) : world;
    }

    public Vec3 world(Vec3 local) {
        return mounted() ? (Vec3) invoke(API.forward, pose, local) : local;
    }

    public static AABB nearby(Level level, BlockPos pos, double radius) {
        var space = at(level, pos);
        var cell = new AABB(pos);
        return space.mounted() ? cell.move(space.world(cell.getCenter()).subtract(cell.getCenter())).inflate(radius)
                : cell.inflate(radius);
    }

    /** Sable culls a plot when a short ray only crosses the part of a beam
     * outside its block bounds. Compare those extra hits in world distance,
     * preserving the native result (and its plot coordinates) on ties. */
    @SuppressWarnings("unchecked")
    static BlockHitResult includeOverhang(Level level, ClipContext context, BlockHitResult hit) {
        if (CLIP == null || !GinSpatialIndex.hasOwners(level) || !CLIP.context.isInstance(context)
                || (boolean) invoke(CLIP.noProjection, context)) return hit;

        // Either endpoint may originate in a plot. Sable normalizes them
        // independently before tracing, using the current picking pose.
        Vec3 from = CLIP.project(level, context.getFrom());
        Vec3 to = CLIP.project(level, context.getTo());
        Object ignored = invoke(CLIP.ignored, context);
        var skip = (Predicate<Object>) invoke(CLIP.predicate, context);
        AABB region = new AABB(from, to).inflate(GinHitboxes.MAX_EXTENT + 5);
        Iterable<?> plots;
        try {
            plots = (Iterable<?>) invoke(API.intersecting, API.helper, level, API.bounds.newInstance(region));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Sable bounds construction failed", failure);
        }
        double distance = hit.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY
                : from.distanceToSqr(CLIP.project(level, hit.getLocation()));
        for (var plot : plots) {
            if (plot == ignored || (skip != null && skip.test(plot))) continue;
            var space = CLIP.space(level, plot);
            var start = space.local(from);
            var end = space.local(to);
            var miss = BlockHitResult.miss(end, hit.getDirection(), BlockPos.containing(end));
            var part = GinSpatialIndex.clip(level, start, end, miss);
            if (part == miss || invoke(API.containing, API.helper, level, part.getBlockPos()) != plot) continue;
            double candidate = start.distanceToSqr(part.getLocation());
            if (candidate < distance - 1e-7) {
                hit = part;
                distance = candidate;
            }
        }
        return hit;
    }

    // Keep optional picking extensions separate from the physics API. If a
    // future release changes its filters, defer to native picking entirely.
    private record ClipApi(Class<?> context, Method noProjection, Method ignored, Method predicate, Method pose) {
        static ClipApi load() {
            try {
                var context = Class.forName("dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension");
                var provider = Class.forName("dev.ryanhcode.sable.mixinterface.clip_overwrite.LevelPoseProviderExtension");
                var plot = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
                return new ClipApi(context, context.getMethod("sable$doNotProject"),
                        context.getMethod("sable$getIgnoredSubLevel"), context.getMethod("sable$getSubLevelIgnoring"),
                        provider.getMethod("sable$getPose", plot));
            } catch (ReflectiveOperationException incompatible) {
                com.mojang.logging.LogUtils.getLogger().warn("Unsupported Sable picking API", incompatible);
                return null;
            }
        }

        MachineSpace space(Level level, Object plot) {
            return new MachineSpace(pose.getDeclaringClass().isInstance(level)
                    ? invoke(pose, level, plot) : invoke(API.pose, plot));
        }

        Vec3 project(Level level, Vec3 point) {
            Object plot = invoke(API.containing, API.helper, level, BlockPos.containing(point));
            return plot == null ? point : space(level, plot).world(point);
        }
    }

    // Sable bundles different versions of its companion library. Only bind its
    // common public API when the actual physics mod is present.
    private record Companion(Object helper, Method containing, Method pose, Method forward, Method inverse,
                             Method intersecting, Constructor<?> bounds) {
        static Companion load() {
            try {
                var sable = Class.forName("dev.ryanhcode.sable.Sable");
                var api = Class.forName("dev.ryanhcode.sable.companion.SableCompanion");
                var plot = Class.forName("dev.ryanhcode.sable.companion.SubLevelAccess");
                var pose = plot.getMethod("logicalPose");
                return new Companion(sable.getField("HELPER").get(null),
                        api.getMethod("getContaining", Level.class, Vec3i.class), pose,
                        pose.getReturnType().getMethod("transformPosition", Vec3.class),
                        pose.getReturnType().getMethod("transformPositionInverse", Vec3.class),
                        api.getMethod("getAllIntersecting", Level.class,
                                Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3dc")),
                        Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3d").getConstructor(AABB.class));
            } catch (ClassNotFoundException absent) {
                return null;
            } catch (ReflectiveOperationException incompatible) {
                com.mojang.logging.LogUtils.getLogger().warn("Unsupported Sable companion API", incompatible);
                return null;
            }
        }
    }

    private static Object invoke(Method method, Object receiver, Object... args) {
        try {
            return method.invoke(receiver, args);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Sable coordinate transformation failed", failure);
        }
    }
}
