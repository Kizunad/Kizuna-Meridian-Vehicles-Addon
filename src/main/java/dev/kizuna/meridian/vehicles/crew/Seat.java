package dev.kizuna.meridian.vehicles.crew;

/** 一个位子：在哪个挂点，坐上去的人干什么；waiting 是站着等的时候放的动作，坐着的位子留空。 */
public record Seat(String mount, Duty duty, String waiting) {
    public Seat(String mount, Duty duty) {
        this(mount, duty, "");
    }

    public enum Duty {
        /** 开船的、瞄准的；身子跟着车船转，手占着。 */
        OPERATOR,
        /** 帮忙绞弦的，手也占着。 */
        HELPER,
        PASSENGER;

        public boolean busy() {
            return this != PASSENGER;
        }
    }
}
