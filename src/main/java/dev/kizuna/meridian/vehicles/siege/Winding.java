package dev.kizuna.meridian.vehicles.siege;

/** 绞弦：每刻绞上去多少，绞盘转到哪，绞到几成时弦钩停在哪。 */
public final class Winding {
    /** 寻常身体一个人绞满的刻数。 */
    static final int ALONE_TICKS = 80;
    /** 人再多、力再大也快不过这个数。 */
    static final int FASTEST_TICKS = 35;
    static final double HELPER_SHARE = 0.7;
    /** 绞弦剪辑一圈多长。 */
    static final double CYCLE_SECONDS = 1.6;
    /** 弦钩的前后位置（像素），从没绞到绞满等分五段。 */
    private static final double[] CLAW = {-41, -33.5, -26.9, -20.6, -14.8, -9.5};
    /** 压一下绞盘转过的角，每 0.05 秒一个数；一圈剪辑压两下，换手时最慢，和人的手对得上。 */
    private static final double[] PRESS = {0, 2.23, 4.97, 8.67, 13.62, 19.92, 27.47, 35.98, 45, 54.02, 62.53,
        70.08, 76.38, 81.33, 85.03, 87.77, 90};
    private static final double PRESS_DEGREES = 90;
    private static final double PRESS_SECONDS = CYCLE_SECONDS / 2;

    private Winding() { }

    /** gunner、helpers 是正在绞的人各自的出力倍数，没在绞的传 0。 */
    public static double step(double gunner, double... helpers) {
        double total = gunner;
        for (double helper : helpers) {
            total += helper * HELPER_SHARE;
        }
        return Math.min(total / ALONE_TICKS, 1.0 / FASTEST_TICKS);
    }

    /** 绞弦剪辑放了 seconds 秒，绞盘一共转过多少度。 */
    public static double turned(double seconds) {
        double presses = seconds / PRESS_SECONDS;
        double whole = Math.floor(presses);
        return whole * PRESS_DEGREES + between(PRESS, presses - whole);
    }

    /** 从 from 秒到 to 秒绞盘比匀速快几倍；弦跟着绞盘走，不自己匀速退。 */
    public static double swiftness(double from, double to) {
        return (turned(to) - turned(from)) / ((to - from) / PRESS_SECONDS * PRESS_DEGREES);
    }

    public static double claw(double wound) {
        return between(CLAW, Math.clamp(wound, 0, 1));
    }

    /** values 等分整段，取 share 处的数。 */
    private static double between(double[] values, double share) {
        int last = values.length - 1;
        double along = share * last;
        int index = Math.min((int) along, last - 1);
        return values[index] + (values[index + 1] - values[index]) * (along - index);
    }
}
