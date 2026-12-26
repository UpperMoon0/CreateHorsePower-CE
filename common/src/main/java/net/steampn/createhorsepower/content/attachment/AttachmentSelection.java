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
import net.steampn.createhorsepower.blocks.crank.MachineSpace;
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
    private record Selection(UUID worker, ResourceKey<Level> dimension, Item item, AttachmentProfile profile,
                             boolean rejected) {
        Selection reject() { return rejected ? this : new Selection(worker, dimension, item, profile, true); }
    }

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
        Selection current = SELECTED.get(player);
        // Cancellation belongs to the same physical equipment, even if a
        // reload changed or removed its selected attachment profile.
        if (matchesItem(current, stack) && current.dimension().equals(player.level().dimension())
                && worker.getUUID().equals(current.worker())) {
            SELECTED.remove(player);
            message(player, "selection_cancelled");
            return true;
        }
        if (!directMode(profile)) {
            // If reload made this item indirect or unavailable, the old
            // selected entity might no longer exist. A deliberate equipment
            // click on any animal cancels that same-item intent; it does not
            // attach a worker on this entity click.
            if (matchesItem(current, stack)) {
                SELECTED.remove(player);
                message(player, "selection_cancelled");
            } else message(player, "select_use_lead");
            return true;
        }
        if (!canSelect(player, worker, profile) || !validForSomeMachine(worker, profile)) {
            // A rejected explicit click must not leave an older worker selected or
            // silently choose an unrelated player-held lead on the next hub click.
            SELECTED.put(player, new Selection(worker.getUUID(), player.level().dimension(), stack.getItem(), profile, true));
            message(player, "selection_invalid");
            return true;
        }
        SELECTED.put(player, new Selection(worker.getUUID(), player.level().dimension(), stack.getItem(), profile, false));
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

    private static boolean matchesItem(Selection selection, ItemStack stack) {
        return selection != null && !stack.isEmpty() && selection.item() == stack.getItem();
    }

    private static boolean matchesProfile(Selection selection, AttachmentProfile profile) {
        return directMode(profile) && selection.profile().equals(profile);
    }

    /** Missing profile may result from a datapack reload. An outstanding
     * same-item selection must be rejected, not reinterpret the click. */
    public static boolean rejectUnavailableProfile(Player player, ItemStack stack) {
        Selection selection = SELECTED.get(player);
        if (!matchesItem(selection, stack)) return false;
        SELECTED.put(player, selection.reject());
        message(player, "selection_unavailable");
        return true;
    }

    /** Whether the current equipment has an explicit selection; invalid selections never fall back to another mob. */
    public static boolean hasSelection(Player player, ItemStack stack, AttachmentProfile profile) {
        return matchesItem(SELECTED.get(player), stack);
    }

    /** Identity only: compare an explicit selection across a synchronous hook
     * without consuming it or trying to resolve its potentially stale body. */
    public static UUID selectionWorkerUuid(Player player, ItemStack stack, AttachmentProfile profile) {
        Selection selection = SELECTED.get(player);
        return matchesItem(selection, stack) ? selection.worker() : null;
    }

    public static boolean selectionRejected(Player player, ItemStack stack, AttachmentProfile profile) {
        Selection selection = SELECTED.get(player);
        return matchesItem(selection, stack) && (selection.rejected() || !matchesProfile(selection, profile));
    }

    public static Mob selectedWorker(ServerLevel level, BlockPos hub, Player player, ItemStack stack, AttachmentProfile profile) {
        Selection selected = SELECTED.get(player);
        if (!matchesItem(selected, stack)) return null;
        if (selected.rejected() || !matchesProfile(selected, profile) || !selected.dimension().equals(level.dimension())
                || !(level.getEntity(selected.worker()) instanceof Mob worker)
                || !canSelect(player, worker, profile)) {
            // Keep the explicit failed selection until the player cancels it
            // or selects a different eligible animal. Clearing it here would
            // let a repeated hub click silently attach an unrelated led mob.
            SELECTED.put(player, selected.reject());
            message(player, "selection_unavailable");
            return null;
        }
        if (!MachineSpace.nearby(level, hub, 7.0D).intersects(worker.getBoundingBox())) {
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
