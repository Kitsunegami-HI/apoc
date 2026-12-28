package dev.apoc.companion.brain;

import dev.apoc.companion.character.Specialty;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How companions follow a player (the squad AI plan, section 五), as numbers only: the places of a formation in the frame
 * of the way he goes (not where he looks), by the ground; who fits which place, by what she is good at and her gun
 * (section 三); and where a gun puts her within her place. The brain lays it on the world ({@link SquadBrain}).
 *
 * <ul>
 *   <li>Open ground: a staggered wedge, the flanks 4 to 6 blocks out and a little behind, the rear guard behind.</li>
 *   <li>A narrow way: a file behind him, 2.5 blocks apart, sides alternating, the last watching the rear.</li>
 *   <li>Indoors: close behind him, one watching the rear.</li>
 * </ul>
 * He aims while walking: the places draw in behind him (out to his sides as before, so no gun points past him at him) and
 * the flanks watch the sides. He sprints: they spread out. Regrouping: tight about him. With a marksman's gun himself, they keep nearer him; with a shotgun or submachine gun, a little
 * further behind (section 三, 也看玩家).
 */
public final class Formation {
    /** The ground about a player, which decides the formation's shape. */
    public enum Ground { OPEN, NARROW, INDOOR }

    /** How the player goes. */
    public enum Pace { NORMAL, AIMING, SPRINTING, REGROUP }

    /**
     * A place.
     *
     * @param right  blocks to the right of the way he goes (left is less than 0)
     * @param back   blocks behind him
     * @param sector where she watches from it, degrees from the way he goes (right is more than 0; 180 behind)
     * @param high   whether she looks for high ground about it
     */
    public record Slot(SlotKind kind, double right, double back, float sector, boolean high) {
        Slot scaled(double by) {
            return new Slot(kind, right * by, back * by, sector, high);
        }

        public double distance() {
            return Math.hypot(right, back);
        }
    }

    /** Never nearer him than this, regrouped or not (blocks). */
    static final double NEAREST = 1.5;
    /** Between two in a file (blocks). */
    static final double FILE_GAP = 2.5;
    /** Aiming as he walks, how much nearer behind him they keep. */
    static final double AIMING_BACK = 0.6;

    private Formation() {}

    /**
     * The places for {@code count} companions of one player. On open ground every kind of place is offered and the best
     * fits take them; in a file and indoors, {@code count} places in their order.
     *
     * @param wideOnRight whether the wider field of fire is on his right: the wide flank is there, the forward flank on
     *                    the other side
     */
    public static List<Slot> slots(Ground ground, int count, Pace pace, WeaponClass leader, boolean wideOnRight) {
        int w = wideOnRight ? 1 : -1;
        List<Slot> out = new ArrayList<>();
        switch (ground) {
            case OPEN -> {
                out.add(new Slot(SlotKind.FORWARD, -w * 5.0, 1.5, -w * 70, false));
                out.add(new Slot(SlotKind.WIDE, w * 5.5, 3.0, w * 90, false));
                out.add(new Slot(SlotKind.CLOSE, w * 1.5, 2.0, w * 35, false));
                out.add(new Slot(SlotKind.REAR_HIGH, -w * 1.0, 7.0, 0, true));
                out.add(new Slot(SlotKind.REAR_GUARD, w * 0.5, 5.0, 180, false));
                for (int i = 5; i < count; i++) out.add(new Slot(SlotKind.REAR_GUARD, (i % 2 == 0 ? w : -w) * 2.0, 5.0 + 2.5 * (i - 4), 180, false));
            }
            case NARROW -> {
                List<SlotKind> order = fileOrder(count);
                for (int i = 0; i < order.size(); i++) {
                    boolean last = i == order.size() - 1 && order.size() > 1;
                    int side = i % 2 == 0 ? w : -w;
                    out.add(new Slot(order.get(i), side * 0.6, FILE_GAP * (i + 1), last ? 180 : side * 50, order.get(i) == SlotKind.REAR_HIGH));
                }
            }
            case INDOOR -> {
                Slot[] all = {
                        new Slot(SlotKind.CLOSE, w * 1.0, 1.5, w * 40, false),
                        new Slot(SlotKind.REAR_GUARD, 0, 3.0, 180, false),
                        new Slot(SlotKind.FORWARD, -w * 1.0, 2.0, -w * 50, false),
                        new Slot(SlotKind.WIDE, w * 1.3, 3.5, w * 90, false),
                        new Slot(SlotKind.REAR_HIGH, -w * 1.3, 4.0, -w * 90, false)};
                for (int i = 0; i < Math.max(1, count); i++) {
                    out.add(i < all.length ? all[i] : new Slot(SlotKind.REAR_GUARD, (i % 2 == 0 ? w : -w) * 1.0, 4.0 + 1.5 * (i - all.length + 1), 180, false));
                }
            }
        }
        double scale = switch (pace) {
            case SPRINTING -> 1.3;
            case REGROUP -> 0.5;
            case AIMING, NORMAL -> 1.0;
        };
        if (leader == WeaponClass.MARKSMAN) scale *= 0.8;
        List<Slot> laid = new ArrayList<>();
        for (Slot s : out) {
            Slot t = s.scaled(scale);
            // Aiming as he walks, they close up behind him but keep out to his sides, guns out past him.
            if (pace == Pace.AIMING) t = new Slot(t.kind(), t.right(), t.back() * AIMING_BACK, t.sector(), t.high());
            if (leader == WeaponClass.SHOTGUN || leader == WeaponClass.SMG) t = new Slot(t.kind(), t.right(), t.back() + 1.5, t.sector(), t.high());
            if (pace == Pace.AIMING && t.kind().flank()) t = new Slot(t.kind(), t.right(), t.back(), Math.signum(t.sector()) * 90, t.high());
            if (t.distance() < NEAREST) {
                double by = NEAREST / Math.max(0.01, t.distance());
                t = new Slot(t.kind(), t.right() * by, t.back() * by, t.sector(), t.high());
            }
            laid.add(t);
        }
        return laid;
    }

