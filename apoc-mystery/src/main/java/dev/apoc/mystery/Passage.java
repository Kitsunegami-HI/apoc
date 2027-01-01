package dev.apoc.mystery;

/** Coordinates in the template, relative to the lowest corner of this copy. */
public final class Passage {
    public static final long LIMIT = 45 * 60 * 20;
    public static final int HOLD = 10 * 20;
    public enum Place { STREET, BRIDGE, DYE, HATCH, WATER, BLIND, FORK, AIR, BANK, RAFT, RED, EAST, MOUTH, GATE, TEMPLE,
        WAGES, TEA, SHOE, CLAY, BOAT, WALL, SHRINE }

    // The four statements in order, A (standing) = 0 and B (sneaking) = 1.
    static final int QUESTIONS = 4;

    public static boolean trueAccount(int answer) {
        return answer == 0b1010;
    }

    private Passage() {}

    public static int face(long ticks) {
        if (ticks >= LIMIT - 600) return 2;
        return ticks >= LIMIT - 1000 ? 1 : 0;
    }

    public static int act(long elapsed) {
        return elapsed >= LIMIT - 1200 ? 5 : (int) Math.min(4, elapsed / 10800);
    }

    public static Place at(int x, int y, int z) {
        if (y >= 13) {
            if (y >= 17 && y <= 20) {
                if (atDesk(x,z,106,56)) return Place.WAGES;
                if (atDesk(x,z,102,107)) return Place.TEA;
                if (atDesk(x,z,38,20)) return Place.SHOE;
                if (atDesk(x,z,108,23)) return Place.CLAY;
                if (atDesk(x,z,43,108)) return Place.BOAT;
                if (x >= 55 && x <= 60 && z >= 42 && z <= 52) return Place.WALL;
                if (x >= 52 && x <= 92 && z >= 74 && z <= 79) return Place.SHRINE;
            }
            if (z >= 130 && x >= 63 && x <= 81) return Place.GATE;
            if (z >= 87 && z <= 98 && Math.abs(x - 72) <= 5) return Place.BRIDGE;
            if (z >= 46 && z <= 63 && x >= 29 && x <= 49) return Place.DYE;
            if (x >= 61 && x <= 83 && z >= 33 && z <= 45) return Place.HATCH;
            if (x >= 62 && x <= 82 && z >= 15 && z <= 29) return Place.TEMPLE;
            return Place.STREET;
        }
        if (y < 4) return Place.WATER;
        if (x >= 120 && x <= 131 && z >= 86 && z <= 100) {
            return x >= 121 && x <= 129 && z >= 94 && z <= 99 && y == 9 ? Place.RAFT : Place.BANK;
        }
        if (x >= 69 && x <= 75 && z >= 82 && z <= 88) return Place.RED;
        if (x >= 113 && x <= 119 && z >= 59 && z <= 65) return Place.EAST;
        if ((Math.abs(x-72) <= 2 && z >= 70 && z < 82) ||
                (Math.abs(z-62) <= 2 && x >= 104 && x < 113)) return Place.BLIND;
        if (Math.abs(x-72) <= 3 && Math.abs(z-62) <= 3) return Place.FORK;
        if (Math.abs(x-96) <= 3 && (Math.abs(z-62) <= 3 || Math.abs(z-90) <= 3)) return Place.AIR;
        if (Math.abs(x-72) <= 3 && z >= 38 && z <= 48) return Place.MOUTH;
        return Place.WATER;
    }

    private static boolean atDesk(int x, int z, int deskX, int deskZ) {
        return Math.abs(x-deskX) <= 3 && Math.abs(z-deskZ) <= 3;
    }
}
