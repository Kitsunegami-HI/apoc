package dev.apoc.facility.town;

import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.Named;

/**
 * What the signs say that are one block for all of a shape: whose it is, by its state. None names the town it hangs in, for towns
 * have their names by the world's seed.
 */
public final class HouseSigns {
    /** Whose blade sign it is: a trade's, a room to let, a car park, the shopkeepers of the street. A doctor's has no letters. */
    public enum Trade implements Named {
        RAMEN, CAFE, LIQUOR, ELECTRIC, BARBER, GREENGROCER, IRONMONGER, CLOTHES, BUTCHER, TOBACCO, SWEETS, SCHOOL, OFFICE, TO_LET, BAR, BUSINESS_HOTEL,
        PARKING, DOCTOR, STREET
    }

    /** What the board over a door names. */
    public enum House implements Named {
        POST, TOWN_HALL, SCHOOL, BANK, MARKET, TOBACCO, SWEETS, GARAGE, TIMBER, BUS, FREIGHT, IRONWORKS, MACHINERY, CHEMICAL
    }

    public static final Look<Trade> TRADE = Named.look("of", Trade.RAMEN);
    public static final Look<House> HOUSE = Named.look("of", House.POST);

    private HouseSigns() {}
}
