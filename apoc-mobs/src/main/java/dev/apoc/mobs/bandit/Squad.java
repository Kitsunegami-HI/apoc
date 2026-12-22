package dev.apoc.mobs.bandit;

import dev.apoc.mobs.npc.Awareness;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * A squad of bandits (design doc, mobs: the first block of the creature AI, "五"): those that came into the world near
 * each other and at about the same time, up to {@link #MOST}. One of them, the lead (the lowest entity id of those about),
 * gives orders: with someone of theirs hiding from them, one goes round to the side ({@link Order#FLANK}) and the rest
 * keep them down ({@link Order#SUPPRESS}). And they do not all reload at once ({@link #reloading}).
 *
 * <p>Who is in a squad is noted as they come into the world and leave it, not looked about for; what they share (since when
 * they have lost sight of whom they are after, when one last went round, when one last threw) is kept with it while any
 * of them is in the world.
 */
public final class Squad {
    public enum Order { NONE, FLANK, SUPPRESS }

    /** How many a squad takes; how near (blocks) and how soon after (ticks) one must come to join one. */
    public static final int MOST = 6, JOIN_WITHIN = 16, JOIN_SOON = 40;
    /** How far (blocks) from each other the members still count as together. */
    private static final double TOGETHER = 48;
    /** How long (ticks) someone must have been out of sight of most of them before the lead sends one round; how long an order stands. */
    private static final int HIDING = 60, ORDER_FOR = 200;
    /** A game time long before any. */
    private static final long LONG_AGO = Long.MIN_VALUE / 2;

    /** The squads with any of them in the world, by id. */
    private static final Map<UUID, Squad> IN_WORLD = new HashMap<>();

    private final Set<Bandit> here = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Since when (game time) most of them have not seen whom they are after, and whom; -1 for not. */
    private long hidingSince = -1;
    private @Nullable LivingEntity hidingFrom;
    /** When one of them was last sent round; when one of them last threw something. */
    private long flankSent = LONG_AGO;
    long threw = LONG_AGO;

    private Squad() {}

    /** {@code bandit} has come into the world, on the server. */
    static void enter(Bandit bandit) {
        IN_WORLD.computeIfAbsent(bandit.squad(), id -> new Squad()).here.add(bandit);
    }

    /** {@code bandit} has left the world, or squad {@code id}. */
    static void leave(Bandit bandit, UUID id) {
        Squad squad = IN_WORLD.get(id);
        if (squad == null) return;
        squad.here.remove(bandit);
        if (squad.here.isEmpty()) IN_WORLD.remove(id);
    }

    /** The world is gone (the server stopped): no squads are in it. */
    static void clear() {
        IN_WORLD.clear();
    }

    /** {@code bandit}'s squad, while any of it is in the world. Public for GameTests. */
    public static @Nullable Squad of(Bandit bandit) {
        return bandit.squad() == null ? null : IN_WORLD.get(bandit.squad());
    }

    /** The squad {@code bandit} joins, coming into the world: that of one near that came just before, with room; else a new one. */
    static UUID join(Bandit bandit) {
        long now = bandit.level().getGameTime();
        for (Bandit other : bandit.level().getEntitiesOfClass(Bandit.class, bandit.getBoundingBox().inflate(JOIN_WITHIN),
                b -> b != bandit && b.isAlive() && b.squad() != null && !b.tier().solo() && b.tier().crewName().equals(bandit.tier().crewName())
                        && now - b.squadSince() <= JOIN_SOON && b.distanceTo(bandit) <= JOIN_WITHIN)) {
            Squad squad = of(other);
            if (squad == null || squad.here.stream().filter(Bandit::isAlive).count() < MOST) return other.squad();
        }
        return UUID.randomUUID();
    }

    /** The members of {@code bandit}'s squad about it, itself among them, by entity id. */
    public static List<Bandit> members(Bandit bandit) {
        Squad squad = of(bandit);
        if (squad == null) return List.of(bandit);
        List<Bandit> about = new ArrayList<>();
        for (Bandit b : squad.here) {
            if (b.isAlive() && b.level() == bandit.level() && b.distanceToSqr(bandit) <= TOGETHER * TOGETHER) about.add(b);
        }
        about.sort(Comparator.comparingInt(Bandit::getId));
        return about;
    }

    /** All of {@code bandit}'s squad in the world with it, however far off (a crew's radio), itself among them, by entity id. */
    public static List<Bandit> all(Bandit bandit) {
        Squad squad = of(bandit);
        if (squad == null) return List.of(bandit);
        List<Bandit> all = new ArrayList<>();
        for (Bandit b : squad.here) if (b.isAlive() && b.level() == bandit.level()) all.add(b);
        all.sort(Comparator.comparingInt(Bandit::getId));
        return all;
    }

    /**
     * Who leads {@code bandit}'s crew about where they keep to: the one its crew says leads, while alive; else the first of
     * them. Null for one of no crew.
     */
    public static @Nullable Bandit crewLead(Bandit bandit) {
        if (bandit.tier().crew().isEmpty()) return null;
        List<Bandit> all = all(bandit);
        return all.stream().filter(b -> b.tier().crew().map(BanditTier.Crew::lead).orElse(false)).findFirst().orElse(all.getFirst());
    }

    /** Whether {@code bandit} is its squad's lead: the first of those about. */
    static boolean lead(Bandit bandit, List<Bandit> members) {
        return !members.isEmpty() && members.getFirst() == bandit;
    }

    /** How many of {@code members} are reloading, but {@code but}. */
    static int reloading(List<Bandit> members, Bandit but) {
        int n = 0;
        for (Bandit b : members) if (b != but && b.hands().reloading()) n++;
        return n;
    }

    /** The lead, every so often: sends one round to the side of whom they are after, if they hide, and has the rest keep them down. Public for GameTests. */
    public static void command(Bandit lead, List<Bandit> members) {
        Squad squad = of(lead);
        if (squad == null) return;
        long now = lead.level().getGameTime();
        // Whom they are after: whom it is after, or, if no one, the first of them that is after someone.
        LivingEntity theirs = lead.getTarget();
        for (int i = 0; theirs == null && i < members.size(); i++) theirs = members.get(i).getTarget();
        LivingEntity target = theirs;
        if (target == null || members.size() < 2) {
            squad.hidingSince = -1;
            members.forEach(b -> b.order(Order.NONE, null, 0));
            return;
        }
        List<Bandit> after = members.stream().filter(b -> b.getTarget() == target && b.awareness().of(target) != null).toList();
        long seeing = after.stream().filter(b -> b.awareness().inSight(target)).count();
        if (after.size() < 2 || seeing * 2 > after.size()) {
            squad.hidingSince = -1;
            if (seeing * 2 > after.size()) after.forEach(b -> b.order(Order.NONE, null, 0));
            return;
        }
        if (squad.hidingSince < 0 || squad.hidingFrom != target) {
            squad.hidingSince = now;
            squad.hidingFrom = target;
        }
        if (now - squad.hidingSince < HIDING || now - squad.flankSent < ORDER_FOR) return;
        Awareness.Sighting where = lead.awareness().of(target);
        Vec3 at = where == null ? target.position() : where.at();
        // The one to go round: one that does not see them, not pinned down, the least hurt, then the nearest to them.
        Bandit flanker = after.stream().filter(b -> !b.hands().pinned() && !b.awareness().inSight(target) && b.gunnery().manned() == null)
                .min(Comparator.comparingDouble((Bandit b) -> -b.getHealth() / b.getMaxHealth()).thenComparingDouble(b -> b.position().distanceToSqr(at)))
                .orElse(null);
        if (flanker == null) return;
        squad.flankSent = now;
        for (Bandit b : after) b.order(b == flanker ? Order.FLANK : Order.SUPPRESS, target, now + ORDER_FOR);
    }

    /** Where the others of {@code bandit}'s squad are, on the whole; its own place if alone. */
    public static Vec3 middle(Bandit bandit, List<Bandit> members) {
        Vec3 sum = Vec3.ZERO;
        int n = 0;
        for (Bandit b : members) {
            if (b == bandit) continue;
            sum = sum.add(b.position());
            n++;
        }
        return n == 0 ? bandit.position() : sum.scale(1.0 / n);
    }

    /** The one its squad is after, if their lead is after someone it knows of too; for keeping to one. As of its last thought. */
    public static @Nullable LivingEntity focus(Bandit bandit) {
        List<Bandit> members = bandit.brain().squad();
        if (members.isEmpty()) return null;
        LivingEntity theirs = members.getFirst().getTarget();
        return theirs != null && bandit.awareness().of(theirs) != null ? theirs : null;
    }
}
