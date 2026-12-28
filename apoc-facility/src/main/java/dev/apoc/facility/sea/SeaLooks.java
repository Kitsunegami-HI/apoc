package dev.apoc.facility.sea;

import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.Named;
import dev.apoc.facility.military.PowerState;

/** How the things out at sea are, and what is written on them. */
public final class SeaLooks {
    /** What is left of a flag on its cane. */
    public enum Flag implements Named { WHOLE, TORN, BARE }

    /** Whose name is on a ship's side: a ferry, an icebreaker; or the port she is registered in. */
    public enum Ship implements Named { YUNAGI, YUKISHIRO, SHIOMI }

    /** The name somebody wrote on a lantern for the dead; on some there is none, and of those one is lit. */
    public enum Lantern implements Named { HARU, SHOICHI, MITSU, KENJI, BLANK, LIT }

    public static final Look<PowerState> BUOY = new Look<>(PowerState.STATE, PowerState.ON, false);
    public static final Look<Flag> FLAG = Named.look("make", Flag.WHOLE);
    public static final Look<Ship> SHIP = Named.look("of", Ship.YUNAGI);
    public static final Look<Lantern> LANTERN = Named.look("says", Lantern.HARU);

    private SeaLooks() {}
}
