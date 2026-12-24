package net.steampn.createhorsepower.client.ponders;

import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/** Presentation-only worker references for Ponder's synthetic world. No game-world or NBT changes. */
public final class PonderSweepPreview {
    private static final Map<AbstractHorseCrankBlockEntity, Preview> PREVIEWS = new WeakHashMap<>();
    private PonderSweepPreview() {}

    public static void clear(AbstractHorseCrankBlockEntity hub) { PREVIEWS.remove(hub); }

    static void set(AbstractHorseCrankBlockEntity hub, int slot, Mob animal, AttachmentMode mode) {
        if (!(hub.getLevel() instanceof PonderLevel) || (!hub.isGin() && slot != 0)) throw new IllegalArgumentException("Ponder machine slot required");
        if (animal != null && animal.level() != hub.getLevel()) throw new IllegalArgumentException("Foreign Ponder animal");
        PREVIEWS.computeIfAbsent(hub, ignored -> new Preview()).set(slot, animal, mode);
    }

    public static Preview get(AbstractHorseCrankBlockEntity hub) {
        return hub.getLevel() instanceof PonderLevel ? PREVIEWS.get(hub) : null;
    }

    public static final class Preview {
        @SuppressWarnings("unchecked")
        private final WeakReference<Mob>[] slots = (WeakReference<Mob>[])new WeakReference<?>[4];
        private double lastAngle;
        private final AttachmentMode[] modes = new AttachmentMode[4];
        void set(int slot, Mob animal, AttachmentMode mode) {
            slots[slot] = animal == null ? null : new WeakReference<>(animal);
            modes[slot] = animal == null ? null : java.util.Objects.requireNonNull(mode);
        }
        public AttachmentMode mode(int slot) { return modes[slot] == null ? AttachmentMode.VANILLA_LEASH : modes[slot]; }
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
