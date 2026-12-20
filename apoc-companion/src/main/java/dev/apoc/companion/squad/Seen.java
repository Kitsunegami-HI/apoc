package dev.apoc.companion.squad;

/**
 * What is known about what a ping landed on, as plain facts, so that {@link PingKind#of} can be tested without a world.
 * {@link Sightings} reads them from the world, on either side.
 *
 * @param what    what the aim hit: nothing (the sky), a block or an entity
 * @param hostile an entity hostile to the one aiming: one of the infected, a bandit, a boss, a monster, or one after him
 * @param downed  an entity that is down (apoc-medical, through the lib's {@code MedicalApi})
 * @param mine    a companion of the one aiming
 * @param friend  another player, or a companion that is not his
 * @param item    an item lying on the ground
 * @param door    a block that is a door, a trapdoor or a fence gate
 * @param bed     a block that is a bed: an ordinary one ({@code #minecraft:beds}) or a surgery bed (apoc-medical's)
 */
public record Seen(What what, boolean hostile, boolean downed, boolean mine, boolean friend, boolean item, boolean door, boolean bed) {
    public enum What {
        NOTHING, BLOCK, ENTITY
    }

    public static Seen nothing() {
        return new Seen(What.NOTHING, false, false, false, false, false, false, false);
    }

    public static Seen block(boolean door) {
        return block(door, false);
    }

    public static Seen block(boolean door, boolean bed) {
        return new Seen(What.BLOCK, false, false, false, false, false, door, bed);
    }

    public static Seen entity(boolean hostile, boolean downed, boolean mine, boolean friend, boolean item) {
        return new Seen(What.ENTITY, hostile, downed, mine, friend, item, false, false);
    }
}
