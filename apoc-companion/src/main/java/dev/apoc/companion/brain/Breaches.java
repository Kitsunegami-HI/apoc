package dev.apoc.companion.brain;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.body.Signals;
import dev.apoc.companion.body.Throws;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.room.Room;
import dev.apoc.companion.room.Rooms;
import dev.apoc.companion.squad.Order;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Sightings;
import dev.apoc.companion.squad.Target;
import dev.apoc.gear.ordnance.C2ChargeBlock;
import dev.apoc.gear.ordnance.C4ChargeBlock;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceBlast;
import dev.apoc.gear.ordnance.PlacedChargeBlockEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * Going in through a door or a wall (design doc: companions, squad AI, 实际做法：突入; the squad AI plan, 七), a round at a
 * time for each way in ordered ({@link Breach}):
 * <ul>
 *   <li><b>The stack</b>: against the wall either side of the door, never in front of it, by turns nearest first, in
 *   {@link StackOrder}'s order; a place a squad player stands in is his, the rest fill the others. A marksman's rifle or a
 *   machine gun, with two others to go in, stays out, covering the way they came.</li>
 *   <li><b>The word</b>: they wait for it once in place; a tap on the door, or 进 on the wheel. Given before they are in
 *   place, they go as soon as they are (就位就执行). His own opening of the door, setting the charge off, or throwing a
 *   flashbang in is the word too, and the way in goes on from there. On the word, a countdown, then the go.</li>
 *   <li><b>The ways in</b>: open it and go; open it, a flashbang in (only where it blinds none of the squad), and go once
 *   it has gone off; a charge on it (C2, or C4 for what C2 does not break, such as stone or an iron door), stuck on as
 *   they stack, all backed off out of its reach and sight, set off on the word (with a detonator from where she is, else
 *   by hand, and away), and in once it has gone off, after a flashbang if one of them carries one. Whoever carries what
 *   it takes does it, the specialist first; if none does, one says so ({@code no_item}).</li>
 *   <li><b>In</b>: one after another in their order; the first to one corner along the door's wall, the second to the
 *   other, the third straight ahead off the door's line, the rest just inside the door; in a hall, only so far.</li>
 * </ul>
 */
final class Breaches {
    /** The countdown's length (ticks): three, two, one. */
    static final int COUNTDOWN = 40;
    /** Between one going in and the next (ticks), at least; at most, if the one before is not in yet. */
    static final int STAGGER = 8, NEXT_AFTER = 40;
    /** The places right by the door's frame, one either side: left empty while a flashbang goes in. */
    static final int FRAME = 2;
    /** How long the flashbang waits for a throw that blinds none of the squad (ticks); how long for it to go off; for the charge. */
    static final int THROW_MOST = 100, FLASH_MOST = 80, BLAST_MOST = 120;
    /** How long going in may take before they are taken to be in (ticks). */
    static final int ENTER_MOST = 200;
    /** How many places along the wall either side; how far off they look for a place safe from a charge (blocks). */
    static final int ALONG = 4, SAFE_MOST = 10;
    /** Within this of her place she is in it (blocks); of the door's middle, she opens it from there. */
    static final double THERE = 1.0, REACH = 2.2;
    /** How far a C2 hurts, and a C4 (blocks): apoc-gear's. */
    static final double C2_REACH = 5.5, C4_REACH = 7.0;

    private Breaches() {}

    /** The breach under {@code order} for {@code group}, his companions under it: begun, moved on, and its jobs listed. */
    static void plan(SquadBrain brain, List<SquadBrain.Spec> specs, ServerPlayer p, Order order, List<CompanionEntity> group, long now) {
        Target t = order.target();
        if (t == null || t.block() == null || group.isEmpty()) return;
        ServerLevel level = brain.level;
        Breach b = brain.breaches.get(order);
        if (b == null) {
            b = begin(brain, p, order, group, now);
            brain.breaches.put(order, b);
            if (brain.words.remove(order)) b.word = true;
        }
        b.seen = now;
        lineup(b, group);
        // The hole's cells in the wall the fill must not go back out through (those behind it are the room's).
        List<BlockPos> extra = new ArrayList<>();
        if (b.wall) {
            for (BlockPos c : b.hole) {
                if ((c.getX() - b.door.getX()) * b.out.getStepX() + (c.getZ() - b.door.getZ()) * b.out.getStepZ() == 0) extra.add(c);
            }
        }
        b.room = Rooms.get(level, b.door, b.out, extra);
        his(brain, b, now);
        places(brain, b);
        if (b.phase == Breach.Phase.BLAST && b.installedBy != null && b.fired && b.charge != null
                && !charged(level, b.charge) && !Sightings.door(level.getBlockState(b.door)) && open(level, b)) {
            CompanionEntity installer = member(group, b.installedBy);
            if (installer != null && p.getUUID().equals(installer.getOwnerUUID()) && installer.distanceToSqr(p) <= 32 * 32)
                installer.rapport().record(p, dev.apoc.companion.bond.Bond.Event.BREACH);
            b.installedBy = null;
        }
        move(brain, b, group, now);
        jobs(specs, p, b, group, now);
    }

    // --- beginning

