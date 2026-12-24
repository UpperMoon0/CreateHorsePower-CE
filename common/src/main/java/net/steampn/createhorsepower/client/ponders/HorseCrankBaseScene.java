package net.steampn.createhorsepower.client.ponders;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.EntityElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Variant;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.horse_crank.HorseCrankBlock;
import net.steampn.createhorsepower.blocks.horse_crank.HorseCrankTileEntity;
import net.steampn.createhorsepower.content.path.MachineWorkArea;
import net.steampn.createhorsepower.registry.BlockRegister;
import net.steampn.createhorsepower.content.attachment.AttachmentMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class HorseCrankBaseScene {
    static final BlockPos GIN_HUB = new BlockPos(5, 2, 5);
    static final BlockPos CRANK_HUB = new BlockPos(3, 2, 3);
    private static final double GIN_RADIUS = 4.5;
    private static final double CRANK_RADIUS = 2.5;
    private static final double WALK_SPEED = 2.0;
    private static final ItemStack LEAD = new ItemStack(Items.LEAD);
    static final String CRANK_HARNESS_TEXT = "Work Harness: select animal, then crank. 1.10x SU, same RPM; no lead needed.";
    static final String GIN_HARNESS_TEXT = "Work Harness: select animal, then hub. 1.10x SU, same RPM. Click again to cancel.";
    static final String GIN_YOKE_TEXT = "Draft Yoke: select animal, then Gin. Worker RPM and stress multiply by 1.15.";

    private static Selection floor(SceneBuildingUtil util, BlockPos hub, int edge) {
        return util.select().fromTo(0, hub.getY() - 1, 0, edge, hub.getY() - 1, edge)
                .substract(util.select().position(hub.below()));
    }

    private static Selection ring(SceneBuildingUtil util, BlockPos hub, float radius) {
        Selection path = util.select().position(hub.offset(0,-1,0)).substract(util.select().position(hub.below()));
        for (BlockPos offset : MachineWorkArea.ringOffsets(radius)) path = path.add(util.select().position(hub.offset(offset)));
        return path;
    }

    private static Selection output(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos hub, int end) {
        BlockPos gearbox = hub.below(2);
        var shaft = AllBlocks.SHAFT.getDefaultState();
        scene.world().setBlock(hub.below(), shaft.setValue(BlockStateProperties.AXIS, Direction.Axis.Y), false);
        scene.world().setBlock(gearbox, AllBlocks.GEARBOX.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z), false);
        Selection horizontal = util.select().fromTo(gearbox.east(), new BlockPos(end, gearbox.getY(), gearbox.getZ()));
        scene.world().setBlocks(horizontal, shaft.setValue(BlockStateProperties.AXIS, Direction.Axis.X), false);
        // A real Create gauge is the visible end of this transmission. Its X shaft matches
        // the row; the south dial faces out of the cutaway. setKineticSpeed updates its dial.
        scene.world().setBlock(new BlockPos(end,gearbox.getY(),gearbox.getZ()),AllBlocks.SPEEDOMETER.getDefaultState()
                .setValue(DirectionalKineticBlock.FACING,Direction.SOUTH)
                .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE,true),false);
        return horizontal.add(util.select().position(gearbox)).add(util.select().position(hub.below()));
    }

    private static void caption(CreateSceneBuilder scene, int duration, Vec3 target, String text) {
        scene.overlay().showText(duration).attachKeyFrame().pointAt(target).text(text);
    }

    /** Keep narration clear of moving workers and attachment icons. */
    private static void sidebar(CreateSceneBuilder scene,int duration,String text) {
        scene.overlay().showText(duration).attachKeyFrame().independent(14).text(text);
    }

    private static void evidence(CreateSceneBuilder scene,String... stage) {
        scene.addInstruction(current -> PonderPlaybackProbe.stageReady(current,stage));
    }

    private static double incomingAngle(double phase,int slot,int selectionTicks) {
        // The existing team continues moving while equipment selects the next animal.
        double step=net.steampn.createhorsepower.blocks.crank.WorkerOrbitMovement.angularDeltaPerTick(WALK_SPEED,GIN_RADIUS,1);
        return phase+step*selectionTicks+slot*AnimalPonderMotion.QUARTER_TURN;
    }

    private static void controls(CreateSceneBuilder scene, Vec3 target, ItemStack item, int duration) {
        scene.overlay().showControls(target, Pointing.RIGHT, duration).withItem(item).rightClick();
    }

    private static ElementLink<EntityElement> animal(CreateSceneBuilder scene, EntityType<? extends Mob> type,
                                                     BlockPos hub, double radius, double angle, Variant variant) {
        return scene.world().createEntity(level -> {
            Mob mob = type.create(level);
            if (mob == null) throw new IllegalStateException("Ponder worker factory failed");
            if (mob instanceof Horse horse) {
                horse.setVariant(variant);
                horse.setTamed(true);
            }
            AnimalPonderMotion.initialize(mob, hub, radius, angle);
            return mob;
        });
    }

    private static ElementLink<EntityElement> leadKnot(CreateSceneBuilder scene, BlockPos hub) {
        return scene.world().createEntity(level -> {
            LeashFenceKnotEntity knot = EntityType.LEASH_KNOT.create(level);
            Vec3 p = hub.getCenter();
            knot.mainSupportingBlockPos = Optional.of(hub);
            knot.setPos(p);
            knot.xo = p.x;
            knot.yo = p.y;
            knot.zo = p.z;
            return knot;
        });
    }

    private static void leash(CreateSceneBuilder scene, ElementLink<EntityElement> worker, ElementLink<EntityElement> knot) {
        scene.world().modifyEntity(worker, mob -> {
            scene.getScene().runWith(knot, element -> element.ifPresent(holder -> ((Mob)mob).setLeashedTo(holder,false)));
        });
    }

    private static void preview(CreateSceneBuilder scene, BlockPos hub, int slot, ElementLink<EntityElement> worker, AttachmentMode mode) {
        scene.world().modifyBlockEntity(hub, HorseCrankTileEntity.class, be -> {
            if (worker == null) PonderSweepPreview.set(be, slot, null, mode);
            else scene.getScene().runWith(worker, element -> element.ifPresent(entity -> PonderSweepPreview.set(be, slot, (Mob)entity, mode)));
        });
    }

    private static void occupied(CreateSceneBuilder scene, BlockPos pos, boolean present, boolean horse) {
        scene.world().modifyBlock(pos, state -> state.setValue(HorseCrankBlock.HAS_WORKER,present)
                .setValue(HorseCrankBlock.LARGE_WORKER_STATE,present && horse)
                .setValue(HorseCrankBlock.MEDIUM_WORKER_STATE,present && !horse), false);
    }

    public static void gin(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("horse_gin", "Driving a Horse Gin");
        scene.configureBasePlate(0, 0, 11);
        scene.scaleSceneView(.60f);
        scene.setSceneOffsetY(-.25f);
        scene.removeShadow();
        BlockPos hub = GIN_HUB;
        Vec3 hubTop = util.vector().topOf(hub);
        Selection deck = floor(util, hub, 10);
        Selection support = util.select().fromTo(hub.offset(-1,-1,-1),hub.offset(1,-1,1)).substract(util.select().position(hub.below()));
        Selection path = ring(util,hub,(float)GIN_RADIUS);
        // Build the illustrated fixture from the actual machine's center, not an implicit terrain layout.
        scene.world().setBlocks(util.select().everywhere(), Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlocks(deck, Blocks.POLISHED_ANDESITE.defaultBlockState(), false);
        scene.world().setBlocks(support, Blocks.STONE_BRICKS.defaultBlockState(), false);
        Selection transmission = output(scene,util,hub,10);
        Selection machine = util.select().position(hub).add(transmission.copy());
        scene.world().showSection(support,Direction.DOWN);
        scene.world().showSection(transmission,Direction.DOWN);
        scene.idle(12);
        scene.overlay().showOutline(PonderPalette.GREEN,"gin_support",support,90);
        caption(scene,90,util.vector().centerOf(hub.below()),"Build a 3×3 foundation: eight sturdy blocks around the central vertical shaft.");
        scene.idle(22);
        evidence(scene,"horse_gin_foundation");
        scene.idle(73);

        scene.world().setBlock(hub, BlockRegister.HORSE_GIN.getDefaultState(),false);
        scene.world().modifyBlockEntity(hub,HorseCrankTileEntity.class,PonderSweepPreview::clear);
        scene.world().showSection(util.select().position(hub),Direction.DOWN);
        scene.idle(12);
        scene.overlay().showOutline(PonderPalette.GREEN,"gin_shaft",transmission,85);
        caption(scene,85,util.vector().centerOf(hub.below()),"Place the Gin above the shaft. Power leaves underneath; a speedometer shows the output.");
        scene.idle(90);
        scene.world().showSection(deck.substract(support),Direction.DOWN);
        scene.idle(10);
        scene.overlay().showOutline(PonderPalette.GREEN,"gin_path",path,100);
        caption(scene,100,util.vector().centerOf(hub.east(4).below()),"Build an 11×11 flat floor of valid path blocks. Default walking radius: 4.5 blocks.");
        scene.idle(105);
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.BLUE,"gin_clearance",new AABB(0,hub.getY(),0,11,hub.getY()+4,11),95);
        caption(scene,95,util.vector().of(hub.getX()+.5,hub.getY()+3.5,hub.getZ()+.5),"Keep four blocks of headroom. Clear the crown, sweep and walking path.");
        scene.idle(100);

        List<AnimalPonderMotion.Sweep> workers = new ArrayList<>();
        double phase = Math.PI / 4;
        var horse = animal(scene,EntityType.HORSE,hub,GIN_RADIUS,phase,Variant.CHESTNUT);
        scene.idle(8);
        controls(scene,AnimalPonderMotion.position(hub,GIN_RADIUS,phase).add(0,1.25,0),LEAD,40);
        sidebar(scene,80,"Leash one eligible animal at a time.");
        scene.idle(85);
        controls(scene,hubTop,LEAD,55);
        sidebar(scene,75,"Right-click the hub with the lead to attach the nearest free sweep.");
        scene.idle(30);
        var knot = leadKnot(scene,hub);
        leash(scene,horse,knot);
        preview(scene,hub,0,horse,AttachmentMode.VANILLA_LEASH);
        occupied(scene,hub,true,true);
        workers.add(new AnimalPonderMotion.Sweep(horse,0));
        scene.world().setKineticSpeed(machine,5);
        scene.effects().indicateSuccess(hub);
        scene.effects().rotationSpeedIndicator(hub.below());
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,60);

        double incoming1=incomingAngle(phase,1,36);
        var cow = animal(scene,EntityType.COW,hub,GIN_RADIUS,incoming1,Variant.CHESTNUT);
        controls(scene,AnimalPonderMotion.position(hub,GIN_RADIUS,incoming1).add(0,1.25,0),new ItemStack(BlockRegister.HARNESS.get()),30);
        sidebar(scene,95,GIN_HARNESS_TEXT);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,12);
        evidence(scene,"horse_gin_harness_selection");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,24);
        controls(scene,hubTop,new ItemStack(BlockRegister.HARNESS.get()),40);
        preview(scene,hub,1,cow,AttachmentMode.HARNESS);
        workers.add(new AnimalPonderMotion.Sweep(cow,1));
        scene.world().setKineticSpeed(machine,3);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,105);

        double incoming2=incomingAngle(phase,2,36);
        var horse2 = animal(scene,EntityType.HORSE,hub,GIN_RADIUS,incoming2,Variant.BLACK);
        controls(scene,AnimalPonderMotion.position(hub,GIN_RADIUS,incoming2).add(0,1.25,0),new ItemStack(BlockRegister.YOKE.get()),30);
        sidebar(scene,95,GIN_YOKE_TEXT);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,12);
        evidence(scene,"horse_gin_yoke_selection");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,24);
        controls(scene,hubTop,new ItemStack(BlockRegister.YOKE.get()),40);
        preview(scene,hub,2,horse2,AttachmentMode.YOKE);
        workers.add(new AnimalPonderMotion.Sweep(horse2,2));
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,105);

        double incoming3=incomingAngle(phase,3,36);
        var cow2 = animal(scene,EntityType.COW,hub,GIN_RADIUS,incoming3,Variant.CHESTNUT);
        controls(scene,AnimalPonderMotion.position(hub,GIN_RADIUS,incoming3).add(0,1.25,0),new ItemStack(BlockRegister.HARNESS.get()),30);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,36);
        controls(scene,hubTop,new ItemStack(BlockRegister.HARNESS.get()),40);
        preview(scene,hub,3,cow2,AttachmentMode.HARNESS);
        workers.add(new AnimalPonderMotion.Sweep(cow2,3));
        sidebar(scene,100,"Up to four evenly spaced workers. The slowest active RPM governs speed; stress capacity adds.");
        scene.effects().rotationSpeedIndicator(hub.below());
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,110);
        evidence(scene,"horse_gin","horse_gin_full_team");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,28);

        // Demonstrate actual invalid positions, then restore the identical walking floor and sweep.
        BlockPos obstruction = hub.east(4).above(3);
        scene.world().setBlock(obstruction,Blocks.STONE.defaultBlockState(),false);
        scene.world().showSection(util.select().position(obstruction),Direction.DOWN);
        scene.world().setKineticSpeed(machine,0);
        scene.overlay().showOutline(PonderPalette.RED,"gin_obstruction",util.select().position(obstruction),85);
        sidebar(scene,85,"An overhead obstruction stops the whole team. Remove it to resume.");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,0,25);
        evidence(scene,"horse_gin_stopped");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,0,65);
        scene.world().destroyBlock(obstruction);
        scene.world().setKineticSpeed(machine,3);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,22);
        evidence(scene,"horse_gin_resumed");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,22);
        BlockPos missing = hub.north(4).below();
        scene.world().destroyBlock(missing);
        scene.world().setKineticSpeed(machine,0);
        scene.overlay().showOutline(PonderPalette.RED,"gin_hole",util.select().position(missing),70);
        sidebar(scene,70,"Holes or unsafe walking tiles stop work. Restore a safe track.");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,0,75);
        scene.world().setBlock(missing,Blocks.POLISHED_ANDESITE.defaultBlockState(),false);
        scene.world().setKineticSpeed(machine,3);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,35);

        BlockPos torch = hub.north(2);
        scene.world().setBlock(torch,Blocks.REDSTONE_BLOCK.defaultBlockState(),false);
        scene.world().showSection(util.select().position(torch),Direction.DOWN);
        scene.world().setKineticSpeed(machine,0);
        Selection ports=util.select().fromTo(hub.offset(-1,0,-2),hub.offset(1,0,-2))
                .add(util.select().fromTo(hub.offset(-1,0,2),hub.offset(1,0,2)))
                .add(util.select().fromTo(hub.offset(-2,0,-1),hub.offset(-2,0,1)))
                .add(util.select().fromTo(hub.offset(2,0,-1),hub.offset(2,0,1)));
        scene.overlay().showOutline(PonderPalette.BLUE,"gin_redstone_ports",ports,95);
        sidebar(scene,90,"Default HIGH_STOPS: power any of the four outer control sides to stop every worker.");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,0,25);
        evidence(scene,"horse_gin_redstone_stopped");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,0,70);
        ItemStack wrench = new ItemStack(AllItems.WRENCH.get());
        controls(scene,hubTop,wrench,60);
        sidebar(scene,90,"Wrench: HIGH_RUNS requires a signal to work.");
        scene.world().setKineticSpeed(machine,3);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,95);
        evidence(scene,"horse_gin_redstone_resumed");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,28);
        controls(scene,hubTop,wrench,50);
        sidebar(scene,90,"Next mode: IGNORE. Another click returns to HIGH_STOPS.");
        scene.world().destroyBlock(torch);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,100);

        scene.overlay().showControls(hubTop,Pointing.RIGHT,50).rightClick();
        sidebar(scene,90,"Empty-hand right-click releases the nearest worker and returns its attachment. Others keep working.");
        preview(scene,hub,3,null,AttachmentMode.VANILLA_LEASH);
        scene.world().modifyEntity(cow2,Entity::discard);
        workers.remove(3);
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,100);
        evidence(scene,"horse_gin_released");
        phase = AnimalPonderMotion.walk(scene,workers,hub,GIN_RADIUS,phase,WALK_SPEED,28);
        sidebar(scene,80,"Release all workers or break the hub. Foundation and output shaft stay in place.");
        for (var sweep : List.copyOf(workers)) {
            preview(scene,hub,sweep.slot(),null,AttachmentMode.VANILLA_LEASH);
            scene.world().modifyEntity(sweep.animal(),Entity::discard);
        }
        scene.world().modifyEntity(knot,Entity::discard);
        occupied(scene,hub,false,false);
        scene.world().setKineticSpeed(machine,0);
        scene.idle(85);
        scene.markAsFinished();
    }

    public static void intro(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("horse_crank", "Using Horse Crank");
        scene.configureBasePlate(0,0,8);
        scene.scaleSceneView(.84f);
        scene.removeShadow();
        BlockPos hub = CRANK_HUB;
        Vec3 hubTop = util.vector().topOf(hub);
        Selection deck = floor(util,hub,6);
        Selection path = ring(util,hub,(float)CRANK_RADIUS);
        scene.world().setBlocks(util.select().everywhere(),Blocks.AIR.defaultBlockState(),false);
        scene.world().setBlocks(deck,Blocks.POLISHED_ANDESITE.defaultBlockState(),false);
        Selection transmission = output(scene,util,hub,7);
        Selection machine = util.select().position(hub).add(transmission.copy());
        scene.world().setBlock(hub,BlockRegister.HORSE_CRANK.getDefaultState(),false);
        scene.world().modifyBlockEntity(hub,HorseCrankTileEntity.class,PonderSweepPreview::clear);
        scene.world().showSection(util.select().position(hub),Direction.DOWN);
        scene.idle(15);
        caption(scene,60,hubTop,"A Horse Crank is driven by one eligible animal.");
        scene.idle(65);
        scene.world().showSection(deck,Direction.DOWN);
        scene.world().showSection(transmission,Direction.DOWN);
        scene.overlay().showOutline(PonderPalette.GREEN,"crank_path",path,90);
        caption(scene,90,util.vector().topOf(hub.east(2).below()),"Build a circular path. Use valid materials; avoid holes, liquids and obstacles.");
        scene.idle(95);
        scene.world().setBlocks(path,Blocks.STONE_BRICKS.defaultBlockState(),false);
        caption(scene,65,util.vector().topOf(hub.east(2).below()),"Better path materials improve output. Walking radius depends on the worker.");
        scene.idle(70);
        double phase = Math.PI*.75;
        var horse = animal(scene,EntityType.HORSE,hub,CRANK_RADIUS,phase,Variant.CHESTNUT);
        scene.idle(8);
        controls(scene,AnimalPonderMotion.position(hub,CRANK_RADIUS,phase).add(0,1.25,0),LEAD,30);
        sidebar(scene,85,"Leash one eligible animal, then right-click the crank with the lead to start work.");
        scene.idle(36);
        controls(scene,hubTop,LEAD,40);
        scene.idle(23);
        var knot = leadKnot(scene,hub);
        leash(scene,horse,knot);
        occupied(scene,hub,true,true);
        scene.world().setKineticSpeed(machine,5);
        scene.effects().indicateSuccess(hub);
        scene.effects().rotationSpeedIndicator(hub);
        phase = AnimalPonderMotion.walk(scene,List.of(new AnimalPonderMotion.Sweep(horse,0)),hub,CRANK_RADIUS,phase,WALK_SPEED,100);
        evidence(scene,"horse_crank","horse_crank_horse");
        phase = AnimalPonderMotion.walk(scene,List.of(new AnimalPonderMotion.Sweep(horse,0)),hub,CRANK_RADIUS,phase,WALK_SPEED,28);
        scene.world().modifyEntity(horse,Entity::discard);
        scene.world().modifyEntity(knot,Entity::discard);
        occupied(scene,hub,false,false);
        scene.world().setKineticSpeed(machine,0);
        scene.idle(10);
        var cow = animal(scene,EntityType.COW,hub,CRANK_RADIUS,phase,Variant.CHESTNUT);
        controls(scene,AnimalPonderMotion.position(hub,CRANK_RADIUS,phase).add(0,1.25,0),
                new ItemStack(BlockRegister.HARNESS.get()),30);
        sidebar(scene,85,CRANK_HARNESS_TEXT);
        scene.idle(12);
        evidence(scene,"horse_crank_harness_selection");
        controls(scene,hubTop,new ItemStack(BlockRegister.HARNESS.get()),40);
        scene.idle(23);
        preview(scene,hub,0,cow,AttachmentMode.HARNESS);
        occupied(scene,hub,true,false);
        scene.world().setKineticSpeed(machine,3);
        List<AnimalPonderMotion.Sweep> worker = List.of(new AnimalPonderMotion.Sweep(cow,0));
        phase = AnimalPonderMotion.walk(scene,worker,hub,CRANK_RADIUS,phase,WALK_SPEED,90);
        evidence(scene,"horse_crank_cow");
        phase = AnimalPonderMotion.walk(scene,worker,hub,CRANK_RADIUS,phase,WALK_SPEED,28);
        BlockPos cog = hub.north();
        scene.world().setBlock(cog,AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS,Direction.Axis.Y),false);
        scene.world().showSection(util.select().position(cog),Direction.DOWN);
        scene.world().setKineticSpeed(util.select().position(cog),-3);
        caption(scene,65,util.vector().topOf(cog),"Take rotation from a side cogwheel...");
        phase = AnimalPonderMotion.walk(scene,worker,hub,CRANK_RADIUS,phase,WALK_SPEED,70);
        scene.world().hideSection(util.select().position(cog),Direction.UP);
        scene.overlay().showOutline(PonderPalette.GREEN,"crank_shaft",transmission,70);
        caption(scene,70,util.vector().centerOf(hub.below()),"...or from the shaft underneath the crank.");
        phase = AnimalPonderMotion.walk(scene,worker,hub,CRANK_RADIUS,phase,WALK_SPEED,75);
        caption(scene,65,hubTop,"The top is not a kinetic output.");
        phase = AnimalPonderMotion.walk(scene,worker,hub,CRANK_RADIUS,phase,WALK_SPEED,70);
        BlockPos torch = hub.south();
        scene.world().setBlock(torch,Blocks.REDSTONE_TORCH.defaultBlockState(),false);
        scene.world().showSection(util.select().position(torch),Direction.DOWN);
        scene.world().setKineticSpeed(machine,0);
        sidebar(scene,80,"Default HIGH_STOPS: redstone stops worker and shaft. A wrench changes the mode.");
        phase = AnimalPonderMotion.walk(scene,worker,hub,CRANK_RADIUS,phase,0,25);
        evidence(scene,"horse_crank_stopped");
        AnimalPonderMotion.walk(scene,worker,hub,CRANK_RADIUS,phase,0,60);
        scene.overlay().showControls(hubTop,Pointing.RIGHT,40).rightClick();
        sidebar(scene,65,"Empty-hand right-click releases the worker and returns its attachment.");
        preview(scene,hub,0,null,AttachmentMode.HARNESS);
        occupied(scene,hub,false,false);
        scene.idle(12);
        evidence(scene,"horse_crank_harness_released");
        scene.idle(53);
        scene.markAsFinished();
    }
}
