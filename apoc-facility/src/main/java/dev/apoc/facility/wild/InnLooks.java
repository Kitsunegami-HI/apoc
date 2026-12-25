package dev.apoc.facility.wild;

import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.Named;

/** How the timber inns of the hot springs are: their rails, their fences, the ice under their eaves, and what they are called. */
public final class InnLooks {
    /** What a rail is of: old wood, the same half gone, or the faded red of a bridge. */
    public enum Rail implements Named { WOOD, BROKEN, RED }

    public enum Fence implements Named { WHOLE, BROKEN }

    public enum Ice implements Named { SMALL, MEDIUM, LARGE }

    /** The names on the boards. */
    public enum Inn implements Named { KITSUNEZAWA, KITSUNEBI, OTONASHI, YUKIMACHI, SEKIREI, SHIMOTSUKI, TSURARA, OKIBI }

    public static final Look<Rail> RAIL = Named.look("make", Rail.WOOD);
    public static final Look<Fence> FENCE = Named.look("condition", Fence.WHOLE);
    public static final Look<Ice> ICE = Named.look("size", Ice.SMALL);
    public static final Look<Inn> INN = Named.look("of", Inn.OTONASHI);

    private InnLooks() {}
}