    private static Breach begin(SquadBrain brain, ServerPlayer p, Order order, List<CompanionEntity> group, long now) {
        ServerLevel level = brain.level;
        Target t = order.target();
        BlockPos block = t.block();
        Direction out = t.face() != null && t.face().getAxis().isHorizontal() ? t.face()
                : Direction.getNearest(p.getX() - block.getX() - 0.5, 0, p.getZ() - block.getZ() - 0.5);
        if (!out.getAxis().isHorizontal()) out = Direction.NORTH;
        boolean wall = order.kind() == OrderKind.WALL_CHARGE;
        CompanionEntity mob = group.getFirst();
        BlockPos door = wall ? holeBase(level, mob, block, out) : block;
        Breach.Way way = switch (order.kind()) {
            case FLASH_GO -> Breach.Way.FLASH;
            case CHARGE_GO, WALL_CHARGE -> Breach.Way.CHARGE;
            default -> Breach.Way.OPEN;
        };
        Breach b = new Breach(order, p.getUUID(), door, out, wall, way, now);
        b.wasOpen = open(level, b);
        b.stack = stackPlaces(level, mob, door, out, p);
        lineup(b, group);
        if (way == Breach.Way.CHARGE) charge(brain, b, group);
        if (way == Breach.Way.FLASH && carrier(b, group, Throws.Kind.FLASH) == null) noItem(b, group, "apoc_companion.squad.item.flashbang");
        return b;
    }

    /** The wall's cell at the squad's feet under the spot aimed at, where the hole goes: the lowest of it with floor before it. */
    static BlockPos holeBase(ServerLevel level, CompanionEntity mob, BlockPos aimed, Direction out) {
        for (int down = 0; down <= 2; down++) {
            BlockPos c = aimed.below(down);
            if (!level.getBlockState(c).getCollisionShape(level, c).isEmpty() && Terrain.standable(mob, c.relative(out))) return c.immutable();
        }
        return aimed.immutable();
    }

    /**
     * Against the wall either side of {@code door} on the squad's side, up to {@link #ALONG} each way, while the wall goes
     * on and one can stand there; nearest first, by turns, the side nearer {@code p} first.
     */
    static List<BlockPos> stackPlaces(ServerLevel level, CompanionEntity mob, BlockPos door, Direction out, ServerPlayer p) {
        Direction along = out.getClockWise();
        List<List<BlockPos>> sides = new ArrayList<>();
        for (int side : new int[] {1, -1}) {
            List<BlockPos> cells = new ArrayList<>();
            for (int k = 1; k <= ALONG; k++) {
                BlockPos c = door.relative(out).relative(along, side * k), w = door.relative(along, side * k);
                if (!Terrain.standable(mob, c) || Terrain.doorway(level, c) || !Terrain.solid(level, w) || !Terrain.solid(level, w.above())) break;
                cells.add(c.immutable());
            }
            sides.add(cells);
        }
        Vec3 at = p.position();
        if (!sides.get(1).isEmpty() && (sides.get(0).isEmpty()
                || Vec3.atBottomCenterOf(sides.get(1).getFirst()).distanceToSqr(at) < Vec3.atBottomCenterOf(sides.get(0).getFirst()).distanceToSqr(at))) {
            sides.add(sides.removeFirst());
        }
        List<BlockPos> out2 = new ArrayList<>();
        for (int k = 0; k < ALONG; k++) for (List<BlockPos> s : sides) if (k < s.size()) out2.add(s.get(k));
        return out2;
    }

    /**
     * Which charge, if any: C2 where it opens the way (wood, earth, glass) and one of them carries it, else C4 (stone, an
     * iron door too) if one of them carries that; none, and one says which is missing. On a door with none, they open it
     * instead; on a wall there is no way in.
     */
    private static void charge(SquadBrain brain, Breach b, List<CompanionEntity> group) {
        ServerLevel level = brain.level;
        Direction in = b.out.getOpposite();
        List<BlockPos> passage = b.wall ? List.of(b.door, b.door.above(), b.door.relative(in), b.door.relative(in).above()) : List.of(b.door, b.door.above());
        Explosion probe = OrdnanceBlast.probe(level, Vec3.atCenterOf(b.door));
        boolean c2Does = opens(level, passage, C2ChargeBlock.MAX_RESISTANCE, probe), c4Does = opens(level, passage, C4ChargeBlock.MAX_RESISTANCE, probe);
        boolean c4;
        if (c2Does && carrier(b, group, Ordnance.C2_CHARGE.get()) != null) c4 = false;
        else if (c4Does && carrier(b, group, Ordnance.C4_CHARGE.get()) != null) c4 = true;
        else {
            noItem(b, group, c2Does ? "apoc_companion.squad.item.c2" : "apoc_companion.squad.item.c4");
            if (!b.wall) b.way = Breach.Way.OPEN;
            return;
        }
        BlockPos at = c4 ? b.door.above().relative(b.out) : b.door.relative(b.out);
        BlockState there = level.getBlockState(at);
        boolean ours = there.getBlock() instanceof C2ChargeBlock || there.getBlock() instanceof C4ChargeBlock;
        if (!ours && !there.canBeReplaced()) {
            if (!b.wall) b.way = Breach.Way.OPEN;
            return;
        }
        b.c4 = c4;
        b.charge = at.immutable();
        b.placed = ours;
        b.placer = carrier(b, group, (c4 ? Ordnance.C4_CHARGE : Ordnance.C2_CHARGE).get());
        b.hole.clear();
        if (c4) {
            Direction along = b.out.getClockWise();
            for (int a = -1; a <= 1; a++) for (int y = 0; y <= 2; y++) for (int d = 0; d <= 1; d++) b.hole.add(b.door.relative(along, a).above(y).relative(in, d));
        } else {
            b.hole.addAll(passage);
        }
        // A C2 that breaks what it is stuck to blasts from just behind it, into the room (apoc-gear's); a C4 from itself.
        List<Vec3> from = c4 ? List.of(Vec3.atCenterOf(at)) : List.of(Vec3.atCenterOf(b.door).add(Vec3.atLowerCornerOf(in.getNormal()).scale(0.35)));
        b.blast = new Blast(from, c4 ? C4_REACH : C2_REACH, new java.util.HashSet<>(b.hole));
        b.safe = b.blast.places(level, group.getFirst(), b.door, b.out, group.size() + 3, SAFE_MOST);
    }

