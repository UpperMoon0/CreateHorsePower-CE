package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.lang.reflect.Constructor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Blocks live in plot coordinates. Entities and player eyes live in world coordinates.
 * Resolve the current pose per operation, never retain a sublevel across ticks. */
public final class MachineSpace {
    private static final MachineSpace WORLD = new MachineSpace(null);
    private static final Companion API = Companion.load();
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
    static BlockHitResult includeOverhang(Level level, Vec3 from, Vec3 to, BlockHitResult hit) {
        if (API == null || !GinSpatialIndex.hasOwners(level) || at(level, BlockPos.containing(from)).mounted())
            return hit;
        AABB region = new AABB(from, to).inflate(GinHitboxes.MAX_EXTENT + 5);
        Iterable<?> plots;
        try {
            plots = (Iterable<?>) invoke(API.intersecting, API.helper, level, API.bounds.newInstance(region));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Sable bounds construction failed", failure);
        }
        double distance = hit.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY
                : from.distanceToSqr(at(level, hit.getBlockPos()).world(hit.getLocation()));
        for (var plot : plots) {
            var space = new MachineSpace(invoke(API.pose, plot));
            var start = space.local(from);
            var end = space.local(to);
            var miss = BlockHitResult.miss(end, hit.getDirection(), BlockPos.containing(end));
            var part = GinSpatialIndex.clip(level, start, end, miss);
            if (part == miss) continue;
            double candidate = start.distanceToSqr(part.getLocation());
            if (candidate < distance - 1e-7) {
                hit = part;
                distance = candidate;
            }
        }
        return hit;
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
