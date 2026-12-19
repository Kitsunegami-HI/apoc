package dev.apoc.companion.ragdoll;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Her whole ragdoll (V10's {@code CompanionDoll}): the body ({@link Doll}) and, when her model has a tail and her settings
 * move it, the tail on it ({@link TailChain}). The tail never pushes the body; once the body has stopped the tail may go on
 * settling, and the two sleep together.
 */
public final class CompanionDoll {
    public final Doll body;
    public final @Nullable TailChain tail;
    public List<Box> boxes;
    /** The body as drawn after the last tick. */
    public List<Seg> b;
    public int age;

    public CompanionDoll(Doll body, List<Skeleton.TailBone> chain, List<Box> boxes) {
        this.body = body;
        this.boxes = boxes;
        this.b = body.pose();
        this.tail = !chain.isEmpty() && body.cfg.tail() != null ? new TailChain(chain, body.cfg.tail(), TailChain.Body.of(b), boxes) : null;
    }

    private boolean tailMoves() {
        return tail != null && tail.cfg.enabled();
    }

    public boolean sleep() {
        return body.sleep && (!tailMoves() || tail.sleep);
    }

    public double speed() {
        return Math.max(body.sleep ? 0 : body.speed, tailMoves() ? tail.speed : 0);
    }

    public void tick() {
        if (sleep()) return;
        age++;
        if (!body.sleep) {
            body.tick();
            b = body.pose();
        }
        if (tailMoves()) tail.integrate(TailChain.Body.of(b), boxes, body.cfg.gravity(), body.sleep);
        else if (tail != null) tail.attach(TailChain.Body.of(b));
    }

    /** The body and the tail as drawn; {@code fixed}: the tail as her model has it at rest, for comparison. */
    public List<Seg> pose(boolean fixed) {
        if (tail == null) return b;
        List<Seg> out = new ArrayList<>(b);
        out.addAll(!tail.cfg.enabled() || fixed ? tail.fixed() : tail.mesh);
        return out;
    }

    public void impact(double[] dir, double power) {
        body.impact(dir, power);
        if (tail != null) tail.wake();
    }

    /** The ground changed: both wake on the new boxes. */
    public void terrain(List<Box> boxes) {
        this.boxes = boxes;
        body.terrain(boxes);
        if (tail != null) tail.wake();
    }

    /** New boxes for the same ground (it was read further out as she moved): nothing wakes. */
    public void boxes(List<Box> boxes) {
        this.boxes = boxes;
        body.boxes = boxes;
    }
}
