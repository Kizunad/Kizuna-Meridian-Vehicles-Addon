package dev.kizuna.meridian.vehicles.craft;

import dev.kizuna.meridian.vehicles.crew.Seat;
import java.util.List;

/**
 * 一种船。clips 是动作名的前缀，rest 是歇着时的动作；poled 的船靠篙撑底，水深了使不上劲。
 * loadDrag 是每多一个人或一口箱子推力打的折，chestTakesSeat 是箱子占掉客位，tire 是撑一下用掉全身体力的几成。
 */
public record CraftSpec(String clips, String rest, StrokeSpec stroke, List<Seat> seats, boolean poled,
                        double loadDrag, boolean chestTakesSeat, double tire) {
    private static final StrokeSpec POLE = new StrokeSpec(0.264, 0.96, 18);
    private static final StrokeSpec OARS = new StrokeSpec(0.2835, 0.965, 24);

    public static final CraftSpec RAFT = new CraftSpec("raft_", "stand", POLE,
            List.of(new Seat("boatman", Seat.Duty.OPERATOR), new Seat("seat_1", Seat.Duty.PASSENGER)),
            true, 0.15, true, 0.004);
    public static final CraftSpec FISHING_BOAT = new CraftSpec("boat_", "sit", OARS,
            List.of(new Seat("boatman", Seat.Duty.OPERATOR), new Seat("fisher", Seat.Duty.PASSENGER, "boat_fisher")),
            false, 0.10, false, 0.005);

    /** 这一下放哪段动作。 */
    public String clip(Stroke stroke) {
        return clips + switch (stroke) {
            case IDLE -> rest;
            case PUSH -> poled ? "push" : "row";
            case TURN_L -> "turn_l";
            case TURN_R -> "turn_r";
            case BACK -> "back";
            case DRIFT -> "drift";
        };
    }
}
