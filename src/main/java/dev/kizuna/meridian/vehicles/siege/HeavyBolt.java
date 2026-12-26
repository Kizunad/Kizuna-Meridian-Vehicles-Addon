package dev.kizuna.meridian.vehicles.siege;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.vehicles.VehicleSounds;
import dev.kizuna.meridian.vehicles.VehiclesMod;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** 弩枪：穿过一个人，扎在第二个身上；盾挡得住，人要退两步。扎住的跟着走一阵再掉下来，能捡回。 */
public final class HeavyBolt extends AbstractArrow {
    public static final double SPEED = 5;
    static final float THROUGH_SHARE = 0.7F;
    private static final EntityDataAccessor<Integer> STUCK_IN =
            SynchedEntityData.defineId(HeavyBolt.class, EntityDataSerializers.INT);
    private static final int NOWHERE = 0;
    private static final int STUCK_TICKS = 200;
    private static final int SHIELD_TICKS = 100;
    private static final double SHIELD_PUSH = 0.9;
    private static final double HALF_GRAVITY = 0.025;
    private static final String PIERCED = "pierced";
    private final IntOpenHashSet passed = new IntOpenHashSet();
    private int pierced;
    private int stuckFor;
    private Vec3 stuckAt = Vec3.ZERO;
    private float stuckYaw;

    public HeavyBolt(EntityType<? extends HeavyBolt> type, Level level) {
        super(type, level);
    }

    static HeavyBolt shot(ServerLevel level, LivingEntity gunner, Vec3 from, Vec3 along) {
        var bolt = new HeavyBolt(VehiclesMod.boltType(), level);
        bolt.setOwner(gunner);
        bolt.setPos(from);
        bolt.pickup = gunner instanceof Player player && player.hasInfiniteMaterials()
                ? Pickup.CREATIVE_ONLY : Pickup.ALLOWED;
        bolt.shoot(along.x, along.y, along.z, (float) SPEED, 0);
        return bolt;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STUCK_IN, NOWHERE);
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        return new ItemStack(VehiclesMod.item("siege_bolt"));
    }

    @Override
    protected double getDefaultGravity() {
        return HALF_GRAVITY;
    }

    @Override
    protected SoundEvent getDefaultHitGroundSoundEvent() {
        return SoundEvents.EMPTY;
    }

    public boolean stuckInSomeone() {
        return entityData.get(STUCK_IN) != NOWHERE;
    }

    @Override
    public void tick() {
        if (!stuckInSomeone()) {
            super.tick();
            return;
        }
        baseTick();
        Entity host = level().getEntity(entityData.get(STUCK_IN));
        if (level() instanceof ServerLevel level) {
            stuckFor++;
            if (host == null || !host.isAlive() || stuckFor > STUCK_TICKS) {
                fallOff(level);
                return;
            }
            setPos(host.position().add(stuckAt.yRot(-(host.getYRot() - stuckYaw) * Mth.DEG_TO_RAD)));
        }
    }

    private void fallOff(ServerLevel level) {
        if (pickup == Pickup.ALLOWED) {
            spawnAtLocation(level, getPickupItem());
        }
        discard();
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        Entity target = hit.getEntity();
        if (target instanceof LivingEntity living && blocked(living)) {
            living.hurtServer(level, source(level, BoltWound.PLAIN_TYPE), weakened(BoltWound.PLAIN));
            knockShield(living);
            stick(living, hit.getLocation());
            VehicleSounds.play(level, position(), "bolt.hit_shield");
            return;
        }
        boolean hurt = strike(level, target);
        VehicleSounds.play(level, position(), "bolt.hit_flesh");
        pierced++;
        boolean stopped = pierced > 1 || !hurt || !(target instanceof LivingEntity);
        if (stopped) {
            stick(target, hit.getLocation());
        } else {
            passed.add(target.getId());
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && !stuckInSomeone() && !passed.contains(target.getId());
    }

    private boolean strike(ServerLevel level, Entity target) {
        if (target instanceof LivingEntity living) {
            var body = VanillaDamageFabric.inspectBody(living);
            if (body.isPresent()) {
                BoltWound wound = BoltWound.on(living, position(), getDeltaMovement());
                return living.hurtServer(level, source(level, wound.damageType()),
                        weakened(wound.damage(ordinary(living, body.get()))));
            }
        }
        return target.hurtServer(level, source(level, BoltWound.PLAIN_TYPE), weakened(BoltWound.PLAIN));
    }

    /** 玩家和头目不算寻常。 */
    private static boolean ordinary(LivingEntity target, BodySnapshot body) {
        return !(target instanceof Player) && !target.is(ConventionalEntityTypeTags.BOSSES)
                && BoltWound.ordinary(target.getBbHeight(), target.getBbWidth(), body.getRealm());
    }

    private float weakened(float damage) {
        return pierced == 0 ? damage : damage * THROUGH_SHARE;
    }

    /** 举着盾，而且盾朝着弩枪来的方向。 */
    private boolean blocked(LivingEntity target) {
        Vec3 facing = Vec3.directionFromRotation(0, target.getYHeadRot());
        return target.isBlocking() && facing.dot(getDeltaMovement()) < 0;
    }

    private void knockShield(LivingEntity target) {
        ItemStack shield = target.getItemBlockingWith();
        if (target instanceof Player player && shield != null) {
            player.getCooldowns().addCooldown(shield, SHIELD_TICKS);
        }
        target.stopUsingItem();
        Vec3 push = getDeltaMovement().multiply(1, 0, 1).normalize().scale(SHIELD_PUSH);
        target.push(push);
        target.hurtMarked = true;
    }

    private void stick(Entity host, Vec3 at) {
        setDeltaMovement(Vec3.ZERO);
        setPos(at);
        stuckAt = at.subtract(host.position());
        stuckYaw = host.getYRot();
        entityData.set(STUCK_IN, host.getId());
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        boolean wood = level().getBlockState(hit.getBlockPos()).is(BlockTags.MINEABLE_WITH_AXE);
        super.onHitBlock(hit);
        VehicleSounds.play(level(), position(), wood ? "bolt.hit_wood" : "bolt.hit_stone");
    }

    private DamageSource source(ServerLevel level, String type) {
        ResourceKey<DamageType> key = ResourceKey.create(Registries.DAMAGE_TYPE, VehiclesMod.id(type));
        Entity gunner = getOwner();
        return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key), this,
                gunner == null ? this : gunner);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt(PIERCED, pierced);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        pierced = input.getIntOr(PIERCED, 0);
    }
}
