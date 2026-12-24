package net.steampn.createhorsepower.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("createhorsepower")
@PrefixGameTestTemplate(false)
public final class GinHitboxGameTests {
    private GinHitboxGameTests(){}
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginCapturedReplacementProtection(GameTestHelper helper) {
        var scenario=new GinCaptureScenario(helper, helper.makeMockSurvivalPlayer());
        var guard=new CaptureGuard(scenario);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(guard);
        try {scenario.run();}
        finally {net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(guard);}
    }

    public static final class CaptureGuard {
        final GinCaptureScenario scenario;
        CaptureGuard(GinCaptureScenario scenario) {this.scenario=scenario;}
        @net.minecraftforge.eventbus.api.SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST, receiveCanceled=true)
        public void onBonemeal(net.minecraftforge.event.entity.player.BonemealEvent event) {
            if(event.getEntity()!=scenario.player || !event.getPos().equals(scenario.trigger))return;
            com.mojang.logging.LogUtils.getLogger().info("CHP_CAPTURE_TEST_BONEMEAL prior_cancel={}",event.isCanceled());
            scenario.capturedWrites();
            // Only this synthetic modded item fixture overrides a prior
            // optional-mod bonemeal denial so native placement still decides.
            event.setCanceled(false);
            event.setResult(net.minecraftforge.eventbus.api.Event.Result.ALLOW);
        }
        @net.minecraftforge.eventbus.api.SubscribeEvent
        public void onMultiPlace(net.minecraftforge.event.level.BlockEvent.EntityMultiPlaceEvent event) {
            if(event.getEntity()!=scenario.player)return;
            var positions=new java.util.HashSet<net.minecraft.core.BlockPos>();
            for(var snapshot:event.getReplacedBlockSnapshots()) positions.add(snapshot.getPos());
            com.mojang.logging.LogUtils.getLogger().info("CHP_CAPTURE_TEST_MULTIPLACE phase={} positions={}",scenario.phase,positions);
            scenario.placement(positions);
            if(scenario.phase==0)event.setCanceled(true);
        }
    }

    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginJadeProxy(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("jade")) {
            helper.assertTrue(!Boolean.parseBoolean(System.getenv("CHP_REQUIRE_JADE_TEST")),"Required Jade runtime missing");
            com.mojang.logging.LogUtils.getLogger().info("CHP_JADE_ABSENT_DISCOVERY_PASS");
            helper.succeed();
            return;
        }
        helper.assertTrue(!Boolean.parseBoolean(System.getenv("CHP_REQUIRE_NO_JADE_TEST")),"No-Jade fixture unexpectedly loaded Jade");
        net.steampn.createhorsepower.compat.jade.GinJadeGameTestBridge.run(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginExternalProxyRemovalWithAbsentOwner(GameTestHelper helper) {
        net.steampn.createhorsepower.blocks.crank.GinComparatorEdgeScenario.externalProxyRemoval(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginFirstWorkerClearance(GameTestHelper helper) {
        net.steampn.createhorsepower.blocks.crank.GinRadiusReloadScenario.firstWorkerClearance(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginLowerRigidSweepClearance(GameTestHelper helper) {
        net.steampn.createhorsepower.blocks.crank.GinRadiusReloadScenario.lowerSweepClearance(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginRotatedCollisionContract(GameTestHelper helper) {
        GinHitboxScenarios.rotatedCollisionContract(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginRigidPartCollisionAndRaycast(GameTestHelper helper){
        GinHitboxScenarios.geometry(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginMixedAttachmentSelectionOutline(GameTestHelper helper){
        GinHitboxScenarios.mixedAttachmentOutline(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginStructuralFormationAndCleanup(GameTestHelper helper){
        GinStructureScenarios.formationAndCleanup(helper, helper.makeMockSurvivalPlayer(), helper.makeMockPlayer());
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginStructuralLegacyAndOrphan(GameTestHelper helper){
        GinStructureScenarios.legacyAndOrphan(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginInspectOuterProxy(GameTestHelper helper) {
        GinStructureScenarios.inspectOuterProxy(helper);
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginProtectedPlacementTransaction(GameTestHelper helper) {
        var player = helper.makeMockSurvivalPlayer();
        var guard = new GinPlacementGuard(helper, player);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(guard);
        try {
            GinStructureScenarios.protectedPlacement(helper, player, () -> {
                helper.assertTrue(guard.seen == 1, "Native multiblock protection callback was not reached exactly once");
                guard.deny = false;
            });
            helper.assertTrue(guard.seen == 2, "Authorized placement must use the same native protection callback");
            helper.succeed();
        } finally {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(guard);
        }
    }

    public static final class GinPlacementGuard {
        final GameTestHelper helper;
        final net.minecraft.world.entity.player.Player player;
        final net.minecraft.core.BlockPos hub;
        int seen;
        boolean deny = true;
        GinPlacementGuard(GameTestHelper helper, net.minecraft.world.entity.player.Player player) {
            this.helper = helper;
            this.player = player;
            this.hub = helper.absolutePos(new net.minecraft.core.BlockPos(12,3,12));
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public void onPlacement(net.minecraftforge.event.level.BlockEvent.EntityMultiPlaceEvent event) {
            if (event.getEntity() != player) return;
            seen++;
            var positions = new java.util.HashSet<net.minecraft.core.BlockPos>();
            for (var snapshot : event.getReplacedBlockSnapshots()) positions.add(snapshot.getPos());
            var expected = new java.util.HashSet<>(net.steampn.createhorsepower.blocks.crank.GinStructure.parts(hub));
            expected.add(hub);
            helper.assertTrue(event.getReplacedBlockSnapshots().get(0).getPos().equals(hub)
                    && positions.equals(expected), "Native protection event must cover the hub plus every structural cell");
            if (deny) event.setCanceled(true);
        }
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginProtectedMasterBreak(GameTestHelper helper) {
        // Real ServerPlayerGameMode without registering a networked test login.
        var player = net.steampn.createhorsepower.compat.IcyTestActors.serverPlayer(helper);
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(helper.getLevel().getServer(), connection, player);
        var guard = new GinBreakGuard(helper, player);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(guard);
        try {
            GinStructureScenarios.protectedBreak(helper, player, () -> {
                helper.assertTrue(guard.clicked == 1 && guard.master == 1,
                        "Both clicked proxy and actual master must receive native protection events");
                guard.deny = false;
            });
            helper.assertTrue(guard.clicked == 2 && guard.master == 2,
                    "Successful teardown must pass both native events exactly once");
            helper.succeed();
        } finally {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(guard);
        }
    }

    public static final class GinBreakGuard {
        final net.minecraft.world.entity.player.Player player;
        final net.minecraft.core.BlockPos hub;
        int clicked, master;
        boolean deny = true;
        GinBreakGuard(GameTestHelper helper, net.minecraft.world.entity.player.Player player) {
            this.player = player;
            this.hub = helper.absolutePos(new net.minecraft.core.BlockPos(12,3,12));
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public void onBreak(net.minecraftforge.event.level.BlockEvent.BreakEvent event) {
            if (event.getPlayer() != player) return;
            if (event.getPos().equals(hub.offset(1,0,0))) clicked++;
            if (event.getPos().equals(hub)) {
                master++;
                if (deny) event.setCanceled(true);
            }
        }
    }
    @GameTest(template="kinetic_network",timeoutTicks=100)
    public static void ginProtectedProxyUse(GameTestHelper helper) {
        var player = net.steampn.createhorsepower.compat.IcyTestActors.serverPlayer(helper);
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(helper.getLevel().getServer(), connection, player);
        var guard = new GinUseGuard(helper, player);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(guard);
        try {
            GinStructureScenarios.protectedUse(helper, player, () -> {
                helper.assertTrue(guard.clicked == 1 && guard.master == 1,
                        "Both clicked proxy and actual master must receive native interaction events");
                guard.deny = false;
            });
            helper.assertTrue(guard.clicked == 2 && guard.master == 2,
                    "Authorized proxy use must pass both native events exactly once");
            GinStructureScenarios.normalizedItemFallback(helper, player, player.getBlockReach(), pos -> player.canReach(pos, 1.5));
            helper.assertTrue(guard.clicked == 3 && guard.master == 5,
                    "Normalized fallback and nearby use must each pass the exact native protection events");
            helper.succeed();
        } finally {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(guard);
        }
    }

    public static final class GinUseGuard {
        final net.minecraft.world.entity.player.Player player;
        final net.minecraft.core.BlockPos hub;
        int clicked, master;
        boolean deny = true;
        GinUseGuard(GameTestHelper helper, net.minecraft.world.entity.player.Player player) {
            this.player = player;
            this.hub = helper.absolutePos(new net.minecraft.core.BlockPos(12,3,12));
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public void onUse(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
            if (event.getEntity() != player) return;
            if (event.getPos().equals(hub.east())) clicked++;
            if (event.getPos().equals(hub)) {
                master++;
                if (deny) {
                    event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
                    event.setCanceled(true);
                }
            }
        }
    }
}