    /** Whether a blast that breaks up to {@code most} opens all of {@code passage}: each cell open already or broken. */
    private static boolean opens(ServerLevel level, List<BlockPos> passage, float most, Explosion probe) {
        for (BlockPos c : passage) {
            if (level.getBlockState(c).getCollisionShape(level, c).isEmpty()) continue;
            if (!OrdnanceBlast.yields(level, c, most, probe)) return false;
        }
        return true;
    }

    /** Nobody carries what the way in wants: the first of them says so, once. */
    private static void noItem(Breach b, List<CompanionEntity> group, String item) {
        if (b.saidNoItem) return;
        b.saidNoItem = true;
        CompanionEntity who = first(b, group);
        if (who != null) Signals.say(who, Lines.NO_ITEM, Map.of("item", Component.translatable(item)), Signals.Signal.STOP);
    }

    // --- who

    /** Who goes in in what order, who stays out (each round: one may have gone down, or come back). */
    private static void lineup(Breach b, List<CompanionEntity> group) {
        List<StackOrder.Member> ms = new ArrayList<>();
        for (CompanionEntity c : group) ms.add(new StackOrder.Member(c.getUUID(), c.persona().specialty(), c.weapon()));
        StackOrder.Lineup l = StackOrder.of(ms);
        b.in = l.in();
        b.outside = l.outside();
    }

    private static @Nullable CompanionEntity first(Breach b, List<CompanionEntity> group) {
        for (UUID id : b.in) for (CompanionEntity c : group) if (c.getUUID().equals(id)) return c;
        return group.isEmpty() ? null : group.getFirst();
    }

    /** Of those going in, who carries something of {@code kind} to throw: the breacher first, then assault, then in their order. */
    static @Nullable UUID carrier(Breach b, List<CompanionEntity> group, Throws.Kind kind) {
        return best(b, group, c -> Throws.carries(c, kind));
    }

    /** Of them all, who carries {@code item}: the breacher first, then in their order. */
    static @Nullable UUID carrier(Breach b, List<CompanionEntity> group, Item item) {
        return best(b, group, c -> Carried.count(c, new ItemStack(item)) > 0);
    }

    private static @Nullable UUID best(Breach b, List<CompanionEntity> group, java.util.function.Predicate<CompanionEntity> has) {
        List<CompanionEntity> can = new ArrayList<>();
        for (CompanionEntity c : group) if (has.test(c)) can.add(c);
        if (can.isEmpty()) return null;
        can.sort(Comparator.comparingInt((CompanionEntity c) -> c.persona().specialty() == Specialty.BREACHER ? 0 : c.persona().specialty() == Specialty.ASSAULT ? 1 : 2)
                .thenComparingInt(c -> b.in.contains(c.getUUID()) ? b.in.indexOf(c.getUUID()) : 99 + b.outside.indexOf(c.getUUID())));
        return can.getFirst().getUUID();
    }

    // --- what he does himself

    /**
     * His own doing is the word, and the way in goes on from it: the door opened (not by one of them), the charge set off
     * or gone (not by one of them), a flashbang of a squad player's in the room.
     */
    private static void his(SquadBrain brain, Breach b, long now) {
        if (b.phase.ordinal() >= Breach.Phase.ENTER.ordinal()) return;
        ServerLevel level = brain.level;
        boolean open = open(level, b);
        if (open && !b.wasOpen && !b.weOpened && b.phase.ordinal() <= Breach.Phase.COUNT.ordinal()) hand(b);
        b.wasOpen = open;
        if (b.placed && !b.fired && b.charge != null) {
            boolean gone = !charged(level, b.charge);
            boolean armed = !gone && level.getBlockEntity(b.charge) instanceof PlacedChargeBlockEntity be && be.isArmed();
            if (gone || armed) {
                b.fired = true;
                b.firedAt = now;
                hand(b);
                b.phase(Breach.Phase.BLAST, now);
            }
        }
        if (b.room != null && !b.flashed) {
            brain.playerFlashes.removeIf(Projectile::isRemoved);
            for (Projectile f : brain.playerFlashes) {
                if (b.room.contains(BlockPos.containing(f.position())) || b.room.contains(BlockPos.containing(f.position()).below())) {
                    b.flash = f;
                    b.flashed = true;
                    hand(b);
                    if (b.phase != Breach.Phase.BLAST) b.phase(Breach.Phase.FLASH, now);
                    break;
                }
            }
        }
    }

    private static void hand(Breach b) {
        b.word = true;
        b.byHand = true;
    }

