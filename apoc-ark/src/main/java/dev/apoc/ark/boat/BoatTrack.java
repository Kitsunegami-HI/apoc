package dev.apoc.ark.boat;

import java.util.ArrayDeque;
import java.util.function.Predicate;

/**
 * A boat's way by the server's count of ticks. A client draws it from this, at the time {@link BoatPace} has for it; the
 * server looks up in its own where a client saw the boat.
 */
final class BoatTrack {
    private record Mark(int tick, BoatPose pose) {}

    /** Ticks looked back on, on the server the furthest behind a client may be. */
    static final int KEPT = 100;
    /** What is left after a tick of how far off the drawing was from what the server then said. */
    private static final double EASES = 0.9;

    private final ArrayDeque<Mark> marks = new ArrayDeque<>();
    private BoatPace pace = new BoatPace();
    /** What was drawn last, by the marks there were; and how much of what is drawn is not by the marks, but still easing back to them. */
    private BoatPose last;
    private BoatPose off = new BoatPose(0, 0, 0, 0);

    /** At {@code tick} the boat was at {@code pose}. */
    void mark(int tick, BoatPose pose) {
        // It lay still, and nothing was said: the time begins anew.
        if (!marks.isEmpty() && tick > marks.getLast().tick() + 1) pace = new BoatPace();
        marks.addLast(new Mark(tick, pose));
        while (marks.size() > KEPT) marks.removeFirst();
        pace.came(tick);
    }

    boolean empty() {
        return marks.isEmpty();
    }

    int newest() {
        return marks.getLast().tick();
    }

    /** Where it was at {@code time}; past the last mark on as it was going then, before the first where that was. */
    BoatPose at(double time) {
        Mark before = null, older = null;
        for (Mark m : marks) {
            if (m.tick() > time) return before == null ? m.pose() : before.pose().lerp(m.pose(), (time - before.tick()) / (m.tick() - before.tick()));
            older = before;
            before = m;
        }
        return older == null ? before.pose() : older.pose().lerp(before.pose(), (time - older.tick()) / (before.tick() - older.tick()));
    }

    /** One client tick on: where to draw it. {@code clear} says whether it can be somewhere, asked only where it is drawn on past the last word. */
    BoatPose next(Predicate<BoatPose> clear) {
        if (last != null) {
            // What it was drawn at by a guess has turned out otherwise: from there it eases over.
            BoatPose was = Double.isNaN(pace.at()) ? at(newest() - 1) : at(pace.at());
            off = new BoatPose(ease(last.x() - was.x()), ease(last.y() - was.y()), ease(last.z() - was.z()), ease(last.yaw() - was.yaw()));
        }
        BoatPose at = at(pace.next()).moved(off.x(), off.y(), off.z(), off.yaw());
        if (last != null && pace.behind() < 0 && !clear.test(at)) at = last;
        return last = at;
    }

    private static double ease(double off) {
        return Math.abs(off) < 1.0E-6 ? 0 : off * EASES;
    }

    /** The time it was last drawn at. */
    double time() {
        return pace.at();
    }

    double behind() {
        return pace.behind();
    }
}
