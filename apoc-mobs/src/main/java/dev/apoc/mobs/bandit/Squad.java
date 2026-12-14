package dev.apoc.mobs.bandit;

import dev.apoc.mobs.npc.Awareness;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * A squad of bandits (design doc, mobs: the first block of the creature AI, "五"): those that came into the world near
 * each other and at about the same time, up to {@link #MOST}. One of them, the {@link #lead} (the lowest entity id of
 * those near), gives orders: with someone of theirs hiding from them, one goes round to the side ({@link Order#FLANK})
 * and the rest keep them down ({@link Order#SUPPRESS}). And they do not all reload at once ({@link #reloading}).
 */
public final class Squad {
    public enum Order { NONE, FLANK, SUPPRESS }

    /** How many a squad takes; how near (blocks) and how soon after (ticks) one must come to join one. */
    public static final int MOST = 6, JOIN_WITHIN = 16, JOIN_SOON = 40;
    /** How far (blocks) from each other the members still count as together. */
    private static final double TOGETHER = 48;
    /** How long (ticks) someone must have been out of sight of most of them before the lead sends one round; how long an order stands. */
    private static final int HIDING = 60, ORDER_FOR = 200;

    private Squad() {}

    /** A new squad's id. */
    static UUID fresh() {
        return UUID.randomUUID();
    }

    /** The squad {@code bandit} joins, coming into the world: that of one near that came just before, with room; else a new one. */
    static UUID join(Bandit bandit) {
        long now = bandit.level().getGameTime();
        for (Bandit other : bandit.level().getEntitiesOfClass(Bandit.class, bandit.getBoundingBox().inflate(JOIN_WITHIN),
                b -> b != bandit && b.isAlive() && b.squad() != null && now - b.squadSince() <= JOIN_SOON && b.distanceTo(bandit) <= JOIN_WITHIN)) {
            if (members(other).size() < MOST) return other.squad();
        }
        return fresh();
    }

    /** The members of {@code bandit}'s squad about it, itself among them, by entity id. */
    public static List<Bandit> members(Bandit bandit) {
        UUID id = bandit.squad();
        if (id == null) return List.of(bandit);
        return bandit.level().getEntitiesOfClass(Bandit.class, bandit.getBoundingBox().inflate(TOGETHER), b -> b.isAlive() && id.equals(b.squad()))
                .stream().sorted(Comparator.comparingInt(Bandit::getId)).toList();
    }

    /** Whether {@code bandit} is its squad's lead: the first of those about. */
    static boolean lead(Bandit bandit, List<Bandit> members) {
        return !members.isEmpty() && members.getFirst() == bandit;
    }

    /** How many of {@code members} are reloading, or waiting to. */
    static int reloading(List<Bandit> members, Bandit but) {
        int n = 0;
        for (Bandit b : members) if (b != but && b.hands().reloading()) n++;
        return n;
    }

    /** The lead, every so often: sends one round to the side of whom they are after, if they hide, and has the rest keep them down. Public for GameTests. */
    public static void command(Bandit lead, List<Bandit> members) {
        long now = lead.level().getGameTime();
        // Whom they are after: whom it is after, or, if no one, the first of them that is after someone.
        LivingEntity theirs = lead.getTarget();
        for (int i = 0; theirs == null && i < members.size(); i++) theirs = members.get(i).getTarget();
        LivingEntity target = theirs;
        if (target == null || members.size() < 2) {
            members.forEach(b -> b.order(Order.NONE, null, 0));
            return;
        }
        List<Bandit> after = members.stream().filter(b -> b.getTarget() == target && b.awareness().of(target) != null).toList();
        long seeing = after.stream().filter(b -> b.awareness().inSight(target)).count();
        if (after.size() < 2 || seeing * 2 > after.size()) {
            lead.hidingSince = -1;
            if (seeing * 2 > after.size()) after.forEach(b -> b.order(Order.NONE, null, 0));
            return;
        }
        if (lead.hidingSince < 0) lead.hidingSince = now;
        if (now - lead.hidingSince < HIDING) return;
        if (now - lead.flankSent < ORDER_FOR) return; // one went round lately
        Awareness.Sighting where = lead.awareness().of(target);
        Vec3 at = where == null ? target.position() : where.at();
        // The one to go round: one that does not see them, not pinned down, the least hurt, then the nearest to them.
        Bandit flanker = after.stream().filter(b -> !b.hands().pinned() && !b.awareness().inSight(target))
                .min(Comparator.comparingDouble((Bandit b) -> -b.getHealth() / b.getMaxHealth()).thenComparingDouble(b -> b.position().distanceToSqr(at)))
                .orElse(null);
        if (flanker == null) return;
        lead.flankSent = now;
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
