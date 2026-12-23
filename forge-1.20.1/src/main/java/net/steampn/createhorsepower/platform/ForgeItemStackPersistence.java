package net.steampn.createhorsepower.platform;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

public final class ForgeItemStackPersistence implements ItemStackPersistence {
    @Override
    public int attachmentWear(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Math.max(0, tag.getInt(ATTACHMENT_WEAR_KEY));
    }

    @Override
    public void setAttachmentWear(ItemStack stack, int workTicks) {
        stack.getOrCreateTag().putInt(ATTACHMENT_WEAR_KEY, workTicks);
    }

    @Override
    public CompoundTag saveOne(ItemStack stack, ServerLevel level) {
        ItemStack one = stack.copy();
        one.setCount(1);
        return one.save(new CompoundTag());
    }

    @Override
    public ItemStack load(CompoundTag tag, ServerLevel level) {
        return ItemStack.of(tag);
    }
}
