package dev.kizuna.meridian.vehicles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** 斜放的船身切成条以后，还是原来那么大、那个朝向。 */
final class SlabTest {
    private static final Vec3 HALF = new Vec3(0.5, 0.25, 2);
    private static final double EPS = 1.0e-6;

    private static double area(List<AABB> strips) {
        return strips.stream().mapToDouble(strip -> strip.getXsize() * strip.getZsize()).sum();
    }

    private static boolean covers(List<AABB> strips, Vec3 at) {
        return strips.stream().anyMatch(strip -> strip.contains(at));
    }

    @Test
    void squareSlabIsOneBox() {
        List<AABB> strips = new Slab(new Vec3(1, 1, 1), HALF, 90).strips();
        assertEquals(1, strips.size());
        assertEquals(4, strips.getFirst().getXsize(), 1.0e-3);
        assertEquals(1, strips.getFirst().getZsize(), 1.0e-3);
    }

    @Test
    void slantedSlabKeepsItsSizeAndHeading() {
        for (float yaw : new float[] {30, -45, 100, 200}) {
            List<AABB> strips = new Slab(Vec3.ZERO, HALF, yaw).strips();
            assertEquals(4, area(strips), 0.08, "朝向 " + yaw);
            assertTrue(covers(strips, VehiclePack.toWorld(new Vec3(0.35, 0, 1.8), yaw)), "朝向 " + yaw);
            assertTrue(!covers(strips, VehiclePack.toWorld(new Vec3(0.65, 0, 0), yaw)), "朝向 " + yaw);
        }
    }

    @Test
    void nearestWayOutIsSideways() {
        var slab = new Slab(Vec3.ZERO, HALF, 0);
        AABB body = AABB.ofSize(new Vec3(0.6, 0, 0.5), 0.6, 1.8, 0.6);
        Vec3 out = slab.wayOut(body);
        assertEquals(0.2, out.x, EPS);
        assertEquals(0, out.z, EPS);
        assertEquals(Vec3.ZERO, slab.wayOut(body.move(0.3, 0, 0)));
        assertEquals(Vec3.ZERO, slab.wayOut(body.move(-0.6, 1.3, 0)));
    }

    @Test
    void slantedWayOutLeavesNothingInside() {
        for (float yaw : new float[] {20, 45, -60, 130}) {
            var slab = new Slab(Vec3.ZERO, HALF, yaw);
            for (Vec3 at : List.of(new Vec3(0.6, 0, 0.5), new Vec3(-0.5, 0, -1.7), new Vec3(0.2, 0, 2.1))) {
                AABB body = AABB.ofSize(VehiclePack.toWorld(at, yaw), 0.6, 1.8, 0.6);
                AABB out = body.move(slab.wayOut(body)).deflate(EPS);
                assertTrue(slab.strips().stream().noneMatch(out::intersects), "朝向 " + yaw + "，从 " + at);
            }
        }
    }
}
