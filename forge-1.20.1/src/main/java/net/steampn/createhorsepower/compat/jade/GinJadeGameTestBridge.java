package net.steampn.createhorsepower.compat.jade;

import net.minecraft.gametest.framework.GameTestHelper;

/** Only loaded after ModList confirms Jade. Keep its typed lambda out of
 * GameTestHolder's method table, which loader discovery reflects before a
 * GameTest method can run its optional-dependency gate. */
public final class GinJadeGameTestBridge {
    private GinJadeGameTestBridge() {}

    public static void run(GameTestHelper helper) {
        net.steampn.createhorsepower.compat.jade.GinJadeScenario.run(helper,(accessor,player)-> {
            var buffer=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            var response=new java.util.concurrent.atomic.AtomicReference<net.minecraft.nbt.CompoundTag>();
            try {
                accessor.toNetwork(buffer);
                snownee.jade.impl.BlockAccessorImpl.handleRequest(buffer,player,Runnable::run,response::set);
                return response.get();
            } finally {
                buffer.release();
            }
        });
    }
}
