package net.steampn.createhorsepower.client.ponders;

import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/** Presentation-only worker references for Ponder's synthetic world. No game-world or NBT changes. */
public final class PonderSweepPreview {
    private static final Map<AbstractHorseCrankBlockEntity, Preview> PREVIEWS = new WeakHashMap<>();
    private PonderSweepPreview() {}

    public static void clear(AbstractHorseCrankBlockEntity hub) { PREVIEWS.remove(hub); }

    static void set(AbstractHorseCrankBlockEntity hub, int slot, Mob animal) {
        if (!(hub.getLevel() instanceof PonderLevel) || !hub.isGin()) throw new IllegalArgumentException("Ponder Gin required");
        if (animal != null && animal.level() != hub.getLevel()) throw new IllegalArgumentException("Foreign Ponder animal");
        PREVIEWS.computeIfAbsent(hub, ignored -> new Preview()).set(slot, animal);
    }

    public static Preview get(AbstractHorseCrankBlockEntity hub) {
        return hub.getLevel() instanceof PonderLevel ? PREVIEWS.get(hub) : null;
    }

    public static final class Preview {
        @SuppressWarnings("unchecked")
        private final WeakReference<Mob>[] slots = (WeakReference<Mob>[])new WeakReference<?>[4];
        private double lastAngle;
        void set(int slot, Mob animal) { slots[slot] = animal == null ? null : new WeakReference<>(animal); }
        public Mob worker(int slot) {
            Mob mob = slots[slot] == null ? null : slots[slot].get();
            return mob != null && mob.isAlive() && mob.level() instanceof PonderLevel level
                    && level.getEntityList().contains(mob) ? mob : null;
        }
        public double angle(AbstractHorseCrankBlockEntity hub, float partialTick) {
            for (int slot = 0; slot < slots.length; slot++) {
                Mob worker = worker(slot);
                if (worker == null) continue;
                Vec3 relative = worker.getPosition(partialTick).subtract(Vec3.atBottomCenterOf(hub.getBlockPos()));
                lastAngle = Math.atan2(relative.z, relative.x) - slot * AnimalPonderMotion.QUARTER_TURN;
                break;
            }
            return lastAngle;
        }
    }
}
