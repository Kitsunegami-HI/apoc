package dev.apoc.lib.event;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A round went past someone without hitting them: what being shot at is, for whatever answers it (a crack or whoosh in
 * their ears, suppression). On the server, once a round for each living thing it went within {@link #RADIUS} of; posted
 * by the mod that fired it, {@link #along} working it out for a round that flies straight. A round that is an entity
 * of its own can be watched flying by; this is for those that are not, and for anything that wants to hear of both.
 */
public class NearMissEvent extends Event {
    /** How near a round has to come, in blocks from someone's body, to be one that went past them. */
    public static final double RADIUS = 6;

    private final ServerLevel level;
    private final LivingEntity target;
    private final @Nullable Entity shooter;
    private final ResourceLocation round;
    private final Pass pass;
    private final int delay;

    /**
     * @param target  whom it went past
     * @param shooter who fired it, if anyone
     * @param round   what it was, for listeners to tell rounds apart (such as {@code apoc_facility:aa_round})
     * @param pass    where it came nearest them, and how near
     * @param delay   ticks from now until it gets there; 0 for one that is there already
     */
    public NearMissEvent(ServerLevel level, LivingEntity target, @Nullable Entity shooter, ResourceLocation round, Pass pass, int delay) {
        this.level = level;
        this.target = target;
        this.shooter = shooter;
        this.round = round;
        this.pass = pass;
        this.delay = delay;
    }

    /**
     * Where a round flying from {@code from} to {@code to} comes nearest a body in {@code box}: how far it had flown, the
     * place on its way, and how far that is from the body (0 if it goes through it). None if it is nearest at one of its
     * ends, so that it does not go past the body: it stops short or starts beside it. Where it is as near all along a
     * stretch, as beside a face of the body or through it, the place in that stretch nearest the body's middle.
     */
    public static @Nullable Pass pass(Vec3 from, Vec3 to, AABB box) {
        Vec3 way = to.subtract(from);
        double length = way.length();
        if (length < 1e-6) return null;
        // How far from the body along the way is least somewhere, or all along a stretch (beside a face, or through it):
        // narrowed down to it, in a stretch to the place nearest the body's middle, as the round passes that.
        double middle = Math.clamp(box.getCenter().subtract(from).dot(way) / (length * length), 0, 1);
        double lo = 0, hi = 1;
        for (int i = 0; i < 80; i++) {
            double a = lo + (hi - lo) / 3, b = hi - (hi - lo) / 3;
            if (nearness(from, way, length, box, middle, a) <= nearness(from, way, length, box, middle, b)) hi = b;
            else lo = a;
        }
        double t = (lo + hi) / 2;
        if (t < ENDS || t > 1 - ENDS) return null;
        Vec3 at = from.add(way.scale(t));
        return new Pass(t * length, at, Math.sqrt(box.distanceToSqr(at)));
    }

    /** Where along its way, as a share of it, a round is taken to be at an end of it. */
    private static final double ENDS = 1e-6;

    /** How far from the body the round is at {@code t} of its way, squared; with ties broken toward {@code middle}. */
    private static double nearness(Vec3 from, Vec3 way, double length, AABB box, double middle, double t) {
        double off = (t - middle) * length;
        return box.distanceToSqr(from.add(way.scale(t))) + 1e-6 * off * off;
    }

    /**
     * For a round that flew straight from {@code from} to {@code to} at {@code speed} blocks a tick (0: at once): posts an
     * event for each living thing it went past within {@link #RADIUS}, but the shooter, those that are spectators and
     * those {@code skip} says (such as the one it hit). Returns those it posted.
     */
    public static List<NearMissEvent> along(ServerLevel level, Vec3 from, Vec3 to, @Nullable Entity shooter, ResourceLocation round,
                                            double speed, Predicate<Entity> skip) {
        List<NearMissEvent> posted = new ArrayList<>();
        // A hair more than the radius: those just touching it are found too.
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(RADIUS + 1e-3),
                e -> e.isAlive() && !e.isSpectator() && e != shooter && !skip.test(e))) {
            Pass pass = pass(from, to, target.getBoundingBox());
            if (pass == null || pass.miss() > RADIUS) continue;
            int delay = speed > 0 ? (int) Math.round(pass.along() / speed) : 0;
            NearMissEvent event = new NearMissEvent(level, target, shooter, round, pass, delay);
            NeoForge.EVENT_BUS.post(event);
            posted.add(event);
        }
        return posted;
    }

    public ServerLevel level() {
        return level;
    }

    public LivingEntity target() {
        return target;
    }

    public @Nullable Entity shooter() {
        return shooter;
    }

    public ResourceLocation round() {
        return round;
    }

    /** The place on the round's way nearest the target. */
    public Vec3 closest() {
        return pass.at();
    }

    /** How far from the target's body it went, in blocks. */
    public double miss() {
        return pass.miss();
    }

    /** How far it had flown when it went past, in blocks. */
    public double travelled() {
        return pass.along();
    }

    /** Ticks from when it was posted until the round gets to {@link #closest}. */
    public int delay() {
        return delay;
    }

    /**
     * Where a round comes nearest a body.
     *
     * @param along how far it has flown by then
     * @param at    where it is
     * @param miss  how far that is from the body
     */
    public record Pass(double along, Vec3 at, double miss) {}
}
