package dev.kizuna.meridian.vehicles.crew;

/**
 * 一个人眼下出得了多大力。power 是寻常身体的几倍，伤、累、练出来的都已经算在里面；
 * armless 是两条手臂都使不上劲，tired 是体力见底。
 */
public record Effort(double power, boolean armless, boolean tired) {
    public static final Effort ORDINARY = new Effort(1, false, false);
    static final double WEAKEST = 0.5;
    static final double STRONGEST = 1.6;
    static final double ONE_ARM_CAP = 0.6;
    static final double DEAD_ARM = 0.15;
    static final double ARM_SHARE = 0.7;
    private static final double SLOWEST = 0.7;
    private static final double FASTEST = 1.25;
    private static final double PACE_STEPS = 20;

    /** 左右臂和背腰眼下的力量，各是寻常身体的几倍。 */
    public static Effort of(double leftArm, double rightArm, double back, boolean tired) {
        double better = Math.max(leftArm, rightArm);
        double worse = Math.min(leftArm, rightArm);
        if (better < DEAD_ARM) {
            return new Effort(WEAKEST, true, tired);
        }
        double arms = (leftArm + rightArm) / 2;
        double strength = arms * ARM_SHARE + back * (1 - ARM_SHARE);
        double strongest = worse < DEAD_ARM ? ONE_ARM_CAP : STRONGEST;
        double power = Math.clamp(strength, WEAKEST, strongest);
        return new Effort(tired ? WEAKEST : power, false, tired);
    }

    /** 动作快慢：力气翻倍，快四成。取整到半成，累一点点不至于让动作从头放起。人和器械的剪辑都按这个数放。 */
    public double pace() {
        double exact = Math.clamp(Math.sqrt(power), SLOWEST, FASTEST);
        return Math.round(exact * PACE_STEPS) / PACE_STEPS;
    }
}
