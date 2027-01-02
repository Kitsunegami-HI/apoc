package dev.apoc.mystery;

import java.util.Locale;

/** Survey bounds and cartographic anchors in village-local coordinates. Append only: bits persist on the clock. */
public enum Landmark {
    GATE(72,127,8,3),
    STAGE(72,50,11,4),
    BRIDGE(72,92,5,5, Passage.Place.BRIDGE),
    SHEN(38,21,4,5, Passage.Place.SHOE),
    DYE(41,57,4,5, Passage.Place.DYE),
    HALL(106,57,4,5, Passage.Place.WAGES),
    CLAY(108,24,4,5, Passage.Place.CLAY),
    TEA(102,107,4,5, Passage.Place.TEA),
    PIER(43,108,4,5, Passage.Place.BOAT),
    TEMPLE(72,21,10,6, Passage.Place.TEMPLE),
    RED(47,78,4,5),
    SHRINES(72,76,19,2, Passage.Place.SHRINE),
    MARKET(72,111,6,8),
    BACK(72,40,10,5, Passage.Place.HATCH),
    STREAM(72,62,3,3, Passage.Place.MOUTH),
    RAFT(125,96,4,3, Passage.Place.RAFT),
    IMAGE(72,15,2,1),
    GUEST(121,56,4,5);

    public final int x,z;
    private final int w,d;
    public final Passage.Place clue;

    Landmark(int x, int z, int w, int d) { this(x,z,w,d,null); }
    Landmark(int x, int z, int w, int d, Passage.Place clue) {
        this.x=x;
        this.z=z;
        this.w=w;
        this.d=d;
        this.clue=clue;
    }

    public String key() { return name().toLowerCase(Locale.ROOT); }
    public int bit() { return 1 << ordinal(); }
    public static final int INITIAL = GATE.bit() | STAGE.bit();

    /** 0 unseen, 1 named, 2 visited. Underground points never unlock from the street above. */
    public int visit(int px, int y, int pz, Passage.Place location) {
        if (this == STREAM) return y >= 4 && y < 13 && location != Passage.Place.WATER ? 2 : 0;
        if (this == RAFT) return location == Passage.Place.RAFT ? 2 : 0;
        if (y < 13 || y > 26 || this == IMAGE) return 0;
        int gap = Math.max(Math.abs(px-x)-w, Math.abs(pz-z)-d);
        if (this == BACK || this == GUEST) return gap < 0 && y >= 17 && y <= 20 ? 2 : 0;
        if (this == BRIDGE || this == SHRINES || this == GATE || this == MARKET) {
            return gap <= 0 ? 2 : gap <= 4 ? 1 : 0;
        }
        // The actor stands on the approach, three blocks in front of the Shen doorway.
        int approach = this == SHEN ? 6 : 5;
        return gap < 0 && y >= 17 ? 2 : gap <= approach ? 1 : 0;
    }
}
