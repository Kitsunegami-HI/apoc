package dev.apoc.ark.boat;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Something people walk about on while it moves ({@link Carrying}): the boat, the tram. It is one entity; what is solid of it
 * are boxes in its own space. The server moves it and tells where it is every tick; clients draw it a little late, between
 * two of those ({@link BoatTrack}). On either side it has its new pose before anything else in a tick moves, beside the one
 * before.
 */
public abstract class Deck extends Entity {
    private static final List<Deck> SERVER = new CopyOnWriteArrayList<>(), CLIENT = new CopyOnWriteArrayList<>();

    /** A place to sit on one: whoever sits there goes with it. */
    public interface Seat {
        @Nullable Deck deck();
    }

    /** Where it was a tick ago and where it is. */
    protected BoatPose prev = new BoatPose(0, 0, 0, 0), now = prev;
    protected final BoatTrack track = new BoatTrack();
    /** Who stands on it or holds it: whoever goes with it as it goes. Those in its seats go with those. */
    protected final Set<Entity> aboard = new LinkedHashSet<>();
    /** Its count of ticks: what clients say they saw is by this. */
    protected int clock;
    private boolean told;

    protected Deck(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setInvulnerable(true);
    }

    // ---- Its shape.

    /** All that is solid to who is aboard, in its own space. */
    protected abstract List<AABB> solid();

    /** Whether {@code local} is further than {@code reach} from all of it. */
    protected abstract boolean far(Vec3 local, double reach);

    /** Whether one at {@code local} is still at it: on it, over it or on its ladder. */
    protected abstract boolean within(Vec3 local);

    /** What of it stops whoever climbs over its side from sinking into it. */
    protected List<AABB> shell() {
        return solid();
    }

    /** How high one stands on it. */
    protected abstract double floor();

    /** Whether one at {@code local} is on a ladder of it. */
    protected boolean ladder(Vec3 local) {
        return false;
    }

    /** What is under its roof, in its own space; null if it has none. */
    protected @Nullable AABB roofed() {
        return null;
    }

    /** {@code v}, of whoever goes {@code whole} from {@code box}, as its sides turn it along them; {@code v} itself if they do not. */
    protected Vec3 along(AABB box, Vec3 whole, Vec3 v) {
        return v;
    }

    /** {@code v}, which {@link #along} has of {@code whole}, as far as {@code box} gets with it. */
    protected Vec3 slide(AABB box, Vec3 whole, Vec3 v, double step, boolean onGround) {
        return Boxes.slide(solid(), box, v, step, onGround);
    }

    /** Whether nobody comes aboard it any more. */
    public boolean sinking() {
        return false;
    }

    /** Whether it goes through blocks, and whoever is aboard with it. */
    protected boolean ghostly() {
        return false;
    }

    /** On a client: whether it can be drawn at {@code pose}, past the last word of it. */
    protected boolean free(BoatPose pose) {
        return true;
    }

    // ---- Where it is.

    /** Those of {@code level}, on its own side. */
    public static List<Deck> decks(Level level) {
        List<Deck> all = level.isClientSide() ? CLIENT : SERVER;
        if (all.isEmpty()) return List.of();
        for (Deck deck : all) if (deck.level() != level) return all.stream().filter(d -> d.level() == level).toList();
        return all;
    }

    /** Lets go of the server's that were removed while nobody could see them: then none is told that it leaves the level. */
    static void sweep() {
        SERVER.removeIf(Entity::isRemoved);
    }

    static void gone(Level level) {
        (level.isClientSide() ? CLIENT : SERVER).removeIf(deck -> deck.level() == level);
    }

    /** Its chunk was let go of and taken up again before it was unloaded: it left the level, but did not join it anew. */
    protected final void listed() {
        if (!SERVER.contains(this)) SERVER.add(this);
    }

    /** Whether nothing has been said of where it is. */
    protected final boolean unheard() {
        return track.empty();
    }

    public BoatPose pose() {
        return now;
    }

    public int clock() {
        return clock;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        (level().isClientSide() ? CLIENT : SERVER).add(this);
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        (level().isClientSide() ? CLIENT : SERVER).remove(this);
        // Whoever is on it falls, going as fast as it went.
        for (Entity e : List.copyOf(aboard)) Carrying.leave(e, Aboard.make(e));
    }

    /** It is there, at rest. */
    public void put(BoatPose pose) {
        prev = now = pose;
        setPos(pose.x(), pose.y(), pose.z());
        setYRot((float) Mth.wrapDegrees(pose.yaw()));
    }

    /** How far the last tick took a place on it, in the world. */
    protected Vec3 pace(Vec3 local) {
        return now.out(local).subtract(prev.out(local));
    }

    /** One tick on, before anybody in the level moves. */
    protected abstract void advance(ServerLevel level);

    /** Says where it is, at the end of {@link #advance}, if it moved. */
    protected final void tell() {
        if (now.equals(prev)) {
            told = false;
            return;
        }
        // It has lain still until now, for all that clients know.
        if (!told) tell(clock - 1, prev);
        tell(clock, now);
        told = true;
    }

    private void tell(int tick, BoatPose pose) {
        track.mark(tick, pose);
        BoatPayloads.toWatchers(this, new BoatPayloads.At(getId(), tick, pose));
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        BoatPayloads.to(player, new BoatPayloads.At(getId(), clock, now));
    }

    /** Where it was at {@code time} by its count, for all that anyone could have seen. */
    BoatPose at(double time) {
        return track.empty() || time >= track.newest() ? now : track.at(time);
    }

    // ---- The client's.

    /** Before anything moves in this tick, it is where it will be drawn at its end. */
    void follow() {
        prev = now;
        if (track.empty()) return;
        boolean first = Double.isNaN(track.time());
        now = track.next(this::free);
        // Nobody is carried from where it was before anything was known of it.
        if (first) prev = now;
        setPos(now.x(), now.y(), now.z());
    }

    /** How many ticks behind the last word of it that came it is drawn; less than none if it glides on past that. */
    public double behind() {
        return track.empty() ? 0 : track.behind();
    }

    /** Where it is drawn between two ticks. */
    public BoatPose drawn(float partialTick) {
        return prev.lerp(now, partialTick);
    }

    /** A client's tick: what vanilla draws it by. */
    protected final void shown() {
        xo = xOld = prev.x();
        yo = yOld = prev.y();
        zo = zOld = prev.z();
        yRotO = (float) prev.yaw();
        setYRot((float) now.yaw());
    }

    /** Its own word of where it is does ({@link BoatPayloads.At}). */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        return true;
    }
}
