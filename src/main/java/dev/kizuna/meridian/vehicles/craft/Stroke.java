package dev.kizuna.meridian.vehicles.craft;

/** 撑一下、划一下的种类。每种写着往前推的份额（倒撑为负）和船头往哪边转（左负右正）。 */
public enum Stroke {
    IDLE(0, 0),
    PUSH(1, 0),
    TURN_L(0.5, -1),
    TURN_R(0.5, 1),
    BACK(-0.5, 0),
    /** 水太深，篙够不着底。 */
    DRIFT(0, 0);

    private final double thrust;
    private final int turn;

    Stroke(double thrust, int turn) {
        this.thrust = thrust;
        this.turn = turn;
    }

    /** 往前推的份额，倒撑为负。 */
    public double thrust() {
        return thrust;
    }

    /** 船头往哪边转：左负右正。 */
    public int turn() {
        return turn;
    }

    public boolean works() {
        return thrust != 0;
    }
}
