package dev.apoc.ark.ferry;

import net.minecraft.util.Mth;

/**
 * One visit of the ferry to a pad, told by six values, so the server sends only those and every client works out the
 * flight by itself, frame by frame: down from the sky, fast at first and slower and slower; a stand on the pad with its
 * doors open; and up and away. Times are the level's game time.
 *
 * @param setOut when it came into sight, {@link #HEIGHT} blocks over the pad
 * @param down   when it stands on the pad; {@code setOut} for one that was there all along
 * @param opens  when its doors start to open; {@link #STAYS} until that is known
 * @param leaves when it shuts its doors to leave, or turns back if it is not down yet; {@link #STAYS} until that is known
 * @param liftsOff when it lifts off, or turns back; {@link #STAYS} until that is known
 * @param turns  whether it turns round as it leaves (it was called off) instead of flying on
 */
public record FerryFlight(long setOut, long down, long opens, long leaves, long liftsOff, boolean turns) {
    /** {@link #leaves} of one that has not been told to leave, and {@link #opens} of one not told to open. */
    public static final long STAYS = Long.MAX_VALUE;
    /** How far over the pad it comes into sight, and how far behind it. */
    public static final double HEIGHT = 60, BEHIND = 16;
    /** Ticks its doors take to shut before it lifts off, and then to fly out of sight. */
    public static final int SHUTTING = 20, CLIMBING = 130;

    /** How far it has flown once it is out of sight: up, and on (or back). */
    private static final double CLIMB = 80, AWAY = 45;
    /** Ticks after it lifts off until it flies on, and that turning round takes. */
    private static final int UPRIGHT = 20, TURNING = 60;
    /** Ticks after it is down until its doors start to open, and that opening takes. */
    private static final int SETTLING = 8, OPENING = 24;
    /** How hard its thrusters burn while it stands. */
    public static final float IDLE = 0.2f;

    /**
     * Where it is and what it is doing at some moment.
     *
     * @param up     blocks over the pad; a little under 0 as it sinks onto its legs
     * @param on     blocks past the pad's middle, the way it faced as it came
     * @param turned degrees it has turned round from there
     * @param doors  how far its doors are open, and its ramp and legs out: 0–1
     * @param legs   how far its legs are down: 0–1
     * @param thrust how hard its thrusters burn: 0–1
     */
    public record Pose(double up, double on, float turned, float doors, float legs, float thrust) {}

    /** The flight down to a pad, by {@code down}; or one that has stood there open all along, if that is {@code setOut}. */
    public static FerryFlight coming(long setOut, long down) {
        return new FerryFlight(setOut, down, down > setOut ? down + SETTLING : down - OPENING, STAYS, STAYS, false);
    }

    /** One that stands on its pad, as of {@code now}, with its doors shut. */
    public static FerryFlight shut(long now) {
        return new FerryFlight(now, now, STAYS, STAYS, STAYS, false);
    }

    /** This flight, with the ferry opening its doors at {@code now}. */
    public FerryFlight opening(long now) {
        return new FerryFlight(setOut, down, now, leaves, liftsOff, turns);
    }

    /** This flight, with the ferry not told to leave after all: it stands on. */
    public FerryFlight staying() {
        return new FerryFlight(setOut, down, opens, STAYS, STAYS, turns);
    }

    /** This flight, with the ferry leaving at {@code now}. */
    public FerryFlight leaving(long now, boolean turns) {
        return new FerryFlight(setOut, down, opens, now, now >= down ? now + SHUTTING : now, turns);
    }

    /** This flight, with the ferry shutting its doors at {@code now}, and lifting off at {@code liftsOff}. */
    public FerryFlight leaving(long now, long liftsOff) {
        return new FerryFlight(setOut, down, opens, now, liftsOff, false);
    }

    /** Whether it leaves from the pad, rather than turning back on its way there. */
    private boolean landed() {
        return leaves >= down;
    }

    /** Whether it has flown out of sight by {@code time}. */
    public boolean gone(double time) {
        return leaves != STAYS && time >= liftsOff + CLIMBING;
    }

    /** Whether it stands on the pad at {@code time}. */
    public boolean stands(double time) {
        return time >= down && time < liftsOff;
    }

    /** Whether its doors are shut at {@code time}, or nearly. */
    boolean doorsShut(double time) {
        return at(time).doors() < 0.5f;
    }

    public Pose at(double time) {
        double coming = toGo(Math.min(time, leaves));
        double up = up(coming), on = -BEHIND * coming * coming;
        double flying = leaves == STAYS ? 0 : time - liftsOff;
        float turned = 0;
        if (flying > 0) {
            // It does not stop dead: its way down runs out over the first half second.
            double speed = landed() ? 0 : up(toGo(leaves + 1)) - up;
            up = Math.max(0, up + speed * 8 * (1 - Math.exp(-flying / 8))) + CLIMB * Math.pow(flying / CLIMBING, 2.4);
            double away = AWAY * Mth.square(Math.max(0, flying - UPRIGHT) / (CLIMBING - UPRIGHT));
            on += turns ? -away : away;
            if (turns) turned = (float) (180 * smooth(flying / TURNING));
        }
        boolean standing = time >= down && flying <= 0;
        float doors = 0, thrust = 1;
        if (standing) {
            up += sink(time);
            float open = (float) smooth((time - opens) / OPENING);
            float idle = setOut == down ? 1 : (float) smooth((time - down) / OPENING);
            float shut = leaves == STAYS ? 0 : (float) smooth((time - leaves) / SHUTTING);
            float roused = leaves == STAYS ? 0 : (float) smooth((time - liftsOff + SHUTTING) / SHUTTING);
            doors = Math.min(open, 1 - shut);
            thrust = Mth.lerp(idle * (1 - roused), 1, IDLE);
        }
        up += 0.12 * Math.sin(time * 0.1) * Mth.clamp(up / 6, 0, 1);
        float legs = 1 - (float) smooth((up - 5) / 10);
        return new Pose(up, on, turned, doors, legs, thrust);
    }

    /** How much of its way down is left at {@code time}: 1–0. */
    private double toGo(double time) {
        return down <= setOut ? 0 : Mth.clamp((down - time) / (down - setOut), 0, 1);
    }

    /** How far up it is with {@code toGo} of its way down left. The last of it is straight, so it comes down with a thud. */
    private static double up(double toGo) {
        return HEIGHT * (0.985 * Math.pow(toGo, 2.2) + 0.015 * toGo);
    }

    /** How its weight comes down on its legs, and up again. */
    private double sink(double time) {
        double t = time - down;
        return down <= setOut || t > 60 ? 0 : -0.38 * Math.exp(-t / 7) * Math.sin(t * Math.PI / 9);
    }

    /** 0–1, starting and ending gently. */
    private static double smooth(double x) {
        return Mth.smoothstep(Mth.clamp(x, 0, 1));
    }
}
