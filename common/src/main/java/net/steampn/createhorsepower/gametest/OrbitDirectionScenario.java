package net.steampn.createhorsepower.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.HorseCrankEngine;
import net.steampn.createhorsepower.blocks.crank.WorkerOrbitMovement;
import net.steampn.createhorsepower.content.crank.RedstoneMode;
import net.steampn.createhorsepower.content.stats.WorkerResolver;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Signed native movement regression against real Create network direction, not an NBT-only speed. */
final class OrbitDirectionScenario {
    private OrbitDirectionScenario() {}

    static void run(GameTestHelper h, boolean gin, int sign) {
        var center = new BlockPos(12,3,12);
        for (int x=-7;x<=7;x++) for (int z=-7;z<=7;z++) {
            h.setBlock(center.offset(x,-1,z),Blocks.POLISHED_ANDESITE);
            for (int y=0;y<=4;y++) h.setBlock(center.offset(x,y,z),Blocks.AIR);
        }
        h.setBlock(center.below(),AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS,Direction.Axis.Y));
        h.setBlock(center,gin?BlockRegister.HORSE_GIN.get():BlockRegister.HORSE_CRANK.get());
        var world=h.getLevel();
        var position=h.absolutePos(center);
        var hub=(AbstractHorseCrankBlockEntity)world.getBlockEntity(position);
        var receiver=(KineticBlockEntity)world.getBlockEntity(position.below());
        hub.setRedstoneMode(RedstoneMode.IGNORE);
        int count=gin?2:1;
        double radius=gin?4.5:2.5;
        List<Cow> workers=new ArrayList<>();
        List<HorseCrankEngine> arms=new ArrayList<>();
        List<UUID> identities=new ArrayList<>();
        List<Vec3> before=new ArrayList<>();
        var timeline=h.startSequence();
        if (sign<0) {
            h.setBlock(center.below(2),AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING,Direction.UP));
            var motor=(CreativeMotorBlockEntity)world.getBlockEntity(position.below(2));
            motor.generatedSpeed.setValue(-16);
            timeline.thenWaitUntil(() -> h.assertTrue(hub.getTheoreticalSpeed()<0 && receiver.getSpeed()<0,
                    "Real reverse Create drive must reach the empty controller before attaching"));
        }
        timeline.thenExecute(() -> {
            var knot=LeashFenceKnotEntity.getOrCreateKnot(world,position);
            for (int i=0;i<count;i++) {
                double angle=i*Math.PI/2;
                var worker=h.spawn(EntityType.COW,i==0?center.east((int)radius):center.south((int)radius));
                worker.setPos(position.getX()+.5+radius*Math.cos(angle),position.getY(),position.getZ()+.5+radius*Math.sin(angle));
                worker.setLeashedTo(knot,false);
                var arm=gin?hub.nearestVacantArm(worker):hub.engine();
                arm.attachWorker(worker,WorkerResolver.resolve(worker,arm.machinePolicy().id().toString()));
                workers.add(worker); arms.add(arm); identities.add(arm.crankInstanceUuid());
            }
        }).thenWaitUntil(() -> {
            h.assertTrue(hub.getGeneratedSpeed()*sign>0 && arms.stream().allMatch(arm->arm.isWorking() && arm.generatedSpeed()*sign>0),
                    "Attached workers must adopt the existing signed source: "+hub.statusLine());
        }).thenExecute(() -> {
            if (sign<0) h.setBlock(center.below(2),Blocks.AIR);
        }).thenWaitUntil(() -> {
            h.assertTrue(hub.getGeneratedSpeed()*sign>0 && receiver.getSpeed()*sign>0
                    && hub.hasNetwork() && receiver.hasNetwork() && hub.getOrCreateNetwork()==receiver.getOrCreateNetwork()
                    && hub.getOrCreateNetwork().sources.containsKey(hub), "Animal machine itself must retain signed drive after external source removal");
        }).thenExecute(() -> workers.forEach(worker->before.add(worker.position())))
        .thenIdle(12).thenExecute(() -> {
            h.assertTrue(hub.getGeneratedSpeed()*sign>0 && receiver.getSpeed()*sign>0,"Mechanical network RPM sign changed during orbit");
            for (int i=0;i<count;i++) {
                var worker=workers.get(i); var arm=arms.get(i); var old=before.get(i);
                double a=WorkerOrbitMovement.angleFromPosition(old.x,old.z,position.getX()+.5,position.getZ()+.5);
                double b=WorkerOrbitMovement.angleFromPosition(worker.getX(),worker.getZ(),position.getX()+.5,position.getZ()+.5);
                double delta=WorkerOrbitMovement.normalizeAngle(b-a);
                h.assertTrue(delta*sign<-.05,"World polar orbit must follow Create's Y-positive quaternion: rpm="+hub.getGeneratedSpeed()+" delta="+delta);
                float yaw=WorkerOrbitMovement.yawFromMovement(worker.getX()-old.x,worker.getZ()-old.z);
                h.assertTrue(Math.abs(Mth.wrapDegrees(worker.getYRot()-yaw))<25,"Worker must face the actual direction travelled");
                h.assertTrue(worker.getUUID().equals(arm.getWorkerUuid()) && identities.get(i).equals(arm.crankInstanceUuid())
                        && arm.isWorkerAttachmentValid(worker), "Direction must not replace identities or attachments");
            }
        }).thenSucceed();
    }
}
