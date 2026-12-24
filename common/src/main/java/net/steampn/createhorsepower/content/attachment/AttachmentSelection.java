package net.steampn.createhorsepower.content.attachment;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.steampn.createhorsepower.blocks.crank.WorkerAttachmentControl;
import net.steampn.createhorsepower.compat.IcyBetterHorses;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.platform.CHPApi;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Transient, server-owned two-click selection. It does not leash, reserve, consume, or persist equipment. */
public final class AttachmentSelection {
    private static final String MESSAGE = "tooltip.createhorsepower.attachment.";
    private static final Map<Player, Selection> SELECTED = new WeakHashMap<>();
    private record Selection(UUID worker, ResourceKey<Level> dimension, Item item, ResourceLocation profile) {}

    private AttachmentSelection() {}

    public static boolean isEquipment(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof AttachmentItem;
    }

    public static boolean directMode(AttachmentProfile profile) {
        return profile != null && profile.mode() != AttachmentMode.VANILLA_LEASH;
    }

    /** Called by the platform entity interaction before riding/feeding can consume the click. */
    public static boolean select(Player player, Mob worker, ItemStack stack) {
        if (!isEquipment(stack) || player.isSpectator()) return false;
        if (player.level().isClientSide()) return true;
        var profile = AttachmentProfileRegistry.resolve(stack).orElse(null);
        if (!directMode(profile)) {
            message(player, "select_use_lead");
            return true;
        }
        Selection current = SELECTED.get(player);
        if (matches(current, stack, profile) && current.dimension().equals(player.level().dimension())
                && worker.getUUID().equals(current.worker())) {
            SELECTED.remove(player);
            message(player, "selection_cancelled");
            return true;
        }
        if (!canSelect(player, worker, profile) || !validForSomeMachine(worker, profile)) {
            // A rejected explicit click must not leave an older worker selected or
            // silently choose an unrelated player-held lead on the next hub click.
            SELECTED.put(player, new Selection(null, player.level().dimension(), stack.getItem(), profile.id()));
            message(player, "selection_invalid");
            return true;
        }
        SELECTED.put(player, new Selection(worker.getUUID(), player.level().dimension(), stack.getItem(), profile.id()));
        player.displayClientMessage(Component.translatable(MESSAGE + "selected_worker", worker.getDisplayName()), true);
        return true;
    }

    private static boolean validForSomeMachine(Mob worker, AttachmentProfile profile) {
        for (String name : new String[]{"horse_crank", "horse_gin"}) {
            ResourceLocation id = CHPApi.modId(name);
            if (profile.supportsMachine(id) && WorkerResolver.resolve(worker, id.toString()).isValid()) return true;
        }
        return false;
    }

    private static boolean matches(Selection selection, ItemStack stack, AttachmentProfile profile) {
        return selection != null && directMode(profile) && selection.item() == stack.getItem()
                && selection.profile().equals(profile.id());
    }

    /** Whether the current equipment has an explicit selection; invalid selections never fall back to another mob. */
    public static boolean hasSelection(Player player, ItemStack stack, AttachmentProfile profile) {
        return matches(SELECTED.get(player), stack, profile);
    }

    public static Mob selectedWorker(ServerLevel level, BlockPos hub, Player player, ItemStack stack, AttachmentProfile profile) {
        Selection selected = SELECTED.get(player);
        if (!matches(selected, stack, profile)) return null;
        if (selected.worker() == null || !selected.dimension().equals(level.dimension()) || !(level.getEntity(selected.worker()) instanceof Mob worker)
                || !canSelect(player, worker, profile)) {
            SELECTED.remove(player);
            message(player, "selection_unavailable");
            return null;
        }
        if (!new AABB(hub).inflate(7.0D).intersects(worker.getBoundingBox())) {
            message(player, "selection_too_far");
            return null;
        }
        return worker;
    }

    public static boolean canSelect(Player player, Mob worker, AttachmentProfile profile) {
        if (player.isSpectator() || !player.isAlive() || player.level() != worker.level() || !worker.isAlive() || worker.isRemoved()
                || worker.isPassenger() || worker.isVehicle()
                || WorkerAttachmentControl.hasMarker(worker)
                || !profile.supportsWorker(worker) || !IcyBetterHorses.mayAttach(worker, player.getUUID())) return false;
        var holder = worker.getLeashHolder();
        if (holder != null) return holder == player;
        // 1.20.1 and 1.21.1 may expose a null holder before the saved leash resolves.
        // Do not steal that pending leash. Same serialized fields as worker recovery.
        CompoundTag snapshot = worker.saveWithoutId(new CompoundTag());
        return !worker.isLeashed() && !snapshot.contains("Leash") && !snapshot.contains("leash");
    }

    public static void finish(Player player, ItemStack stack, AttachmentProfile profile) {
        if (hasSelection(player, stack, profile)) SELECTED.remove(player);
    }

    public static void clear() {
        SELECTED.clear();
    }

    public static void message(Player player, String key) {
        player.displayClientMessage(Component.translatable(MESSAGE + key), true);
    }
}
