package dev.apoc.ark.boat;

import dev.apoc.ark.ApocArk;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Being aboard a boat that moves. Whoever stands on it goes with it, place, facing and speed, from its last pose to its new
 * one, before anything in the level ticks; their own tick then moves them as ever, the boat's boxes in their way, and all it
 * sees is their own walk. Everything here is by where one is on the boat, never by where that is in the world: each client
 * has the boat, and all aboard it, a little further back than the server.
 *
 * <p>Each is moved where it is reckoned: a player by their own client, all others by the server. Of a player the server hears
 * where on the boat they are ({@link WalkCheck}) and has them there on its own; of anybody else a client hears the same
 * ({@link BoatPayloads.Seen}, followed in {@link Shown}).
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Carrying {
    /** On a player who logged out aboard: the boat, and where on it. */
    private static final String LEFT = "apoc_ark:left_aboard";
    /** Ticks a boat has to turn up after somebody who logged out on it is back. */
    private static final int WAITS = 100;
    /** What blocks held back catches up at once from this far, in blocks. */
    private static final double HELD = 1.5;
    /** Whoever holds a boat is no further off her than this, in blocks. */
    private static final double HANGS = 3;

    private Carrying() {}

    // ---- The server: the boats first, then whoever is on them.

    @SubscribeEvent
    static void levelTick(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.tickRateManager().runsNormally()) return;
        Deck.sweep();
        List<Deck> boats = Deck.decks(level);
        for (Deck boat : boats) {
            boat.advance(level);
            for (Entity e : List.copyOf(boat.aboard)) carry(e, boat);
        }
        if (boats.isEmpty()) return;
        for (ServerPlayer player : level.players()) {
            Aboard b = Aboard.of(player);
            if (b == null) continue;
            if (b.waits > 0 && --b.waits >= 0) back(player, b);
            // The client may not have the boat yet, or was moving elsewhere meanwhile: until it walks on from there, it is told again.
            if (b.boat != null && b.unanswered >= 0 && ++b.unanswered % 20 == 0) BoatPayloads.to(player, new BoatPayloads.Fix(b.boat.getId(), b.fix, b.local, b.yaw, player.getXRot()));
        }
    }

    /** A level that is closed does not take its entities out one by one. */
    @SubscribeEvent
    static void closed(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) Deck.gone(level);
    }

    private static void carry(Entity e, Deck boat) {
        Aboard b = Aboard.make(e);
        if (b.boat != boat || e.isRemoved() || e.level() != boat.level() || e.isPassenger() || e.noPhysics) {
            boat.aboard.remove(e);
            if (b.boat == boat) b.boat = null;
            return;
        }
        if (e instanceof ServerPlayer player) {
            b.first = b.local;
            b.steps = 0;
            if (boat.now != boat.prev) place(player, b);
            return;
        }
        boolean letsGo = b.saidAt >= 0 && !b.holds();
        if (letsGo) b.saidAt = Aboard.NEVER;
        if (boat.now == boat.prev) return;
        Vec3 local = boat.prev.in(e.position());
        if (b.holds() ? boat.far(local, HANGS) : !boat.within(local)) {
            // Whoever let go of her side goes on for a bit. Else something has put it elsewhere since.
            if (letsGo) leave(e, b);
            else forget(b);
            return;
        }
        go(e, boat.now.out(local), boat);
        turn(e, (float) (boat.now.yaw() - boat.prev.yaw()));
        e.setDeltaMovement(boat.now.turnOut(boat.prev.turnIn(e.getDeltaMovement())));
    }

    /** {@code e} goes along to {@code to}, but not into blocks, unless the deck does: those hold it back, along the deck. */
    static void go(Entity e, Vec3 to, Deck deck) {
        Vec3 step = to.subtract(e.position()), got = deck.ghostly() ? step : Entity.collideBoundingBox(e, step, e.getBoundingBox(), e.level(), List.of());
        e.setPos(e.getX() + got.x, e.getY() + got.y, e.getZ() + got.z);
    }

    private static void turn(Entity e, float by) {
        if (by == 0) return;
        e.setYRot(e.getYRot() + by);
        if (!(e instanceof LivingEntity living)) return;
        living.yBodyRot += by;
        living.yHeadRot += by;
    }

    /** A player on the server is where they are on the boat, if blocks do not keep them from it for now: their client will see to it. */
    static void place(ServerPlayer player, Aboard b) {
        Vec3 to = b.boat.now.out(b.local);
        long section = SectionPos.asLong(player.blockPosition());
        go(player, to, b.boat);
        if (player.position().distanceToSqr(to) > HELD * HELD && player.level().noBlockCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(to))) player.setPos(to.x, to.y, to.z);
        // The chunks round it go with it, whether or not its client has spoken in this tick.
        if (section != SectionPos.asLong(player.blockPosition())) player.serverLevel().getChunkSource().move(player);
        player.setYRot(Mth.wrapDegrees((float) b.boat.now.yaw() + b.yaw));
        player.setYHeadRot(player.getYRot());
    }

    /** {@code player} is aboard, as far as the server is concerned; they are put there by who calls. */
    static Aboard aboard(ServerPlayer player, Deck boat, Vec3 local, float yaw) {
        Aboard b = Aboard.make(player);
        if (b.boat != boat) {
            forget(b);
            boat.aboard.add(player);
        }
        b.boat = boat;
        b.local = b.first = local;
        b.seenAt = boat.at(boat.clock - b.lag).out(local);
        b.yaw = Mth.wrapDegrees(yaw);
        return b;
    }

    /** Puts a player somewhere on a boat, and tells their client so. */
    public static void put(ServerPlayer player, Deck boat, Vec3 local, float yaw) {
        player.stopRiding();
        Aboard b = aboard(player, boat, local, yaw);
        Vec3 at = boat.now.out(local);
        player.setPos(at.x, at.y, at.z);
        player.setYRot(Mth.wrapDegrees((float) boat.now.yaw() + yaw));
        player.setDeltaMovement(Vec3.ZERO);
        player.connection.resetPosition();
        player.serverLevel().getChunkSource().move(player);
        fix(player, b);
    }

    /** {@code player} gets up somewhere on {@code deck}: they are put there by who calls. */
    public static void standing(ServerPlayer player, Deck deck, Vec3 local, float yaw) {
        aboard(player, deck, local, yaw);
    }

    /** Where on {@code deck}, which it is aboard, {@code e} is, as far as this side has it. */
    public static Vec3 place(Entity e, Deck deck) {
        Aboard b = Aboard.of(e);
        return e instanceof ServerPlayer && b != null && b.boat == deck ? b.local : deck.now.in(e.position());
    }

    /** Puts anybody somewhere on a boat, facing {@code yaw} from its bow. */
    public static void set(LivingEntity e, Deck boat, Vec3 local, float yaw) {
        if (e instanceof ServerPlayer player) {
            put(player, boat, local, yaw);
            return;
        }
        Aboard b = Aboard.make(e);
        forget(b);
        b.boat = boat;
        boat.aboard.add(e);
        Vec3 at = boat.now.out(local);
        float faces = Mth.wrapDegrees((float) boat.now.yaw() + yaw);
        e.moveTo(at.x, at.y, at.z, faces, e.getXRot());
        e.setYBodyRot(faces);
        e.setYHeadRot(faces);
        e.setDeltaMovement(Vec3.ZERO);
        e.hasImpulse = true;
    }

    /** Tells a player's client where on the boat they are. */
    static void fix(ServerPlayer player, Aboard b) {
        b.fix++;
        b.unanswered = 0;
        BoatPayloads.to(player, new BoatPayloads.Fix(b.boat.getId(), b.fix, b.local, b.yaw, player.getXRot()));
    }

    /**
     * The server moves a player. Said in the boat's space if that is on a boat, for their client has it elsewhere: as they get
     * up from a seat, or are taken to somebody aboard. True if that did it. Moved anywhere else they are on no boat.
     */
    public static boolean teleported(ServerPlayer player, Vec3 to, float yaw, float pitch) {
        Aboard b = Aboard.of(player);
        // Logging in, back to life or off to another dimension they are told where they are before they are in the level: their
        // chunks cannot go with them yet. Who logged out aboard is put back once they are there (loggedIn).
        if (!player.isAddedToLevel()) {
            if (b != null) forget(b);
            return false;
        }
        for (Deck boat : player.isSpectator() ? List.<Deck>of() : Deck.decks(player.level())) {
            Vec3 local = boat.now.in(to);
            boolean stays = b != null && b.boat == boat && b.local.distanceToSqr(local) < 1.0E-4;
            if (player.isPassenger() || !stays && (boat.sinking() || !over(player, boat, local))) continue;
            player.setXRot(pitch);
            if (stays) fix(player, b);
            else put(player, boat, local, (float) (yaw - boat.now.yaw()));
            return true;
        }
        if (b != null) forget(b);
        return false;
    }

    /** Whether one at {@code local} stands on the boat, or would once they have dropped a block. */
    private static boolean over(Entity e, Deck boat, Vec3 local) {
        return boat.within(local) && Boxes.in(boat.solid(), box(e, local).expandTowards(0, -1, 0));
    }

    /**
     * {@code e} holds the boat, in this tick: it goes with her and is seen on her as if it stood there, but her walls let it
     * through, for it climbs over them, and where it is on her is for whoever says so ({@link BoatBoarding}).
     */
    static void hold(Entity e, Deck boat) {
        // A player is where their client has them, and who sits on something where that is.
        if (e instanceof ServerPlayer || e.isPassenger() || e.noPhysics) return;
        Aboard b = Aboard.make(e);
        if (b.boat != boat) {
            forget(b);
            b.boat = boat;
            boat.aboard.add(e);
            e.hasImpulse = true;
        }
        b.saidAt = boat.clock;
        e.resetFallDistance();
    }

    /** On no boat any more, as it is. */
    static void forget(Aboard b) {
        if (b.boat != null) b.boat.aboard.removeIf(e -> Aboard.of(e) == b);
        b.boat = null;
        b.saidAt = Aboard.NEVER;
        b.unanswered = -1;
    }

    /** Off the boat, keeping the speed it gave. */
    static void leave(Entity e, Aboard b) {
        Deck boat = b.boat;
        if (boat == null) return;
        // A player's own client does that; the server hears of it as they go on.
        if (!(e instanceof ServerPlayer)) {
            e.setDeltaMovement(e.getDeltaMovement().add(boat.pace(boat.now.in(e.position()))));
            e.hasImpulse = true;
        }
        forget(b);
    }

    // ---- Logging out aboard, and back in: where on the boat is kept, for the boat may have gone on.

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        // Their seat would be gone with them.
        if (player.getVehicle() instanceof Deck.Seat) player.stopRiding();
        Aboard b = Aboard.of(player);
        if (b == null || b.boat == null) return;
        CompoundTag tag = new CompoundTag();
        tag.putUUID("boat", b.boat.getUUID());
        tag.putDouble("x", b.local.x);
        tag.putDouble("y", b.local.y);
        tag.putDouble("z", b.local.z);
        tag.putFloat("yaw", b.yaw);
        player.getPersistentData().put(LEFT, tag);
        forget(b);
    }

    @SubscribeEvent
    static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.getPersistentData().contains(LEFT)) return;
        Aboard b = Aboard.make(player);
        b.waits = WAITS;
        back(player, b);
    }

    /** Back on the boat they logged out on, if that is there; else they are where they were, and fall in the water. */
    private static void back(ServerPlayer player, Aboard b) {
        CompoundTag tag = player.getPersistentData().getCompound(LEFT);
        UUID id = tag.hasUUID("boat") ? tag.getUUID("boat") : null;
        Deck boat = id == null || player.isPassenger() ? null : Deck.decks(player.level()).stream().filter(it -> it.getUUID().equals(id)).findFirst().orElse(null);
        if (boat != null) put(player, boat, new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")), tag.getFloat("yaw"));
        if (boat == null && b.waits > 0) return;
        b.waits = 0;
        player.getPersistentData().remove(LEFT);
    }

    // ---- Moving on a boat, for whoever is moved on this side.

    /** Whether {@code e} is moved on this side: a player by their own client, all others by the server. */
    static boolean ours(Entity e) {
        return e.level().isClientSide() ? e instanceof Player p && p.isLocalPlayer() : !(e instanceof ServerPlayer);
    }

    static AABB box(Entity e, Vec3 local) {
        return AABB.ofSize(local.add(0, e.getBbHeight() / 2, 0), e.getBbWidth(), e.getBbHeight(), e.getBbWidth());
    }

    /**
     * The boats solid to {@code e} on this side. To a player on the server only the one they are on, where they stand on that:
     * any other they have elsewhere than the server does, and so has what they drive.
     */
    private static List<Deck> solidTo(Entity e) {
        List<Deck> boats = Deck.decks(e.level());
        if (boats.isEmpty() || e instanceof Deck || e instanceof Deck.Seat || e.getControllingPassenger() instanceof ServerPlayer) return List.of();
        if (!(e instanceof Player) || ours(e)) return boats;
        Aboard b = Aboard.of(e);
        return e instanceof ServerPlayer && b != null && b.boat != null ? List.of(b.boat) : List.of();
    }

    /** {@code motion} as far as the boats let {@code e} go; the blocks then have their say. Around {@code Entity#collide}. */
    public static Vec3 collide(Entity e, Vec3 motion) {
        Aboard b = Aboard.of(e);
        if (b != null) {
            b.support = b.wall = null;
            b.blockedX = b.blockedZ = false;
        }
        List<Deck> boats = solidTo(e);
        if (boats.isEmpty()) return motion;
        for (Deck boat : boats) {
            if (boat.sinking() && (b == null || b.boat != boat)) continue;
            Vec3 local = boat.now.in(e.position());
            if (boat.far(local, motion.length() + e.getBbWidth() + e.getBbHeight())) continue;
            b = Aboard.make(e);
            b.speed = e.getDeltaMovement();
            if (b.boat == boat && b.holds()) {
                // Whoever climbs over her side is not stopped by it, but once on deck they stand there.
                double down = Boxes.slide(boat.shell(), box(e, local), new Vec3(0, motion.y, 0), 0, false).y;
                if (local.y < boat.floor() - 1.0E-7 || down == motion.y) continue;
                b.support = boat;
                motion = new Vec3(motion.x, down, motion.z);
                continue;
            }
            // Whoever the boat has run into is out of its way first, if there is room.
            Vec3 out = Boxes.out(boat.solid(), box(e, local));
            if (out.lengthSqr() > 0 && !(e instanceof ServerPlayer)) {
                go(e, boat.now.out(local.add(out)), boat);
                local = boat.now.in(e.position());
            }
            AABB box = box(e, local);
            Vec3 whole = boat.now.turnIn(motion), v = boat.along(box, whole, whole), got = boat.slide(box, whole, v, e.maxUpStep(), e.onGround());
            if (got == whole) continue;
            if (v.y < 0 && got.y != v.y) b.support = boat;
            b.blockedX = Math.abs(got.x - v.x) > 1.0E-9;
            b.blockedZ = Math.abs(got.z - v.z) > 1.0E-9;
            // Along the bulwark they keep the speed that goes along it.
            if (v != whole) b.speed = boat.now.turnOut(boat.along(box, whole, boat.now.turnIn(b.speed)));
            if (b.blockedX || b.blockedZ || v != whole) {
                b.wall = boat;
                Vec3 turned = boat.now.turnOut(got);
                motion = new Vec3(turned.x, got.y, turned.z);
            } else motion = new Vec3(motion.x, got.y, motion.z);
        }
        if (b != null) b.held = motion;
        return motion;
    }

    /** What came of it with the blocks. */
    public static void collided(Entity e, Vec3 got) {
        Aboard b = Aboard.of(e);
        if (b != null) b.hullOnly = b.wall != null && got.x == b.held.x && got.z == b.held.z;
    }

    /** The end of {@code Entity#move}: its speed, and what it is on now. */
    public static void moved(Entity e) {
        Aboard b = Aboard.of(e);
        if (b == null || !ours(e) || e.isPassenger()) return;
        // Whoever goes through everything, a spectator, is not stopped by the deck, and has not been asked about it.
        if (e.noPhysics) {
            b.support = b.wall = null;
            forget(b);
            return;
        }
        // Entity#move takes the speed along x and z from whoever a wall stops, by the world's axes: here it is by the boat's.
        if (b.hullOnly && b.wall != null) {
            Vec3 v = b.wall.now.turnIn(b.speed);
            v = b.wall.now.turnOut(new Vec3(b.blockedX ? 0 : v.x, 0, b.blockedZ ? 0 : v.z));
            e.setDeltaMovement(v.x, e.getDeltaMovement().y, v.z);
        }
        b.hullOnly = false;
        if (b.holds()) return;
        Deck on = b.support != null ? b.support : climbed(e);
        if (on != null) {
            if (b.boat == on) return;
            forget(b);
            b.boat = on;
            if (e.level().isClientSide()) return;
            on.aboard.add(e);
            // Clients hear of it at once, not when it would next be told of.
            e.hasImpulse = true;
        } else if (b.boat != null && (!b.boat.within(b.boat.now.in(e.position())) || e.onGround() || e.isInWater())) leave(e, b);
    }

    /** What it treads on, for its steps' sound: the boat is no block. */
    public static boolean treads(Entity e) {
        Aboard b = Aboard.of(e);
        return b != null && b.support != null;
    }

    private static @Nullable Deck climbed(Entity e) {
        for (Deck boat : Deck.decks(e.level())) if (!boat.sinking() && boat.ladder(boat.now.in(e.position()))) return boat;
        return null;
    }

    public static boolean climbs(LivingEntity e) {
        Aboard b = Aboard.of(e);
        return (b == null || !b.holds()) && climbed(e) != null;
    }

    /** Whether some boat's boxes are within {@code down} under {@code e}, were it this far off. */
    public static boolean under(Entity e, double dx, double dz, double down) {
        for (Deck boat : Deck.decks(e.level())) {
            Vec3 local = boat.now.in(e.position().add(dx, 0, dz));
            if (boat.far(local, e.getBbWidth() + down)) continue;
            AABB box = box(e, local);
            if (Boxes.in(boat.solid(), new AABB(box.minX, box.minY - down - 1.0E-5, box.minZ, box.maxX, box.minY, box.maxZ))) return true;
        }
        return false;
    }

    // ---- The roof.

    /** The first whole block over a boat's roof in the column at {@code x}, {@code z}; the lowest there is if none is over it. */
    public static int roof(Level level, int x, int z) {
        for (Deck boat : Deck.decks(level)) {
            AABB roofed = boat.roofed();
            if (roofed == null || Math.abs(boat.now.x() - x) > roofed.maxZ + 2 || Math.abs(boat.now.z() - z) > roofed.maxZ + 2) continue;
            if (roofed.contains(boat.now.in(new Vec3(x + 0.5, boat.now.y() + roofed.minY + 0.5, z + 0.5)))) return Mth.ceil(boat.now.y() + roofed.maxY);
        }
        return Integer.MIN_VALUE;
    }
}
