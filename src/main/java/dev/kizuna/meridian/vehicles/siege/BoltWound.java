package dev.kizuna.meridian.vehicles.siege;

import dev.kizuna.meridian.protocol.pb.BodyMessages.Realm;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** 弩枪打中身上哪一截，按飞过身体时的高低和偏离中线多少算；每一截的伤害按原版口径写。 */
public enum BoltWound {
    HEAD("siege_bolt_head", 520, 18),
    TORSO("siege_bolt_torso", 520, 30),
    ARMS("siege_bolt_arms", 60, 30),
    LEGS("siege_bolt_legs", 60, 30);

    /** 没有分部位的身体、被盾挡下，都按这个数。 */
    static final float PLAIN = 30;
    static final String PLAIN_TYPE = "siege_bolt";
    private static final double CHIN = 0.77;
    private static final double HIP = 0.38;
    /** 中线到肩头，按身高折算：再往外就只剩胳膊。 */
    private static final double SHOULDER = 0.15;
    /** 寻常人形最高、最宽到多少格。 */
    private static final double TALL = 2.5;
    private static final double BROAD = 1;

    private final String damageType;
    private final float ordinary;
    private final float hardy;

    BoltWound(String damageType, float ordinary, float hardy) {
        this.damageType = damageType;
        this.ordinary = ordinary;
        this.hardy = hardy;
    }

    String damageType() {
        return damageType;
    }

    /** ordinary 是寻常大小的人形：躯干挨一下就毁，剩下的伤足够要命；玩家、高境界的人和头目用低的那一档。 */
    public float damage(boolean ordinary) {
        return ordinary ? this.ordinary : hardy;
    }

    /** 寻常大小、没到第三境的身体。 */
    public static boolean ordinary(double height, double width, Realm realm) {
        return height < TALL && width < BROAD && realm.getNumber() < Realm.ESSENCE_TRANSFORMATION_VALUE;
    }

    /** height 是离脚底多高，aside 是离身体中线多远，都除以身高。 */
    public static BoltWound at(double height, double aside) {
        if (height < HIP) {
            return LEGS;
        }
        if (aside > SHOULDER) {
            return ARMS;
        }
        return height > CHIN ? HEAD : TORSO;
    }

    static BoltWound on(LivingEntity target, Vec3 from, Vec3 along) {
        Vec3 flat = along.multiply(1, 0, 1);
        Vec3 gap = target.position().subtract(from).multiply(1, 0, 1);
        double nearest = flat.dot(gap) / Math.max(flat.lengthSqr(), Mth.EPSILON);
        Vec3 passing = from.add(along.scale(nearest)).subtract(target.position());
        return at(passing.y / target.getBbHeight(), passing.horizontalDistance() / target.getBbHeight());
    }
}