    /** Whether the way in is open: the door open or gone; for a wall, the hole there. */
    static boolean open(ServerLevel level, Breach b) {
        BlockState state = level.getBlockState(b.door);
        if (!Sightings.door(state)) return state.getCollisionShape(level, b.door).isEmpty() && level.getBlockState(b.door.above()).getCollisionShape(level, b.door.above()).isEmpty();
        return state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN);
    }

    /** Whether a charge stands at {@code at}. */
    static boolean charged(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return s.getBlock() instanceof C2ChargeBlock || s.getBlock() instanceof C4ChargeBlock;
    }

    // --- moving it on

    private static void move(SquadBrain brain, Breach b, List<CompanionEntity> group, long now) {
        ServerLevel level = brain.level;
        b.work.clear();
        switch (b.phase) {
            case STACK, READY -> {
                if (b.way == Breach.Way.CHARGE && b.charge != null && !b.placed) {
                    if (b.placer == null || member(group, b.placer) == null) b.placer = carrier(b, group, (b.c4 ? Ordnance.C4_CHARGE : Ordnance.C2_CHARGE).get());
                    if (b.placer != null) b.work.put(b.placer, work(b, Breach.Task.PLACE, Vec3.atBottomCenterOf(b.charge.getY() > b.door.getY() ? b.charge.below() : b.charge)));
                }
                if (b.phase == Breach.Phase.STACK && ready(brain, b, group)) b.phase(Breach.Phase.READY, now);
                if (b.phase == Breach.Phase.READY && b.word) {
                    if (b.byHand) act(b, group, now);
                    else {
                        CompanionEntity caller = first(b, group);
                        b.caller = caller == null ? null : caller.getUUID();
                        if (caller != null) Signals.say(caller, Lines.BREACH_COUNTDOWN, Map.of(), Signals.Signal.POINT);
                        b.goAt = now + COUNTDOWN;
                        b.phase(Breach.Phase.COUNT, now);
                    }
                }
            }
            case COUNT -> {
                if (now >= b.goAt) act(b, group, now);
            }
            case ACT -> {}
            case BLAST -> {
                if (b.charge == null || !charged(level, b.charge)) {
                    // Blown: a flashbang after it, if one of them carries one; else in.
                    if (!b.flashed && carrier(b, group, Throws.Kind.FLASH) != null) {
                        b.way = Breach.Way.FLASH;
                        b.phase(Breach.Phase.ACT, now);
                    } else enter(b, now);
                } else if (now - b.firedAt > BLAST_MOST) {
                    enter(b, now);
                }
            }
            case FLASH -> {
                if (b.flash == null || b.flash.isRemoved() || now - b.phaseAt > FLASH_MOST) enter(b, now);
            }
            case ENTER -> {
                if (b.enterAt == Long.MIN_VALUE / 2 || b.spots.isEmpty()) {
                    if (b.room != null) {
                        b.enterAt = now;
                        spots(b, group);
                    }
                } else if (now - b.enterAt > ENTER_MOST || in(b, group)) {
                    b.phase(Breach.Phase.IN, now);
                }
            }
            case IN -> clearing(brain, b, group, now);
        }
        if (b.phase == Breach.Phase.ACT) acting(brain, b, group, now);
    }

    /** The go: said (once, if it was not his own doing that began it already), and the way in begins. */
    private static void act(Breach b, List<CompanionEntity> group, long now) {
        CompanionEntity caller = b.caller != null ? member(group, b.caller) : first(b, group);
        if (caller != null) Signals.say(caller, Lines.BREACH_GO, Map.of(), Signals.Signal.COME);
        b.phase(Breach.Phase.ACT, now);
    }

    /** The work at the door, as the way in has it now. */
    private static void acting(SquadBrain brain, Breach b, List<CompanionEntity> group, long now) {
        ServerLevel level = brain.level;
        switch (b.way) {
            case OPEN -> {
                if (open(level, b)) enter(b, now);
                else opener(b, group);
            }
            case FLASH -> {
                if (!open(level, b)) {
                    opener(b, group);
                    return;
                }
                if (b.flashed) {
                    b.phase(Breach.Phase.FLASH, now);
                    return;
                }
                UUID thrower = carrier(b, group, Throws.Kind.FLASH);
                if (thrower == null) {
                    enter(b, now);
                    return;
                }
                // The others out of the frame first, each in her place along the wall.
                for (CompanionEntity c : group) {
                    if (c.getUUID().equals(thrower) || !b.in.contains(c.getUUID())) continue;
                    Vec3 at = anchor(b, c);
                    if (at != null && Math.hypot(c.getX() - at.x, c.getZ() - at.z) > THERE && now - b.phaseAt < THROW_MOST) return;
                }
                if (b.throwSince == Long.MIN_VALUE / 2) b.throwSince = now;
                if (now - b.throwSince > THROW_MOST) {
                    // It would blind one of them wherever it went: in without it.
                    enter(b, now);
                    return;
                }
                b.thrower = thrower;
                b.work.put(thrower, throwing(brain, b, group, thrower));
            }
            case CHARGE -> {
                if (b.charge == null || !b.placed) {
                    if (b.wall) return; // no way in
                    b.way = Breach.Way.OPEN;
                    return;
                }
                if (b.fired) {
                    b.phase(Breach.Phase.BLAST, now);
                    return;
                }
                if (b.placer == null || member(group, b.placer) == null) b.placer = group.getFirst().getUUID();
                b.work.put(b.placer, work(b, Breach.Task.FIRE, Vec3.atBottomCenterOf(b.charge.getY() > b.door.getY() ? b.charge.below() : b.charge)));
            }
        }
    }

    /** One of them opens the door: the one in the place nearest it, never a player. */
    private static void opener(Breach b, List<CompanionEntity> group) {
        UUID best = null;
        double nearest = Double.MAX_VALUE;
        Vec3 door = Vec3.atBottomCenterOf(b.door);
        for (CompanionEntity c : group) {
            if (!b.in.contains(c.getUUID())) continue;
            double d = c.position().distanceToSqr(door);
            if (d < nearest) {
                nearest = d;
                best = c.getUUID();
            }
        }
        if (best == null) return;
        b.opener = best;
        b.work.put(best, work(b, Breach.Task.OPEN, Vec3.atBottomCenterOf(b.door.relative(b.out))));
    }

    /**
     * The flashbang's throw: from just before the door, into the room along the door's line (three in, or as far as it
     * goes), with where each of the squad's eyes will be when it goes off: the players' where they are, the companions' at
     * their places.
     */
    private static Breach.Work throwing(SquadBrain brain, Breach b, List<CompanionEntity> group, UUID thrower) {
        Direction in = b.out.getOpposite();
        BlockPos land = b.door.relative(in, 4);
        if (b.room != null) {
            BlockPos at = b.room.seed();
            for (int k = 1; k <= 3; k++) {
                BlockPos next = at.relative(in);
                if (!b.room.contains(next)) break;
                at = next;
            }
            land = at;
        }
        List<Vec3> eyes = new ArrayList<>();
        for (ServerPlayer p : brain.players) eyes.add(p.getEyePosition());
        for (CompanionEntity c : brain.members) {
            BlockPos place = b.places.get(c.getUUID());
            // Where she is, but the thrower, who throws from before the door; and where she will stand: about her place, as
            // much as half a block toward the door (she is there within that).
            if (!c.getUUID().equals(thrower)) eyes.add(c.getEyePosition());
            if (place == null || !b.in.contains(c.getUUID())) continue;
            Vec3 at = Vec3.atBottomCenterOf(place), toward = Vec3.atBottomCenterOf(b.door).subtract(at).multiply(1, 0, 1);
            Vec3 eye = at.add(0, c.getEyeHeight(), 0);
            eyes.add(eye);
            if (toward.lengthSqr() > 1e-6) eyes.add(eye.add(toward.normalize().scale(0.5)));
        }
        return new Breach.Work(Breach.Task.THROW, Vec3.atBottomCenterOf(b.door.relative(b.out)), b.door, b.out, b.charge, b.c4,
                Vec3.atBottomCenterOf(land).add(0, 0.1, 0), List.copyOf(eyes));
    }

    private static Breach.Work work(Breach b, Breach.Task task, Vec3 at) {
        return new Breach.Work(task, at, b.door, b.out, b.charge, b.c4, null, List.of());
    }

    /** Whether all of them are in their places (and the charge, if it is one, is on). */
    private static boolean ready(SquadBrain brain, Breach b, List<CompanionEntity> group) {
        if (b.way == Breach.Way.CHARGE && b.charge != null && !b.placed) return false;
        for (CompanionEntity c : group) {
            Vec3 at = anchor(b, c);
            if (at == null || b.outside.contains(c.getUUID())) continue;
            if (Math.hypot(c.getX() - at.x, c.getZ() - at.z) > THERE || Math.abs(c.getY() - at.y) > 1.5) return false;
        }
        return true;
    }

    /** Where {@code c} is to stand while they wait: her place by the door, or outside; null for none. */
    private static @Nullable Vec3 anchor(Breach b, CompanionEntity c) {
        BlockPos place = b.places.get(c.getUUID());
        return place == null ? null : Vec3.atBottomCenterOf(place);
    }

    private static void enter(Breach b, long now) {
        b.phase(Breach.Phase.ENTER, now);
        b.entryAt = now;
        b.enterAt = Long.MIN_VALUE / 2;
        b.spots.clear();
        b.started.clear();
    }

    /** Whether all those going in have got to their spots. */
    private static boolean in(Breach b, List<CompanionEntity> group) {
        for (CompanionEntity c : group) {
            Vec3 s = b.spots.get(c.getUUID());
            if (s != null && !held(b, c)) return false;
        }
        return true;
    }

    /**
     * The corner of {@code room} along the door's wall on {@code side}, or, where {@code her} cannot stand in it (a bush,
     * powder snow), the nearest cell back along the wall she can; null for none.
     */
    private static @Nullable BlockPos corner(Room room, int side, @Nullable CompanionEntity her) {
        BlockPos cell = room.corner(side);
        if (cell == null || her == null) return cell;
        Direction back = room.along(side).getOpposite();
        for (BlockPos at = cell; room.contains(at); at = at.relative(back)) {
            if (Terrain.standable(her, at)) return at;
        }
        return cell;
    }

    /**
     * Where each goes in to: the first to a corner along the door's wall (her own side when the next comes from the other,
     * else the far one), the second to the other corner, the third and fourth straight ahead off the door's line, either
     * side, the rest just inside the door. Each faces into the room.
     */
    private static void spots(Breach b, List<CompanionEntity> group) {
        Room room = b.room;
        if (room == null) return;
        Direction along = room.along(1);
        List<UUID> ins = new ArrayList<>();
        for (UUID id : b.in) if (member(group, id) != null) ins.add(id);
        if (ins.isEmpty()) return;
        java.util.function.ToIntFunction<UUID> sideOf = id -> {
            BlockPos place = b.places.get(id);
            if (place == null) return 1;
            int d = (place.getX() - b.door.getX()) * along.getStepX() + (place.getZ() - b.door.getZ()) * along.getStepZ();
            return d >= 0 ? 1 : -1;
        };
        int s0 = sideOf.applyAsInt(ins.getFirst());
        int first = ins.size() > 1 && sideOf.applyAsInt(ins.get(1)) != s0 ? s0 : -s0;
        AABBCentre centre = new AABBCentre(room);
        float inward = Formation.yaw(Vec3.atLowerCornerOf(room.in().getNormal()));
        List<BlockPos> taken = new ArrayList<>();
        for (int i = 0; i < ins.size(); i++) {
            BlockPos cell;
            boolean corner = false;
            int side = i % 2 == 0 ? first : -first;
            if (i < 2) {
                CompanionEntity her = member(group, ins.get(i));
                cell = corner(room, side, her);
                int got = side;
                if (cell == null || taken.contains(cell)) {
                    cell = corner(room, -side, her);
                    got = -side;
                }
                if (cell == null || taken.contains(cell)) cell = room.ahead(side);
                else {
                    corner = true;
                    b.cornerSide.put(ins.get(i), got);
                }
            } else if (i < 4) {
                cell = room.ahead(side);
            } else {
                cell = room.byDoor(side);
            }
            if (taken.contains(cell)) cell = room.byDoor(side);
            taken.add(cell);
            Vec3 at = Vec3.atBottomCenterOf(cell);
            b.spots.put(ins.get(i), at);
            b.ways.put(ins.get(i), corner ? SquadBrain.yawOf(at, centre.at) : inward);
        }
    }

    // --- clearing (design doc: 实际做法：突入, 清房)

    /** How long each must have held her corner, quiet, before she calls her side clear (ticks); all in, before the room is. */
    static final int SIDE_AFTER = 20, ROOM_AFTER = 30;
    /**
     * Quiet this long all in, the room is called clear whatever else (ticks); the entry's free fire is over this long after
     * the go whatever else (ticks). Within this of her spot one holds it (blocks).
     */
    static final int QUIET_MOST = 200, FIRE_MOST = 1200;
    static final double HELD = 1.6;
    /** How far either side of her watch she fires first while clearing (degrees). */
    public static final float SECTOR = 70;

    /**
     * All in, the room is cleared: a watcher sent to each other way into it (a shotgun or submachine gun first); each in
     * a corner, there a while with no enemy known in the room, calls her side clear; then, the room quiet, it is called
     * clear, and the free fire of the entry is over.
     */
    private static void clearing(SquadBrain brain, Breach b, List<CompanionEntity> group, long now) {
        // Only with the room known (it may be being found again: a pane shot out): then the watchers go.
        if (b.room == null) return;
        if (b.inAt == Long.MIN_VALUE / 2) {
            b.inAt = now;
            watchers(b, group);
        }
        if (b.clear) return;
        for (CompanionEntity c : group) {
            if (held(b, c)) b.atSince.putIfAbsent(c.getUUID(), now);
            else b.atSince.remove(c.getUUID());
        }
        if (enemyInside(brain, b)) {
            b.quietSince = Long.MIN_VALUE / 2;
            return;
        }
        if (b.quietSince == Long.MIN_VALUE / 2) b.quietSince = now;
        // Quiet a good while all the same (a corner she cannot quite get to, say): the room is called clear.
        if (now - b.quietSince >= QUIET_MOST) {
            callClear(b, group);
            return;
        }
        boolean sides = true;
        for (Map.Entry<UUID, Integer> e : b.cornerSide.entrySet()) {
            CompanionEntity c = member(group, e.getKey());
            if (c == null || b.sides.contains(e.getKey()) || b.watching.containsKey(e.getKey())) continue;
            Long since = b.atSince.get(e.getKey());
            if (since == null || now - Math.max(since, b.quietSince) < SIDE_AFTER) {
                sides = false;
                continue;
            }
            // Facing into the room, the clockwise way along the door's wall is to her left.
            Component sector = Component.translatable(e.getValue() > 0 ? "apoc_companion.squad.sector.left" : "apoc_companion.squad.sector.right");
            Signals.say(c, Lines.CLEAR_SIDE, Map.of("sector", sector), Signals.Signal.POINT);
            b.sides.add(e.getKey());
        }
        if (!sides || now - b.inAt < ROOM_AFTER || now - b.quietSince < SIDE_AFTER) return;
        callClear(b, group);
    }

    private static void callClear(Breach b, List<CompanionEntity> group) {
        b.clear = true;
        CompanionEntity caller = first(b, group);
        if (caller != null) Signals.say(caller, Lines.ROOM_CLEAR, Map.of(), Signals.Signal.REGROUP);
        RoomMarker.toss(b, group, caller);
    }

    /**
     * Whether {@code c} holds her spot: within {@link #HELD} of it, or at the spot her body took for it (a cell beside it,
     * when the very cell would not do).
     */
    private static boolean held(Breach b, CompanionEntity c) {
        Vec3 s = b.spots.get(c.getUUID());
        if (s == null) return false;
        if (Math.hypot(c.getX() - s.x, c.getZ() - s.z) <= HELD) return true;
        BlockPos own = c.body().spot();
        if (own == null) return false;
        Vec3 o = Vec3.atBottomCenterOf(own);
        return Math.hypot(o.x - s.x, o.z - s.z) <= HELD && Math.hypot(c.getX() - o.x, c.getZ() - o.z) <= 0.8;
    }

    /**
     * Whether one of the enemies the squad knows of is in the room: on its floor, on something in it (a chest, a bed, a
     * crate: within its extent and a block round), or in one of its other ways in.
     */
    private static boolean enemyInside(SquadBrain brain, Breach b) {
        Room room = b.room;
        net.minecraft.world.phys.AABB box = room.box();
        if (box != null) box = box.inflate(1);
        for (Blackboard.Known k : brain.board.known()) {
            if (!k.who().isAlive()) continue;
            BlockPos at = BlockPos.containing(k.at());
            if (room.contains(at) || room.contains(at.below()) || box != null && box.contains(k.at())) return true;
            for (Room.Opening o : room.openings()) if (Vec3.atBottomCenterOf(o.pos()).distanceTo(k.at()) <= 1.5) return true;
        }
        return false;
    }

    /**
     * One to watch each other way into the room, a door before a gap: a shotgun or submachine gun first, then the nearest;
     * from two in from it, off its line, facing it.
     */
    private static void watchers(Breach b, List<CompanionEntity> group) {
        Room room = b.room;
        if (room == null) return;
        List<Room.Opening> ways = new ArrayList<>(room.openings());
        ways.sort(Comparator.comparing(o -> !o.door()));
        for (Room.Opening o : ways) {
            Vec3 at = Vec3.atBottomCenterOf(o.pos());
            CompanionEntity best = null;
            double most = Double.NEGATIVE_INFINITY;
            for (CompanionEntity c : group) {
                if (!b.spots.containsKey(c.getUUID()) || b.watching.containsKey(c.getUUID())) continue;
                double fit = (c.weapon() == WeaponClass.SHOTGUN || c.weapon() == WeaponClass.SMG ? 10 : 0) - c.position().distanceTo(at);
                if (fit > most) {
                    most = fit;
                    best = c;
                }
            }
            if (best == null) return;
            Direction in = o.way().getOpposite();
            BlockPos spot = o.pos().relative(in, 2);
            for (Direction side : new Direction[] {in.getClockWise(), in.getCounterClockWise()}) {
                if (room.contains(spot.relative(side))) {
                    spot = spot.relative(side);
                    break;
                }
            }
            if (!room.contains(spot)) spot = o.pos().relative(in);
            Vec3 there = Vec3.atBottomCenterOf(spot);
            b.watching.put(best.getUUID(), o);
            b.spots.put(best.getUUID(), there);
            b.ways.put(best.getUUID(), SquadBrain.yawOf(there, at));
        }
    }

    /** Whether {@code her} is going into or clearing a room: she fires freely there, first at what is in her sector. */
    static @Nullable Breach clearing(SquadBrain brain, UUID her) {
        long now = brain.level.getGameTime();
        for (Breach b : brain.breaches.values()) {
            if (!b.clear && b.in.contains(her) && (b.phase == Breach.Phase.ENTER || b.phase == Breach.Phase.IN) && now - b.entryAt < FIRE_MOST) return b;
        }
        return null;
    }

    /** The middle of a room's floor. */
    private record AABBCentre(Vec3 at) {
        AABBCentre(Room room) {
            this(room.box() == null ? Vec3.atBottomCenterOf(room.seed()) : room.box().getCenter());
        }
    }

    // --- the jobs

    /**
     * Each one's place while they wait: by the door in their order, a squad player's place skipped; backed off out of a
     * charge's reach and sight once one is to go on; those staying out a few blocks off, either side.
     */
    private static void places(SquadBrain brain, Breach b) {
        boolean backOff = b.way == Breach.Way.CHARGE && b.charge != null && b.phase.ordinal() < Breach.Phase.ENTER.ordinal();
        List<BlockPos> places = backOff && !b.safe.isEmpty() ? b.safe : b.stack;
        // A flashbang going in: the places right by the frame, which see into the room, are left empty till it has gone off.
        boolean clearFrame = b.way == Breach.Way.FLASH && (b.phase == Breach.Phase.ACT || b.phase == Breach.Phase.FLASH) && places.size() > FRAME;
        if (clearFrame) places = places.subList(FRAME, places.size());
        // A place a squad player stands in is his.
        boolean[] taken = new boolean[places.size()];
        for (int i = 0; i < places.size(); i++) {
            Vec3 c = Vec3.atBottomCenterOf(places.get(i));
            for (ServerPlayer sp : brain.players) if (Math.hypot(sp.getX() - c.x, sp.getZ() - c.z) <= 0.9 && Math.abs(sp.getY() - c.y) < 1.5) taken[i] = true;
        }
        int[] at = StackOrder.places(b.in.size(), taken);
        b.places.clear();
        b.rank.clear();
        for (int i = 0; i < b.in.size(); i++) {
            b.rank.put(b.in.get(i), at[i] < 0 ? places.size() + i : at[i]);
            BlockPos place = at[i] >= 0 ? places.get(at[i]) : spare(b, i);
            b.places.put(b.in.get(i), place);
        }
        Direction along = b.out.getClockWise();
        for (int j = 0; j < b.outside.size(); j++) {
            int side = j % 2 == 0 ? 1 : -1;
            b.places.put(b.outside.get(j), b.door.relative(b.out, 4).relative(along, side * (3 + j / 2)));
        }
    }

    /**
     * Who goes in now: one after another in their order, each once the one before her is in the room (or has been on her
     * way {@link #NEXT_AFTER}), at least {@link #STAGGER} apart, so they do not jam in the doorway.
     */
    private static void going(Breach b, List<CompanionEntity> group, long now) {
        if (b.phase.ordinal() < Breach.Phase.ENTER.ordinal() || b.spots.isEmpty() || b.room == null) return;
        List<CompanionEntity> order = new ArrayList<>();
        for (CompanionEntity c : group) if (b.spots.containsKey(c.getUUID())) order.add(c);
        order.sort(Comparator.comparingInt(c -> b.rank.getOrDefault(c.getUUID(), 0)));
        long prevAt = Long.MIN_VALUE / 2;
        boolean prevIn = true;
        for (CompanionEntity c : order) {
            Long at = b.started.get(c.getUUID());
            if (at == null) {
                boolean may = prevAt == Long.MIN_VALUE / 2 || (prevIn || now - prevAt >= NEXT_AFTER) && now - prevAt >= STAGGER;
                if (!may) return;
                at = now;
                b.started.put(c.getUUID(), at);
            }
            prevAt = at;
            prevIn = b.room.contains(c.blockPosition());
        }
    }

    private static void jobs(List<SquadBrain.Spec> specs, ServerPlayer p, Breach b, List<CompanionEntity> group, long now) {
        going(b, group, now);
        UUID pid = p.getUUID();
        String key = "breach|" + b.door.asLong() + "|" + b.order.givenAt() + "|";
        Vec3 doorMiddle = Vec3.atBottomCenterOf(b.door);
        float away = Formation.yaw(Vec3.atLowerCornerOf(b.out.getNormal()));
        for (CompanionEntity c : group) {
            UUID id = c.getUUID();
            BlockPos place = b.places.get(id);
            if (place == null) continue;
            Job job;
            Breach.Work w = b.work.get(id);
            boolean going = b.phase.ordinal() >= Breach.Phase.ENTER.ordinal() && b.spots.containsKey(id) && b.started.containsKey(id);
            if (b.outside.contains(id)) {
                job = new Job(Job.Kind.HOLD, key + "outside|" + id, pid, Vec3.atBottomCenterOf(place), away, null, null, false, Halt.MOVING, true);
            } else if (w != null) {
                job = new Job(Job.Kind.BREACH, key + w.task().name().toLowerCase(java.util.Locale.ROOT) + "|" + id, pid, w.at(), SquadBrain.yawOf(w.at(), doorMiddle),
                        null, null, false, Halt.MOVING, true);
            } else if (going) {
                Vec3 spot = b.spots.get(id);
                job = new Job(Job.Kind.ENTER, key + "enter|" + id, pid, spot, b.ways.getOrDefault(id, 0F), null, null, false, Halt.MOVING, true);
            } else {
                Vec3 spot = Vec3.atBottomCenterOf(place);
                job = new Job(Job.Kind.STACK, key + "stack|" + place.asLong() + "|" + id, pid, spot, SquadBrain.yawOf(spot, doorMiddle), null, null, false, Halt.MOVING, true);
            }
            Job mine = job;
            // The word given, what she is to do at the door comes before a supply trip she is on (not before covering her player
            // whose gun is jammed), and so does getting out of the way of the charge she has set off.
            boolean first = w != null ? w.task() != Breach.Task.PLACE : b.phase == Breach.Phase.BLAST && id.equals(b.placer);
            double weight = SquadBrain.ORDERED + (first ? 3.5 : 2);
            specs.add(new SquadBrain.Spec(mine, other -> other == c ? weight : Assign.CANNOT, true, null));
        }
    }

    /** A place for one more than the stack has: a step further out from the wall, off the door's line. */
    private static BlockPos spare(Breach b, int i) {
        Direction along = b.out.getClockWise();
        int side = i % 2 == 0 ? 1 : -1;
        return b.door.relative(b.out, 2).relative(along, side * (2 + i / 2));
    }

    static @Nullable CompanionEntity member(List<CompanionEntity> group, UUID id) {
        for (CompanionEntity c : group) if (c.getUUID().equals(id)) return c;
        return null;
    }

    // --- what the body reports

    /** {@code her} has done {@code task} (thrown: the flashbang); the breach goes on. */
    static void done(SquadBrain brain, CompanionEntity her, Breach.Task task, @Nullable Projectile thrown) {
        long now = brain.level.getGameTime();
        for (Breach b : brain.breaches.values()) {
            if (!her.getUUID().equals(b.opener) && !her.getUUID().equals(b.thrower) && !her.getUUID().equals(b.placer)) continue;
            switch (task) {
                case OPEN -> b.weOpened = true;
                case THROW -> {
                    b.flash = thrown;
                    b.flashed = true;
                    b.phase(Breach.Phase.FLASH, now);
                }
                case PLACE -> {
                    b.placed = true;
                    b.installedBy = her.getUUID();
                    Signals.say(her, Lines.CHARGE_SET, Map.of(), Signals.Signal.STOP);
                }
                case FIRE -> {
                    b.fired = true;
                    b.firedAt = now;
                    b.phase(Breach.Phase.BLAST, now);
                }
            }
            b.work.remove(her.getUUID());
        }
        brain.replan = true;
    }
}
