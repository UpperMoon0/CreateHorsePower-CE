package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.steampn.createhorsepower.platform.CHPApi;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Real isolated FULL chunk fixtures and native diode delivery. The only
 * explicit chunk loads are the fixture setup and simulated dependency arrival. */
public final class GinComparatorEdgeScenario {
    private GinComparatorEdgeScenario() {}

    public static void run(GameTestHelper h) {
        try {
            var rules = MachineRules.class.getDeclaredField("current");
            rules.setAccessible(true);
            Object original = rules.get(null);
            try {
                var json = new JsonObject();
                json.addProperty("comparator", "workers");
                new MachineRules.Loader().apply(Map.of(CHPApi.modId("horse_gin"), json),
                        h.getLevel().getServer().getResourceManager(), InactiveProfiler.INSTANCE);
                output(h, 400, 400, false);
                output(h, 420, 420, true);
                refresh(h, 440, 440);
            } finally {
                rules.set(null, original);
            }
            h.succeed();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot inspect isolated native ticket witness", e);
        }
    }

    // No placement callback may itself wake the absent fixture chunk. These
    // exact native sections/entities model saved blocks in a loaded FULL chunk.
    private static final class Fixture {
        final ServerLevel level;
        final LevelChunk chunk;
        final Map<BlockPos,BlockState> previous = new LinkedHashMap<>();
        final java.util.List<BlockPos> entities = new java.util.ArrayList<>();
        final java.util.List<BlockPos> comparatorCells = new java.util.ArrayList<>();

        Fixture(ServerLevel level, int x, int z) {
            this.level=level;
            chunk=level.getChunk(x,z);
        }

        void set(BlockPos pos, BlockState state) {
            var section=chunk.getSection(level.getSectionIndex(pos.getY()));
            previous.putIfAbsent(pos, section.setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15,state));
        }

        void entity(net.minecraft.world.level.block.entity.BlockEntity be) {
            entities.add(be.getBlockPos());
            chunk.setBlockEntity(be);
        }

        ComparatorBlockEntity comparator(BlockPos pos, Direction facing) {
            comparatorCells.add(pos.immutable());
            // The far FULL fixture invokes a scheduled native tick directly
            // (not by the world scheduler). A previous saved GameTest run can
            // retain that synthetic comparator's original queued tick.
            if (level.getBlockTicks().hasScheduledTick(pos, Blocks.COMPARATOR)) {
                com.mojang.logging.LogUtils.getLogger().info("CHP_COMPARATOR_FIXTURE_CLEARED_PREVIOUS_TICK {}",pos);
                clearComparatorTick(pos);
            }
            set(pos.below(),Blocks.STONE.defaultBlockState());
            var state=Blocks.COMPARATOR.defaultBlockState().setValue(DiodeBlock.FACING,facing);
            set(pos,state);
            var be=new ComparatorBlockEntity(pos,state);
            entity(be);
            return be;
        }

