package dev.apoc.companion.brain;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.entity.Infected;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * What a squad knows together (the squad AI plan, 一: 共享黑板): the enemies seen, by whom, where and when; who has hurt
 * one of them; when the squad was last seen by an enemy and last hit; where each companion means to stand and which way
 * she watches. Only what a companion or a squad player has seen goes in (不透视): a player's sightings a moment late, as
 * if called out.
 */
public final class Blackboard {
    /** An enemy known: where and when last seen, and by whom. */
    public record Known(LivingEntity who, Vec3 at, long seen, UUID by) {}

    /** How long whoever hurt one of the squad stays its enemy (ticks). */
    static final int GRUDGE = 1200;
    /** How long an enemy no one sees any more is remembered (ticks). */
    static final int FORGET = 200;

    final Map<UUID, Known> threats = new LinkedHashMap<>();
    /** Enemies a squad player sees and has not yet called out: since when. */
    final Map<UUID, Long> sighted = new HashMap<>();
    /** Whoever hurt one of the squad: until when they are its enemy. */
    final Map<UUID, Long> attackers = new HashMap<>();
    /** When an enemy was last after one of the squad, and when one of the squad was last hit (game time). */
    long seenAt = Long.MIN_VALUE / 2, hitAt = Long.MIN_VALUE / 2;
    /** Since when no enemy is known (game time); the least long for some known now. */
    long quietSince = Long.MIN_VALUE / 2;
    /** Where each companion means to stand, and which way she watches. */
    final Map<UUID, Vec3> claims = new HashMap<>();
    final Map<UUID, Float> watched = new HashMap<>();

    /**
     * Whether {@code e} is an enemy of the squad by the rules the companions go by: one of the infected (not lying
     * dormant), or someone who has hurt one of the squad; not down, not in creative or spectating.
     */
    public boolean enemy(LivingEntity e, long now) {
        if (!e.isAlive() || e.isRemoved()) return false;
        if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        if (MedicalApi.get().isDowned(e)) return false;
        Long until = attackers.get(e.getUUID());
        if (until != null && until >= now) return true;
        return e.getType().is(ApocTags.Entities.INFECTED) && !(e instanceof Infected i && i.isDormant());
    }

    void know(LivingEntity e, long now, UUID by) {
        threats.put(e.getUUID(), new Known(e, e.position(), now, by));
    }

    /** Someone hurt one of the squad: an enemy of all of it for a while. */
    void attacked(LivingEntity by, long now) {
        attackers.put(by.getUUID(), now + GRUDGE);
        hitAt = now;
    }

    /** Forgets the dead, the gone, and those no one has seen for {@link #FORGET} ticks. */
    void forget(long now) {
        for (Iterator<Known> it = threats.values().iterator(); it.hasNext(); ) {
            Known k = it.next();
            if (!k.who().isAlive() || k.who().isRemoved() || now - k.seen() > FORGET || !enemy(k.who(), now)) it.remove();
        }
        attackers.values().removeIf(until -> until < now);
        sighted.keySet().removeIf(id -> !threats.containsKey(id) && sighted.get(id) < now - FORGET);
        if (threats.isEmpty()) {
            if (quietSince == Long.MIN_VALUE / 2) quietSince = now;
        } else {
            quietSince = Long.MIN_VALUE / 2;
        }
    }

    /** The enemies known now. */
    public List<Known> known() {
        return new ArrayList<>(threats.values());
    }

    public boolean anyKnown() {
        return !threats.isEmpty();
    }

    public @Nullable Known known(UUID id) {
        return threats.get(id);
    }

    /** Where the known enemies are, on the whole; null for none. */
    public @Nullable Vec3 enemies() {
        if (threats.isEmpty()) return null;
        Vec3 sum = Vec3.ZERO;
        for (Known k : threats.values()) sum = sum.add(k.at());
        return sum.scale(1.0 / threats.size());
    }

    /** {@code who} means to stand at {@code at}. */
    public void claim(UUID who, Vec3 at) {
        claims.put(who, at);
    }

    /** Where the others mean to stand: every companion's but {@code but}'s. */
    public List<Vec3> claimedBy(UUID but) {
        List<Vec3> out = new ArrayList<>();
        for (Map.Entry<UUID, Vec3> e : claims.entrySet()) if (!e.getKey().equals(but)) out.add(e.getValue());
        return out;
    }
}
