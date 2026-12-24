package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GinHitboxesTest {
    @Test void eachAttachmentHasDistinctPresentationAndOnlyYokeIsRigid() {
        var lead=GinAttachmentAppearance.of(net.steampn.createhorsepower.content.attachment.AttachmentMode.VANILLA_LEASH);
        var harness=GinAttachmentAppearance.of(net.steampn.createhorsepower.content.attachment.AttachmentMode.HARNESS);
        var yoke=GinAttachmentAppearance.of(net.steampn.createhorsepower.content.attachment.AttachmentMode.YOKE);
        var virtual=GinAttachmentAppearance.of(net.steampn.createhorsepower.content.attachment.AttachmentMode.VIRTUAL_TETHER);
        assertEquals(0,lead.leatherTraces()); assertFalse(lead.rigidYoke());
        assertEquals(2,harness.leatherTraces()); assertFalse(harness.rigidYoke());
        assertEquals(2,yoke.leatherTraces()); assertTrue(yoke.rigidYoke());
        assertTrue(harness.traceWidth()<yoke.traceWidth());
        assertEquals(1,virtual.leatherTraces()); assertFalse(virtual.rigidYoke());
    }

    @Test void vanillaLeadAnchorUsesExactQuantizedSweepTips() {
        BlockPos pos=new BlockPos(7,20,-5);
        Vec3 origin=Vec3.atBottomCenterOf(pos);
        double angle=.73, radius=Math.round(4.53f*16)/16.0;
        for(int i=0;i<4;i++) {
            Vec3 tip=GinAttachmentAppearance.leadAnchor(pos,4.53f,angle,i);
            double direction=angle+i*Math.PI/2;
            assertEquals(origin.x+radius*Math.cos(direction),tip.x,1e-7);
            assertEquals(origin.y+47/16.0,tip.y,1e-7);
            assertEquals(origin.z+radius*Math.sin(direction),tip.z,1e-7);
        }
    }

    @Test void reservedBaseCellsPartitionTheAuthoredModelExactly() {
        var combined = Shapes.empty();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            var cell = GinHitboxes.baseCell(x, z);
            assertFalse(cell.isEmpty());
            assertTrue(cell.bounds().minX >= 0 && cell.bounds().maxX <= 1
                    && cell.bounds().minZ >= 0 && cell.bounds().maxZ <= 1);
            combined = Shapes.or(combined, cell.move(x, 0, z));
        }
        assertFalse(Shapes.joinIsNotEmpty(combined, GinHitboxes.BASE, BooleanOp.NOT_SAME));
    }
    @Test void sideOnTipAndBeamArePickedWithoutControllerCell() {
        for(int radius=48;radius<=96;radius+=4) {
            var geometry=GinHitboxes.build(radius,0,15);
            double x=radius/16d-.3+.5;
            var hit=geometry.clip(new Vec3(x,3.3,-2),new Vec3(x,3.3,2),BlockPos.ZERO);
            assertNotNull(hit,"outer beam/tip at radius "+radius);
            assertEquals(BlockPos.ZERO,hit.getBlockPos());
            assertTrue(hit.getLocation().x>2.5);
            assertNull(geometry.clip(new Vec3(2,3.3,1.7),new Vec3(3,3.3,1.7),BlockPos.ZERO));
        }
    }

    @Test void rotatedCrossAndYokesFollowWorkerAngle() {
        var geometry=GinHitboxes.build(96,Math.PI/4,1);
        double diagonal=6/Math.sqrt(2)+.5;
        assertNotNull(geometry.clip(new Vec3(diagonal,3.3,diagonal-1),
                new Vec3(diagonal,3.3,diagonal+1),BlockPos.ZERO));
        assertNull(geometry.clip(new Vec3(5,3.3,-1),new Vec3(5,3.3,1.5),BlockPos.ZERO));
        // Yoke is present only at its loaded sweep. Flexible traces are not solid.
        var occupied=GinHitboxes.build(72,0,1);
        var empty=GinHitboxes.build(72,0,0);
        assertNotNull(occupied.clip(new Vec3(5,2.78,-1),new Vec3(5,2.78,2),BlockPos.ZERO));
        assertNull(empty.clip(new Vec3(5,2.78,-1),new Vec3(5,2.78,2),BlockPos.ZERO));
    }

    @Test void outlineIsOneExactRotatedCuboidNotVoxelStairSteps() {
        double angle=Math.PI/4;
        var geometry=GinHitboxes.build(72,angle,15);
        Vec3 origin=new Vec3(.5,0,.5),radial=new Vec3(Math.cos(angle),0,Math.sin(angle)),side=new Vec3(-radial.z,0,radial.x);
        Vec3 at=origin.add(radial.scale(3.5)).add(0,3.3,0);
        int index=geometry.selectionIndex(at.add(side.scale(2)),at.subtract(side.scale(2)),BlockPos.ZERO);
        assertTrue(index>=0);
        var box=geometry.selectionBox(index);
        assertNotNull(box);
        assertEquals(1,box.axisX().length(),1e-7);
        assertEquals(0,box.axisX().dot(box.axisZ()),1e-7);
        assertTrue(Math.abs(box.axisX().x)>.1 && Math.abs(box.axisX().z)>.1);
        assertEquals(2*box.halfExtents().x,box.corner(0).distanceTo(box.corner(1)),1e-7);
        assertEquals(2*box.halfExtents().y,box.corner(0).distanceTo(box.corner(2)),1e-7);
        assertEquals(2*box.halfExtents().z,box.corner(0).distanceTo(box.corner(4)),1e-7);
        assertEquals(8,java.util.stream.IntStream.range(0,8).mapToObj(box::corner).distinct().count());
        var rotated = box.orientation().transform(new org.joml.Vector3f(1,0,0));
        assertEquals(box.axisX().x,rotated.x,1e-6);
        assertEquals(box.axisX().y,rotated.y,1e-6);
        assertEquals(box.axisX().z,rotated.z,1e-6);
        // Same part index at a different frame angle tracks the visual rotation.
        var next=GinHitboxes.build(72,angle+.1,15).selectionBox(index);
        assertNotNull(next);
        assertTrue(next.axisX().distanceTo(box.axisX())>.05);
    }

    @Test void collisionVoxelsContainRigidPartsAndNotWalkingRingOrEmptyGaps() {
        var geometry=GinHitboxes.build(72,0,15);
        var shape=geometry.shape();
        assertTrue(Shapes.joinIsNotEmpty(shape,Shapes.create(new AABB(3,3.2,.42,3.2,3.35,.6)),BooleanOp.AND));
        assertFalse(Shapes.joinIsNotEmpty(shape,Shapes.create(new AABB(3,3.2,1.5,3.2,3.35,1.7)),BooleanOp.AND));
        assertFalse(Shapes.joinIsNotEmpty(shape,Shapes.create(new AABB(4.5,0,.2,5.5,1.8,.8)),BooleanOp.AND));
        assertTrue(Shapes.joinIsNotEmpty(shape,Shapes.create(new AABB(.35,2.2,.35,.65,2.4,.65)),BooleanOp.AND));
        assertSame(shape,geometry.shape(),"Cache the sparse grid for repeated queries");
        var localOutline=geometry.outline(new Vec3(3.5,3.3,-2),new Vec3(3.5,3.3,2),BlockPos.ZERO);
        assertTrue(localOutline.bounds().minX>2,"Only outline the selected rigid beam");
        assertFalse(geometry.collisions(new AABB(4.5,0,.2,5.5,1.8,.8),BlockPos.ZERO).iterator().hasNext());
    }
}