    /** The kinds of place down a file of {@code count}, front to back: the last watches the rear. */
    static List<SlotKind> fileOrder(int count) {
        List<SlotKind> front = List.of(SlotKind.CLOSE, SlotKind.FORWARD, SlotKind.WIDE, SlotKind.REAR_HIGH);
        List<SlotKind> out = new ArrayList<>();
        if (count <= 1) return List.of(SlotKind.CLOSE);
        for (int i = 0; i < count - 1; i++) out.add(i < front.size() ? front.get(i) : SlotKind.REAR_GUARD);
        out.add(SlotKind.REAR_GUARD);
        return out;
    }

    // --- who fits which place

    private static final Map<Specialty, Map<SlotKind, Double>> BY_SPECIALTY = new EnumMap<>(Specialty.class);
    private static final Map<WeaponClass, Map<SlotKind, Double>> BY_WEAPON = new EnumMap<>(WeaponClass.class);
    /** How much the gun counts beside what she is good at: less, so that what she is good at decides her part (the lead). */
    static final double WEAPON_WEIGHT = 0.6;
    /** How much a brave one likes the flanks more. */
    static final double BRAVE_FLANKS = 0.1;

    static {
        put(BY_SPECIALTY, Specialty.ASSAULT, 1.0, 0.4, 0.3, 0.0, 0.1);
        put(BY_SPECIALTY, Specialty.MARKSMAN, 0.0, 0.2, 0.0, 1.0, 0.4);
        put(BY_SPECIALTY, Specialty.SUPPORT, 0.4, 1.0, 0.0, 0.0, 0.3);
        put(BY_SPECIALTY, Specialty.MEDIC, 0.0, 0.1, 1.0, 0.0, 0.3);
        // No part of the formation is a breacher's own (she stands by the door when stacked): her gun decides.
        put(BY_SPECIALTY, Specialty.RECLAIMER, 0.28, 0.64, 0.92, 0.14, 0.42);
        put(BY_SPECIALTY, Specialty.SCOUT, 0.72, 1.0, 0.46, 0.12, 0.35);
        put(BY_SPECIALTY, Specialty.BREACHER, 0.2, 0.2, 0.2, 0.2, 0.3);
        put(BY_WEAPON, WeaponClass.SHOTGUN, 1.0, 0.3, 0.6, 0.0, 0.0);
        put(BY_WEAPON, WeaponClass.SMG, 1.0, 0.3, 0.7, 0.0, 0.0);
        put(BY_WEAPON, WeaponClass.PISTOL, 0.6, 0.0, 0.8, 0.0, 0.0);
        put(BY_WEAPON, WeaponClass.RIFLE, 0.5, 0.6, 0.0, 0.4, 0.8);
        put(BY_WEAPON, WeaponClass.MARKSMAN, 0.0, 0.0, 0.0, 1.0, 0.5);
        put(BY_WEAPON, WeaponClass.MG, 0.3, 1.0, 0.0, 0.0, 0.4);
        put(BY_WEAPON, WeaponClass.LAUNCHER, 0.0, 0.0, 0.0, 0.6, 1.0);
        put(BY_WEAPON, WeaponClass.NONE, 0.4, 0.0, 0.8, 0.0, 0.0);
    }

