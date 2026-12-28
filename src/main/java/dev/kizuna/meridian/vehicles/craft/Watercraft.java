package dev.kizuna.meridian.vehicles.craft;

import dev.kizuna.meridian.vehicles.Beat;
import dev.kizuna.meridian.vehicles.Rig;
import dev.kizuna.meridian.vehicles.VehiclePack;
import dev.kizuna.meridian.vehicles.VehicleSounds;
import dev.kizuna.meridian.vehicles.VehiclesMod;
import dev.kizuna.meridian.vehicles.crew.CrewBody;
import dev.kizuna.meridian.vehicles.crew.CrewPose;
import dev.kizuna.meridian.vehicles.crew.Effort;
import dev.kizuna.meridian.vehicles.crew.Seat;
import java.util.List;
import java.util.OptionalDouble;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 竹筏和渔船：撑一下走一段，滑着慢下来。船头船尾都查得到墙，长船身不会穿进岸里。 */
public final class Watercraft extends Rig {
    private static final EntityDataAccessor<Boolean> CHEST =
            SynchedEntityData.defineId(Watercraft.class, EntityDataSerializers.BOOLEAN);
    /** 装上箱子才画出来的那根骨。 */
    public static final String LOAD_BONE = "load";
    private static final String SAIL_BONES = "sail";
    private static final String CHEST_KEY = "chest";
    private static final String ITEMS_KEY = "items";
    private static final int CHEST_SLOTS = 27;
    /** 沿龙骨查几段，段长约等于船宽。 */
    private static final double PROBE_SPAN = 0.7;
    private static final double PROBE_LIFT = 0.05;
    private static final double RISE = 0.3;
    private static final double RISE_LIMIT = 0.12;
    private static final double GRAVITY = 0.04;
    private static final double FALL_LIMIT = 1.5;
    /** 底下没水：推不动，也滑不远。 */
    private static final double AGROUND_SHARE = 0.1;
    private static final double AGROUND_DRAG = 0.6;
    private static final double CURRENT = 0.008;
    private static final double STILL = 1.0e-4;
    private static final double BUMP_SPEED = 0.08;
    private static final int LOOK_DOWN = 7;
    private static final int LOOK_UP = 2;
    private static final double CARGO_REACH = 0.6;
    /** 歇着起手，按下键到篙、桨吃上水最多几刻；剪辑里更长的预备从半截放起。 */
    private static final int READY_TICKS = 5;
    private static final int WRECK_STICKS = 6;
    private static final int WRECK_STRING = 2;

    private final CraftSpec spec;
    private final SimpleContainer cargo = new SimpleContainer(CHEST_SLOTS) {
        @Override
        public boolean stillValid(Player player) {
            return !isRemoved() && carriesChest() && player.isWithinEntityInteractionRange(Watercraft.this, 4);
        }
    };
    private Stroke stroke = Stroke.IDLE;
    private Effort effort = Effort.ORDINARY;
    private double phase;
    /** 这一下还没做完。 */
    private boolean stroking;
    private double spin;
    private boolean afloat;

