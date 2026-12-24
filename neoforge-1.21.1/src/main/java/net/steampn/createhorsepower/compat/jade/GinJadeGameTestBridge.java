package net.steampn.createhorsepower.compat.jade;

import net.minecraft.gametest.framework.GameTestHelper;

/** Only loaded after ModList confirms Jade. Keep its typed lambda out of
 * GameTestHolder's method table, which loader discovery reflects before a
 * GameTest method can run its optional-dependency gate. */
public final class GinJadeGameTestBridge {
    private GinJadeGameTestBridge() {}

    public static void run(GameTestHelper helper) {
        net.steampn.createhorsepower.compat.jade.GinJadeScenario.run(helper,(accessor,player)-> {
            var packet=new snownee.jade.network.RequestBlockPacket(
                    new snownee.jade.impl.BlockAccessorImpl.SyncData(accessor),
                    java.util.List.of(net.steampn.createhorsepower.compat.jade.HorseCrankJadeProvider.INSTANCE));
            var response=new java.util.concurrent.atomic.AtomicReference<net.minecraft.nbt.CompoundTag>();
            snownee.jade.impl.BlockAccessorImpl.handleRequest(packet,new snownee.jade.network.ServerPayloadContext() {
                public net.minecraft.server.level.ServerPlayer player(){return player;}
                public void execute(Runnable action){action.run();}
            },response::set);
            return response.get();
        });
    }
}
