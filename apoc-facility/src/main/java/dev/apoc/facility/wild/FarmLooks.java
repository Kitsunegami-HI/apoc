package dev.apoc.facility.wild;

import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.Named;

/** How the things of a dairy farm in the snow are, and what stands along the road that goes by it. */
public final class FarmLooks {
    /** What hay is wrapped in; or one that somebody has cut open and begun to share out. */
    public enum Hay implements Named { WHITE, BLACK, OPEN }

    /** The bars that hold a cow by the neck at her place. */
    public enum Stall implements Named { OPEN, SHUT }

    /** The cows of one farm, as somebody has painted them on boards. */
    public enum Cow implements Named { HANA, MOMO, YUKI, SAKURA, KOKO, CHIYO, FUKU, MARU, TSUKI, AKI, MIMI, GRANNY }

    public enum Can implements Named { STANDING, LYING }

    /** A post of a fence, or the wires from the one to the next. */
    public enum Pasture implements Named { POST, WIRE }

    /** How deep a car is in the snow: to its windows, or all but its roof. */
    public enum Buried implements Named { WINDOWS, ROOF }

    /** What the board by the road says: shut for the winter, or where it goes. */
    public enum Winter implements Named { CLOSED, ROUTE }

    public static final Look<Hay> HAY = Named.look("wrap", Hay.WHITE);
    public static final Look<Stall> STALL = Named.look("bars", Stall.OPEN);
    public static final Look<Cow> COW = Named.look("of", Cow.HANA);
    public static final Look<Can> CAN = Named.look("lies", Can.STANDING);
    public static final Look<Pasture> PASTURE = Named.look("piece", Pasture.POST);
    public static final Look<Buried> BURIED = Named.look("snow", Buried.WINDOWS);
    public static final Look<Winter> WINTER = Named.look("says", Winter.CLOSED);

    private FarmLooks() {}
}
