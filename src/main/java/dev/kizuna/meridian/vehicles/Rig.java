package dev.kizuna.meridian.vehicles;

import dev.kizuna.meridian.vehicles.crew.CrewOrder;
import dev.kizuna.meridian.vehicles.crew.CrewPose;
import dev.kizuna.meridian.vehicles.crew.Seat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 人能上去操作的大件。位置只由服务端算，客户端照着补间；碰撞和受击都按数据包里的分块，外框只用来粗筛。
 */
public abstract class Rig extends VehicleEntity {
    private static final List<EntityDataAccessor<Integer>> SEATED = List.of(
            SynchedEntityData.defineId(Rig.class, EntityDataSerializers.INT),
            SynchedEntityData.defineId(Rig.class, EntityDataSerializers.INT),
            SynchedEntityData.defineId(Rig.class, EntityDataSerializers.INT));
    private static final EntityDataAccessor<String> CLIP =
            SynchedEntityData.defineId(Rig.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Long> CLIP_START =
            SynchedEntityData.defineId(Rig.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> CLIP_RATE =
            SynchedEntityData.defineId(Rig.class, EntityDataSerializers.FLOAT);
    private static final int NOBODY = 0;
    /** 原版坐姿里坐面比脚底高多少。 */
    private static final double SEAT_HEIGHT = 0.6;
    private static final int LERP_STEPS = 3;
    private static final int DISMANTLE_TICKS = 40;
    /** 按住右键时原版每 4 刻来一次；断得比这久就算松了手。 */
    private static final int HOLD_GAP = 6;
    private static final int HINT_EVERY = 10;
    private static final double EXIT_SIDE = 0.9;

    private final Bulk bulk = new Bulk(this);
    protected final CrewPose poses = new CrewPose();
    private final InterpolationHandler interpolation = new InterpolationHandler(this, LERP_STEPS);
    private final VehiclePack pack;
    private final List<Seat> seats;
    private int dismantler;
    private long dismantleStart;
    private long dismantleLast;

    protected Rig(EntityType<? extends Rig> type, Level level, VehiclePack pack, List<Seat> seats) {
        super(type, level);
        this.pack = pack;
        this.seats = seats;
        blocksBuilding = true;
    }

    /** 拆回来的物品。 */
    protected abstract Item item();

    /** 被打烂时掉什么。 */
    protected abstract List<ItemStack> wreckage();

    /** 要挨多少下才烂：伤害先除以这个数。 */
    protected abstract float toughness();

    /** 服务端每刻一次。 */
    protected abstract void work(ServerLevel level);

    public VehiclePack pack() {
        return pack;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        SEATED.forEach(seat -> builder.define(seat, NOBODY));
        builder.define(CLIP, "");
        builder.define(CLIP_START, 0L);
        builder.define(CLIP_RATE, 1F);
    }

    // ---- 位子

    public Optional<Seat> seatOf(Entity passenger) {
        for (int i = 0; i < seats.size(); i++) {
            if (entityData.get(SEATED.get(i)) == passenger.getId()) {
                return Optional.of(seats.get(i));
            }
        }
        return Optional.empty();
    }

    /** 坐在这个位子上的人。 */
    protected Optional<LivingEntity> occupant(Seat seat) {
        int id = entityData.get(SEATED.get(seats.indexOf(seat)));
        for (Entity passenger : getPassengers()) {
            if (passenger.getId() == id && passenger instanceof LivingEntity living) {
                return Optional.of(living);
            }
        }
        return Optional.empty();
    }

    protected Optional<LivingEntity> operator() {
        return occupant(seats.getFirst());
    }

    protected List<Seat> seats() {
        return seats;
    }

    /** 眼下让不让坐这个位子。 */
    protected boolean open(Seat seat) {
        return true;
    }

    /** 空着的位子：操作的位子先坐，其余挑离 near 最近的。 */
    private Optional<Seat> freeSeat(Vec3 near) {
        Seat best = null;
        for (Seat seat : seats) {
            if (occupant(seat).isPresent() || !open(seat)) {
                continue;
            }
            if (seat.duty() == Seat.Duty.OPERATOR) {
                return Optional.of(seat);
            }
            if (best == null || seatAt(seat).distanceToSqr(near) < seatAt(best).distanceToSqr(near)) {
                best = seat;
            }
        }
        return Optional.ofNullable(best);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return passenger instanceof LivingEntity && freeSeat(passenger.position()).isPresent();
    }

    @Override
    protected void addPassenger(Entity passenger) {
        if (!level().isClientSide()) {
            freeSeat(passenger.position()).ifPresent(seat ->
                    entityData.set(SEATED.get(seats.indexOf(seat)), passenger.getId()));
        }
        super.addPassenger(passenger);
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (level().isClientSide()) {
            return;
        }
        for (var seat : SEATED) {
            if (entityData.get(seat) == passenger.getId()) {
                entityData.set(seat, NOBODY);
            }
        }
        if (passenger instanceof ServerPlayer player) {
            poses.stop(player);
            CrewOrders.forget(player);
        }
    }

    /** 位子在世界里的位置：站的是脚底，坐的是坐面。 */
    protected Vec3 seatAt(Seat seat) {
        return position().add(VehiclePack.toWorld(pack.mount(seat.mount()).at(), getYRot()));
    }

    /** 站位上没活干的人站着等；不放动作的话，会露出原版骑乘的坐姿。 */
    protected void standBy(Seat seat) {
        if (!seat.waiting().isEmpty() && occupant(seat).orElse(null) instanceof ServerPlayer player) {
            poses.steady(player, seat.waiting(), level().getGameTime(), 1);
        }
    }

    /** 坐这个位子的人脸朝哪。 */
    protected float seatYaw(Seat seat) {
        return getYRot() - pack.mount(seat.mount()).yaw();
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        Seat seat = seatOf(passenger).orElse(seats.getFirst());
        Vec3 at = seatAt(seat);
        boolean sitting = pack.mount(seat.mount()).pose() == VehiclePack.Pose.SIT;
        move.accept(passenger, at.x, at.y - (sitting ? SEAT_HEIGHT : 0), at.z);
        if (seat.duty().busy() && passenger instanceof LivingEntity living) {
            living.setYBodyRot(seatYaw(seat));
        }
    }

    /** 朝边上没东西的一侧下来；两边都站不下就站在甲板上。 */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        double side = pack.hull().stream().filter(part -> part.bone().equals("root"))
                .mapToDouble(part -> part.box().maxX).max().orElse(0) + EXIT_SIDE;
        Vec3 along = VehiclePack.toLocal(passenger.position().subtract(position()), getYRot());
        for (double x : new double[] {Math.copySign(side, along.x), -Math.copySign(side, along.x)}) {
            Vec3 at = position().add(VehiclePack.toWorld(new Vec3(x, along.y, along.z), getYRot()));
            AABB room = passenger.getDimensions(passenger.getPose()).makeBoundingBox(at);
            if (level().noCollision(passenger, room) && !level().noCollision(passenger, room.move(0, -1, 0))) {
                return at;
            }
        }
        AABB room = passenger.getDimensions(passenger.getPose()).makeBoundingBox(passenger.position());
        Vec3 deck = passenger.position().with(Direction.Axis.Y, bulk.top(room));
        return level().noBlockCollision(passenger, room.move(deck.subtract(passenger.position()))) ? deck
                : super.getDismountLocationForPassenger(passenger);
    }

    // ---- 每刻

    @Override
    public void tick() {
        super.tick();
        if (getHurtTime() > 0) {
            setHurtTime(getHurtTime() - 1);
        }
        if (getDamage() > 0) {
            setDamage(getDamage() - 1);
        }
        if (level() instanceof ServerLevel level) {
            work(level);
        } else {
            interpolation.interpolate();
        }
        setBoundingBox(makeBoundingBox());
        bulk.settle();
    }

    @Override
    public InterpolationHandler getInterpolation() {
        return interpolation;
    }

    /** 器械自己的动作，和操作的人同一刻起、同样快慢。 */
    protected void clip(String name, long start, double rate) {
        entityData.set(CLIP, name);
        entityData.set(CLIP_START, start);
        entityData.set(CLIP_RATE, (float) rate);
    }

    public String clip() {
        return entityData.get(CLIP);
    }

    /** 眼下的动作放了几秒。 */
    public double clipSeconds(float partialTick) {
        double ticks = level().getGameTime() - entityData.get(CLIP_START) + partialTick;
        return Math.max(0, ticks) / SharedConstants.TICKS_PER_SECOND * entityData.get(CLIP_RATE);
    }

    protected static CrewOrder order(LivingEntity crew) {
        return crew instanceof ServerPlayer player ? CrewOrders.of(player) : CrewOrder.NONE;
    }

    protected static void hint(LivingEntity crew, String key) {
        if (crew instanceof ServerPlayer player) {
            player.sendOverlayMessage(Component.translatable("message.meridian_vehicles." + key));
        }
    }

    // ---- 外形

    /** 粗筛用的外框：把所有分块转到眼下的朝向再包起来。 */
    @Override
    protected AABB makeBoundingBox(Vec3 at) {
        if (pack == null) {
            return super.makeBoundingBox(at);
        }
        AABB all = null;
        for (var part : pack.hull()) {
            AABB box = VehiclePack.turned(part.box(), getYRot());
            all = all == null ? box : all.minmax(box);
        }
        return all.move(at);
    }

    Bulk bulk() {
        return bulk;
    }

    @Override
    public boolean canBeCollidedWith(Entity other) {
        return !isRemoved();
    }

    /** area 里碰得到的船身。 */
    public List<VoxelShape> solids(AABB area, Entity visitor) {
        return bulk.within(area, visitor).stream().map(Shapes::create).toList();
    }

    /** 挪到 at、转到 yaw，会不会撞进别的车船。 */
    protected final boolean clearOfRigs(Vec3 at, float yaw) {
        return bulk.clear(at, yaw);
    }

    /** 这一块眼下在不在。 */
    protected boolean present(VehiclePack.HullBox part) {
        return true;
    }

    /** 这一块挡不挡人。 */
    protected boolean solid(VehiclePack.HullBox part) {
        return present(part);
    }

    /** 车船朝 yaw 时，每一块摆在哪。 */
    final List<Slab> slabs(float yaw) {
        return pack.hull().stream().filter(this::solid).map(part -> {
            Vec3 half = new Vec3(part.box().getXsize(), part.box().getYsize(), part.box().getZsize()).scale(0.5);
            Vec3 center = VehiclePack.toWorld(carried(part.bone(), part.box().getCenter()), yaw);
            return new Slab(center, half, yaw + swivel(part.bone()));
        }).toList();
    }

    /** 骨自己转了多少度，往右为正。 */
    protected float swivel(String bone) {
        return 0;
    }

    /** 骨自己转过以后，骨上的这一点到了哪；都是模型坐标。 */
    protected Vec3 carried(String bone, Vec3 local) {
        return local;
    }

    /** 准星、箭矢这条线碰到的是哪一块；没碰到就穿过去。 */
    public Optional<Vec3> clipHull(Vec3 from, Vec3 to, double margin) {
        Vec3 start = VehiclePack.toLocal(from.subtract(position()), getYRot());
        Vec3 end = VehiclePack.toLocal(to.subtract(position()), getYRot());
        List<VehiclePack.HullBox> parts = pack.hull().stream().filter(this::present).toList();
        return VehiclePack.clip(parts, start, end, margin)
                .map(hit -> position().add(VehiclePack.toWorld(hit, getYRot())));
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(item());
    }

    // ---- 上去、拆掉、打烂

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
        if (player.isSecondaryUseActive()) {
            if (!player.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (player instanceof ServerPlayer worker) {
                holdDismantle(worker);
            }
            return InteractionResult.SUCCESS;
        }
        if (isVehicle() && hasPassenger(player)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer && !player.startRiding(this)) {
            hint(player, "full");
        }
        return InteractionResult.SUCCESS;
    }

    private void holdDismantle(ServerPlayer player) {
        long now = level().getGameTime();
        if (isVehicle()) {
            hint(player, "occupied");
            return;
        }
        if (dismantler != player.getId() || now - dismantleLast > HOLD_GAP) {
            dismantler = player.getId();
            dismantleStart = now;
        }
        dismantleLast = now;
        long held = now - dismantleStart;
        if (held < DISMANTLE_TICKS) {
            if (held % HINT_EVERY < HOLD_GAP) {
                hint(player, "dismantling");
            }
            return;
        }
        dismantler = NOBODY;
        if (readyToDismantle(player)) {
            dropContents((ServerLevel) level());
            discard();
            ItemStack stack = new ItemStack(item());
            if (!player.addItem(stack)) {
                player.drop(stack, false);
            }
        }
    }

    /** 拆之前还有没有别的事要先做，例如松弦。 */
    protected boolean readyToDismantle(ServerPlayer player) {
        return true;
    }

    /** 上面装的东西掉出来。 */
    protected void dropContents(ServerLevel level) { }

    @Override
    protected Item getDropItem() {
        return item();
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return super.hurtServer(level, source, amount / toughness());
    }

    @Override
    protected void destroy(ServerLevel level, DamageSource source) {
        dropContents(level);
        kill(level);
        if (level.getGameRules().get(GameRules.ENTITY_DROPS)) {
            wreckage().forEach(stack -> spawnAtLocation(level, stack));
        }
    }

    protected static List<ItemStack> planks(int planks, int string) {
        List<ItemStack> left = new ArrayList<>();
        left.add(new ItemStack(Items.STICK, planks));
        left.add(new ItemStack(Items.STRING, string));
        return left;
    }
}