    public Watercraft(EntityType<? extends Watercraft> type, Level level, VehiclePack pack, CraftSpec spec) {
        super(type, level, pack, spec.seats());
        this.spec = spec;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CHEST, false);
    }

    public boolean carriesChest() {
        return entityData.get(CHEST);
    }

    public CraftSpec spec() {
        return spec;
    }

    public Stroke stroke() {
        return stroke;
    }

    @Override
    protected Item item() {
        return VehiclesMod.item(pack().id());
    }

    @Override
    protected List<ItemStack> wreckage() {
        return planks(WRECK_STICKS, WRECK_STRING);
    }

    @Override
    protected float toughness() {
        return 2;
    }

    @Override
    protected boolean open(Seat seat) {
        return seat.duty().busy() || !spec.chestTakesSeat() || !carriesChest();
    }

    // ---- 每刻

    @Override
    protected void work(ServerLevel level) {
        OptionalDouble surface = surface(position());
        afloat = surface.isPresent();
        operator().ifPresentOrElse(this::row, this::drift);
        float before = getYRot();
        steer();
        settle(surface);
        glide(level);
        carryAround(getYRot() - before);
        spec.seats().forEach(this::standBy);
    }

    private void drift() {
        stroke = Stroke.IDLE;
        phase = 0;
        stroking = false;
        clip("", level().getGameTime(), 1);
    }

    private void row(LivingEntity boatman) {
        // 歇着的时候随时能起手，撑到一半的要撑完。
        if (!stroking || !stroke.works() && wanted(boatman) != stroke) {
            begin(boatman);
        }
        Beat beat = beat();
        double next = phase + effort.pace() / beat.ticks();
        double driven = beat.drive(phase, next) * effort.power() * grip();
        if (stroke.works() && driven > 0) {
            if (phase <= beat.from()) {
                sound(poleOr("raft.pole_in", "boat.oar_in"));
            }
            Vec3 ahead = VehiclePack.toWorld(new Vec3(0, 0, 1), getYRot());
            setDeltaMovement(getDeltaMovement().add(
                    ahead.scale(driven * stroke.thrust() * spec.stroke().push() * loadShare())));
            spin += driven * stroke.turn() * spec.stroke().turnPush();
        }
        boolean lifting = phase < beat.to() && next >= beat.to();
        if (stroke.works() && lifting) {
            sound(poleOr("raft.pole_out", "boat.oar_out"));
            CrewBody.tire(boatman, spec.tire());
        }
        stroking = next < 1;
        phase = next % 1;
    }

    private Beat beat() {
        return pack().beats().get(CrewPose.PREFIX + spec.clip(stroke));
    }

    private String poleOr(String pole, String oar) {
        return spec.poled() ? pole : oar;
    }

    /** 起一下：读一次身体，定下这一下怎么撑、多快。和上一下一样就接着放，动作不断。 */
    private void begin(LivingEntity boatman) {
        double pace = effort.pace();
        boolean rested = !stroke.works();
        effort = CrewBody.read(boatman);
        stroke = wanted(boatman);
        if (effort.armless() && stroke.works()) {
            hint(boatman, "armless");
            stroke = Stroke.IDLE;
        }
        long now = level().getGameTime();
        String name = spec.clip(stroke);
        if (name.equals(clip()) && pace == effort.pace()) {
            return;
        }
        int skipped = rested && stroke.works() ? skippedTicks() : 0;
        phase = skipped * effort.pace() / beat().ticks();
        clip(name, now - skipped, effort.pace());
        if (boatman instanceof ServerPlayer player) {
            poses.play(player, name, now - skipped, effort.pace());
        }
    }

    /** 起手的预备比 READY_TICKS 多出来的刻数。 */
    private int skippedTicks() {
        Beat beat = beat();
        return Math.max(0, (int) (beat.from() * beat.ticks() / effort.pace()) - READY_TICKS);
    }

    private Stroke wanted(LivingEntity boatman) {
        Input input = boatman instanceof ServerPlayer player ? player.getLastClientInput() : Input.EMPTY;
        Stroke wanted = Stroke.IDLE;
        if (input.left() != input.right()) {
            wanted = input.left() ? Stroke.TURN_L : Stroke.TURN_R;
        } else if (input.forward() != input.backward()) {
            wanted = input.forward() ? Stroke.PUSH : Stroke.BACK;
        }
        boolean bottomless = spec.poled() && afloat && PoleReach.share(depth()) <= 0;
        return bottomless ? Stroke.DRIFT : wanted;
    }

    /** 这一下使得上几成劲：篙够不够得着底，船在不在水里。 */
    private double grip() {
        if (!afloat) {
            return AGROUND_SHARE;
        }
        return spec.poled() ? PoleReach.share(depth()) : 1;
    }

    private double loadShare() {
        int extra = Math.max(0, getPassengers().size() - 1) + (carriesChest() ? 1 : 0);
        return Math.max(0, 1 - extra * spec.loadDrag());
    }

    // ---- 水和岸

    /** 这个位置的水面有多高；没有水就是空。 */
    private OptionalDouble surface(Vec3 at) {
        BlockPos.MutableBlockPos pos = BlockPos.containing(at).mutable().move(0, LOOK_UP, 0);
        for (int i = 0; i <= LOOK_UP + 1; i++) {
            var fluid = level().getFluidState(pos);
            if (fluid.is(FluidTags.WATER)) {
                return OptionalDouble.of(pos.getY() + fluid.getHeight(level(), pos));
            }
            pos.move(0, -1, 0);
        }
        return OptionalDouble.empty();
    }

    /** 撑船的人脚下水有多深。 */
    private double depth() {
        Vec3 at = seatAt(spec.seats().getFirst());
        OptionalDouble top = surface(new Vec3(at.x, getY(), at.z));
        if (top.isEmpty()) {
            return 0;
        }
        BlockPos.MutableBlockPos pos = BlockPos.containing(at.x, getY(), at.z).mutable();
        for (int i = 0; i < LOOK_DOWN && level().getFluidState(pos).is(FluidTags.WATER); i++) {
            pos.move(0, -1, 0);
        }
        return top.getAsDouble() - (pos.getY() + 1);
    }

    private void steer() {
        if (Math.abs(spin) < STILL) {
            spin = 0;
            return;
        }
        float turned = getYRot() + (float) spin;
        if (fits(position(), turned)) {
            setYRot(turned);
        } else {
            spin = 0;
        }
        spin *= StrokeSpec.TURN_DRAG;
    }

    /** 浮到吃水线，没水就往下掉。 */
    private void settle(OptionalDouble surface) {
        double rise;
        if (surface.isPresent()) {
            double wanted = surface.getAsDouble() - pack().waterline() - getY();
            rise = Math.clamp(wanted * RISE, -RISE_LIMIT, RISE_LIMIT);
        } else {
            rise = Math.max(getDeltaMovement().y - GRAVITY, -FALL_LIMIT);
        }
        double moved = 0;
        for (double step = rise; Math.abs(step) > STILL; step /= 2) {
            if (fits(position().add(0, step, 0), getYRot())) {
                moved = step;
                break;
            }
        }
        setPos(getX(), getY() + moved, getZ());
        setDeltaMovement(getDeltaMovement().x, moved, getDeltaMovement().z);
    }

    private void glide(ServerLevel level) {
        Vec3 speed = getDeltaMovement();
        if (afloat) {
            BlockPos pos = BlockPos.containing(getX(), getY() + pack().waterline() / 2, getZ());
            speed = speed.add(level.getFluidState(pos).getFlow(level, pos).multiply(CURRENT, 0, CURRENT));
        }
        double drag = afloat ? spec.stroke().drag() : AGROUND_DRAG;
        speed = speed.multiply(drag, 1, drag);
        if (speed.horizontalDistanceSqr() < STILL * STILL) {
            setDeltaMovement(0, speed.y, 0);
            return;
        }
        Vec3 along = slide(speed);
        if (along.horizontalDistance() < speed.horizontalDistance() - BUMP_SPEED) {
            sound(afloat ? "boat.bump" : "boat.aground");
        }
        setPos(getX() + along.x, getY(), getZ() + along.z);
        setDeltaMovement(along.x, speed.y, along.z);
    }

    /** 走得了就照走，走不了就贴着墙滑。 */
    private Vec3 slide(Vec3 speed) {
        for (Vec3 way : List.of(new Vec3(speed.x, 0, speed.z), new Vec3(speed.x, 0, 0), new Vec3(0, 0, speed.z))) {
            if (fits(position().add(way), getYRot())) {
                return way;
            }
        }
        return Vec3.ZERO;
    }

    /** 船身整条放在 at、朝 yaw，会不会碰到方块或者别的船。 */
    public boolean fits(Vec3 at, float yaw) {
        AABB hull = keel();
        int spans = Math.max(1, (int) Math.ceil(hull.getZsize() / PROBE_SPAN));
        double span = hull.getZsize() / spans;
        for (int i = 0; i < spans; i++) {
            double front = hull.minZ + span * i;
            var part = new AABB(hull.minX, hull.minY + PROBE_LIFT, front, hull.maxX, hull.maxY, front + span);
            if (!level().noCollision(this, VehiclePack.turned(part, yaw).move(at))) {
                return false;
            }
        }
        return clearOfRigs(at, yaw);
    }

    /** 别的车船按船身的形状另算，这里只管方块和原版的船。 */
    @Override
    public boolean canCollideWith(Entity other) {
        return !(other instanceof Rig) && super.canCollideWith(other);
    }

    @Override
    protected boolean present(VehiclePack.HullBox part) {
        return carriesChest() || !part.bone().equals(LOAD_BONE);
    }

    /** 帆是布的，人钻得过去。 */
    @Override
    protected boolean solid(VehiclePack.HullBox part) {
        return present(part) && !part.bone().startsWith(SAIL_BONES);
    }

    /** 船身不算帆和桅的外框。 */
    private AABB keel() {
        AABB all = null;
        for (var part : pack().hull()) {
            if (part.bone().equals("root") && part.box().minY < 1) {
                all = all == null ? part.box() : all.minmax(part.box());
            }
        }
        return all.setMaxY(Math.min(all.maxY, 1));
    }

    /** 船转的时候，坐着的人跟着转头。玩家的朝向归客户端管，那边自己转。 */
    private void carryAround(float turned) {
        if (turned == 0) {
            return;
        }
        for (Entity passenger : getPassengers()) {
            if (!(passenger instanceof Player)) {
                passenger.setYRot(passenger.getYRot() + turned);
                passenger.setYHeadRot(passenger.getYHeadRot() + turned);
            }
        }
    }

    private void sound(String name) {
        VehicleSounds.play(level(), position(), name);
    }

    // ---- 箱子

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.CHEST) && !carriesChest()) {
            return load(player, held);
        }
        if (player.isSecondaryUseActive() && carriesChest() && nearCargo(at)) {
            if (player instanceof ServerPlayer visitor) {
                visitor.openMenu(new SimpleMenuProvider((id, inventory, viewer) ->
                        ChestMenu.threeRows(id, inventory, cargo), Component.translatable("container.chest")));
            }
            return InteractionResult.SUCCESS;
        }
        return super.interact(player, hand, at);
    }

    private InteractionResult load(Player player, ItemStack held) {
        if (spec.chestTakesSeat() && occupant(spec.seats().getLast()).isPresent()) {
            hint(player, "no_room_for_chest");
            return InteractionResult.SUCCESS;
        }
        if (!level().isClientSide()) {
            entityData.set(CHEST, true);
            held.consume(1, player);
            sound("chest.stow");
        }
        return InteractionResult.SUCCESS;
    }

    /** 点的是不是箱子那一块；at 是相对船的位置。 */
    private boolean nearCargo(Vec3 at) {
        Vec3 local = VehiclePack.toLocal(at, getYRot());
        Vec3 chest = cargoAt();
        return local.subtract(chest).horizontalDistance() < CARGO_REACH;
    }

    /** 箱子放在船上哪里。 */
    public Vec3 cargoAt() {
        return pack().hull().stream().filter(part -> part.bone().equals(LOAD_BONE)).findFirst().orElseThrow()
                .box().getBottomCenter();
    }

    @Override
    protected void dropContents(ServerLevel level) {
        if (!carriesChest()) {
            return;
        }
        Containers.dropContents(level, this, cargo);
        cargo.clearContent();
        entityData.set(CHEST, false);
        spawnAtLocation(level, new ItemStack(Items.CHEST));
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putBoolean(CHEST_KEY, carriesChest());
        ContainerHelper.saveAllItems(output.child(ITEMS_KEY), cargo.getItems());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        entityData.set(CHEST, input.getBooleanOr(CHEST_KEY, false));
        ContainerHelper.loadAllItems(input.childOrEmpty(ITEMS_KEY), cargo.getItems());
    }
}
