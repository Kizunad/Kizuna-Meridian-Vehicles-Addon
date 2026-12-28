package dev.kizuna.meridian.vehicles;

import static dev.kizuna.meridian.vehicles.WatercraftGameTest.check;

import dev.kizuna.meridian.human.fabric.TestRealms;
import dev.kizuna.meridian.protocol.pb.BodyMessages.Realm;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.vehicles.siege.HeavyBolt;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** 弩枪打寻常人形，头和躯干一箭放倒，腿只废腿；玩家和头目挨一箭不死。 */
public final class HeavyBoltGameTest {
    private static final double HEAD = 0.88;
    private static final double TORSO = 0.6;
    private static final double SHIN = 0.2;
    private static final double RUN_UP = 3;
    /** 头二十点，胸四十点，腹和骨盆各三十点；掉到这么低算重伤。 */
    private static final Set<String> VITALS = Set.of("head", "chest", "abdomen", "pelvis");
    private static final double MAIMED = 12;
    private static final int SETTLE = 20;
    private static final int LANDED = SETTLE + 10;
    private static final List<EntityType<? extends Mob>> ORDINARY =
            List.of(EntityTypes.ZOMBIE, EntityTypes.HUSK, EntityTypes.SKELETON, EntityTypes.PILLAGER);

    private static Mob stand(GameTestHelper test, EntityType<? extends Mob> type, int lane) {
        var level = test.getLevel();
        Mob mob = type.create(level, EntitySpawnReason.COMMAND);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.snapTo(test.absoluteVec(new Vec3(3 + lane * 4, 1, 10)), 180, 0);
        level.addFreshEntity(mob);
        return mob;
    }

    /** 从身前几格平射，正对中线，打在身高的 share 处。 */
    private static void shoot(LivingEntity target, double share) {
        var level = target.level();
        HeavyBolt bolt = VehiclesMod.boltType().create(level, EntitySpawnReason.COMMAND);
        bolt.setPos(target.position().add(0, target.getBbHeight() * share, -RUN_UP));
        bolt.setDeltaMovement(0, 0, HeavyBolt.SPEED);
        level.addFreshEntity(bolt);
    }

    private static void fells(GameTestHelper test, double share) {
        Yard.floor(test);
        List<Mob> targets = IntStream.range(0, ORDINARY.size())
                .mapToObj(lane -> stand(test, ORDINARY.get(lane), lane)).toList();
        test.runAfterDelay(SETTLE, () -> targets.forEach(target -> {
            check(test, VanillaDamageFabric.inspectBody(target).isPresent(), target.getType() + " 没有身体");
            shoot(target, share);
        }));
        test.runAfterDelay(LANDED, () -> {
            targets.forEach(target -> check(test, !target.isAlive(), target.getType() + " 挨了一箭没倒"));
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void torsoFellsOrdinaryBodies(GameTestHelper test) {
        fells(test, TORSO);
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void headFellsOrdinaryBodies(GameTestHelper test) {
        fells(test, HEAD);
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void legIsRuinedButNotFatal(GameTestHelper test) {
        Yard.floor(test);
        Mob target = stand(test, EntityTypes.ZOMBIE, 0);
        test.runAfterDelay(SETTLE, () -> shoot(target, SHIN));
        test.runAfterDelay(LANDED, () -> {
            check(test, target.isAlive(), "打腿不该当场死");
            boolean ruined = VanillaDamageFabric.inspectBody(target).orElseThrow().getPartStatesList().stream()
                    .anyMatch(part -> part.getHp() <= 0 && part.getId().matches(".*_(thigh|lower_leg|foot)"));
            check(test, ruined, "腿没废");
            test.succeed();
        });
    }

    private static void ironcladLives(GameTestHelper test, double share) {
        Yard.floor(test);
        ServerPlayer player = Yard.join(test, new Vec3(12, 1, 10));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        test.runAfterDelay(SETTLE, () -> shoot(player, share));
        test.runAfterDelay(LANDED, () -> {
            boolean alive = player.isAlive();
            boolean maimed = VanillaDamageFabric.inspectBody(player).orElseThrow().getPartStatesList().stream()
                    .anyMatch(part -> VITALS.contains(part.getId()) && part.getHp() < MAIMED);
            Yard.leave(player);
            check(test, alive, "穿铁甲的玩家被一箭射死");
            check(test, maimed, "穿铁甲的玩家没受重伤");
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void ironcladPlayerSurvivesTorso(GameTestHelper test) {
        ironcladLives(test, TORSO);
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void ironcladPlayerSurvivesHead(GameTestHelper test) {
        ironcladLives(test, HEAD);
    }

    /** 眼下没有第三境的生物，拿升到第三境、什么都没穿的玩家来验。 */
    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void thirdRealmSurvivesBareChested(GameTestHelper test) {
        Yard.floor(test);
        ServerPlayer adept = Yard.join(test, new Vec3(12, 1, 10));
        TestRealms.raise(adept, Realm.ESSENCE_TRANSFORMATION);
        test.runAfterDelay(SETTLE, () -> shoot(adept, TORSO));
        test.runAfterDelay(LANDED, () -> {
            var body = VanillaDamageFabric.inspectBody(adept).orElseThrow();
            boolean alive = adept.isAlive();
            Yard.leave(adept);
            check(test, body.getRealm() == Realm.ESSENCE_TRANSFORMATION, "没升到第三境：" + body.getRealm());
            check(test, alive, "第三境的人被一箭射死");
            test.succeed();
        });
    }

    @GameTest(structure = Yard.STRUCTURE, maxTicks = 60)
    public void bossShrugsItOff(GameTestHelper test) {
        Yard.floor(test);
        Mob wither = stand(test, EntityTypes.WITHER, 2);
        test.runAfterDelay(SETTLE, () -> shoot(wither, TORSO));
        test.runAfterDelay(LANDED, () -> {
            float left = wither.getHealth() / wither.getMaxHealth();
            wither.discard();
            check(test, left > 0.8 && left < 1, "头目挨一箭只该伤一点：" + left);
            test.succeed();
        });
    }
}
