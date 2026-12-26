package dev.kizuna.meridian.vehicles.craft;

/** 竹篙够不够得着底：浅水全力，深了打折，再深撑空。 */
public final class PoleReach {
    static final double EASY = 3;
    static final double DEEPEST = 5;
    static final double DEEP_SHARE = 0.3;

    private PoleReach() { }

    public static double share(double depth) {
        if (depth <= EASY) {
            return 1;
        }
        if (depth > DEEPEST) {
            return 0;
        }
        double deep = (depth - EASY) / (DEEPEST - EASY);
        return 1 - deep * (1 - DEEP_SHARE);
    }
}