        private void clearComparatorTick(BlockPos pos) {
            if (level.getBlockTicks().hasScheduledTick(pos, Blocks.COMPARATOR))
                level.getBlockTicks().clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(
                        pos.getX(),pos.getY(),pos.getZ(),pos.getX(),pos.getY(),pos.getZ()));
        }

        void close() {
            // Remove only this disposable fixture's scheduled comparator
            // ticks so a second suite cannot inherit an artificial witness.
            comparatorCells.forEach(this::clearComparatorTick);
            for(var pos:entities) chunk.removeBlockEntity(pos);
            previous.forEach((pos,state)->chunk.getSection(level.getSectionIndex(pos.getY()))
                    .setBlockState(pos.getX()&15,pos.getY()&15,pos.getZ()&15,state));
        }
    }

    private static String tickets(ServerLevel level, BlockPos pos) throws ReflectiveOperationException {
        var method = DistanceManager.class.getDeclaredMethod("getTicketDebugString", long.class);
        method.setAccessible(true);
        return (String)method.invoke(level.getChunkSource().chunkMap.getDistanceManager(),
                ChunkPos.asLong(pos));
    }

    private static void makeNeighborhoodAvailable(ServerLevel level, BlockPos destination) {
        for(int x:new int[]{-2,2}) for(int z:new int[]{-2,2}) {
            var cell=destination.offset(x,0,z);
            // Explicit test-only fixture availability; neither production
            // notification nor readiness check calls a load or adds a ticket.
            level.getChunk(cell.getX()>>4,cell.getZ()>>4);
        }
    }

    private static void output(GameTestHelper h, int chunkX, int chunkZ, boolean through)
            throws ReflectiveOperationException {
        var level=h.getLevel();
        var fixture=new Fixture(level,chunkX,chunkZ);
        BlockPos hub=new BlockPos((chunkX<<4)+(through?12:13),64,(chunkZ<<4)+14);
        BlockPos part=hub.offset(1,0,1);
        BlockPos outer=part.east();
        BlockPos destination=through?outer.east():outer;
        BlockPos missing=destination.south();
        try {
            var hubState=BlockRegister.HORSE_GIN.get().defaultBlockState();
            fixture.set(hub,hubState);
            var gin=(AbstractHorseCrankBlockEntity)BlockRegister.HORSE_GIN.get().newBlockEntity(hub,hubState);
            fixture.entity(gin);
            for(var cell:GinStructure.parts(hub)) {
                fixture.set(cell,BlockRegister.GIN_STRUCTURE.get().defaultBlockState()
                        .setValue(GinStructuralBlock.DX,cell.getX()-hub.getX()+1)
                        .setValue(GinStructuralBlock.DZ,cell.getZ()-hub.getZ()+1));
            }
            gin.vacantArm().setWorkerUuidForTesting(UUID.randomUUID());
            if(through) fixture.set(outer,Blocks.STONE.defaultBlockState());
            var comparator=fixture.comparator(destination,Direction.WEST);
            h.assertTrue(GinStructure.loaded(level,hub) && GinStructure.loaded(level,destination)
                            && !GinStructure.loaded(level,missing)
                            && GinPerimeter.analogOutput(level,part)==1,
                    "Native edge fixture must have loaded comparator and nonzero reservation but missing side chunk");
            int port=0;
            while(!GinPerimeter.ports().get(port).part(hub).equals(part)
                    || GinPerimeter.ports().get(port).outward()!=Direction.EAST) port++;
            int bit=1<<(port+(through?12:0));
            String before=tickets(level,missing);
            h.assertTrue((GinPerimeter.loadedOutputPorts(level,hub)&bit)==0,
                    "Unloaded native side dependency marked deliverable: "+through);
            // A stale ready mask is also insufficient. Test real dispatch
            // against a missing native alternate-signal side chunk.
            GinPerimeter.notifyComparatorOutputs(level,hub,bit | (through ? 1<<port : 0));
            h.assertTrue(!GinStructure.loaded(level,missing) && before.equals(tickets(level,missing))
                            && !level.getBlockTicks().hasScheduledTick(destination,Blocks.COMPARATOR)
                            && comparator.getOutputSignal()==0,
                    "Deferred notification loaded/ticketed/scheduled missing-side diode: "+through
                            +" loaded="+GinStructure.loaded(level,missing)+" before="+before
                            +" now="+tickets(level,missing)+" scheduled="
                            +level.getBlockTicks().hasScheduledTick(destination,Blocks.COMPARATOR)
                            +" output="+comparator.getOutputSignal());

            makeNeighborhoodAvailable(level,destination);
            int ready=GinPerimeter.loadedOutputPorts(level,hub);
            h.assertTrue((ready&bit)!=0 && GinStructure.loaded(level,missing),
                    "Native dependency arrival did not change comparator readiness bit: "+through);
            GinPerimeter.notifyComparatorOutputs(level,hub,ready);
            h.assertTrue(level.getBlockTicks().hasScheduledTick(destination,Blocks.COMPARATOR),
                    "Ready comparator was not notified via native diode scheduling: "+through);
            // Execute the scheduled native comparator logic synchronously;
            // the far loaded fixture need not become entity-ticking.
            level.getBlockState(destination).tick(level,destination,level.getRandom());
            h.assertTrue(comparator.getOutputSignal()==1,
                    "Deferred comparator failed to read real reserved analog output: "+through);
            com.mojang.logging.LogUtils.getLogger().info("CHP_COMPARATOR_EDGE {} before_ticket={} ready_mask={} output={}",
                    through?"through":"direct",before,ready,comparator.getOutputSignal());
        } finally {
            fixture.close();
        }
    }

    private static void refresh(GameTestHelper h, int chunkX, int chunkZ) throws ReflectiveOperationException {
        var level=h.getLevel();
        var fixture=new Fixture(level,chunkX,chunkZ);
        BlockPos part=new BlockPos((chunkX<<4)+12,64,(chunkZ<<4)+8);
        var target=part.east();
        var destination=target.east();
        var missing=destination.east(2);
        var notice=new GinNeighborRefresh.Notice(part,Direction.EAST);
        try {
            fixture.set(target,Blocks.STONE.defaultBlockState());
            fixture.comparator(destination,Direction.EAST);
            fixture.set(destination.east(),Blocks.STONE.defaultBlockState());
            h.assertTrue(GinNeighborRefresh.ready(notice,p->GinStructure.loaded(level,p))
                            && !GinStructure.loaded(level,missing),
                    "First notice must fit its loaded chunk but actual farther comparator must not");
            String before=tickets(level,missing);
            h.assertTrue(!GinNeighborRefresh.apply(level,notice) && !GinStructure.loaded(level,missing)
                            && before.equals(tickets(level,missing)),
                    "Durable farther comparator refresh must remain pending without side/forward dependency");
            makeNeighborhoodAvailable(level,destination);
            h.assertTrue(GinNeighborRefresh.apply(level,notice),
                    "Durable farther comparator refresh did not deliver after dependency arrival");
            com.mojang.logging.LogUtils.getLogger().info("CHP_COMPARATOR_EDGE refresh before_ticket={} delivered=true",before);
        } finally {
            fixture.close();
        }
    }

    /** Direct external deletion of a loaded part cannot destroy an absent
     * owner or queue destruction against an unknown generation. */
    public static void externalProxyRemoval(GameTestHelper h) {
        var level=h.getLevel();
        int chunkX=460, chunkZ=460;
        var partFixture=new Fixture(level,chunkX,chunkZ);
        var part=new BlockPos(chunkX<<4,64,(chunkZ<<4)+8);
        var hub=part.west();
        try {
            var state=BlockRegister.GIN_STRUCTURE.get().defaultBlockState()
                    .setValue(GinStructuralBlock.DX,2).setValue(GinStructuralBlock.DZ,1);
            partFixture.set(part,state);
            h.assertTrue(GinStructure.loaded(level,part) && !GinStructure.loaded(level,hub)
                            && GinStructure.hasUnloadedOwner(level,part,state),
                    "Fixture must have a loaded proxy and absent owning chunk");
            String before=tickets(level,hub);
            // Native Level#setBlock is the external replacement entrypoint;
            // suppress unrelated generic neighbor shape sweeps.
            h.assertTrue(level.setBlock(part,Blocks.AIR.defaultBlockState(),
                            net.minecraft.world.level.block.Block.UPDATE_CLIENTS
                                    | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE)
                            && level.getBlockState(part).isAir()
                            && !GinStructure.loaded(level,hub) && before.equals(tickets(level,hub)),
                    "External proxy deletion must not load, ticket or destroy absent hub");
            var hubFixture=new Fixture(level,chunkX-1,chunkZ);
            try {
                var hubState=BlockRegister.HORSE_GIN.get().defaultBlockState();
                // Represent the current generation now available in the
                // owner chunk. The removed proxy carried no instance UUID,
                // so this may be the former or a replacement machine.
                hubFixture.set(hub,hubState);
                var current=(AbstractHorseCrankBlockEntity) BlockRegister.HORSE_GIN.get().newBlockEntity(hub,hubState);
                hubFixture.entity(current);
                var generation=current.engine().crankInstanceUuid();
                for(var cell:GinStructure.parts(hub)) {
                    if(cell.equals(part)) continue;
                    var proxy=BlockRegister.GIN_STRUCTURE.get().defaultBlockState()
                            .setValue(GinStructuralBlock.DX,cell.getX()-hub.getX()+1)
                            .setValue(GinStructuralBlock.DZ,cell.getZ()-hub.getZ()+1);
                    (cell.getX()>>4==chunkX?partFixture:hubFixture).set(cell,proxy);
                }
                h.assertTrue(GinStructure.ensure(level,hub).isEmpty()
                                && level.getBlockState(part).is(BlockRegister.GIN_STRUCTURE.get())
                                && hub.equals(GinStructure.owner(level,part))
                                && level.getBlockEntity(hub)==current
                                && generation.equals(current.engine().crankInstanceUuid()),
                        "Current live hub must repair vacant proxy without destructive stale owner intent");
                com.mojang.logging.LogUtils.getLogger().info(
                        "CHP_PROXY_ABSENT_OWNER before_ticket={} current_generation_preserved=true",before);
            } finally {
                hubFixture.close();
            }
            h.succeed();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot inspect unloaded owner ticket state",e);
        } finally {
            partFixture.close();
        }
    }

}
