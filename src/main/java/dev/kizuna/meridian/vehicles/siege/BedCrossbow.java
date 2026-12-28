package dev.kizuna.meridian.vehicles.siege;

import dev.kizuna.meridian.vehicles.Rig;
import dev.kizuna.meridian.vehicles.VehiclePack;
import dev.kizuna.meridian.vehicles.VehicleSounds;
import dev.kizuna.meridian.vehicles.VehiclesMod;
import dev.kizuna.meridian.vehicles.crew.CrewBody;
import dev.kizuna.meridian.vehicles.crew.CrewOrder;
import dev.kizuna.meridian.vehicles.crew.Effort;
import dev.kizuna.meridian.vehicles.crew.Seat;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** 床弩：弩手瞄准、绞弦、装枪、放，绞盘两边还能各站一个人帮着绞。 */
public final class BedCrossbow extends Rig {
    public static final List<Seat> SEATS = List.of(new Seat("gunner", Seat.Duty.OPERATOR),
            new Seat("winch_l", Seat.Duty.HELPER, "crossbow_wait_l"),
            new Seat("winch_r", Seat.Duty.HELPER, "crossbow_wait_r"));
    public static final String FIRE_CLIP = "crossbow_fire";
    public static final String LOAD_CLIP = "crossbow_load";
    public static final String CRANK_CLIP = "crossbow_crank";
    private static final EntityDataAccessor<Float> STOCK =
            SynchedEntityData.defineId(BedCrossbow.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> RAISED =
            SynchedEntityData.defineId(BedCrossbow.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> WOUND =
            SynchedEntityData.defineId(BedCrossbow.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> LOADED =
            SynchedEntityData.defineId(BedCrossbow.class, EntityDataSerializers.BOOLEAN);
    private static final double TURN_STEP = 2;
    private static final double LOWEST = -10;
    private static final double HIGHEST = 20;
    /** 弩身放平到这么多度以内，手才够得着绞盘。 */
    private static final double LEVEL = 1;
    private static final String BASE_BONE = "root";
    private static final int FULL_TURN = 360;
    private static final int LOAD_TICKS = 20;
    /** 装到第几刻弩枪落进槽里。 */
    private static final int PLACE_TICKS = 8;
    private static final int FIRE_TICKS = 16;
    /** 扳机扳下到弦弹直的刻数。 */
    private static final int LOOSE_TICKS = 3;
    private static final int READ_EVERY = 20;
    private static final int CLACKS = 16;
    private static final double TIRE_FULL_WIND = 0.06;
    private static final int WRECK_STICKS = 12;
    private static final int WRECK_STRING = 4;
    private static final double GROUND_GRAVITY = 0.08;

    private Traverse traverse = Traverse.STRAIGHT;
    private float home;
    private CrewOrder last = CrewOrder.NONE;
    private int loading;
    private int recoil;
    private long crankStart;
    private long cycleEnd;
    private double crankPace;
    private final Effort[] efforts = {Effort.ORDINARY, Effort.ORDINARY, Effort.ORDINARY};

    public BedCrossbow(EntityType<? extends BedCrossbow> type, Level level, VehiclePack pack) {
        super(type, level, pack, SEATS);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STOCK, 0F);
        builder.define(RAISED, 0F);
        builder.define(WOUND, 0F);
        builder.define(LOADED, false);
    }

    /** 放下时朝哪，左右转都从这里算起。 */
    public void place(float yaw) {
        home = yaw;
        setYRot(yaw);
    }

    /** 随建筑摆出来时，建筑怎么转，正前方跟着怎么转。 */
    @Override
    public float rotate(Rotation rotation) {
        home = Mth.wrapDegrees(home + rotation.rotate(0, FULL_TURN));
        return super.rotate(rotation);
    }

    /** 原版摆结构时，不镜像也会来问一次。 */
    @Override
    public float mirror(Mirror mirror) {
        float mirrored = super.mirror(mirror);
        home = Mth.wrapDegrees(home + mirrored - getYRot());
        return mirrored;
    }

    /** 弩身在架上转了多少度，往右为正。 */
    public float stockYaw() {
        return entityData.get(STOCK);
    }

    /** 弩身抬高多少度。 */
    public float raised() {
        return entityData.get(RAISED);
    }

    /** 弦绞了几成。 */
    public float wound() {
        return entityData.get(WOUND);
    }

    public boolean loaded() {
        return entityData.get(LOADED);
    }

    @Override
    protected Item item() {
        return VehiclesMod.item("bed_crossbow");
    }

    @Override
    protected List<ItemStack> wreckage() {
        return planks(WRECK_STICKS, WRECK_STRING);
    }

    @Override
    protected float toughness() {
        return 4;
    }

    // ---- 位子跟着弩身左右转，不跟俯仰

    private Vec3 aroundStock(Vec3 local) {
        Vec3 pivot = pack().pivots().get("stock");
        return pivot.add(VehiclePack.toWorld(local.subtract(pivot), stockYaw()));
    }

    @Override
    protected Vec3 carried(String bone, Vec3 local) {
        return bone.equals(BASE_BONE) ? local : aroundStock(local);
    }

    @Override
    protected float swivel(String bone) {
        return bone.equals(BASE_BONE) ? 0 : stockYaw();
    }

    @Override
    protected Vec3 seatAt(Seat seat) {
        Vec3 local = aroundStock(pack().mount(seat.mount()).at());
        return position().add(VehiclePack.toWorld(local, getYRot()));
    }

    @Override
    protected float seatYaw(Seat seat) {
        return super.seatYaw(seat) + stockYaw();
    }

    // ---- 每刻

    @Override
    protected void work(ServerLevel level) {
        fall();
        if (loading > 0) {
            loading--;
        }
        if (recoil > 0) {
            recoil--;
        }
        var gunner = operator().orElse(null);
        if (gunner == null) {
            last = CrewOrder.NONE;
            loading = 0;
            rest();
            return;
        }
        CrewOrder order = order(gunner);
        boolean pressed = order.use() && !last.use();
        boolean triggered = order.attack() && !last.attack();
        last = order;
        boolean ready = loading == 0 && recoil == 0;
        boolean cranking = order.use() && wound() < 1 && ready;
        if (recoil == FIRE_TICKS - LOOSE_TICKS && loaded()) {
            release(level, gunner);
        }
        aim(gunner, cranking);
        boolean turning = cranking && Math.abs(raised()) <= LEVEL && able(gunner, pressed);
        if (turning) {
            crank(gunner);
            wind(gunner);
        } else if (clip().equals(CRANK_CLIP)) {
            rest();
        }
        if (pressed && ready && wound() >= 1 && !loaded()) {
            startLoading(gunner);
        }
        if (loading == LOAD_TICKS - PLACE_TICKS) {
            sound("crossbow.load");
        }
        if (loading == 1) {
            finishLoading(gunner);
        }
        if (triggered && ready && loading == 0) {
            fire(level, gunner);
        }
        pose(gunner, turning);
    }

    private void fall() {
        Vec3 below = new Vec3(0, -GROUND_GRAVITY, 0);
        var feet = VehiclePack.turned(pack().hull().getFirst().box(), getYRot()).move(position()).move(below);
        if (level().noCollision(this, feet)) {
            setPos(position().add(below));
        }
    }

    private void aim(LivingEntity gunner, boolean cranking) {
        double wanted = Mth.wrapDegrees(gunner.getYHeadRot() - home);
        traverse = traverse.toward(wanted, TURN_STEP);
        setYRot(home + (float) traverse.bed());
        entityData.set(STOCK, (float) traverse.stock());
        double height = cranking || loading > 0 ? 0 : Math.clamp(-gunner.getXRot(), LOWEST, HIGHEST);
        double step = Math.clamp(height - raised(), -TURN_STEP, TURN_STEP);
        entityData.set(RAISED, (float) (raised() + step));
    }

    /** 器械自己的动作停下来。 */
    private void rest() {
        if (recoil == 0 && !clip().isEmpty()) {
            clip("", level().getGameTime(), 1);
        }
    }

    /** 弩手眼下绞不绞得动；刚按下和每秒各读一次身体。 */
    private boolean able(LivingEntity gunner, boolean pressed) {
        if (pressed || tickCount % READ_EVERY == 0) {
            efforts[0] = CrewBody.read(gunner);
        }
        boolean able = !efforts[0].armless() && !efforts[0].tired();
        if (!able && pressed) {
            hint(gunner, "armless");
        }
        return able;
    }

    /** 绞盘和弩手的手同一刻起、同样快；每绞完一圈才换一次快慢。 */
    private void crank(LivingEntity gunner) {
        long now = level().getGameTime();
        boolean going = clip().equals(CRANK_CLIP);
        if (going && now < cycleEnd) {
            return;
        }
        double pace = efforts[0].pace();
        cycleEnd = now + Math.round(Winding.CYCLE_SECONDS * SharedConstants.TICKS_PER_SECOND / pace);
        if (going && pace == crankPace) {
            return;
        }
        crankPace = pace;
        crankStart = now;
        clip(CRANK_CLIP, now, pace);
    }

    private void wind(LivingEntity gunner) {
        double[] powers = new double[SEATS.size()];
        for (int i = 0; i < powers.length; i++) {
            LivingEntity hand = i == 0 ? gunner : occupant(SEATS.get(i)).orElse(null);
            boolean pulling = hand != null && (i == 0 || !(hand instanceof Player) || order(hand).use());
            powers[i] = pulling ? pull(i, hand) : 0;
        }
        double step = Winding.step(powers[0], powers[1], powers[2]);
        double since = clipSeconds(0);
        step *= Winding.swiftness(since, since + crankPace / SharedConstants.TICKS_PER_SECOND);
        float before = wound();
        float after = (float) Math.min(1, before + step);
        entityData.set(WOUND, after);
        if ((int) (after * CLACKS) > (int) (before * CLACKS)) {
            sound("crossbow.crank");
        }
        if (after >= 1) {
            sound("crossbow.full");
            hint(gunner, "wound");
        }
    }

    /** 一个人眼下绞得动几成；每秒读一次身体、记一次累。 */
    private double pull(int index, LivingEntity hand) {
        if (tickCount % READ_EVERY == 0) {
            if (index > 0) {
                efforts[index] = CrewBody.read(hand);
            }
            CrewBody.tire(hand, TIRE_FULL_WIND * READ_EVERY / Winding.ALONE_TICKS);
        }
        Effort effort = efforts[index];
        return effort.armless() || effort.tired() ? 0 : effort.power();
    }

    // ---- 装和放

    private void startLoading(LivingEntity gunner) {
        if (findBolt(gunner).isEmpty()) {
            hint(gunner, "no_bolt");
            return;
        }
        loading = LOAD_TICKS;
        clip(LOAD_CLIP, level().getGameTime(), 1);
        if (gunner instanceof ServerPlayer player) {
            poses.play(player, LOAD_CLIP, level().getGameTime(), 1);
        }
    }

    private void finishLoading(LivingEntity gunner) {
        ItemStack bolt = findBolt(gunner);
        if (bolt.isEmpty()) {
            hint(gunner, "no_bolt");
            rest();
            return;
        }
        bolt.consume(1, gunner);
        entityData.set(LOADED, true);
    }

    /** 手里没有就翻背包；创造模式不用真有。 */
    private static ItemStack findBolt(LivingEntity gunner) {
        Item bolt = VehiclesMod.item("siege_bolt");
        if (gunner instanceof Player player) {
            for (ItemStack stack : player.getInventory()) {
                if (stack.is(bolt)) {
                    return stack;
                }
            }
            return player.hasInfiniteMaterials() ? new ItemStack(bolt) : ItemStack.EMPTY;
        }
        return gunner.getMainHandItem().is(bolt) ? gunner.getMainHandItem() : ItemStack.EMPTY;
    }

    private void fire(ServerLevel level, LivingEntity gunner) {
        if (!loaded() || wound() < 1) {
            hint(gunner, wound() < 1 ? "not_wound" : "not_loaded");
            sound("crossbow.empty");
            return;
        }
        recoil = FIRE_TICKS;
        clip(FIRE_CLIP, level.getGameTime(), 1);
        if (gunner instanceof ServerPlayer player) {
            poses.play(player, FIRE_CLIP, level.getGameTime(), 1);
        }
    }

    /** 扳下机括后弦弹直的那一刻，弩枪离弦。 */
    private void release(ServerLevel level, LivingEntity gunner) {
        entityData.set(LOADED, false);
        entityData.set(WOUND, 0F);
        Vec3 muzzle = position().add(VehiclePack.toWorld(muzzle(), getYRot()));
        level.addFreshEntity(HeavyBolt.shot(level, gunner, muzzle, aimLine()));
        sound("crossbow.fire");
    }

    private Vec3 muzzle() {
        Vec3 pivot = pack().pivots().get("stock");
        Vec3 out = pack().mount("muzzle").at().subtract(pivot);
        Vec3 raised = out.xRot(raised() * Mth.DEG_TO_RAD);
        return pivot.add(VehiclePack.toWorld(raised, stockYaw()));
    }

    /** 弩枪往哪飞。 */
    public Vec3 aimLine() {
        return Vec3.directionFromRotation(-raised(), getYRot() + stockYaw());
    }

    private void pose(LivingEntity gunner, boolean turning) {
        if (gunner instanceof ServerPlayer player) {
            if (turning) {
                poses.play(player, CRANK_CLIP, crankStart, crankPace);
            } else if (loading == 0 && recoil == 0) {
                poses.steady(player, "crossbow_aim", level().getGameTime(), 1);
            }
        }
        for (int i = 1; i < SEATS.size(); i++) {
            if (!(occupant(SEATS.get(i)).orElse(null) instanceof ServerPlayer player)) {
                continue;
            }
            if (turning && order(player).use()) {
                poses.play(player, i == 1 ? "crossbow_help_l" : "crossbow_help_r", crankStart, crankPace);
            } else {
                standBy(SEATS.get(i));
            }
        }
    }

    private void sound(String name) {
        VehicleSounds.play(level(), position(), name);
    }

    // ---- 拆和存

    /** 上着弦不能拆：先卸枪松弦，再按住一次才拆。 */
    @Override
    protected boolean readyToDismantle(ServerPlayer player) {
        if (wound() <= 0 && !loaded()) {
            return true;
        }
        dropContents(player.level());
        entityData.set(WOUND, 0F);
        hint(player, "slackened");
        return false;
    }

    @Override
    protected void dropContents(ServerLevel level) {
        if (loaded()) {
            entityData.set(LOADED, false);
            spawnAtLocation(level, new ItemStack(VehiclesMod.item("siege_bolt")));
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putFloat("home", home);
        output.putDouble("bed", traverse.bed());
        output.putDouble("stock", traverse.stock());
        output.putFloat("raised", raised());
        output.putFloat("wound", wound());
        output.putBoolean("loaded", loaded());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        home = input.getFloatOr("home", getYRot());
        traverse = new Traverse(input.getDoubleOr("bed", 0), input.getDoubleOr("stock", 0));
        entityData.set(STOCK, (float) traverse.stock());
        entityData.set(RAISED, input.getFloatOr("raised", 0));
        entityData.set(WOUND, input.getFloatOr("wound", 0));
        entityData.set(LOADED, input.getBooleanOr("loaded", false));
    }
}
