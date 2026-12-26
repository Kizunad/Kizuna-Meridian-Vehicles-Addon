package dev.kizuna.meridian.vehicles.siege;

/**
 * 床弩左右转到哪了，角度都以放下时的朝向为零。bed 是整架挪过的角度，stock 是弩身在架上再转的角度。
 * 弩身先转，转到头才带着整架挪。
 */
public record Traverse(double bed, double stock) {
    public static final Traverse STRAIGHT = new Traverse(0, 0);
    /** 整套左右最多转多少。 */
    static final double WIDEST = 60;
    /** 弩身在架上最多转多少，再多会扫到床腿。 */
    static final double STOCK_LIMIT = 12;

    public double total() {
        return bed + stock;
    }

    public Traverse toward(double wanted, double step) {
        double goal = Math.clamp(wanted, -WIDEST, WIDEST);
        double turned = total() + Math.clamp(goal - total(), -step, step);
        double onBed = Math.clamp(turned - bed, -STOCK_LIMIT, STOCK_LIMIT);
        return new Traverse(turned - onBed, onBed);
    }
}
