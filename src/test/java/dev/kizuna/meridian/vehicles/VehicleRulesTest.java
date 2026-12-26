package dev.kizuna.meridian.vehicles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.kizuna.meridian.protocol.pb.BodyMessages.Realm;
import dev.kizuna.meridian.vehicles.craft.CraftSpec;
import dev.kizuna.meridian.vehicles.craft.PoleReach;
import dev.kizuna.meridian.vehicles.craft.Stroke;
import dev.kizuna.meridian.vehicles.craft.StrokeSpec;
import dev.kizuna.meridian.vehicles.crew.Effort;
import dev.kizuna.meridian.vehicles.siege.BoltWound;
import dev.kizuna.meridian.vehicles.siege.Traverse;
import dev.kizuna.meridian.vehicles.siege.Winding;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** 不用开游戏就能核的数：船速、转舵、出力、绞弦、左右转、数据包。 */
final class VehicleRulesTest {
    private static final double EPS = 1.0e-6;
    private static final int TICKS_PER_SECOND = 20;

    private static double cruise(CraftSpec craft, String pack) {
        Beat beat = VehiclePack.load(pack).beats().get("vehicle_" + craft.clip(Stroke.PUSH));
        StrokeSpec stroke = craft.stroke();
        double speed = 0;
        double covered = 0;
        int cycles = 20;
        double total = cycles * beat.ticks();
        for (int tick = 0; tick < total; tick++) {
            double phase = tick / beat.ticks() % 1;
            speed = (speed + stroke.push() * beat.drive(phase, phase + 1 / beat.ticks())) * stroke.drag();
            covered += tick >= total / 2 ? speed : 0;
        }
        return covered / (total / 2) * TICKS_PER_SECOND;
    }

    @Test
    void ordinaryBodyCruisesAtDesignedSpeed() {
        assertEquals(3, cruise(CraftSpec.RAFT, "raft"), 0.25);
        assertEquals(4.5, cruise(CraftSpec.FISHING_BOAT, "fishing_boat"), 0.35);
    }

    @Test
    void boltWoundsFollowWhereItPasses() {
        assertEquals(BoltWound.HEAD, BoltWound.at(0.9, 0));
        assertEquals(BoltWound.TORSO, BoltWound.at(0.6, 0.1));
        assertEquals(BoltWound.ARMS, BoltWound.at(0.6, 0.2));
        assertEquals(BoltWound.LEGS, BoltWound.at(0.2, 0.2));
        // 人的头是 20 点、胸是 40 点：玩家头胸各挨一下，光着身子也还剩一口气。
        assertTrue(BoltWound.HEAD.damage(false) < 20);
        assertTrue(BoltWound.TORSO.damage(false) < 40);
        assertTrue(BoltWound.ordinary(1.95, 0.6, Realm.TRUE_QI));
        assertFalse(BoltWound.ordinary(1.95, 0.6, Realm.ESSENCE_TRANSFORMATION));
        assertFalse(BoltWound.ordinary(2.7, 1.4, Realm.WANDERING_QI));
    }

    @Test
    void stringFollowsTheWinch() {
        assertEquals(450, Winding.turned(4), EPS);
        assertEquals(45, Winding.turned(0.4), EPS);
        assertTrue(Winding.swiftness(0.8, 0.85) < 0.5);
        assertTrue(Winding.swiftness(0.4, 0.45) > 1.5);
        double wound = 0;
        for (int tick = 0; tick < 80; tick++) {
            wound += Winding.step(1) * Winding.swiftness(tick * 0.05, tick * 0.05 + 0.05);
        }
        assertEquals(1, wound, EPS);
    }

    @Test
    void oneTurningStrokeTurnsTheDesignedAngle() {
        StrokeSpec stroke = CraftSpec.RAFT.stroke();
        double spin = stroke.turnPush();
        double turned = 0;
        for (int tick = 0; tick < 200; tick++) {
            turned += spin;
            spin *= StrokeSpec.TURN_DRAG;
        }
        assertEquals(stroke.turnDegrees(), turned, 0.01);
    }

    @Test
    void poleLosesTheBottom() {
        assertEquals(1, PoleReach.share(3), EPS);
        assertEquals(0.3, PoleReach.share(5), EPS);
        assertEquals(0, PoleReach.share(5.1), EPS);
    }

    @Test
    void woundsAndStrengthChangeEffort() {
        assertEquals(1, Effort.of(1, 1, 1, false).power(), EPS);
        assertTrue(Effort.of(1.8, 1.8, 1.8, false).power() <= 1.6);
        assertTrue(Effort.of(1.5, 0, 1.5, false).power() <= 0.6);
        assertTrue(Effort.of(0, 0.1, 1, false).armless());
        assertFalse(Effort.of(0, 1, 1, false).armless());
        assertEquals(0.5, Effort.of(1, 1, 1, true).power(), EPS);
    }

    @Test
    void windingTimesMatchTheDesign() {
        assertEquals(80, 1 / Winding.step(1), EPS);
        assertEquals(80 / 1.7, 1 / Winding.step(1, 1), EPS);
        assertEquals(35, 1 / Winding.step(1.6, 1.6, 1.6), EPS);
        assertEquals(0, Winding.step(0, 0, 0), EPS);
        assertEquals(-41, Winding.claw(0), EPS);
        assertEquals(-9.5, Winding.claw(1), EPS);
    }

    @Test
    void stockTurnsBeforeTheWholeFrame() {
        Traverse aim = Traverse.STRAIGHT;
        for (int tick = 0; tick < 6; tick++) {
            aim = aim.toward(90, 2);
        }
        assertEquals(new Traverse(0, 12), aim);
        for (int tick = 0; tick < 60; tick++) {
            aim = aim.toward(90, 2);
        }
        assertEquals(60, aim.total(), EPS);
        assertEquals(48, aim.bed(), EPS);
        assertEquals(46, aim.toward(-90, 14).total(), EPS);
        assertEquals(48, aim.toward(-90, 14).bed(), EPS);
    }

    @Test
    void localAndWorldAgree() {
        // 朝南（0 度）时车头是 +Z、左手边是 +X；朝西（90 度）时车头是 -X。
        assertTrue(VehiclePack.toWorld(new Vec3(1, 0, 2), 0).distanceTo(new Vec3(1, 0, 2)) < EPS);
        assertTrue(VehiclePack.toWorld(new Vec3(0, 0, 2), 90).distanceTo(new Vec3(-2, 0, 0)) < 1.0e-3);
        Vec3 there = VehiclePack.toWorld(new Vec3(1, 2, 3), 37);
        assertTrue(VehiclePack.toLocal(there, 37).distanceTo(new Vec3(1, 2, 3)) < 1.0e-3);
    }

    @Test
    void packsHoldEverySeatAndClip() {
        for (var entry : Map.of("raft", CraftSpec.RAFT, "fishing_boat", CraftSpec.FISHING_BOAT).entrySet()) {
            VehiclePack pack = VehiclePack.load(entry.getKey());
            entry.getValue().seats().forEach(seat -> pack.mount(seat.mount()));
            assertTrue(pack.waterline() > 0);
            var clips = VehiclePack.read(entry.getKey() + ".clips.json").getAsJsonObject("clips");
            for (var stroke : Stroke.values()) {
                boolean used = entry.getValue().poled() || stroke != Stroke.DRIFT;
                String clip = "vehicle_" + entry.getValue().clip(stroke);
                assertTrue(!used || clips.has(clip), stroke.name());
                Beat beat = pack.beats().get(clip);
                assertTrue(!stroke.works() || beat.to() > beat.from() && beat.from() > 0, stroke.name());
            }
        }
    }
}
