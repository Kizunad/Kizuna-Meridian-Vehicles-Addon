package dev.kizuna.meridian.vehicles.craft;

/**
 * 一种船撑一下的力道。push 是整段吃力加起来的速度（格每刻），drag 是每刻剩下的速度，
 * turnDegrees 是单边撑一下转过的角度。
 */
public record StrokeSpec(double push, double drag, double turnDegrees) {
    /** 转舵每刻剩下的角速度。 */
    public static final double TURN_DRAG = 0.9;

    public StrokeSpec {
        if (drag <= 0 || drag >= 1) {
            throw new IllegalArgumentException("撑船的数不对");
        }
    }

    /** 整段吃力加起来的角速度；转完停下正好是 turnDegrees。 */
    public double turnPush() {
        return turnDegrees * (1 - TURN_DRAG);
    }
}