    /** Fits in the order forward, wide, close, rear-high, rear-guard. */
    private static <K extends Enum<K>> void put(Map<K, Map<SlotKind, Double>> table, K key, double forward, double wide, double close, double rearHigh, double rearGuard) {
        Map<SlotKind, Double> fits = new EnumMap<>(SlotKind.class);
        fits.put(SlotKind.FORWARD, forward);
        fits.put(SlotKind.WIDE, wide);
        fits.put(SlotKind.CLOSE, close);
        fits.put(SlotKind.REAR_HIGH, rearHigh);
        fits.put(SlotKind.REAR_GUARD, rearGuard);
        table.put(key, fits);
    }

    /**
     * How well one good at {@code specialty}, holding a weapon of {@code weapon}, fits a place of {@code kind}: what she is
     * good at counts most, her gun less ({@link #WEAPON_WEIGHT}), so that when the two pull apart she keeps to her part.
     */
    public static double fit(Specialty specialty, WeaponClass weapon, float bravery, SlotKind kind) {
        return BY_SPECIALTY.get(specialty).get(kind) + WEAPON_WEIGHT * BY_WEAPON.get(weapon).get(kind) + (kind.flank() ? BRAVE_FLANKS * bravery : 0);
    }

    /**
     * Where in her place her gun puts her (the lead: 擅长定去哪块，武器定挑哪个点): a marksman's gun further back and high, a
     * shotgun or submachine gun to the front of it, a machine gun further out, a pistol or none nearer him, a launcher
     * further back.
     */
    public static Slot place(Slot slot, WeaponClass weapon) {
        return switch (weapon) {
            case MARKSMAN -> new Slot(slot.kind(), slot.right(), slot.back() + 1.5, slot.sector(), true);
            case SHOTGUN, SMG -> new Slot(slot.kind(), slot.right(), Math.max(1.0, slot.back() - 1.0), slot.sector(), slot.high());
            case MG -> new Slot(slot.kind(), slot.right() + Math.signum(slot.right()), slot.back(), slot.sector(), slot.high());
            case PISTOL, NONE -> new Slot(slot.kind(), slot.right() * 0.8, slot.back() * 0.85, slot.sector(), slot.high());
            case LAUNCHER -> new Slot(slot.kind(), slot.right(), slot.back() + 2.0, slot.sector(), slot.high());
            case RIFLE -> slot;
        };
    }

    // --- in the world

    /** Where {@code slot} is, about a player at {@code leader} going {@code travel} (horizontal, length 1). */
    public static Vec3 at(Vec3 leader, Vec3 travel, Slot slot) {
        Vec3 right = right(travel);
        return leader.add(right.scale(slot.right())).subtract(travel.scale(slot.back()));
    }

    /** The right hand of one going {@code travel} (horizontal, length 1). */
    public static Vec3 right(Vec3 travel) {
        return new Vec3(-travel.z, 0, travel.x);
    }

    /** The yaw (Minecraft's: 0 is south, 90 west) of going {@code travel}. */
    public static float yaw(Vec3 travel) {
        return (float) (Mth.atan2(-travel.x, travel.z) * Mth.RAD_TO_DEG);
    }

    /** Going the way of yaw {@code yaw}, horizontal, length 1. */
    public static Vec3 travel(float yaw) {
        float r = yaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
    }

    /**
     * Where {@code count} companions watch when he halts, in a ring facing out (degrees from the way he went; he watches
     * ahead): one behind; two to the back on either side; three left, behind and right; and so on round.
     */
    public static List<Float> ring(int count) {
        List<Float> out = new ArrayList<>();
        float step = 360F / (count + 1);
        for (int i = 0; i < count; i++) out.add(wrap(180 + (i - (count - 1) / 2F) * step));
        return out;
    }

    /** {@code degrees} brought within (-180, 180]: straight behind is 180. */
    public static float wrap(float degrees) {
        float w = Mth.wrapDegrees(degrees);
        return w == -180 ? 180 : w;
    }
}
