package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Per-dimension retry journal for a face whose neighboring chunk was unavailable. */
public final class GinNeighborRefreshData extends SavedData {
    private static final String NAME = "createhorsepower_gin_neighbor_refresh";
    private GinNeighborRefresh.Pending pending = new GinNeighborRefresh.Pending();

    private static GinNeighborRefreshData data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(GinNeighborRefreshData::load, GinNeighborRefreshData::new, NAME);
    }

    private static GinNeighborRefreshData load(CompoundTag root) {
        var data = new GinNeighborRefreshData();
        data.pending = GinNeighborRefresh.Pending.load(root);
        return data;
    }

    @Override public CompoundTag save(CompoundTag root) {
        return pending.save(root);
    }

    static void submit(ServerLevel level, GinNeighborRefresh.Notice notice) {
        var data = data(level);
        if (GinNeighborRefresh.apply(level, notice)) {
            if (data.pending.remove(notice)) data.setDirty();
        } else if (data.pending.add(notice)) data.setDirty();
    }

    public static void process(ServerLevel level) {
        if (level.getGameTime() % 20 != 0) return;
        var data = data(level);
        if (data.pending.process(24, notice -> GinNeighborRefresh.apply(level, notice))) data.setDirty();
    }
}
